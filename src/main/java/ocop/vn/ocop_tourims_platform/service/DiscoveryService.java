package ocop.vn.ocop_tourims_platform.service;

import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse.*;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.entity.Product;
import ocop.vn.ocop_tourims_platform.mapper.HomeMapper;
import ocop.vn.ocop_tourims_platform.repository.*;
import ocop.vn.ocop_tourims_platform.repository.specification.DiscoveryProductSpecification;
import org.springframework.data.domain.*;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DiscoveryService {
  private final DiscoveryProductRepository products;
  private final DiscoveryContentRepository content;
  private final CertificateImages certificateImages;
  private final ProductTypeRepository types;
  private final PoiRepository pois;

  @Cacheable(cacheNames = PublicCaches.PRODUCT_GROUPS, key = "#keyword == null ? '' : #keyword.strip().toLowerCase()")
  public List<Group> groups(String keyword) {
    var all = content.types();
    Map<UUID, ProductType> hierarchy =
        all.stream().collect(Collectors.toMap(ProductType::getId, t -> t));
    Map<UUID, Long> totals = new HashMap<>();
    Map<UUID, Set<UUID>> makers = new HashMap<>();
    for (var row : content.groupCounts()) {
      UUID current = (UUID) row[0];
      var seen = new HashSet<UUID>();
      while (current != null && seen.add(current) && hierarchy.containsKey(current)) {
        totals.merge(current, ((Number) row[2]).longValue(), Long::sum);
        makers.computeIfAbsent(current, k -> new HashSet<>()).add((UUID) row[1]);
        var parent = hierarchy.get(current).getParent();
        current = parent == null ? null : parent.getId();
      }
    }
    return all.stream()
        .filter(
            t ->
                keyword == null
                    || keyword.isBlank()
                    || SearchText.normalize(t.getName()).contains(SearchText.normalize(keyword)))
        .map(
            t ->
                new Group(
                    t.getId(),
                    t.getName(),
                    t.getIconUrl(),
                    t.getIntroduction(),
                    totals.getOrDefault(t.getId(), 0L),
                    makers.getOrDefault(t.getId(), Set.of()).size(),
                    t.getParent() == null ? null : t.getParent().getId(),
                    t.getSummary(),
                    List.copyOf(t.getBenefits())))
        .toList();
  }

  @Cacheable(cacheNames = PublicCaches.PRODUCT_GROUP, key = "#id + ':' + #page + ':' + #size")
  public GroupDetail group(UUID id, int page, int size) {
    var t =
        content.types().stream()
            .filter(x -> x.getId().equals(id))
            .findFirst()
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    var all = groups(null);
    var hierarchy = content.types();
    var stageMedia = content.media(List.of(id)).stream().map(this::media).toList();
    return new GroupDetail(
        all.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(),
        t.getHistory(),
        t.getProductionProcess(),
        all.stream().filter(g -> contentParent(g.id(), t.getId(), hierarchy)).toList(),
        search(null, id, null, page, size),
        t.getHistoryStages().stream()
            .map(
                s ->
                    new HistoryStage(
                        s.period(),
                        s.description(),
                        stageMedia.stream()
                            .filter(m -> s.mediaIds() != null && s.mediaIds().contains(m.id()))
                            .toList()))
            .toList());
  }

  private boolean contentParent(UUID child, UUID parent, List<ProductType> all) {
    return all.stream()
        .anyMatch(
            t ->
                t.getId().equals(child)
                    && t.getParent() != null
                    && t.getParent().getId().equals(parent));
  }

  @Cacheable(
      cacheNames = PublicCaches.PRODUCT_SEARCH,
      key = "(#keyword == null ? '' : #keyword.strip().toLowerCase()) + ':' + #type + ':' + #poi + ':' + #page + ':' + #size")
  public HomeResponse.PageData<ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse.Product>
      search(String keyword, UUID type, UUID poi, int page, int size) {
    if (poi != null)
      pois.findById(poi)
          .filter(this::visible)
          .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    var result =
        products.findAll(
            DiscoveryProductSpecification.filter(
                keyword, type == null ? null : types.descendants(List.of(type)), poi),
            PageRequest.of(page, size, Sort.by("name", "id")));
    var items = result.getContent();
    var ids = items.stream().map(Product::getId).toList();
    if (!ids.isEmpty()) {
      products.loadImages(ids);
      products.loadCertificates(ids);
    }
    var offers =
        content.offers(ids).stream().collect(Collectors.groupingBy(l -> l.getProduct().getId()));
    return new HomeResponse.PageData<>(
        items.stream().map(p -> product(p, offers.getOrDefault(p.getId(), List.of()))).toList(),
        result.getTotalElements(),
        page,
        size);
  }

  private ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse.Product product(
      Product p, List<ProductListing> offers) {
    var certificates = certificates(p);
    return new ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse.Product(
        p.getId(),
        p.getName(),
        p.getDescription(),
        p.getProductType().getId(),
        p.getProductType().getName(),
        p.getImages().stream().findFirst().map(ProductImage::getImageUrl).orElse(null),
        place(p.getManufacturerPoi()),
        offers.stream().mapToLong(ProductListing::getPriceVnd).min().stream()
            .boxed()
            .findFirst()
            .orElse(null),
        certificates.stream()
            .filter(c -> c.ocopStars() != null)
            .map(HomeResponse.Certificate::ocopStars)
            .max(Short::compare)
            .orElse(null),
        p.getCategory(),
        p.isOcop(),
        p.getLabel(),
        p.isFeatured(),
        p.isOnSale());
  }

  @Cacheable(cacheNames = PublicCaches.PRODUCT_DETAIL, key = "#id")
  public ProductDetail product(UUID id) {
    var p =
        products
            .findOne(
                DiscoveryProductSpecification.filter(null, null, null)
                    .and((r, q, b) -> b.equal(r.get("id"), id)))
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    var offers = content.offers(List.of(id));
    return new ProductDetail(
        product(p, offers),
        p.getImages().stream().map(ProductImage::getImageUrl).toList(),
        certificates(p),
        offers.stream()
            .map(
                l ->
                    new Offer(
                        l.getId(),
                        place(l.getPoi()),
                        l.getPriceVnd(),
                        l.getPriceMaxVnd(),
                        l.getStockQuantity(),
                        l.getStockStatus() == null ? null : l.getStockStatus().name()))
            .toList(),
        p.getStory());
  }

  private List<HomeResponse.Certificate> certificates(Product p) {
    var valid = p.getCertifications().stream().filter(this::validCertificate).toList();
    var images = certificateImages.of(valid);
    return valid.stream().map(c -> HomeMapper.certificate(c, images.get(c.getId()))).toList();
  }

  private boolean validCertificate(Certification c) {
    var day = java.time.LocalDate.now();
    return c.getPublicationStatus() == PublicationStatus.PUBLISHED
        && !c.getIssuedOn().isAfter(day)
        && (c.getExpiresOn() == null || !c.getExpiresOn().isBefore(day));
  }

  private static String either(String preferred, String fallback) {
    return preferred == null || preferred.isBlank() ? fallback : preferred;
  }

  private boolean visible(Poi p) {
    return p.isActive()
        && p.getPublicationStatus() == PublicationStatus.PUBLISHED
        && (p.getBusiness() == null || p.getBusiness().isActive());
  }

  private Place place(Poi p) {
    var g = p.getGeometry();
    return new Place(
        p.getId(),
        p.getName(),
        p.getAddress(),
        g == null ? null : g.getLatitude(),
        g == null ? null : g.getLongitude());
  }

  private HomeResponse.Media media(MediaLink l) {
    var a = l.getAsset();
    return new HomeResponse.Media(
        a.getId(),
        a.getResourceType().equals("video") ? "VIDEO" : "IMAGE",
        a.getSecureUrl(),
        l.getSortOrder());
  }

  @Cacheable(cacheNames = PublicCaches.PLACE_CONTENT, key = "#id")
  public PlaceContent placeContent(UUID id) {
    var poi =
        pois.findById(id)
            .filter(this::visible)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    var stories = content.stories(id);
    var events = content.events(id);
    var ids = new ArrayList<UUID>();
    ids.add(id);
    stories.forEach(s -> ids.add(s.getId()));
    events.forEach(e -> ids.add(e.getId()));
    var links = content.media(ids);
    var media =
        links.stream()
            .collect(
                Collectors.groupingBy(
                    MediaLink::getTargetId, Collectors.mapping(this::media, Collectors.toList())));
    // A story has its own files ("stories") and the files of its steps ("story-sections").
    var storyFiles =
        links.stream()
            .filter(l -> l.getTargetType().equals("stories"))
            .collect(Collectors.groupingBy(MediaLink::getTargetId));
    var stepFiles =
        links.stream()
            .filter(l -> l.getTargetType().equals("story-sections"))
            .collect(
                Collectors.groupingBy(
                    MediaLink::getTargetId, Collectors.mapping(this::media, Collectors.toList())));
    var views =
        stories.stream()
            .map(
                s ->
                    new StoryView(
                        s.getId(),
                        s.getName(),
                        s.getIntroduction(),
                        s.getFounder(),
                        s.getFoundedYear(),
                        s.getFounderTitle(),
                        s.getFounderStory(),
                        s.getExperience(),
                        s.getExperienceName(),
                        s.getSections().stream()
                            .map(
                                sec ->
                                    new StorySection(
                                        sec.heading(),
                                        sec.body(),
                                        stepFiles.getOrDefault(s.getId(), List.of()).stream()
                                            .filter(
                                                m ->
                                                    sec.mediaIds() != null
                                                        && sec.mediaIds().contains(m.id()))
                                            .toList()))
                            .toList(),
                        storyFiles.getOrDefault(s.getId(), List.of()).stream()
                            .map(
                                l ->
                                    new StoryMedia(
                                        l.getAsset().getId(),
                                        l.getAsset().getResourceType().equals("video")
                                            ? "VIDEO"
                                            : "IMAGE",
                                        l.getAsset().getSecureUrl(),
                                        l.getSortOrder(),
                                        l.getRole()))
                            .toList()))
            .toList();
    // The place's own contact wins; a business place falls back to its business contact.
    var b = poi.getBusiness();
    var social = new LinkedHashMap<String, String>();
    if (b != null && b.getSocialLinks() != null) social.putAll(b.getSocialLinks());
    social.putAll(poi.getSocialLinks());
    var contact =
        new Contact(
            b == null ? poi.getDescription() : b.getIntroduction(),
            either(poi.getPhone(), b == null ? "" : b.getPhone()),
            either(poi.getWebsite(), b == null ? "" : b.getWebsite()),
            either(poi.getEmail(), b == null ? "" : b.getEmail()),
            b == null ? "" : b.getZalo(),
            social);
    return new PlaceContent(
        contact,
        views,
        events.stream()
            .map(
                e ->
                    new Event(
                        e.getId(),
                        e.getName(),
                        e.getDescription(),
                        e.getStartsAt(),
                        e.getEndsAt(),
                        e.getOrganizer(),
                        e.getRegistrationUrl(),
                        media.getOrDefault(e.getId(), List.of()),
                        e.getScheduleText(),
                        e.getLocation(),
                        e.getTicketPriceVnd(),
                        e.getWebsite(),
                        e.isRecurring(),
                        e.getRecurrence()))
            .toList(),
        placeCertificates(id),
        media.getOrDefault(id, List.of()).stream().filter(m -> m.type().equals("VIDEO")).toList(),
        featuredProducts(id));
  }

  /** Main products first, then best sellers, other labels, and featured ones without a label. */
  private static int labelRank(Product p) {
    String label = p.getLabel().toLowerCase(Locale.ROOT);
    if (label.contains("chủ đạo")) return 0;
    if (label.contains("bán chạy")) return 1;
    return label.isBlank() ? 3 : 2;
  }

  /**
   * "Sản phẩm nổi bật" of a place: its own published products that an admin marked as featured or
   * gave a label such as "Sản phẩm chủ đạo" / "Sản phẩm bán chạy". At most six.
   */
  private List<FeaturedProduct> featuredProducts(UUID poi) {
    var found = products.featuredAt(poi);
    if (found.isEmpty()) return List.of();
    var images =
        products.loadImages(found.stream().map(Product::getId).toList()).stream()
            .collect(
                Collectors.toMap(
                    Product::getId,
                    p ->
                        p.getImages().stream()
                            .min(Comparator.comparingInt(ProductImage::getSortOrder))
                            .map(ProductImage::getImageUrl)
                            .orElse("")));
    return found.stream()
        .sorted(Comparator.comparingInt(DiscoveryService::labelRank).thenComparing(Product::getName))
        .limit(6)
        .map(
            p ->
                new FeaturedProduct(
                    p.getId(),
                    p.getName(),
                    images.getOrDefault(p.getId(), ""),
                    p.getLabel(),
                    p.getStory(),
                    p.getDescription()))
        .toList();
  }

  private List<HomeResponse.Certificate> placeCertificates(UUID poi) {
    var certs = content.placeCertificates(poi);
    var images = certificateImages.of(certs);
    return certs.stream().map(c -> HomeMapper.certificate(c, images.get(c.getId()))).toList();
  }

  @Cacheable(cacheNames = PublicCaches.TOURS, key = "'all'")
  public List<TourView> tours() {
    var tours = content.tours();
    var stops =
        content.stops(tours.stream().map(Tour::getId).toList()).stream()
            .collect(Collectors.groupingBy(s -> s.getTour().getId()));
    var media =
        content.media(tours.stream().map(Tour::getId).toList()).stream()
            .collect(
                Collectors.groupingBy(
                    MediaLink::getTargetId, Collectors.mapping(this::media, Collectors.toList())));
    // A stop whose place is hidden (back to draft, archived) is left out; the tour stays listed
    // while at least one stop is public.
    stops.replaceAll((id, list) -> list.stream().filter(s -> visible(s.getPoi())).toList());
    return tours.stream()
        .filter(t -> !stops.getOrDefault(t.getId(), List.of()).isEmpty())
        .map(
            t ->
                new TourView(
                    t.getId(),
                    t.getName(),
                    t.getDescription(),
                    t.isFeatured(),
                    stops.getOrDefault(t.getId(), List.of()).stream()
                        .map(
                            s ->
                                new Stop(
                                    s.getStopOrder(),
                                    s.getVisitDurationMinutes(),
                                    place(s.getPoi())))
                        .toList(),
                    media.getOrDefault(t.getId(), List.of())))
        .toList();
  }
}
