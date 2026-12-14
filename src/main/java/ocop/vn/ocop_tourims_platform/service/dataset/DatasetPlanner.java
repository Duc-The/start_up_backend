package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import ocop.vn.ocop_tourims_platform.entity.Certification;
import ocop.vn.ocop_tourims_platform.entity.ProductListing;
import ocop.vn.ocop_tourims_platform.entity.SourceCodes;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetPlan.*;

/**
 * Checks the rows of a dataset import against each other and the database, and turns the valid
 * ones into records to save. It does not touch the database, so the preview and the commit always
 * agree.
 */
public final class DatasetPlanner {
  public static final String UNASSIGNED_AREA = "Chưa phân khu vực";
  public static final String DEFAULT_CATEGORY = "Điểm bán";
  private static final Pattern UUID_LIKE =
      Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  /** One stored row: the cells as uploaded or edited, and whether the Admin skips it. */
  public record Input(String sheet, int row, Map<String, String> cells, boolean skip) {}

  private final DatasetExisting db;
  private final DatasetPlan plan = new DatasetPlan();
  /** Codes of rows with errors or skipped, so references to them say why they fail. */
  private final Map<String, String> unavailable = new HashMap<>();
  private final Map<String, Boolean> poiHasBusiness = new HashMap<>();
  private final Set<String> typeCodes = new HashSet<>();
  private final Set<String> typeNames = new HashSet<>();
  private final Set<String> productCodes = new HashSet<>();
  private final Set<String> seenListings = new HashSet<>();
  private final Set<String> seenCerts = new HashSet<>();
  private final Set<String> seenStories = new HashSet<>();

  private DatasetPlanner(DatasetExisting db) {
    this.db = db;
  }

  public static DatasetPlan plan(List<Input> inputs, DatasetExisting db) {
    DatasetPlanner p = new DatasetPlanner(db);
    Map<DatasetSheet, List<Input>> bySheet = new EnumMap<>(DatasetSheet.class);
    for (Input input : inputs)
      DatasetSheet.byKey(input.sheet())
          .ifPresent(s -> bySheet.computeIfAbsent(s, k -> new ArrayList<>()).add(input));
    for (var entry : bySheet.entrySet())
      for (Input input : entry.getValue()) p.row(entry.getKey(), input);
    p.resolveParents();
    // Names are compared without accents, so "Hoà Cường" and "Hòa Cường" are one area.
    Set<String> areas = new HashSet<>(db.areaNames()), categories = new HashSet<>(db.categoryNames());
    for (PoiRec poi : p.plan.pois) {
      if (areas.add(DatasetText.key(poi.area()))) p.plan.newAreas.add(poi.area());
      if (categories.add(DatasetText.key(poi.category()))) p.plan.newCategories.add(poi.category());
    }
    return p.plan;
  }

  private void row(DatasetSheet sheet, Input input) {
    Row r = new Row(sheet, input);
    switch (sheet) {
      case DATA -> data(r);
      case POI_BUSINESS -> poiBusiness(r);
      case POI_TOURISM -> poiTourism(r);
      case PRODUCT_TYPE -> productType(r);
      case PRODUCT -> product(r);
      case LISTING -> listing(r);
      case OCOP_CERT -> ocopCert(r);
      case CERT -> cert(r);
      case STORY -> story(r);
      case EVENT -> event(r);
    }
  }

  // ---------------------------------------------------------------- places and businesses

  private void data(Row r) {
    String code = r.code(DatasetSheet.GENERATED_CODE);
    String name = r.required("Tên doanh nghiệp/HTX/Hộ KD");
    r.label = name;
    List<String> addresses =
        PipeList.split(r.text("Địa chỉ")).stream()
            .map(a -> a.replaceFirst("(?i)^CS\\s*\\d+\\s*:\\s*", "").strip())
            .filter(a -> !a.isEmpty())
            .toList();
    if (addresses.isEmpty()) r.error("Cột \"Địa chỉ\" đang trống");
    List<CoordinateParser.Coordinate> coords =
        r.parse("Lat", v -> CoordinateParser.parse(v, r.text("Lng")), List.of());
    if (!coords.isEmpty() && coords.size() != addresses.size()) {
      r.warn(
          "Có "
              + coords.size()
              + " cặp tọa độ nhưng "
              + addresses.size()
              + " địa chỉ: chưa gán tọa độ, hãy sửa cột Lat/Lng cho khớp từng địa chỉ");
      coords = List.of();
    }
    String website = r.text("Website / Fanpage");
    Map<String, String> social = new LinkedHashMap<>();
    if (!website.isEmpty()) {
      if (!DatasetText.webUrl(website)) {
        r.warn("Cột \"Website / Fanpage\" không phải đường dẫn http(s), đã để trống");
        website = "";
      } else if (!DatasetText.site(website).equals("website")) {
        social.put(DatasetText.site(website), website);
        website = "";
      }
    }
    String category = r.text("Cơ sở sản xuất / Điểm bán?");
    if (category.isEmpty()) category = DEFAULT_CATEGORY;
    if (!r.ok() || code == null) {
      r.finish(code, Action.ERROR);
      return;
    }
    Action action = action(db.businesses().contains(code) || db.pois().containsKey(code));
    archivedPoi(r, code);
    BusinessRec business =
        new BusinessRec(
            code,
            name,
            "",
            r.text("Người liên hệ"),
            r.soft("Số điện thoại", PhoneParser::joined, ""),
            email(r, "Email"),
            website,
            social,
            r.soft("Zalo", PhoneParser::joined, ""),
            r.soft("Hạng OCOP", CellValues::ocopRank, null),
            r.text("Sản phẩm OCOP chủ lực"),
            r.text("Nguồn"));
    List<PoiRec> places = new ArrayList<>();
    for (int i = 0; i < addresses.size(); i++) {
      String poiCode = i == 0 ? code : code + "-" + (i + 1);
      String address = addresses.get(i);
      var coord = coords.isEmpty() ? null : coords.get(i);
      if (coord != null && !coord.inVietnam()) {
        r.warn("Tọa độ của địa chỉ " + (i + 1) + " nằm ngoài Việt Nam, chưa gán");
        coord = null;
      }
      places.add(
          place(
              r,
              poiCode,
              code,
              i == 0 ? name : name + " (cơ sở " + (i + 1) + ")",
              address,
              category,
              coord));
    }
    if (coords.isEmpty() && !addresses.isEmpty())
      r.warn("Chưa có tọa độ: địa điểm được lưu nhưng chưa hiện trên bản đồ");
    if (!r.ok()) {
      r.finish(code, Action.ERROR);
      return;
    }
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.POI)) return;
    for (int i = 1; i < places.size(); i++)
      if (!claim(r, places.get(i).code(), DatasetPlan.Kind.POI)) return;
    plan.businesses.add(business);
    plan.pois.addAll(places);
    places.forEach(p -> poiHasBusiness.put(p.code(), true));
    r.finish(code, action);
  }

  private void poiBusiness(Row r) {
    String code = r.code("Mã POI");
    String name = r.required("Tên POI");
    r.label = name;
    Map<String, String> social = r.parse("Mạng xã hội", DatasetText::socialLinks, Map.of());
    String phone = r.soft("SĐT", PhoneParser::joined, "");
    String email = email(r, "Email");
    String website = url(r, "Website");
    PoiRec poi = poiRow(r, code, code, name, social, phone, email, website);
    if (poi == null || !r.ok()) {
      r.finish(code, Action.ERROR);
      return;
    }
    Action action = action(db.businesses().contains(code) || db.pois().containsKey(code));
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.POI)) return;
    plan.businesses.add(
        new BusinessRec(
            code, name, r.text("Giới thiệu"), "", phone, email, website, social, "", null, "", ""));
    plan.pois.add(poi);
    poiHasBusiness.put(code, true);
    r.finish(code, action);
  }

  private void poiTourism(Row r) {
    String code = r.code("Mã POI");
    String name = r.required("Tên POI");
    r.label = name;
    Map<String, String> social = r.parse("Mạng xã hội", DatasetText::socialLinks, Map.of());
    PoiRec poi =
        poiRow(
            r,
            code,
            null,
            name,
            social,
            r.soft("SĐT", PhoneParser::joined, ""),
            email(r, "Email"),
            url(r, "Website"));
    if (poi == null || !r.ok()) {
      r.finish(code, Action.ERROR);
      return;
    }
    if (db.pois().containsKey(code) && db.pois().get(code).hasBusiness())
      r.warn("POI này đang thuộc một cơ sở; nhập ở sheet du lịch sẽ tách POI khỏi cơ sở đó");
    Action action = action(db.pois().containsKey(code));
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.POI)) return;
    plan.pois.add(poi);
    poiHasBusiness.put(code, false);
    r.finish(code, action);
  }

  /** Fields shared by the two POI sheets; null when the row cannot become a POI. */
  private PoiRec poiRow(
      Row r,
      String code,
      String businessCode,
      String name,
      Map<String, String> social,
      String phone,
      String email,
      String website) {
    if (code == null) return null;
    archivedPoi(r, code);
    String address = r.required("Địa chỉ");
    List<CoordinateParser.Coordinate> coords =
        r.parse("Latitude", v -> CoordinateParser.parse(v, r.text("Longitude")), List.of());
    if (coords.size() > 1) r.error("Cột Latitude/Longitude chỉ được có một cặp tọa độ");
    var coord = coords.isEmpty() ? null : coords.getFirst();
    if (coord == null) r.warn("Chưa có tọa độ: địa điểm được lưu nhưng chưa hiện trên bản đồ");
    else if (!coord.inVietnam()) {
      r.warn("Tọa độ nằm ngoài Việt Nam, chưa gán");
      coord = null;
    }
    String category = r.text("Danh mục");
    if (category.isEmpty()) category = businessCode == null ? "Điểm du lịch" : "Doanh nghiệp OCOP";
    PoiRec base = place(r, code, businessCode, name, address, category, coord);
    var price = r.parse("Tầm giá", PriceRangeParser::parse, null);
    var hours = OpeningHoursParser.parse(r.text("Giờ mở cửa"));
    if (!hours.note().isEmpty())
      r.warn("Chưa đọc được giờ mở cửa \"" + hours.note() + "\", sẽ lưu nguyên văn để sửa tay");
    BigDecimal rating = r.parse("Số sao", CellValues::decimal, null);
    if (rating != null && (rating.compareTo(BigDecimal.ONE) < 0 || rating.compareTo(BigDecimal.valueOf(5)) > 0)) {
      r.error("Cột \"Số sao\" phải từ 1 đến 5");
      rating = null;
    }
    Integer ratingCount = r.parse("Lượt đánh giá", CellValues::wholeNumber, null);
    String source = r.text("Nguồn dữ liệu");
    return new PoiRec(
        code,
        businessCode,
        name,
        address,
        base.area(),
        category,
        base.lat(),
        base.lng(),
        r.text("Giới thiệu"),
        r.text("Ngành hàng"),
        price == null ? null : price.min(),
        price == null ? null : price.max(),
        hours.hours(),
        hours.note(),
        phone,
        email,
        website,
        social,
        r.parse("Năm xây dựng", CellValues::wholeNumber, null),
        r.text("Đơn vị quản lý"),
        r.parse("Giá vé", TicketPriceParser::parse, List.of()),
        source,
        rating,
        rating == null ? null : ratingCount,
        rating == null ? "" : (source.isEmpty() ? "Dữ liệu nhập từ Excel" : source));
  }

  /** A POI with only the fields every sheet has; area and category are resolved here. */
  private PoiRec place(
      Row r,
      String code,
      String businessCode,
      String name,
      String address,
      String category,
      CoordinateParser.Coordinate coord) {
    String area = DatasetText.ward(address).orElse(UNASSIGNED_AREA);
    if (!DatasetText.inDaNang(address)) r.warn("Địa chỉ không ghi Đà Nẵng, hãy kiểm tra lại");
    return new PoiRec(
        code,
        businessCode,
        name,
        address,
        area,
        category,
        coord == null ? null : coord.latitude(),
        coord == null ? null : coord.longitude(),
        "",
        "",
        null,
        null,
        Map.of(),
        "",
        "",
        "",
        "",
        Map.of(),
        null,
        "",
        List.of(),
        "",
        null,
        null,
        "");
  }

  private void archivedPoi(Row r, String code) {
    var state = db.pois().get(code);
    if (state != null && state.archived())
      r.error("POI " + code + " đã được lưu trữ nên không thể cập nhật");
  }

  // ---------------------------------------------------------------- catalogue

  private void productType(Row r) {
    String code = r.code("Mã Product Type");
    String name = r.required("Tên");
    r.label = name;
    String slug = r.text("Slug");
    if (slug.isEmpty()) slug = DatasetText.slug(name);
    if (!slug.matches("^[a-z0-9]+(-[a-z0-9]+)*$"))
      r.error("Cột \"Slug\" chỉ gồm chữ thường không dấu, số và dấu gạch ngang");
    String owner = db.typeSlugs().get(slug);
    if (owner != null && !owner.equals(code))
      r.error("Slug \"" + slug + "\" đã thuộc loại sản phẩm khác, hãy đổi slug");
    List<Stage> stages = new ArrayList<>();
    for (int i = 1; i <= 5; i++) {
      String period = r.text("Giai đoạn " + i + " - Thời gian");
      String description = r.text("Giai đoạn " + i + " - Mô tả");
      if (DatasetText.webUrl(period) || DatasetText.placeholder(period)
          || DatasetText.webUrl(description) || DatasetText.placeholder(description)) {
        r.warn("Giai đoạn " + i + " có đường dẫn ảnh ở ô thời gian/mô tả, đã bỏ qua giai đoạn này");
        continue;
      }
      if (!period.isEmpty() || !description.isEmpty()) stages.add(new Stage(period, description));
    }
    links(r, "Giai đoạn 1 - Ảnh", "Giai đoạn 2 - Ảnh", "Giai đoạn 3 - Ảnh", "Giai đoạn 4 - Ảnh",
        "Giai đoạn 5 - Ảnh", "Ảnh Banner", "Ảnh Gallery", "Ảnh Thumbnail", "Ảnh quy trình");
    if (!r.ok() || code == null) {
      r.finish(code, Action.ERROR);
      return;
    }
    Action action = action(db.types().contains(code));
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.PRODUCT_TYPE)) return;
    plan.types.add(
        new TypeRec(
            code,
            name,
            slug,
            r.text("Danh mục"),
            r.text("Mô tả ngắn"),
            r.text("Tổng quan"),
            PipeList.split(r.text("Công dụng")),
            stages));
    typeCodes.add(code);
    typeNames.add(DatasetText.key(name));
    r.finish(code, action);
  }

  /** Parent types are named in "Danh mục"; resolved after all types are known. */
  private void resolveParents() {
    for (int i = 0; i < plan.types.size(); i++) {
      TypeRec t = plan.types.get(i);
      String parent = t.parentName();
      if (parent.isEmpty()) continue;
      String key = DatasetText.key(parent);
      if (key.equals(DatasetText.key(t.name())) || (!typeNames.contains(key) && !db.typeNames().contains(key))) {
        warnRow(DatasetSheet.PRODUCT_TYPE, t.code(),
            "Không tìm thấy nhóm cha \"" + parent + "\" (cột Danh mục); loại này sẽ không có nhóm cha");
        plan.types.set(i, new TypeRec(t.code(), t.name(), t.slug(), "", t.summary(),
            t.introduction(), t.benefits(), t.stages()));
      }
    }
  }

  private void product(Row r) {
    String code = r.code("Mã Product");
    String name = r.required("Tên sản phẩm");
    r.label = name;
    String type = r.requiredRef("Mã Product Type");
    if (type != null && !typeCodes.contains(type) && !db.types().contains(type))
      r.error(missing("Mã Product Type", type));
    String poi = r.requiredRef("Mã POI (Doanh nghiệp SX)");
    if (poi != null) {
      Boolean owned = poiOwned(poi);
      if (owned == null) r.error(missing("Mã POI (Doanh nghiệp SX)", poi));
      else if (!owned) r.error("POI " + poi + " là POI du lịch, không có cơ sở để làm nơi sản xuất");
    }
    String description = r.required("Mô tả");
    Boolean ocop = r.parse("Là sản phẩm OCOP", CellValues::flag, null);
    Boolean featured = r.parse("Nổi bật", CellValues::flag, null);
    Boolean onSale = r.parse("Đang bán", CellValues::flag, null);
    links(r, "Ảnh");
    if (code != null && Boolean.TRUE.equals(db.productsArchived().get(code)))
      r.error("Sản phẩm " + code + " đã được lưu trữ nên không thể cập nhật");
    if (!r.ok() || code == null) {
      r.finish(code, Action.ERROR);
      return;
    }
    Action action = action(db.productsArchived().containsKey(code));
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.PRODUCT)) return;
    plan.products.add(
        new ProductRec(
            code,
            type,
            poi,
            name,
            r.text("Danh mục"),
            description,
            r.text("Câu chuyện sản phẩm (story)"),
            Boolean.TRUE.equals(ocop),
            r.text("Nhãn sản phẩm"),
            Boolean.TRUE.equals(featured),
            onSale == null || onSale));
    productCodes.add(code);
    r.finish(code, action);
  }

  private void listing(Row r) {
    String product = r.requiredRef("Mã Product");
    String poi = r.requiredRef("Mã POI (Điểm bán)");
    r.label = (product == null ? "?" : product) + " tại " + (poi == null ? "?" : poi);
    if (product != null && !productExists(product)) r.error(missing("Mã Product", product));
    if (poi != null && poiOwned(poi) == null) r.error(missing("Mã POI (Điểm bán)", poi));
    Long min = r.parse("Giá thấp nhất", MoneyParser::parse, null);
    Long max = r.parse("Giá cao nhất", MoneyParser::parse, null);
    if (min == null) r.error("Cột \"Giá thấp nhất\" đang trống");
    else if (min <= 0) r.error("Cột \"Giá thấp nhất\" phải lớn hơn 0");
    if (min != null && max != null && max < min)
      r.error("Giá cao nhất phải lớn hơn hoặc bằng giá thấp nhất");
    ProductListing.StockStatus stock = r.parse("Tình trạng kho", DatasetPlanner::stock, null);
    String key = product == null || poi == null ? null : DatasetExisting.listingKey(product, poi);
    if (key != null && !seenListings.add(key))
      r.error("Cặp sản phẩm và điểm bán này đã có ở dòng trước");
    if (!r.ok() || key == null) {
      r.finish(null, Action.ERROR);
      return;
    }
    if (r.skipped(null, action(db.listings().contains(key)))) return;
    plan.listings.add(new ListingRec(product, poi, min, max != null && max.equals(min) ? null : max, stock));
    r.finish(null, action(db.listings().contains(key)));
  }

  static ProductListing.StockStatus stock(String cell) {
    String value = DatasetText.key(cell);
    if (value.isEmpty()) return null;
    return switch (value) {
      case "in stock", "con hang" -> ProductListing.StockStatus.IN_STOCK;
      case "limited", "sap het", "con it", "con it hang" -> ProductListing.StockStatus.LIMITED;
      case "out of stock", "het hang" -> ProductListing.StockStatus.OUT_OF_STOCK;
      default ->
          throw new DatasetValueException(
              "Tình trạng kho \"" + cell + "\" phải là IN_STOCK, LIMITED hoặc OUT_OF_STOCK");
    };
  }

  private void ocopCert(Row r) {
    String product = r.requiredRef("Mã Product");
    Short stars = r.parse("Số sao OCOP", CellValues::ocopRank, null);
    if (stars == null && r.text("Số sao OCOP").isEmpty()) r.error("Cột \"Số sao OCOP\" đang trống");
    r.label = "OCOP " + (stars == null ? "?" : stars) + " sao — " + (product == null ? "?" : product);
    if (product != null && !productExists(product)) r.error(missing("Mã Product", product));
    LocalDate issued = issued(r);
    LocalDate expires = r.parse("Ngày hết hạn", DateParser::date, null);
    Certification.Status status = r.parse("Trạng thái", DatasetPlanner::certStatus, Certification.Status.ACTIVE);
    expiry(r, issued, expires);
    links(r, "Ảnh");
    String key = product == null || stars == null ? null : DatasetExisting.ocopKey(product, stars);
    if (key != null && !seenCerts.add(key)) r.error("Chứng nhận OCOP này đã có ở dòng trước");
    if (!r.ok() || key == null) {
      r.finish(null, Action.ERROR);
      return;
    }
    if (r.skipped(null, action(db.certifications().contains(key)))) return;
    plan.certifications.add(
        new CertRec(product, null, Certification.Type.OCOP, stars,
            "Chứng nhận OCOP " + stars + " sao", "", issued, expires, status));
    r.finish(null, action(db.certifications().contains(key)));
  }

  private void cert(Row r) {
    String poi = r.requiredRef("Mã POI");
    String name = r.required("Tên chứng nhận");
    r.label = name;
    if (poi != null && poiOwned(poi) == null) r.error(missing("Mã POI", poi));
    Certification.Type type = r.parse("Loại chứng nhận", DatasetPlanner::certType, null);
    if (type == Certification.Type.OCOP)
      r.error("Chứng nhận OCOP gắn với sản phẩm: hãy nhập ở sheet \"OCOP Cert\"");
    LocalDate issued = issued(r);
    LocalDate expires = r.parse("Ngày hết hạn", DateParser::date, null);
    expiry(r, issued, expires);
    Certification.Status status = r.parse("Trạng thái", DatasetPlanner::certStatus, Certification.Status.ACTIVE);
    links(r, "Ảnh");
    String key = poi == null || name.isEmpty() ? null : DatasetExisting.poiCertKey(poi, name);
    if (key != null && !seenCerts.add(key)) r.error("Chứng nhận cùng tên của POI này đã có ở dòng trước");
    if (!r.ok() || key == null || type == null) {
      r.finish(null, Action.ERROR);
      return;
    }
    if (r.skipped(null, action(db.certifications().contains(key)))) return;
    plan.certifications.add(
        new CertRec(null, poi, type, null, name, r.text("Số hiệu chứng nhận"), issued, expires, status));
    r.finish(null, action(db.certifications().contains(key)));
  }

  private LocalDate issued(Row r) {
    LocalDate issued = r.parse("Ngày cấp", DateParser::date, null);
    if (issued == null && r.text("Ngày cấp").isEmpty()) r.error("Cột \"Ngày cấp\" đang trống");
    return issued;
  }

  private static void expiry(Row r, LocalDate issued, LocalDate expires) {
    if (issued != null && expires != null && expires.isBefore(issued))
      r.error("Ngày hết hạn không được trước ngày cấp");
  }

  static Certification.Type certType(String cell) {
    String value = DatasetText.key(cell).replace(" ", "");
    return switch (value) {
      case "ocop" -> Certification.Type.OCOP;
      case "iso" -> Certification.Type.ISO;
      case "award", "giaithuong" -> Certification.Type.AWARD;
      case "other", "khac" -> Certification.Type.OTHER;
      default ->
          throw new DatasetValueException(
              "Loại chứng nhận \"" + cell + "\" phải là ISO, AWARD (giải thưởng) hoặc OTHER (khác)");
    };
  }

  static Certification.Status certStatus(String cell) {
    String value = DatasetText.key(cell).replace(" ", "");
    if (value.isEmpty()) return Certification.Status.ACTIVE;
    return switch (value) {
      case "active", "conhieuluc", "hieuluc" -> Certification.Status.ACTIVE;
      case "expired", "hethan" -> Certification.Status.EXPIRED;
      case "revoked", "thuhoi", "bithuhoi" -> Certification.Status.REVOKED;
      default ->
          throw new DatasetValueException(
              "Trạng thái \"" + cell + "\" phải là ACTIVE, EXPIRED hoặc REVOKED");
    };
  }

  // ---------------------------------------------------------------- stories and events

  private void story(Row r) {
    String poi = r.ref("Mã POI");
    r.label = r.text("Tên người sáng lập").isEmpty() ? "Câu chuyện " + (poi == null ? "" : poi)
        : "Câu chuyện — " + r.text("Tên người sáng lập");
    if (poi == null) r.error("Cột \"Mã POI\" đang trống: hãy nhập mã POI của cơ sở có câu chuyện này");
    else if (poiOwned(poi) == null) r.error(missing("Mã POI", poi));
    if (poi != null && !seenStories.add(poi)) r.error("POI " + poi + " đã có câu chuyện ở dòng trước");
    List<Step> steps = new ArrayList<>();
    for (int i = 1; i <= 5; i++) {
      String heading = r.text("Bước " + i + " - Tiêu đề");
      String body = r.text("Bước " + i + " - Mô tả");
      if (!heading.isEmpty() || !body.isEmpty()) steps.add(new Step(heading, body));
    }
    links(r, "Ảnh Logo (logo_story)", "Ảnh Tham quan (tham_quan_story)",
        "Video Quy trình (process_story)", "Ảnh Founder (founder_story)",
        "Ảnh Doanh nghiệp (business_story)", "Ảnh giấy chứng nhận");
    if (!r.ok() || poi == null) {
      r.finish(poi, Action.ERROR);
      return;
    }
    if (r.skipped(poi, action(db.storyPois().contains(poi)))) return;
    plan.stories.add(
        new StoryRec(
            poi,
            r.text("Giới thiệu"),
            r.parse("Năm thành lập", CellValues::wholeNumber, null),
            r.text("Tên người sáng lập"),
            r.text("Chức danh"),
            r.text("Câu chuyện nhà sáng lập"),
            r.text("Mô tả kinh nghiệm"),
            steps));
    r.finish(poi, action(db.storyPois().contains(poi)));
  }

  private void event(Row r) {
    String code = r.code("Mã Sự kiện");
    String name = r.required("Tên sự kiện");
    r.label = name;
    String poi = r.ref("Mã POI");
    if (poi != null && poiOwned(poi) == null) r.error(missing("Mã POI", poi));
    Instant starts = r.parse("Ngày bắt đầu", DateParser::instant, null);
    Instant ends = r.parse("Ngày kết thúc", DateParser::instant, null);
    Boolean recurring = r.parse("Định kỳ", CellValues::flag, null);
    Boolean active = r.parse("Đang hoạt động", CellValues::flag, null);
    String schedule = r.text("Thời gian diễn ra (text)");
    boolean repeats = Boolean.TRUE.equals(recurring);
    if ((starts == null) != (ends == null) && r.ok())
      r.error("Cần nhập cả Ngày bắt đầu và Ngày kết thúc, hoặc để trống cả hai nếu sự kiện định kỳ");
    else if (starts == null && !repeats && r.ok())
      r.error("Sự kiện không định kỳ cần Ngày bắt đầu và Ngày kết thúc (hoặc đặt Định kỳ = 1)");
    else if (starts != null && !ends.isAfter(starts))
      r.error("Ngày kết thúc phải sau ngày bắt đầu");
    String registration = url(r, "Link mua vé");
    String website = url(r, "Website sự kiện");
    links(r, "Ảnh Banner", "Ảnh Cover");
    if (code != null && Boolean.TRUE.equals(db.eventsArchived().get(code)))
      r.error("Sự kiện " + code + " đã được lưu trữ nên không thể cập nhật");
    if (!r.ok() || code == null) {
      r.finish(code, Action.ERROR);
      return;
    }
    Action action = action(db.eventsArchived().containsKey(code));
    if (r.skipped(code, action) || !claim(r, code, DatasetPlan.Kind.EVENT)) return;
    plan.events.add(
        new EventRec(
            code,
            poi,
            name,
            r.text("Mô tả"),
            starts,
            ends,
            schedule,
            r.text("Đơn vị tổ chức"),
            r.text("Địa điểm"),
            r.parse("Giá vé", MoneyParser::parse, null),
            registration,
            website,
            repeats,
            r.text("Ghi chú định kỳ"),
            active == null || active));
    r.finish(code, action);
  }

  // ---------------------------------------------------------------- shared checks

  /** true / false when the POI is known (in this file or the database), null when it is not. */
  private Boolean poiOwned(String code) {
    if (poiHasBusiness.containsKey(code)) return poiHasBusiness.get(code);
    var state = db.pois().get(code);
    return state == null ? null : state.hasBusiness();
  }

  private boolean productExists(String code) {
    return productCodes.contains(code) || db.productsArchived().containsKey(code);
  }

  private String missing(String column, String code) {
    String why = unavailable.get(code);
    if (why != null) return "Cột \"" + column + "\": mã " + code + " " + why;
    String hint = UUID_LIKE.matcher(code).matches() ? " (đây là mã UUID cũ, hãy thay bằng mã nguồn)" : "";
    return "Cột \"" + column + "\": không tìm thấy mã " + code + " trong file hoặc hệ thống" + hint;
  }

  /** Registers a code for this file; false (and an error) when another row already uses it. */
  private boolean claim(Row r, String code, DatasetPlan.Kind kind) {
    DatasetPlan.Kind other = plan.codes.get(code);
    if (other != null) {
      r.error(
          "Mã "
              + code
              + (other == kind ? " bị trùng với một dòng trước" : " đã được dùng cho " + kindName(other))
              + ". Mỗi mã chỉ dùng cho một bản ghi");
      r.finish(code, Action.ERROR);
      return false;
    }
    plan.codes.put(code, kind);
    return true;
  }

  private static String kindName(DatasetPlan.Kind kind) {
    return switch (kind) {
      case POI -> "một POI";
      case PRODUCT -> "một sản phẩm";
      case PRODUCT_TYPE -> "một loại sản phẩm";
      case EVENT -> "một sự kiện";
    };
  }

  private static Action action(boolean exists) {
    return exists ? Action.UPDATE : Action.CREATE;
  }

  private static String email(Row r, String column) {
    String value = r.text(column);
    if (value.isEmpty()) return "";
    if (!value.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
      r.warn("Cột \"" + column + "\" không phải email hợp lệ, đã để trống");
      return "";
    }
    return value.toLowerCase(Locale.ROOT);
  }

  private static String url(Row r, String column) {
    String value = r.text(column);
    if (value.isEmpty()) return "";
    if (!DatasetText.webUrl(value)) {
      r.warn("Cột \"" + column + "\" không phải đường dẫn http(s), đã để trống");
      return "";
    }
    return value;
  }

  /** Warns about links in media columns: files come from the MEDIA folder, never from URLs. */
  private static void links(Row r, String... columns) {
    for (String column : columns)
      for (String value : PipeList.split(r.text(column)))
        if (!DatasetText.placeholder(value) && DatasetText.webUrl(value)) {
          r.warn(
              "Cột \""
                  + column
                  + "\" là link ngoài; hệ thống không tải file từ link. Hãy đặt file vào thư mục MEDIA/"
                  + (r.code == null ? "<Mã>" : r.code)
                  + "/<vai trò>/");
          break;
        }
  }

  private void warnRow(DatasetSheet sheet, String code, String message) {
    for (int i = 0; i < plan.rows.size(); i++) {
      RowResult row = plan.rows.get(i);
      if (row.sheet().equals(sheet.key) && code.equals(row.code())) {
        List<String> warnings = new ArrayList<>(row.warnings());
        warnings.add(message);
        plan.rows.set(i, new RowResult(row.sheet(), row.row(), row.code(), row.label(),
            row.action(), row.skip(), row.sample(), row.errors(), List.copyOf(warnings)));
      }
    }
  }

  /** One row being checked. */
  private final class Row {
    final DatasetSheet sheet;
    final Input input;
    final Map<String, String> cells = new HashMap<>();
    final List<String> errors = new ArrayList<>();
    final List<String> warnings = new ArrayList<>();
    final boolean sample;
    String label = "";
    String code;

    Row(DatasetSheet sheet, Input input) {
      this.sheet = sheet;
      this.input = input;
      input.cells().forEach((k, v) -> cells.put(DatasetText.key(k), v == null ? "" : v));
      sample = input.cells().values().stream().anyMatch(DatasetText::placeholder);
      if (sample)
        warn("Dòng có link mẫu (https://.../): có thể là dữ liệu mẫu của file template");
      for (String column : sheet.required)
        if (!cells.containsKey(DatasetText.key(column)) && !column.equals(DatasetSheet.GENERATED_CODE))
          error("Thiếu cột \"" + column + "\"");
    }

    String text(String column) {
      return CellValues.text(cells.get(DatasetText.key(column)));
    }

    String required(String column) {
      String value = text(column);
      if (value.isEmpty()) error("Cột \"" + column + "\" đang trống");
      return value;
    }

    /** The code of this row's own record; null (and an error) when missing or invalid. */
    String code(String column) {
      String value = text(column);
      if (value.isEmpty()) {
        error("Cột \"" + column + "\" đang trống");
        return null;
      }
      code = parse(column, SourceCodes::normalize, null);
      return code;
    }

    /** A code that refers to another record; null when empty or invalid. */
    /** A code another record must exist under: an empty cell is an error. */
    String requiredRef(String column) {
      String value = ref(column);
      if (value == null && text(column).isEmpty()) error("Cột \"" + column + "\" đang trống");
      return value;
    }

    String ref(String column) {
      String value = text(column);
      if (value.isEmpty()) return null;
      if (UUID_LIKE.matcher(value).matches()) return value.toUpperCase(Locale.ROOT);
      return parse(column, SourceCodes::normalize, null);
    }

    <T> T parse(String column, Function<String, T> reader, T fallback) {
      try {
        T value = reader.apply(text(column));
        return value == null ? fallback : value;
      } catch (IllegalArgumentException e) {
        error("Cột \"" + column + "\": " + e.getMessage());
        return fallback;
      }
    }

    /** Like parse, but a bad value only warns and is left empty. */
    <T> T soft(String column, Function<String, T> reader, T fallback) {
      try {
        T value = reader.apply(text(column));
        return value == null ? fallback : value;
      } catch (IllegalArgumentException e) {
        warn("Cột \"" + column + "\": " + e.getMessage() + " — đã để trống, hãy sửa nếu cần");
        return fallback;
      }
    }

    void error(String message) {
      errors.add(message);
    }

    void warn(String message) {
      warnings.add(message);
    }

    boolean ok() {
      return errors.isEmpty();
    }

    void finish(String code, Action action) {
      Action result = input.skip() ? Action.SKIP : (errors.isEmpty() ? action : Action.ERROR);
      if (result != Action.CREATE && result != Action.UPDATE && code != null)
        unavailable.putIfAbsent(
            code, input.skip() ? "thuộc dòng đang được bỏ qua" : "thuộc dòng đang có lỗi");
      plan.rows.add(
          new RowResult(sheet.key, input.row(), code, label, result, input.skip(), sample,
              List.copyOf(errors), List.copyOf(warnings)));
    }


    /** For a skipped row: records the result and returns true, so nothing is saved. */
    boolean skipped(String code, Action action) {
      if (!input.skip()) return false;
      finish(code, action);
      return true;
    }
  }
}
