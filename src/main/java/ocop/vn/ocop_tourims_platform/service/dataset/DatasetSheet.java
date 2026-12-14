package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The sheets of DATASET.xlsx, in the order they are imported (dependencies first). */
public enum DatasetSheet {
  DATA(
      "data",
      "DATA ĐỊA ĐIỂM BÁN OCOP",
      "Cơ sở & điểm bán OCOP",
      List.of("Tên doanh nghiệp/HTX/Hộ KD", "Địa chỉ")),
  POI_BUSINESS("poi-business", "Poi_business", "POI doanh nghiệp", List.of("Mã POI", "Tên POI", "Địa chỉ")),
  POI_TOURISM("poi-tourism", "Poi_Tourism", "POI du lịch", List.of("Mã POI", "Tên POI", "Địa chỉ")),
  PRODUCT_TYPE("product-type", "Product_Type", "Loại sản phẩm", List.of("Mã Product Type", "Tên")),
  PRODUCT(
      "product",
      "Product",
      "Sản phẩm",
      List.of("Mã Product", "Mã Product Type", "Mã POI (Doanh nghiệp SX)", "Tên sản phẩm")),
  LISTING(
      "listing",
      "Product_Listing",
      "Điểm bán & giá",
      List.of("Mã Product", "Mã POI (Điểm bán)", "Giá thấp nhất")),
  OCOP_CERT("ocop-cert", "OCOP Cert", "Chứng nhận OCOP", List.of("Mã Product", "Số sao OCOP", "Ngày cấp")),
  CERT("cert", "Cert", "Chứng nhận khác", List.of("Mã POI", "Tên chứng nhận", "Loại chứng nhận", "Ngày cấp")),
  STORY("story", "Story", "Câu chuyện & quy trình", List.of("Mã POI")),
  EVENT("event", "Event", "Sự kiện", List.of("Mã Sự kiện", "Tên sự kiện"));

  /** Column added to the DATA sheet, which has no code of its own. */
  public static final String GENERATED_CODE = "Mã";

  public final String key;
  public final String sheetName;
  public final String title;
  public final List<String> required;

  DatasetSheet(String key, String sheetName, String title, List<String> required) {
    this.key = key;
    this.sheetName = sheetName;
    this.title = title;
    this.required = required;
  }

  public static Optional<DatasetSheet> byName(String name) {
    String wanted = DatasetText.key(name);
    return Arrays.stream(values()).filter(s -> DatasetText.key(s.sheetName).equals(wanted)).findFirst();
  }

  public static Optional<DatasetSheet> byKey(String key) {
    return Arrays.stream(values()).filter(s -> s.key.equals(key)).findFirst();
  }
}
