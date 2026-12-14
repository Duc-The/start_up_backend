package ocop.vn.ocop_tourims_platform.service.management;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.PageData;
import ocop.vn.ocop_tourims_platform.dto.response.ManagementResponse.UploadTicket;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.mapper.ManagementMapper;
import ocop.vn.ocop_tourims_platform.repository.management.*;
import ocop.vn.ocop_tourims_platform.service.dataset.*;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetPlan.Action;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetPlan.Kind;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Imports DATASET.xlsx and its MEDIA folder (Admin only): upload → preview and fix rows → declare
 * and upload media → commit everything in one transaction. Rows are matched to existing records
 * by their dataset code, so importing the same file again updates instead of duplicating.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DatasetImportService {
  public static final String RESOURCE = "dataset";
  private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
  private static final long LIFETIME_SECONDS = 72 * 3600;

  private final ManagementAccess access;
  private final ManagementService management;
  private final ManagementChanges changes;
  private final ImportBatchManagementRepository batches;
  private final MediaAssetManagementRepository assets;
  private final MediaLinkManagementRepository links;
  private final MediaManagementService media;
  private final CloudinaryGateway cloud;

  @PersistenceContext private EntityManager em;

  // ------------------------------------------------------------------ requests and views

  public record RowEdit(
      @NotBlank String sheet, @Min(2) int row, Map<String, String> cells, Boolean skip) {}

  public record EditForm(@NotNull Long version, @NotNull @Size(min = 1, max = 500) List<@Valid RowEdit> rows) {}

  public record MediaFile(
      @NotBlank @Size(max = 500) String path, @Min(1) long bytes, @NotBlank String sha256) {}

  public record MediaForm(
      @NotNull Long version, @NotNull @Size(max = DatasetMedia.MAX_FILES) List<@Valid MediaFile> files) {}

  public record MediaRef(@NotBlank @Pattern(regexp = "[0-9a-f]{64}") String sha256) {}

  public record CommitForm(@NotNull Long version, boolean publish) {}

  public record RowView(
      int row,
      String code,
      String label,
      String action,
      boolean skip,
      boolean sample,
      List<String> errors,
      List<String> warnings,
      Map<String, String> cells) {}

  public record SheetView(
      String key,
      String title,
      String sheetName,
      List<String> columns,
      Map<String, Long> counts,
      List<RowView> rows) {}

  /** status: SKIPPED (see problem), WAITING (to upload), UPLOADING, READY or LINKED. */
  public record MediaView(
      String path,
      String code,
      String role,
      String kind,
      String resourceType,
      long bytes,
      String sha256,
      String status,
      String problem,
      UUID assetId,
      String url) {}

  public record View(
      UUID id,
      String code,
      String status,
      long version,
      String fileName,
      Instant createdAt,
      Instant expiresAt,
      boolean committable,
      List<String> notices,
      List<String> newAreas,
      List<String> newCategories,
      Map<String, Long> totals,
      List<SheetView> sheets,
      List<MediaView> media,
      Map<String, Object> result) {}

  public record Summary(
      UUID id, String code, String status, String fileName, Instant createdAt, Map<String, Object> result) {}

  /** ticket is null when the file is already on Cloudinary (status READY). */
  public record UploadStart(String status, UploadTicket ticket) {}

  // ------------------------------------------------------------------ upload and preview

  public View upload(MultipartFile file) {
    access.requireAdmin();
    String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().strip();
    if (file.isEmpty() || file.getSize() > MAX_FILE_BYTES)
      ManagementAccess.invalid("File Excel phải có dữ liệu và nhỏ hơn 10 MB");
    if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx"))
      ManagementAccess.invalid("Chỉ nhận file .xlsx. Hãy lưu file Excel dạng .xlsx rồi tải lên lại");
    List<DatasetWorkbook.RawSheet> sheets;
    try (var input = file.getInputStream()) {
      sheets = DatasetWorkbook.read(input);
    } catch (java.io.IOException e) {
      throw new IllegalArgumentException("Không đọc được file tải lên, hãy thử lại");
    }
    var inputs = DatasetInputs.from(sheets);
    ImportBatch batch = new ImportBatch();
    batch.setResource(RESOURCE);
    batch.setRows(inputs.rows().stream().map(DatasetImportService::store).toList());
    batch.setExpiresAt(Instant.now().plusSeconds(LIFETIME_SECONDS));
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("fileName", name.length() > 200 ? name.substring(0, 200) : name);
    summary.put("notices", inputs.notices());
    batch.setSummary(summary);
    access.stamp(batch, true);
    batches.saveAndFlush(batch);
    return view(batch);
  }

  @Transactional // not read-only: owned() locks the batch row (SELECT … FOR UPDATE)
  public View get(UUID id) {
    return view(owned(id));
  }

  @Transactional(readOnly = true)
  public PageData<Summary> history(int page, int size) {
    access.requireAdmin();
    var result =
        batches.findAll(
            (r, q, b) -> b.equal(r.get("resource"), RESOURCE), ManagementService.pageable(page, size));
    return new PageData<>(
        result.getContent().stream()
            .map(
                b ->
                    new Summary(
                        b.getId(),
                        b.getCode(),
                        status(b),
                        String.valueOf(b.getSummary().getOrDefault("fileName", "")),
                        b.getCreatedAt(),
                        result(b)))
            .toList(),
        result.getTotalElements(),
        page,
        size);
  }

  public View edit(UUID id, EditForm f) {
    ImportBatch batch = owned(id);
    editable(batch, f.version());
    List<Map<String, Object>> rows = new ArrayList<>(batch.getRows());
    for (RowEdit edit : f.rows()) {
      int index = -1;
      for (int i = 0; i < rows.size(); i++)
        if (edit.sheet().equals(rows.get(i).get("sheet"))
            && ((Number) rows.get(i).get("row")).intValue() == edit.row()) index = i;
      if (index < 0) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
      var input = input(rows.get(index));
      Map<String, String> cells = new LinkedHashMap<>(input.cells());
      if (edit.cells() != null)
        edit.cells()
            .forEach(
                (column, value) -> {
                  if (!cells.containsKey(column))
                    ManagementAccess.invalid("Sheet không có cột \"" + column + "\"");
                  String v = value == null ? "" : value.strip();
                  if (v.length() > 20_000) ManagementAccess.invalid("Nội dung ô quá dài");
                  cells.put(column, v);
                });
      boolean skip = edit.skip() == null ? input.skip() : edit.skip();
      rows.set(index, store(new DatasetPlanner.Input(input.sheet(), input.row(), cells, skip)));
    }
    batch.setRows(rows);
    access.stamp(batch, false);
    batches.flush();
    return view(batch);
  }

  // ------------------------------------------------------------------ media

  public View declareMedia(UUID id, MediaForm f) {
    ImportBatch batch = owned(id);
    editable(batch, f.version());
    List<Map<String, Object>> files = new ArrayList<>();
    Set<String> paths = new HashSet<>();
    for (MediaFile file : f.files()) {
      if (!paths.add(file.path())) continue;
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("path", file.path());
      // Stored as int when it fits: jsonb reads small numbers back as Integer, and a Long here
      // would make Hibernate see the batch as changed (and bump its version) on every flush.
      m.put("bytes", file.bytes() <= Integer.MAX_VALUE ? (Object) (int) file.bytes() : file.bytes());
      m.put("sha256", file.sha256().toLowerCase(Locale.ROOT));
      files.add(m);
    }
    batch.setMedia(files);
    access.stamp(batch, false);
    batches.flush();
    return view(batch);
  }

  public UploadStart startUpload(UUID id, MediaRef f) {
    ImportBatch batch = owned(id);
    editable(batch, batch.getVersion());
    DatasetMedia.Entry entry = uploadable(batch, f.sha256());
    MediaAsset a = assetBySha(f.sha256());
    if (a != null && a.getStatus().equals("READY")) return new UploadStart("READY", null);
    if (a != null && a.getStatus().equals("DELETED")) {
      a.setSha256(null);
      assets.saveAndFlush(a);
      a = null;
    }
    if (a == null) {
      a = new MediaAsset();
      a.setSha256(f.sha256());
      a.setResourceType(entry.resourceType());
      access.stamp(a, true);
    } else access.stamp(a, false);
    // A new public id per attempt: an interrupted upload never blocks the next one.
    a.setPublicId("ocop/dataset/" + UUID.randomUUID());
    long timestamp = Instant.now().getEpochSecond();
    a.setUploadExpiresAt(Instant.ofEpochSecond(timestamp).plusSeconds(900));
    a.setStatus("PENDING");
    var ticket = cloud.ticket(a.getPublicId(), a.getResourceType(), timestamp);
    assets.saveAndFlush(a);
    return new UploadStart(
        "UPLOADING",
        new UploadTicket(
            a.getId(), ticket.url(), ticket.apiKey(), a.getPublicId(), timestamp,
            ticket.signature(), a.getUploadExpiresAt()));
  }

  public MediaView completeUpload(UUID id, MediaRef f) {
    ImportBatch batch = owned(id);
    editable(batch, batch.getVersion());
    DatasetMedia.Entry entry = uploadable(batch, f.sha256());
    MediaAsset a = assetBySha(f.sha256());
    if (a == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    a = assets.findById(a.getId()).orElseThrow();
    var result = media.verify(a);
    return mediaView(entry, "READY", result.id(), result.secureUrl());
  }

  private DatasetMedia.Entry uploadable(ImportBatch batch, String sha) {
    return entries(batch, codes(plan(batch).codes)).stream()
        .filter(e -> e.sha256().equals(sha) && e.problem().isEmpty())
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "File này chưa được khai báo trong đợt nhập hoặc không hợp lệ, hãy chọn lại thư mục MEDIA"));
  }

  private MediaAsset assetBySha(String sha) {
    return em.createQuery("select a from MediaAsset a where a.sha256 = :s", MediaAsset.class)
        .setParameter("s", sha)
        .getResultStream()
        .findFirst()
        .orElse(null);
  }

  // ------------------------------------------------------------------ commit

  public View commit(UUID id, CommitForm f) {
    ImportBatch batch = owned(id);
    if (batch.getStatus().equals("COMMITTED")) return view(batch);
    editable(batch, f.version());
    DatasetPlan plan = plan(batch);
    if (plan.rows.stream().anyMatch(r -> r.action() == Action.ERROR))
      ManagementAccess.invalid("Còn dòng lỗi: hãy sửa hoặc đánh dấu Bỏ qua trước khi nhập");
    if (!plan.committable()) ManagementAccess.invalid("Không có dòng nào để nhập");
    Commit c = new Commit(batch, f.publish());
    c.areas(plan);
    c.categories(plan);
    c.businesses(plan);
    c.pois(plan);
    c.types(plan);
    c.products(plan);
    c.listings(plan);
    c.certifications(plan);
    c.stories(plan);
    c.events(plan);
    em.flush();
    c.media(entries(batch, codes(plan.codes)));
    em.flush();
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("publish", f.publish());
    result.put("committedAt", Instant.now().toString());
    result.put("counts", c.counts);
    result.put("media", c.mediaCounts);
    Map<String, Object> summary = new LinkedHashMap<>(batch.getSummary());
    summary.put("result", result);
    batch.setSummary(summary);
    batch.setStatus("COMMITTED");
    batch.setImportedIds(c.imported);
    access.stamp(batch, false);
    batches.flush();
    changes.record("imports", batch, null, "COMMIT", batch.getCode());
    return view(batch);
  }

  /** Saves a plan. Every map is keyed by dataset code (upper case). */
  private final class Commit {
    final String batchCode;
    final boolean publish;
    final Map<String, Map<String, Long>> counts = new LinkedHashMap<>();
    final Map<String, Long> mediaCounts = new LinkedHashMap<>();
    final List<UUID> imported = new ArrayList<>();
    final Map<String, Area> areas = new HashMap<>();
    final Map<String, PoiCategory> categories = new HashMap<>();
    final Map<String, Business> businesses = new HashMap<>();
    final Map<String, Poi> pois = new HashMap<>();
    final Map<String, ProductType> types = new HashMap<>();
    final Map<String, Product> products = new HashMap<>();
    final Map<String, TourismEvent> events = new HashMap<>();

    Commit(ImportBatch batch, boolean publish) {
      this.batchCode = batch.getCode();
      this.publish = publish;
    }

    void count(String sheet, boolean created) {
      counts.computeIfAbsent(sheet, k -> new LinkedHashMap<>()).merge(created ? "created" : "updated", 1L, Long::sum);
    }

    void areas(DatasetPlan plan) {
      Set<String> codes = new HashSet<>();
      for (Area a : em.createQuery("select a from Area a", Area.class).getResultList()) {
        areas.putIfAbsent(DatasetText.key(a.getName()), a);
        codes.add(a.getCode());
      }
      for (var poi : plan.pois) {
        String key = DatasetText.key(poi.area());
        if (areas.containsKey(key)) continue;
        Area a = new Area();
        a.setName(poi.area());
        String code = DatasetText.areaCode(poi.area());
        for (int i = 2; !codes.add(code); i++) code = DatasetText.areaCode(poi.area()) + "_" + i;
        a.setCode(code);
        access.stamp(a, true);
        em.persist(a);
        areas.put(key, a);
      }
    }

    void categories(DatasetPlan plan) {
      for (PoiCategory c : em.createQuery("select c from PoiCategory c", PoiCategory.class).getResultList())
        categories.putIfAbsent(DatasetText.key(c.getName()), c);
      for (var poi : plan.pois) {
        String key = DatasetText.key(poi.category());
        if (categories.containsKey(key)) continue;
        PoiCategory c = new PoiCategory();
        c.setName(poi.category());
        access.stamp(c, true);
        em.persist(c);
        categories.put(key, c);
      }
    }

    void businesses(DatasetPlan plan) {
      var existing = bySource(Business.class, plan.businesses.stream().map(DatasetPlan.BusinessRec::code).toList(), Business::getSourceCode);
      for (var r : plan.businesses) {
        Business b = existing.get(r.code());
        boolean created = b == null;
        if (created) {
          b = new Business();
          b.setSourceCode(r.code());
        }
        b.setName(r.name());
        b.setIntroduction(keep(b.getIntroduction(), r.introduction()));
        b.setRepresentative(keep(b.getRepresentative(), r.representative()));
        b.setPhone(keep(b.getPhone(), r.phone()));
        b.setEmail(keep(b.getEmail(), r.email()));
        b.setWebsite(keep(b.getWebsite(), r.website()));
        b.setZalo(keep(b.getZalo(), r.zalo()));
        if (!r.socialLinks().isEmpty()) {
          Map<String, String> social = new LinkedHashMap<>(b.getSocialLinks());
          social.putAll(r.socialLinks());
          b.setSocialLinks(social);
        }
        if (r.ocopRank() != null) b.setOcopRank(r.ocopRank());
        b.setFeaturedProductsText(keep(b.getFeaturedProductsText(), r.featuredProducts()));
        b.setDataSource(keep(b.getDataSource(), r.dataSource()));
        b.setLastManagementChange(Instant.now());
        access.stamp(b, created);
        if (created) em.persist(b);
        businesses.put(r.code(), b);
        count("businesses", created);
        audit("businesses", b, b.getId(), created);
      }
    }

    void pois(DatasetPlan plan) {
      var existing = bySource(Poi.class, plan.pois.stream().map(DatasetPlan.PoiRec::code).toList(), Poi::getSourceCode);
      for (var r : plan.pois) {
        Poi p = existing.get(r.code());
        boolean created = p == null;
        if (created) {
          p = new Poi();
          p.setSourceCode(r.code());
        }
        Business business = r.businessCode() == null ? null : businesses.get(r.businessCode());
        p.setBusiness(business);
        p.setArea(areas.get(DatasetText.key(r.area())));
        p.setName(r.name());
        p.setAddress(r.address());
        if (r.lat() != null) p.setCoordinates(r.lat(), r.lng());
        if (!r.openingHours().isEmpty()) p.setOpeningHours(new EnumMap<>(r.openingHours()));
        if (!r.openingHoursNote().isEmpty() || !r.openingHours().isEmpty())
          p.setOpeningHoursNote(r.openingHoursNote());
        p.setDescription(keep(p.getDescription(), r.description()));
        p.setIndustry(keep(p.getIndustry(), r.industry()));
        if (r.priceMinVnd() != null || r.priceMaxVnd() != null) {
          p.setPriceMinVnd(r.priceMinVnd());
          p.setPriceMaxVnd(r.priceMaxVnd());
        }
        p.setPhone(keep(p.getPhone(), r.phone()));
        p.setEmail(keep(p.getEmail(), r.email()));
        p.setWebsite(keep(p.getWebsite(), r.website()));
        if (!r.socialLinks().isEmpty()) {
          Map<String, String> social = new LinkedHashMap<>(p.getSocialLinks());
          social.putAll(r.socialLinks());
          p.setSocialLinks(social);
        }
        if (r.yearBuilt() != null) p.setYearBuilt(r.yearBuilt());
        p.setManagingUnit(keep(p.getManagingUnit(), r.managingUnit()));
        if (!r.ticketPrices().isEmpty()) p.setTicketPrices(new ArrayList<>(r.ticketPrices()));
        p.setDataSource(keep(p.getDataSource(), r.dataSource()));
        if (r.externalRating() != null)
          p.setExternalRating(r.externalRating(), r.externalRatingCount(), r.externalRatingSource());
        PoiCategory category = categories.get(DatasetText.key(r.category()));
        UUID categoryId = category.getId();
        if (p.getCategoryLinks().stream().noneMatch(l -> l.getCategory() == category
            || (categoryId != null && categoryId.equals(l.getCategory().getId()))))
          p.addCategory(category);
        management.imported(p, created, publish);
        if (created) em.persist(p);
        pois.put(r.code(), p);
        count("pois", created);
        audit("pois", p, ManagementMapper.id(business), created);
      }
    }

    void types(DatasetPlan plan) {
      var existing = bySource(ProductType.class, plan.types.stream().map(DatasetPlan.TypeRec::code).toList(), ProductType::getSourceCode);
      for (var r : plan.types) {
        ProductType t = existing.get(r.code());
        boolean created = t == null;
        if (created) {
          t = new ProductType();
          t.setSourceCode(r.code());
          t.setIconUrl("");
        }
        t.setName(r.name());
        t.setSlug(r.slug());
        t.setSummary(keep(t.getSummary(), r.summary()));
        t.setIntroduction(keep(t.getIntroduction(), r.introduction()));
        if (!r.benefits().isEmpty()) t.setBenefits(new ArrayList<>(r.benefits()));
        if (!r.stages().isEmpty()) {
          List<ProductType.HistoryStage> old = t.getHistoryStages();
          List<ProductType.HistoryStage> stages = new ArrayList<>();
          for (int i = 0; i < r.stages().size(); i++) {
            var s = r.stages().get(i);
            List<UUID> mediaIds = i < old.size() && old.get(i).mediaIds() != null ? old.get(i).mediaIds() : List.of();
            stages.add(new ProductType.HistoryStage(s.period(), s.description(), mediaIds));
          }
          t.setHistoryStages(stages);
        }
        t.setActive(true);
        access.stamp(t, created);
        if (created) em.persist(t);
        types.put(r.code(), t);
        count("productTypes", created);
        audit("product-types", t, null, created);
      }
      Map<String, ProductType> byName = new HashMap<>();
      for (ProductType t : em.createQuery("select t from ProductType t", ProductType.class).getResultList())
        byName.putIfAbsent(DatasetText.key(t.getName()), t);
      types.values().forEach(t -> byName.put(DatasetText.key(t.getName()), t));
      for (var r : plan.types) {
        if (r.parentName().isEmpty()) continue;
        ProductType parent = byName.get(DatasetText.key(r.parentName()));
        if (parent == null) continue;
        try {
          types.get(r.code()).setParent(parent);
        } catch (IllegalArgumentException e) {
          ManagementAccess.invalid("Loại sản phẩm " + r.code() + ": nhóm cha \"" + r.parentName() + "\" tạo thành vòng lặp");
        }
      }
    }

    void products(DatasetPlan plan) {
      var existing = bySource(Product.class, plan.products.stream().map(DatasetPlan.ProductRec::code).toList(), Product::getSourceCode);
      for (var r : plan.products) {
        Product p = existing.get(r.code());
        boolean created = p == null;
        if (created) {
          p = new Product();
          p.setSourceCode(r.code());
        }
        Poi maker = poi(r.poiCode());
        p.setManufacturerPoi(maker);
        p.setBusiness(maker.getBusiness());
        p.setProductType(type(r.typeCode()));
        p.setName(r.name());
        p.setDescription(r.description());
        p.setCategory(keep(p.getCategory(), r.category()));
        p.setStory(keep(p.getStory(), r.story()));
        p.setOcop(r.ocop());
        p.setLabel(keep(p.getLabel(), r.label()));
        p.setFeatured(r.featured());
        p.setOnSale(r.onSale());
        management.imported(p, created, publish);
        if (created) em.persist(p);
        products.put(r.code(), p);
        count("products", created);
        audit("products", p, ManagementMapper.id(p.getBusiness()), created);
      }
    }

    void listings(DatasetPlan plan) {
      for (var r : plan.listings) {
        Product product = product(r.productCode());
        Poi poi = poi(r.poiCode());
        ProductListing l = null;
        if (product.getId() != null && poi.getId() != null)
          l = em.createQuery("select l from ProductListing l where l.product = :p and l.poi = :poi", ProductListing.class)
              .setParameter("p", product)
              .setParameter("poi", poi)
              .getResultStream()
              .findFirst()
              .orElse(null);
        boolean created = l == null;
        if (created) {
          l = new ProductListing();
          l.setProduct(product);
          l.setPoi(poi);
        }
        l.setPriceMaxVnd(null);
        l.setPriceVnd(r.priceMinVnd());
        l.setPriceMaxVnd(r.priceMaxVnd());
        if (r.stockStatus() != null) l.setStockStatus(r.stockStatus());
        l.setActive(true);
        access.stamp(l, created);
        if (created) em.persist(l);
        count("listings", created);
        audit("listings", l, ManagementMapper.id(poi.getBusiness()), created);
      }
    }

    void certifications(DatasetPlan plan) {
      for (var r : plan.certifications) {
        Certification c;
        ManagedContent owner;
        if (r.type() == Certification.Type.OCOP) {
          Product product = product(r.productCode());
          owner = product;
          c = product.getId() == null ? null : em.createQuery(
                  "select c from Certification c where c.product = :p and c.type = :t and c.ocopStars = :s"
                      + " and c.publicationStatus <> :archived order by c.createdAt desc", Certification.class)
              .setParameter("p", product)
              .setParameter("t", Certification.Type.OCOP)
              .setParameter("s", r.ocopStars())
              .setParameter("archived", PublicationStatus.ARCHIVED)
              .getResultStream().findFirst().orElse(null);
          if (c == null) c = new Certification(product, Certification.Type.OCOP, r.ocopStars());
        } else {
          Poi poi = poi(r.poiCode());
          owner = poi;
          String key = DatasetText.key(r.name());
          c = poi.getId() == null ? null : em.createQuery(
                  "select c from Certification c where c.poi = :p and c.type = :t"
                      + " and c.publicationStatus <> :archived order by c.createdAt desc", Certification.class)
              .setParameter("p", poi)
              .setParameter("t", r.type())
              .setParameter("archived", PublicationStatus.ARCHIVED)
              .getResultList().stream()
              .filter(x -> DatasetText.key(x.getName()).equals(key))
              .findFirst().orElse(null);
          if (c == null) c = new Certification(poi, r.type());
        }
        boolean created = c.getId() == null;
        c.setBusiness(owner.getBusiness());
        c.setName(r.name());
        c.setCertificateNumber(keep(c.getCertificateNumber(), r.number()));
        c.setIssuedOn(r.issuedOn());
        c.setExpiresOn(r.expiresOn());
        c.setStatus(r.status());
        management.imported(c, created, publish);
        if (created) em.persist(c);
        count("certifications", created);
        audit("certifications", c, ManagementMapper.id(c.getBusiness()), created);
      }
    }

    void stories(DatasetPlan plan) {
      for (var r : plan.stories) {
        Poi poi = poi(r.poiCode());
        Story s = poi.getId() == null ? null : em.createQuery(
                "select s from Story s where s.poi = :p and s.publicationStatus <> :archived order by s.createdAt",
                Story.class)
            .setParameter("p", poi)
            .setParameter("archived", PublicationStatus.ARCHIVED)
            .getResultStream().findFirst().orElse(null);
        boolean created = s == null;
        if (created) {
          s = new Story();
          s.setPoi(poi);
          s.setName("Câu chuyện " + poi.getName());
          s.setSlug(uniqueSlug("Story", DatasetText.slug(s.getName()), null));
        }
        s.setBusiness(poi.getBusiness());
        s.setIntroduction(keep(s.getIntroduction() == null ? "" : s.getIntroduction(), r.introduction()));
        if (r.foundedYear() != null) s.setFoundedYear(r.foundedYear());
        s.setFounder(keep(s.getFounder(), r.founder()));
        s.setFounderTitle(keep(s.getFounderTitle(), r.founderTitle()));
        s.setFounderStory(keep(s.getFounderStory(), r.founderStory()));
        s.setExperience(keep(s.getExperience(), r.experience()));
        if (!r.steps().isEmpty()) {
          List<Story.Section> old = s.getSections();
          List<Story.Section> sections = new ArrayList<>();
          for (int i = 0; i < r.steps().size(); i++) {
            var step = r.steps().get(i);
            List<UUID> mediaIds = i < old.size() && old.get(i).mediaIds() != null ? old.get(i).mediaIds() : List.of();
            sections.add(new Story.Section(step.heading(), step.body(), mediaIds));
          }
          s.setSections(sections);
        }
        management.imported(s, created, publish);
        if (created) em.persist(s);
        count("stories", created);
        audit("stories", s, ManagementMapper.id(s.getBusiness()), created);
      }
    }

    void events(DatasetPlan plan) {
      var existing = bySource(TourismEvent.class, plan.events.stream().map(DatasetPlan.EventRec::code).toList(), TourismEvent::getSourceCode);
      for (var r : plan.events) {
        TourismEvent e = existing.get(r.code());
        boolean created = e == null;
        if (created) {
          e = new TourismEvent();
          e.setSourceCode(r.code());
          e.setSlug(uniqueSlug("TourismEvent", DatasetText.slug(r.name()), null));
        }
        Poi poi = r.poiCode() == null ? null : poi(r.poiCode());
        e.setPoi(poi);
        e.setBusiness(poi == null ? null : poi.getBusiness());
        e.setName(r.name());
        e.setDescription(keep(e.getDescription() == null ? "" : e.getDescription(), r.description()));
        e.setOrganizer(keep(e.getOrganizer() == null ? "" : e.getOrganizer(), r.organizer()));
        e.setLocation(keep(e.getLocation(), r.location()));
        e.setTicketPriceVnd(r.ticketPriceVnd());
        e.setRegistrationUrl(keep(e.getRegistrationUrl(), r.registrationUrl()));
        e.setWebsite(keep(e.getWebsite(), r.website()));
        e.setRecurrence(keep(e.getRecurrence(), r.recurrence()));
        e.setActive(r.active());
        try {
          e.setSchedule(r.startsAt(), r.endsAt(), r.recurring(), r.scheduleText());
        } catch (IllegalArgumentException ex) {
          ManagementAccess.invalid("Sự kiện " + r.code() + ": " + ex.getMessage());
        }
        management.imported(e, created, publish);
        if (created) em.persist(e);
        events.put(r.code(), e);
        count("events", created);
        audit("events", e, ManagementMapper.id(e.getBusiness()), created);
      }
    }

    // -------------------------------------------------------------- media links

    void media(List<DatasetMedia.Entry> entries) {
      var ready = entries.stream().filter(e -> e.problem().isEmpty()).toList();
      Map<String, MediaAsset> bySha = new HashMap<>();
      if (!ready.isEmpty())
        em.createQuery("select a from MediaAsset a where a.sha256 in :s and a.status = 'READY'", MediaAsset.class)
            .setParameter("s", ready.stream().map(DatasetMedia.Entry::sha256).collect(Collectors.toSet()))
            .getResultList()
            .forEach(a -> bySha.put(a.getSha256(), a));
      Map<String, List<DatasetMedia.Entry>> byTarget = new LinkedHashMap<>();
      long missing = 0;
      for (var e : ready) {
        if (!bySha.containsKey(e.sha256())) {
          missing++;
          continue;
        }
        byTarget.computeIfAbsent(e.kind() + "|" + e.code(), k -> new ArrayList<>()).add(e);
      }
      mediaCounts.put("notUploaded", missing);
      long linked = 0;
      for (var group : byTarget.values()) {
        group.sort(Comparator.comparingInt((DatasetMedia.Entry e) -> DatasetMedia.roleOrder(e.kind(), e.role()))
            .thenComparing(DatasetMedia.Entry::fileName, String.CASE_INSENSITIVE_ORDER));
        var first = group.getFirst();
        linked += switch (first.kind()) {
          case POI -> linkPoi(first.code(), group, bySha);
          case PRODUCT -> linkProduct(first.code(), group, bySha);
          case PRODUCT_TYPE -> linkType(first.code(), group, bySha);
          case EVENT -> linkSimple("events", eventByCode(first.code()), group, bySha);
        };
      }
      mediaCounts.put("linked", linked);
    }

    private long linkPoi(String code, List<DatasetMedia.Entry> group, Map<String, MediaAsset> bySha) {
      Poi poi = poiOrNull(code);
      if (poi == null) return 0;
      var own = group.stream().filter(e -> Set.of("cover", "gallery", "video").contains(e.role())).toList();
      var story = group.stream().filter(e -> DatasetMedia.STORY_ROLES.contains(e.role())).toList();
      var certs = group.stream().filter(e -> e.role().equals("cert")).toList();
      long n = 0;
      if (!own.isEmpty()) {
        replaceLinks("pois", poi, own, bySha);
        new ArrayList<>(poi.getMedia()).forEach(poi::removeMedia);
        em.flush();
        int order = 0;
        for (var e : own) {
          MediaAsset a = bySha.get(e.sha256());
          poi.addMedia(a.getResourceType().equals("video") ? PoiMedia.Type.VIDEO : PoiMedia.Type.IMAGE, a.getSecureUrl(), order++);
        }
        n += own.size();
      }
      if (!story.isEmpty() && poi.getId() != null) {
        Story s = em.createQuery("select s from Story s where s.poi = :p and s.publicationStatus <> :archived order by s.createdAt", Story.class)
            .setParameter("p", poi).setParameter("archived", PublicationStatus.ARCHIVED)
            .getResultStream().findFirst().orElse(null);
        if (s == null) mediaCounts.merge("noStory", (long) story.size(), Long::sum);
        else {
          replaceLinks("stories", s, story, bySha);
          List<Story.Section> sections = new ArrayList<>();
          for (int i = 0; i < s.getSections().size(); i++) {
            var sec = s.getSections().get(i);
            String role = "step-" + (i + 1);
            List<UUID> ids = story.stream().filter(e -> e.role().equals(role)).map(e -> bySha.get(e.sha256()).getId()).toList();
            sections.add(new Story.Section(sec.heading(), sec.body(), ids.isEmpty() ? sec.mediaIds() : ids));
          }
          s.setSections(sections);
          n += story.size();
        }
      }
      if (!certs.isEmpty() && poi.getId() != null) {
        Certification c = em.createQuery("select c from Certification c where c.poi = :p and c.publicationStatus <> :archived order by c.createdAt desc", Certification.class)
            .setParameter("p", poi).setParameter("archived", PublicationStatus.ARCHIVED)
            .getResultStream().findFirst().orElse(null);
        if (c != null) n += linkSimple("certifications", c, certs, bySha);
      }
      return n;
    }

    private long linkProduct(String code, List<DatasetMedia.Entry> group, Map<String, MediaAsset> bySha) {
      Product p = products.containsKey(code) ? products.get(code) : bySource(Product.class, List.of(code), Product::getSourceCode).get(code);
      if (p == null) return 0;
      var images = group.stream().filter(e -> !e.role().equals("cert")).toList();
      var certs = group.stream().filter(e -> e.role().equals("cert")).toList();
      long n = 0;
      if (!images.isEmpty()) {
        replaceLinks("products", p, images, bySha);
        new ArrayList<>(p.getImages()).forEach(p::removeImage);
        em.flush();
        int order = 0;
        for (var e : images) p.addImage(bySha.get(e.sha256()).getSecureUrl(), order++);
        n += images.size();
      }
      if (!certs.isEmpty() && p.getId() != null) {
        Certification c = em.createQuery("select c from Certification c where c.product = :p and c.type = :t and c.publicationStatus <> :archived order by c.createdAt desc", Certification.class)
            .setParameter("p", p).setParameter("t", Certification.Type.OCOP).setParameter("archived", PublicationStatus.ARCHIVED)
            .getResultStream().findFirst().orElse(null);
        if (c != null) n += linkSimple("certifications", c, certs, bySha);
      }
      return n;
    }

    private long linkType(String code, List<DatasetMedia.Entry> group, Map<String, MediaAsset> bySha) {
      ProductType t = types.containsKey(code) ? types.get(code) : bySource(ProductType.class, List.of(code), ProductType::getSourceCode).get(code);
      if (t == null) return 0;
      replaceLinks("product-types", t, group, bySha);
      List<ProductType.HistoryStage> stages = new ArrayList<>();
      for (int i = 0; i < t.getHistoryStages().size(); i++) {
        var st = t.getHistoryStages().get(i);
        String role = "stage-" + (i + 1);
        List<UUID> ids = group.stream().filter(e -> e.role().equals(role)).map(e -> bySha.get(e.sha256()).getId()).toList();
        stages.add(new ProductType.HistoryStage(st.period(), st.description(), ids.isEmpty() ? st.mediaIds() : ids));
      }
      t.setHistoryStages(stages);
      group.stream()
          .filter(e -> e.role().equals("thumbnail") || e.role().equals("banner"))
          .filter(e -> bySha.get(e.sha256()).getResourceType().equals("image"))
          .findFirst()
          .ifPresent(e -> t.setIconUrl(bySha.get(e.sha256()).getSecureUrl()));
      return group.size();
    }

    private long linkSimple(String type, BaseEntity target, List<DatasetMedia.Entry> group, Map<String, MediaAsset> bySha) {
      if (target == null) return 0;
      replaceLinks(type, target, group, bySha);
      return group.size();
    }

    /** Replaces the target's links for the roles in group, keeping links of other roles. */
    private void replaceLinks(String type, BaseEntity target, List<DatasetMedia.Entry> group, Map<String, MediaAsset> bySha) {
      UUID id = target.getId();
      Set<String> roles = group.stream().map(DatasetMedia.Entry::role).collect(Collectors.toSet());
      var current = links.findAll((r, q, b) -> b.and(b.equal(r.get("targetType"), type), b.equal(r.get("targetId"), id)));
      var stale = current.stream().filter(l -> roles.contains(l.getRole()) || l.getRole().isEmpty() && type.equals("pois") && roles.stream().anyMatch(Set.of("cover", "gallery", "video")::contains)).toList();
      links.deleteAll(stale);
      links.flush();
      var kept = current.stream().filter(l -> !stale.contains(l)).toList();
      Set<UUID> keptAssets = kept.stream().map(l -> l.getAsset().getId()).collect(Collectors.toSet());
      int order = kept.stream().mapToInt(MediaLink::getSortOrder).max().orElse(-1) + 1;
      Business owner = target instanceof ManagedContent c ? c.getBusiness() : null;
      for (var e : group) {
        MediaAsset a = bySha.get(e.sha256());
        if (!keptAssets.add(a.getId())) continue;
        if (a.getBusiness() == null && owner != null) a.setBusiness(owner);
        MediaLink l = new MediaLink();
        l.setAsset(a);
        l.setTargetType(type);
        l.setTargetId(id);
        l.setRole(e.role());
        l.setSortOrder(order++);
        access.stamp(l, true);
        links.save(l);
      }
      links.flush();
    }

    // -------------------------------------------------------------- lookups

    private Poi poi(String code) {
      Poi p = poiOrNull(code);
      if (p == null)
        ManagementAccess.invalid(code == null ? "Thiếu mã POI, hãy kiểm tra lại các dòng lỗi" : "Không tìm thấy POI " + code);
      return p;
    }

    private Poi poiOrNull(String code) {
      if (code == null) return null;
      return pois.computeIfAbsent(code, c -> bySource(Poi.class, List.of(c), Poi::getSourceCode).get(c));
    }

    private Product product(String code) {
      if (code == null) ManagementAccess.invalid("Thiếu mã sản phẩm, hãy kiểm tra lại các dòng lỗi");
      Product p = products.computeIfAbsent(code, c -> bySource(Product.class, List.of(c), Product::getSourceCode).get(c));
      if (p == null) ManagementAccess.invalid("Không tìm thấy sản phẩm " + code);
      return p;
    }

    private ProductType type(String code) {
      if (code == null) ManagementAccess.invalid("Thiếu mã loại sản phẩm, hãy kiểm tra lại các dòng lỗi");
      ProductType t = types.computeIfAbsent(code, c -> bySource(ProductType.class, List.of(c), ProductType::getSourceCode).get(c));
      if (t == null) ManagementAccess.invalid("Không tìm thấy loại sản phẩm " + code);
      return t;
    }

    private TourismEvent eventByCode(String code) {
      return events.computeIfAbsent(code, c -> bySource(TourismEvent.class, List.of(c), TourismEvent::getSourceCode).get(c));
    }

    private void audit(String type, BaseEntity target, UUID business, boolean created) {
      if (target.getId() == null) em.flush();
      imported.add(target.getId());
      changes.record(type, target, business, created ? "IMPORT_CREATE" : "IMPORT_UPDATE", batchCode);
    }
  }

  private <T> Map<String, T> bySource(Class<T> type, Collection<String> codes, Function<T, String> code) {
    if (codes.isEmpty()) return new HashMap<>();
    Map<String, T> result = new HashMap<>();
    em.createQuery("select e from " + type.getSimpleName() + " e where e.sourceCode in :c", type)
        .setParameter("c", codes)
        .getResultList()
        .forEach(e -> result.put(code.apply(e), e));
    return result;
  }

  private String uniqueSlug(String entity, String base, UUID self) {
    String slug = base;
    for (int i = 2; ; i++) {
      Long n =
          em.createQuery("select count(e) from " + entity + " e where e.slug = :s", Long.class)
              .setParameter("s", slug)
              .getSingleResult();
      if (n == 0) return slug;
      slug = base + "-" + i;
    }
  }

  /** On update, an empty cell keeps the stored value instead of erasing it. */
  private static String keep(String current, String incoming) {
    return incoming == null || incoming.isBlank() ? (current == null ? "" : current) : incoming;
  }

  // ------------------------------------------------------------------ plan and views

  private ImportBatch owned(UUID id) {
    access.requireAdmin();
    var batch =
        batches.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    if (!RESOURCE.equals(batch.getResource())) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    if (!access.actor().equals(batch.getCreatedBy())) ManagementAccess.denied();
    return batch;
  }

  private void editable(ImportBatch batch, long version) {
    if (batch.getVersion() != version) throw new BusinessException(ErrorCode.DATA_CONFLICT);
    if (!batch.getStatus().equals("PREVIEW"))
      ManagementAccess.invalid("Đợt nhập đã hoàn tất, hãy tải file lên lại để nhập lần mới");
    if (batch.getExpiresAt().isBefore(Instant.now()))
      ManagementAccess.invalid("Đợt nhập đã hết hạn (72 giờ), hãy tải file lên lại");
  }

  private static String status(ImportBatch b) {
    if (b.getStatus().equals("PREVIEW") && b.getExpiresAt().isBefore(Instant.now())) return "EXPIRED";
    return b.getStatus();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> result(ImportBatch b) {
    Object r = b.getSummary().get("result");
    return r instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
  }

  private static Map<String, Object> store(DatasetPlanner.Input input) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("sheet", input.sheet());
    m.put("row", input.row());
    m.put("cells", input.cells());
    m.put("skip", input.skip());
    return m;
  }

  @SuppressWarnings("unchecked")
  private static DatasetPlanner.Input input(Map<String, Object> m) {
    Map<String, String> cells = new LinkedHashMap<>();
    ((Map<String, Object>) m.getOrDefault("cells", Map.of()))
        .forEach((k, v) -> cells.put(k, v == null ? "" : String.valueOf(v)));
    return new DatasetPlanner.Input(
        String.valueOf(m.get("sheet")),
        ((Number) m.get("row")).intValue(),
        cells,
        Boolean.TRUE.equals(m.get("skip")));
  }

  private DatasetPlan plan(ImportBatch batch) {
    return DatasetPlanner.plan(batch.getRows().stream().map(DatasetImportService::input).toList(), existing());
  }

  private DatasetExisting existing() {
    Set<String> businesses = new HashSet<>(strings("select b.sourceCode from Business b where b.sourceCode is not null"));
    Map<String, DatasetExisting.PoiState> pois = new HashMap<>();
    for (Object[] r : rows("select p.sourceCode, b.id, p.publicationStatus from Poi p left join p.business b where p.sourceCode is not null"))
      pois.put((String) r[0], new DatasetExisting.PoiState(r[1] != null, r[2] == PublicationStatus.ARCHIVED));
    Map<String, Boolean> products = new HashMap<>();
    for (Object[] r : rows("select p.sourceCode, p.publicationStatus from Product p where p.sourceCode is not null"))
      products.put((String) r[0], r[1] == PublicationStatus.ARCHIVED);
    Set<String> types = new HashSet<>();
    Map<String, String> slugs = new HashMap<>();
    Set<String> typeNames = new HashSet<>();
    for (Object[] r : rows("select t.sourceCode, t.slug, t.name from ProductType t")) {
      if (r[0] != null) types.add((String) r[0]);
      slugs.put((String) r[1], r[0] == null ? "" : (String) r[0]);
      typeNames.add(DatasetText.key((String) r[2]));
    }
    Map<String, Boolean> events = new HashMap<>();
    for (Object[] r : rows("select e.sourceCode, e.publicationStatus from TourismEvent e where e.sourceCode is not null"))
      events.put((String) r[0], r[1] == PublicationStatus.ARCHIVED);
    Set<String> areas = strings("select a.name from Area a").stream().map(DatasetText::key).collect(Collectors.toSet());
    Set<String> categories = strings("select c.name from PoiCategory c").stream().map(DatasetText::key).collect(Collectors.toSet());
    Set<String> listings = new HashSet<>();
    for (Object[] r : rows("select pr.sourceCode, po.sourceCode from ProductListing l join l.product pr join l.poi po where pr.sourceCode is not null and po.sourceCode is not null"))
      listings.add(DatasetExisting.listingKey((String) r[0], (String) r[1]));
    Set<String> certs = new HashSet<>();
    for (Object[] r : rows("select pr.sourceCode, c.ocopStars from Certification c join c.product pr where pr.sourceCode is not null and c.type = ocop.vn.ocop_tourims_platform.entity.Certification.Type.OCOP and c.publicationStatus <> ocop.vn.ocop_tourims_platform.entity.PublicationStatus.ARCHIVED"))
      certs.add(DatasetExisting.ocopKey((String) r[0], (Short) r[1]));
    for (Object[] r : rows("select po.sourceCode, c.name from Certification c join c.poi po where po.sourceCode is not null and c.publicationStatus <> ocop.vn.ocop_tourims_platform.entity.PublicationStatus.ARCHIVED"))
      certs.add(DatasetExisting.poiCertKey((String) r[0], (String) r[1]));
    Set<String> stories = new HashSet<>(strings("select po.sourceCode from Story s join s.poi po where po.sourceCode is not null and s.publicationStatus <> ocop.vn.ocop_tourims_platform.entity.PublicationStatus.ARCHIVED"));
    return new DatasetExisting(businesses, pois, products, Map.of(), types, slugs, typeNames, events,
        areas, categories, listings, certs, stories);
  }

  private List<String> strings(String jpql) {
    return em.createQuery(jpql, String.class).getResultList();
  }

  private List<Object[]> rows(String jpql) {
    return em.createQuery(jpql, Object[].class).getResultList();
  }

  /** Codes in this import plus those already in the database, for matching MEDIA folders. */
  private Map<String, Kind> codes(Map<String, Kind> planned) {
    Map<String, Kind> codes = new HashMap<>();
    strings("select e.sourceCode from TourismEvent e where e.sourceCode is not null").forEach(c -> codes.put(c, Kind.EVENT));
    strings("select t.sourceCode from ProductType t where t.sourceCode is not null").forEach(c -> codes.put(c, Kind.PRODUCT_TYPE));
    strings("select p.sourceCode from Product p where p.sourceCode is not null").forEach(c -> codes.put(c, Kind.PRODUCT));
    strings("select p.sourceCode from Poi p where p.sourceCode is not null").forEach(c -> codes.put(c, Kind.POI));
    codes.putAll(planned);
    return codes;
  }

  private List<DatasetMedia.Entry> entries(ImportBatch batch, Map<String, Kind> codes) {
    List<DatasetMedia.Entry> entries = new ArrayList<>();
    for (var m : batch.getMedia())
      entries.add(
          DatasetMedia.classify(
              String.valueOf(m.get("path")),
              ((Number) m.get("bytes")).longValue(),
              String.valueOf(m.get("sha256")),
              codes));
    return DatasetMedia.dedupe(entries);
  }

  private View view(ImportBatch batch) {
    List<DatasetPlanner.Input> inputs = batch.getRows().stream().map(DatasetImportService::input).toList();
    DatasetPlan plan = DatasetPlanner.plan(inputs, existing());
    Map<String, DatasetPlanner.Input> byRow = new HashMap<>();
    inputs.forEach(i -> byRow.put(i.sheet() + "#" + i.row(), i));
    List<SheetView> sheets = new ArrayList<>();
    Map<String, Long> totals = new LinkedHashMap<>();
    for (DatasetSheet s : DatasetSheet.values()) {
      var results = plan.rows.stream().filter(r -> r.sheet().equals(s.key)).sorted(Comparator.comparingInt(DatasetPlan.RowResult::row)).toList();
      if (results.isEmpty()) continue;
      LinkedHashSet<String> columns = new LinkedHashSet<>();
      List<RowView> rows = new ArrayList<>();
      for (var r : results) {
        var cells = byRow.get(s.key + "#" + r.row()).cells();
        columns.addAll(cells.keySet());
        rows.add(new RowView(r.row(), r.code(), r.label(), r.action().name(), r.skip(), r.sample(), r.errors(), r.warnings(), cells));
      }
      Map<String, Long> counts = new LinkedHashMap<>();
      for (Action a : Action.values()) counts.put(a.name(), results.stream().filter(r -> r.action() == a).count());
      counts.put("WARNING", results.stream().filter(r -> !r.skip() && !r.warnings().isEmpty()).count());
      counts.forEach((k, v) -> totals.merge(k, v, Long::sum));
      sheets.add(new SheetView(s.key, s.title, s.sheetName, List.copyOf(columns), counts, rows));
    }
    boolean committed = batch.getStatus().equals("COMMITTED");
    var entries = entries(batch, codes(plan.codes));
    Map<String, MediaAsset> bySha = new HashMap<>();
    var shas = entries.stream().map(DatasetMedia.Entry::sha256).filter(x -> x.matches("[0-9a-f]{64}")).collect(Collectors.toSet());
    if (!shas.isEmpty())
      em.createQuery("select a from MediaAsset a where a.sha256 in :s", MediaAsset.class)
          .setParameter("s", shas).getResultList().forEach(a -> bySha.put(a.getSha256(), a));
    List<MediaView> mediaViews = new ArrayList<>();
    for (var e : entries) {
      MediaAsset a = bySha.get(e.sha256());
      String status;
      if (!e.problem().isEmpty()) status = "SKIPPED";
      else if (a != null && a.getStatus().equals("READY")) status = committed ? "LINKED" : "READY";
      else if (a != null && a.getStatus().equals("PENDING")) status = "UPLOADING";
      else status = "WAITING";
      mediaViews.add(mediaView(e, status, a == null ? null : a.getId(), a == null ? null : a.getSecureUrl()));
    }
    @SuppressWarnings("unchecked")
    List<String> notices = new ArrayList<>((List<String>) batch.getSummary().getOrDefault("notices", List.of()));
    return new View(
        batch.getId(),
        batch.getCode(),
        status(batch),
        batch.getVersion(),
        String.valueOf(batch.getSummary().getOrDefault("fileName", "")),
        batch.getCreatedAt(),
        batch.getExpiresAt(),
        !committed && plan.committable() && !status(batch).equals("EXPIRED"),
        notices,
        List.copyOf(plan.newAreas),
        List.copyOf(plan.newCategories),
        totals,
        sheets,
        mediaViews,
        result(batch));
  }

  private static MediaView mediaView(DatasetMedia.Entry e, String status, UUID assetId, String url) {
    return new MediaView(
        e.path(), e.code(), e.role(), e.kind() == null ? null : e.kind().name(), e.resourceType(),
        e.bytes(), e.sha256(), status, e.problem(), assetId, url == null || url.isEmpty() ? null : url);
  }
}
