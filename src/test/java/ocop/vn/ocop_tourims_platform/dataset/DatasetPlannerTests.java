package ocop.vn.ocop_tourims_platform.dataset;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import ocop.vn.ocop_tourims_platform.entity.ProductListing;
import ocop.vn.ocop_tourims_platform.service.dataset.*;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetPlan.Action;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetPlan.Kind;
import org.junit.jupiter.api.Test;

class DatasetPlannerTests {

  private static DatasetPlanner.Input row(String sheet, int row, boolean skip, String... cells) {
    Map<String, String> map = new LinkedHashMap<>();
    for (int i = 0; i < cells.length; i += 2) map.put(cells[i], cells[i + 1]);
    return new DatasetPlanner.Input(sheet, row, map, skip);
  }

  private static DatasetPlan.RowResult result(DatasetPlan plan, String sheet, int row) {
    return plan.rows.stream().filter(r -> r.sheet().equals(sheet) && r.row() == row).findFirst().orElseThrow();
  }

  @Test
  void dataRowsBecomeBusinessesWithOnePoiPerAddress() {
    var plan =
        DatasetPlanner.plan(
            List.of(
                row("data", 2, false,
                    "Mã", "TAMHOA",
                    "Tên doanh nghiệp/HTX/Hộ KD", "Hợp tác xã Tâm Hoà",
                    "Hạng OCOP", "4 sao",
                    "Địa chỉ", "CS1: 12 Lê Duẩn, P. Hải Châu, TP Đà Nẵng | CS2: Thôn Tân Quý, Xã Chiên Đàn, TP Đà Nẵng",
                    "Số điện thoại", "0912 577 065|0975 135 593",
                    "Website / Fanpage", "https://facebook.com/tamhoa",
                    "Lat", "16,05|15,56",
                    "Lng", "108,2|108,39"),
                row("data", 3, false,
                    "Mã", "KHANGMINH",
                    "Tên doanh nghiệp/HTX/Hộ KD", "Công ty Khang Minh",
                    "Địa chỉ", "Lô 24 Thăng Long, Phường Cẩm Lệ, Đà Nẵng",
                    "Số điện thoại", "9.0542101E7")),
            DatasetExisting.empty());
    assertThat(result(plan, "data", 2).action()).isEqualTo(Action.CREATE);
    assertThat(plan.pois).extracting(DatasetPlan.PoiRec::code).containsExactly("TAMHOA", "TAMHOA-2", "KHANGMINH");
    assertThat(plan.pois.get(0).area()).isEqualTo("Phường Hải Châu");
    assertThat(plan.pois.get(1).area()).isEqualTo("Xã Chiên Đàn");
    assertThat(plan.pois.get(1).lat()).isEqualTo(15.56);
    var tamHoa = plan.businesses.getFirst();
    assertThat(tamHoa.ocopRank()).isEqualTo((short) 4);
    assertThat(tamHoa.phone()).isEqualTo("0912577065, 0975135593");
    assertThat(tamHoa.socialLinks()).containsEntry("facebook", "https://facebook.com/tamhoa");
    assertThat(tamHoa.website()).isEmpty();
    // A broken phone only warns: the business is still imported, with the phone left empty.
    var khang = result(plan, "data", 3);
    assertThat(khang.action()).isEqualTo(Action.CREATE);
    assertThat(khang.warnings()).anyMatch(w -> w.contains("Số điện thoại"));
    assertThat(plan.newAreas).contains("Phường Hải Châu", "Xã Chiên Đàn", "Phường Cẩm Lệ");
    assertThat(plan.newCategories).containsExactly(DatasetPlanner.DEFAULT_CATEGORY);
  }

  @Test
  void referencesMustExistInFileOrDatabase() {
    var existing =
        new DatasetExisting(Set.of("NAMO"), Map.of("NAMO", new DatasetExisting.PoiState(true, false)),
            Map.of(), Map.of(), Set.of("NUOCMAM"), Map.of("nuoc-mam", "NUOCMAM"), Set.of("nuoc mam"),
            Map.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of());
    var plan =
        DatasetPlanner.plan(
            List.of(
                row("product", 2, false, "Mã Product", "NM-500", "Mã Product Type", "NUOCMAM",
                    "Mã POI (Doanh nghiệp SX)", "NAMO", "Tên sản phẩm", "Nước mắm 500ml",
                    "Mô tả", "Nước mắm nhĩ", "Là sản phẩm OCOP", "1"),
                row("listing", 2, false, "Mã Product", "NM-500", "Mã POI (Điểm bán)", "NAMO",
                    "Giá thấp nhất", "120000", "Giá cao nhất", "150000", "Tình trạng kho", "LIMITED"),
                row("listing", 3, false, "Mã Product", "NM-500", "Mã POI (Điểm bán)", "HANMARKETSTALL",
                    "Giá thấp nhất", "120000"),
                row("story", 2, false, "Mã POI", "a51ef080-788a-4fef-984b-d01bead22284",
                    "Giới thiệu", "Câu chuyện")),
            existing);
    assertThat(result(plan, "product", 2).action()).isEqualTo(Action.CREATE);
    assertThat(plan.products.getFirst().ocop()).isTrue();
    assertThat(result(plan, "listing", 2).action()).isEqualTo(Action.CREATE);
    assertThat(plan.listings.getFirst().stockStatus()).isEqualTo(ProductListing.StockStatus.LIMITED);
    assertThat(result(plan, "listing", 3).errors()).anyMatch(e -> e.contains("HANMARKETSTALL"));
    assertThat(result(plan, "story", 2).errors()).anyMatch(e -> e.contains("UUID cũ"));
    assertThat(plan.committable()).isFalse();
  }

  @Test
  void skippedRowsSaveNothingAndExplainBrokenReferences() {
    var plan =
        DatasetPlanner.plan(
            List.of(
                row("poi-business", 2, true, "Mã POI", "TRUNG", "Tên POI", "Dr Trung",
                    "Địa chỉ", "123 Nguyễn Văn Linh, Hải Châu, Đà Nẵng", "Ảnh", "https://.../a.jpg"),
                row("poi-tourism", 2, false, "Mã POI", "CHAM", "Tên POI", "Bảo tàng Chăm",
                    "Địa chỉ", "02 đường 2 Tháng 9, Hải Châu, Đà Nẵng", "Giờ mở cửa", "T2-CN: 07:00-17:00",
                    "Giá vé", "60.000đ/người lớn|Miễn phí trẻ em dưới 6 tuổi", "Số sao", "4,6",
                    "Lượt đánh giá", "3200", "Nguồn dữ liệu", "Google Maps"),
                row("product", 2, false, "Mã Product", "P1", "Mã Product Type", "X",
                    "Mã POI (Doanh nghiệp SX)", "TRUNG", "Tên sản phẩm", "A", "Mô tả", "B")),
            DatasetExisting.empty());
    var skipped = result(plan, "poi-business", 2);
    assertThat(skipped.action()).isEqualTo(Action.SKIP);
    assertThat(skipped.sample()).isTrue();
    assertThat(plan.businesses).isEmpty();
    assertThat(plan.pois).extracting(DatasetPlan.PoiRec::code).containsExactly("CHAM");
    var cham = plan.pois.getFirst();
    assertThat(cham.businessCode()).isNull();
    assertThat(cham.openingHours()).hasSize(7);
    assertThat(cham.ticketPrices()).hasSize(2);
    assertThat(cham.externalRatingSource()).isEqualTo("Google Maps");
    assertThat(result(plan, "product", 2).errors())
        .anyMatch(e -> e.contains("TRUNG") && e.contains("bỏ qua"));
  }

  @Test
  void codesAreUniqueAcrossKindsAndEventsMayRecur() {
    var plan =
        DatasetPlanner.plan(
            List.of(
                row("product-type", 2, false, "Mã Product Type", "BUNBO", "Tên", "Bún bò Đà Nẵng",
                    "Danh mục", "Món nước", "Công dụng", "Ăn sáng|Đậm đà",
                    "Giai đoạn 1 - Thời gian", "Xưa", "Giai đoạn 1 - Mô tả", "Món dân dã"),
                row("event", 2, false, "Mã Sự kiện", "BUNBO", "Tên sự kiện", "Lễ hội", "Định kỳ", "1"),
                row("event", 3, false, "Mã Sự kiện", "DIF", "Tên sự kiện", "Pháo hoa",
                    "Định kỳ", "1", "Thời gian diễn ra (text)", "Đầu tháng 6 hàng năm"),
                row("event", 4, false, "Mã Sự kiện", "CHO", "Tên sự kiện", "Chợ Tết",
                    "Ngày bắt đầu", "20/01/2026 08:00", "Ngày kết thúc", "28/01/2026 20:00")),
            DatasetExisting.empty());
    var type = plan.types.getFirst();
    assertThat(type.slug()).isEqualTo("bun-bo-da-nang");
    assertThat(type.benefits()).containsExactly("Ăn sáng", "Đậm đà");
    assertThat(type.parentName()).isEmpty();
    assertThat(result(plan, "product-type", 2).warnings()).anyMatch(w -> w.contains("Món nước"));
    assertThat(result(plan, "event", 2).errors()).anyMatch(e -> e.contains("một loại sản phẩm"));
    assertThat(result(plan, "event", 3).action()).isEqualTo(Action.CREATE);
    assertThat(plan.events).extracting(DatasetPlan.EventRec::code).containsExactly("DIF", "CHO");
    assertThat(plan.codes).containsEntry("BUNBO", Kind.PRODUCT_TYPE).containsEntry("DIF", Kind.EVENT);
  }

  @Test
  void emptyReferenceCellsAreErrors() {
    var plan =
        DatasetPlanner.plan(
            List.of(
                row("product", 2, false, "Mã Product", "P1", "Mã Product Type", "",
                    "Mã POI (Doanh nghiệp SX)", "", "Tên sản phẩm", "A", "Mô tả", "B"),
                row("listing", 2, false, "Mã Product", "", "Mã POI (Điểm bán)", "", "Giá thấp nhất", "1000"),
                row("ocop-cert", 2, false, "Mã Product", "", "Số sao OCOP", "4", "Ngày cấp", "01/01/2024"),
                row("cert", 2, false, "Mã POI", "", "Tên chứng nhận", "ISO", "Loại chứng nhận", "ISO",
                    "Ngày cấp", "01/01/2024")),
            DatasetExisting.empty());
    assertThat(result(plan, "product", 2).errors())
        .anyMatch(e -> e.contains("Mã POI (Doanh nghiệp SX)"))
        .anyMatch(e -> e.contains("Mã Product Type"));
    assertThat(result(plan, "listing", 2).errors()).anyMatch(e -> e.contains("Mã Product"));
    assertThat(result(plan, "ocop-cert", 2).errors()).anyMatch(e -> e.contains("Mã Product"));
    assertThat(result(plan, "cert", 2).errors()).anyMatch(e -> e.contains("Mã POI"));
    assertThat(plan.products).isEmpty();
    assertThat(plan.committable()).isFalse();
  }

  @Test
  void generatedCodesComeFromNames() {
    assertThat(DatasetText.codeFromName("Công ty TNHH Sâm Vina")).isEqualTo("SAMVINA");
    assertThat(DatasetText.codeFromName("Cơ sở sản xuất Bánh Khô mè Bà Liễu Mẹ")).isEqualTo("BANHKHOMEBALIEUME");
    assertThat(DatasetText.codeFromName("Hợp tác xã Tâm Hoà")).isEqualTo("TAMHOA");
    assertThat(DatasetText.ward("Bà Bang Nhãn, P. Ngũ Hành Sơn, TP. Đà Nẵng")).contains("Phường Ngũ Hành Sơn");
    assertThat(DatasetText.ward("223 Nguyễn Xí, TP Đà Nẵng")).isEmpty();
    assertThat(DatasetText.socialLinks("facebook:https://fb.com/a|instagram:https://instagram.com/b"))
        .containsEntry("facebook", "https://fb.com/a")
        .containsEntry("instagram", "https://instagram.com/b");
  }

  @Test
  void mediaFilesAreMatchedByCodeAndRole() {
    Map<String, Kind> codes = Map.of("CHAM", Kind.POI, "NM-500", Kind.PRODUCT, "BUNBO", Kind.PRODUCT_TYPE);
    String sha = "a".repeat(64);
    var cover = DatasetMedia.classify("MEDIA/cham/cover/01.JPG", 1000, sha, codes);
    assertThat(cover.problem()).isEmpty();
    assertThat(cover.code()).isEqualTo("CHAM");
    assertThat(cover.resourceType()).isEqualTo("image");
    assertThat(DatasetMedia.classify("MEDIA/NM-500/video/a.mp4", 1000, sha, codes).problem())
        .contains("không dùng cho sản phẩm");
    assertThat(DatasetMedia.classify("MEDIA/NM-500/gallery/a.mp4", 1000, sha, codes).problem())
        .contains("chỉ nhận ảnh");
    assertThat(DatasetMedia.classify("MEDIA/BUNBO/stage-2/a.png", 11L * 1024 * 1024, sha, codes).problem())
        .contains("10 MB");
    assertThat(DatasetMedia.classify("MEDIA/KHONGCO/cover/a.png", 1000, sha, codes).problem())
        .contains("KHONGCO");
    assertThat(DatasetMedia.classify("MEDIA/CHAM/.DS_Store", 10, sha, codes).problem()).contains("hệ thống");
    var twice =
        DatasetMedia.dedupe(
            List.of(cover, DatasetMedia.classify("MEDIA/CHAM/gallery/copy.jpg", 1000, sha, codes)));
    assertThat(twice.get(1).problem()).contains("Trùng nội dung");
  }
}
