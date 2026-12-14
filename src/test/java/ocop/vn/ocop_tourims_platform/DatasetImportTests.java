package ocop.vn.ocop_tourims_platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.ByteArrayOutputStream;
import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.RoleRepository;
import ocop.vn.ocop_tourims_platform.service.DiscoveryService;
import ocop.vn.ocop_tourims_platform.service.management.CloudinaryGateway;
import ocop.vn.ocop_tourims_platform.service.management.DatasetImportService;
import ocop.vn.ocop_tourims_platform.service.management.DatasetImportService.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** The whole dataset import flow against the database; rolled back after each test. */
@SpringBootTest
@Transactional
class DatasetImportTests {
  @Autowired DatasetImportService service;
  @Autowired DiscoveryService discovery;
  @Autowired RoleRepository roles;
  @PersistenceContext EntityManager em;
  @MockitoBean CloudinaryGateway cloud;
  String s;

  @BeforeEach
  void admin() {
    s = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    User u = new User();
    u.setEmail("dataset" + s + "@test.local");
    u.setDisplayName("Admin");
    u.addRole(roles.findByCode("ADMIN").orElseThrow(), null);
    em.persist(u);
    em.flush();
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken(u.getId().toString(), null, List.of()));
  }

  @AfterEach
  void logout() {
    SecurityContextHolder.clearContext();
  }

  private MockMultipartFile workbook() throws Exception {
    try (var wb = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
      sheet(wb, "Poi_business",
          List.of("Mã POI", "Tên POI", "Danh mục", "Ngành hàng", "Tầm giá", "Địa chỉ ", "Latitude", "Longitude", "SĐT", "Giờ mở cửa", "Mạng xã hội", "Giới thiệu"),
          List.of("NAMO" + s, "Nước mắm Nam Ô " + s, "Doanh nghiệp OCOP", "Thực phẩm", "80.000đ - 350.000đ",
              "45 Nam Ô, P. Hòa Hiệp Nam, Đà Nẵng", 16.112, 108.1085, 9.12345678E8, "T2-T7: 08:00-17:30",
              "facebook:https://fb.com/namo", "Làng nghề nước mắm"));
      sheet(wb, "Poi_Tourism",
          List.of("Mã POI", "Tên POI", "Danh mục", "Địa chỉ", "Giá vé", "Số sao", "Lượt đánh giá", "Nguồn dữ liệu", "Ảnh "),
          List.of("CHAM" + s, "Bảo tàng Chăm " + s, "Bảo tàng", "02 đường 2 Tháng 9, Hải Châu, Đà Nẵng",
              "60.000đ/người lớn|Miễn phí trẻ em dưới 6 tuổi", 4.6, 3200, "Google Maps", ""),
          List.of("MAU" + s, "Dòng mẫu", "Bảo tàng", "Đà Nẵng", "", "", "", "", "https://.../a.jpg"));
      sheet(wb, "Product_Type",
          List.of("Mã Product Type", "Tên", "Slug", "Mô tả ngắn", "Công dụng", "Giai đoạn 1 - Thời gian", "Giai đoạn 1 - Mô tả"),
          List.of("NUOCMAM" + s, "Nước mắm " + s, "nuoc-mam-" + s.toLowerCase(), "Gia vị", "Chấm|Nấu", "Xưa", "Ủ chượp"));
      sheet(wb, "Product",
          List.of("Mã Product", "Mã Product Type", "Mã POI (Doanh nghiệp SX)", "Tên sản phẩm", "Mô tả", "Là sản phẩm OCOP", "Đang bán"),
          List.of("NM500-" + s, "NUOCMAM" + s, "NAMO" + s, "Nước mắm nhĩ 500ml " + s, "Độ đạm cao", 1, 1));
      sheet(wb, "Product_Listing",
          List.of("Mã Product", "Mã POI (Điểm bán)", "Giá thấp nhất", "Giá cao nhất", "Tình trạng kho"),
          List.of("NM500-" + s, "NAMO" + s, 120000, 150000, "IN_STOCK"));
      sheet(wb, "OCOP Cert",
          List.of("Mã Product", "Số sao OCOP", "Ngày cấp", "Ngày hết hạn", "Trạng thái"),
          List.of("NM500-" + s, 4.0, "15/03/2023", "", "ACTIVE"));
      sheet(wb, "Story",
          List.of("Mã POI", "Giới thiệu", "Năm thành lập", "Tên người sáng lập", "Bước 1 - Tiêu đề", "Bước 1 - Mô tả"),
          List.of("", "Bên biển Nam Ô", 2016, "Ông Phú", "Chọn cá", "Cá cơm than"));
      sheet(wb, "Event",
          List.of("Mã Sự kiện", "Tên sự kiện", "Định kỳ", "Thời gian diễn ra (text)", "Mã POI ", "Đang hoạt động"),
          List.of("LEHOI" + s, "Lễ hội " + s, 1, "Đầu tháng 6 hàng năm", "CHAM" + s, 1));
      wb.write(out);
      return new MockMultipartFile("file", "DATASET.xlsx",
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
    }
  }

  @SafeVarargs
  private static void sheet(XSSFWorkbook wb, String name, List<String> headers, List<Object>... rows) {
    var sheet = wb.createSheet(name);
    var h = sheet.createRow(0);
    for (int i = 0; i < headers.size(); i++) h.createCell(i).setCellValue(headers.get(i));
    for (int r = 0; r < rows.length; r++) {
      var row = sheet.createRow(r + 1);
      for (int i = 0; i < rows[r].size(); i++) {
        Object v = rows[r].get(i);
        if (v instanceof Number n) row.createCell(i).setCellValue(n.doubleValue());
        else row.createCell(i).setCellValue(String.valueOf(v));
      }
    }
  }

  private static RowView row(View v, String sheet, int row) {
    return v.sheets().stream().filter(x -> x.key().equals(sheet)).findFirst().orElseThrow()
        .rows().stream().filter(r -> r.row() == row).findFirst().orElseThrow();
  }

  @Test
  void uploadFixCommitAndReimport() throws Exception {
    View v = service.upload(workbook());
    assertThat(v.notices()).anyMatch(n -> n.contains("DATA ĐỊA ĐIỂM BÁN OCOP"));
    assertThat(row(v, "poi-tourism", 3).action()).isEqualTo("SKIP");
    var story = row(v, "story", 2);
    assertThat(story.action()).isEqualTo("ERROR");
    assertThat(v.committable()).isFalse();

    // The Admin fills in the missing POI code of the story.
    v = service.edit(v.id(), new EditForm(v.version(),
        List.of(new RowEdit("story", 2, Map.of("Mã POI", "namo" + s.toLowerCase()), null))));
    assertThat(row(v, "story", 2).action()).isEqualTo("CREATE");
    assertThat(v.committable()).isTrue();
    View fixed = v;
    assertThatThrownBy(() -> service.edit(fixed.id(), new EditForm(fixed.version() - 1,
        List.of(new RowEdit("story", 2, Map.of(), true))))).isInstanceOf(RuntimeException.class);

    // Media: one valid cover, one file for an unknown code.
    String sha = "b".repeat(63) + "1";
    View declared = service.declareMedia(v.id(), new MediaForm(v.version(), List.of(
        new MediaFile("MEDIA/CHAM" + s + "/cover/01.jpg", 2048, sha),
        new MediaFile("MEDIA/KHONGCO/cover/02.jpg", 2048, "c".repeat(64)))));
    assertThat(declared.media()).extracting(MediaView::status).containsExactly("WAITING", "SKIPPED");
    when(cloud.ticket(anyString(), eq("image"), anyLong()))
        .thenReturn(new CloudinaryGateway.Ticket("https://api.cloudinary.com/v1_1/x/image/upload", "key", "sig"));
    var start = service.startUpload(v.id(), new MediaRef(sha));
    assertThat(start.status()).isEqualTo("UPLOADING");
    String publicId = start.ticket().publicId();
    Map<String, Object> remote = Map.of(
        "public_id", publicId, "resource_type", "image", "format", "jpg", "bytes", 2048,
        "width", 800, "height", 600, "asset_id", "asset-" + s,
        "secure_url", "https://res.cloudinary.com/x/image/upload/cham.jpg");
    org.mockito.Mockito.doReturn(remote).when(cloud).inspect(eq(publicId), eq("image"));
    assertThat(service.completeUpload(v.id(), new MediaRef(sha)).status()).isEqualTo("READY");
    assertThat(service.startUpload(v.id(), new MediaRef(sha)).status()).isEqualTo("READY");

    assertThat(service.get(v.id()).version()).isEqualTo(declared.version());
    View done = service.commit(v.id(), new CommitForm(declared.version(), true));
    assertThat(done.status()).isEqualTo("COMMITTED");
    assertThat(done.result()).containsKey("counts");
    em.flush();
    em.clear();

    Poi cham = em.createQuery("select p from Poi p where p.sourceCode = :c", Poi.class)
        .setParameter("c", "CHAM" + s).getSingleResult();
    assertThat(cham.getBusiness()).isNull();
    assertThat(cham.getPublicationStatus()).isEqualTo(PublicationStatus.PUBLISHED);
    assertThat(cham.getTicketPrices()).hasSize(2);
    assertThat(cham.getExternalRatingSource()).isEqualTo("Google Maps");
    assertThat(cham.getMedia()).extracting(PoiMedia::getMediaUrl)
        .containsExactly("https://res.cloudinary.com/x/image/upload/cham.jpg");
    Poi namo = em.createQuery("select p from Poi p where p.sourceCode = :c", Poi.class)
        .setParameter("c", "NAMO" + s).getSingleResult();
    assertThat(namo.getBusiness().getPhone()).isEqualTo("0912345678");
    assertThat(namo.getPriceMaxVnd()).isEqualTo(350_000L);
    // Areas are matched by code; an area that already exists keeps its own spelling ("Hoà"/"Hòa").
    assertThat(namo.getArea().getCode()).isEqualTo("PHUONG_HOA_HIEP_NAM");
    assertThat(em.createQuery("select count(p) from Poi p where p.sourceCode = :c", Long.class)
        .setParameter("c", "MAU" + s).getSingleResult()).isZero();

    // Public pages see the imported content.
    var content = discovery.placeContent(namo.getId());
    assertThat(content.stories()).hasSize(1);
    assertThat(content.stories().getFirst().sections().getFirst().heading()).isEqualTo("Chọn cá");
    assertThat(discovery.placeContent(cham.getId()).events()).extracting(e -> e.scheduleText())
        .containsExactly("Đầu tháng 6 hàng năm");
    Product product = em.createQuery("select p from Product p where p.sourceCode = :c", Product.class)
        .setParameter("c", "NM500-" + s).getSingleResult();
    var detail = discovery.product(product.getId());
    assertThat(detail.product().ocopStars()).isEqualTo((short) 4);
    assertThat(detail.offers().getFirst().priceMaxVnd()).isEqualTo(150_000L);
    assertThat(detail.offers().getFirst().stockQuantity()).isNull();

    // Importing the same file again updates instead of duplicating.
    View again = service.upload(workbook());
    assertThat(row(again, "poi-business", 2).action()).isEqualTo("UPDATE");
    assertThat(row(again, "product", 2).action()).isEqualTo("UPDATE");
    assertThat(row(again, "listing", 2).action()).isEqualTo("UPDATE");
    assertThat(row(again, "ocop-cert", 2).action()).isEqualTo("UPDATE");
    again = service.edit(again.id(), new EditForm(again.version(),
        List.of(new RowEdit("story", 2, Map.of("Mã POI", "NAMO" + s), null))));
    assertThat(row(again, "story", 2).action()).isEqualTo("UPDATE");
    service.commit(again.id(), new CommitForm(again.version(), false));
    em.flush();
    em.clear();
    assertThat(em.createQuery("select count(p) from Product p where p.sourceCode = :c", Long.class)
        .setParameter("c", "NM500-" + s).getSingleResult()).isEqualTo(1);
    assertThat(em.createQuery("select count(c) from Certification c where c.product.sourceCode = :c", Long.class)
        .setParameter("c", "NM500-" + s).getSingleResult()).isEqualTo(1);
    Poi draft = em.createQuery("select p from Poi p where p.sourceCode = :c", Poi.class)
        .setParameter("c", "NAMO" + s).getSingleResult();
    assertThat(draft.getPublicationStatus()).isEqualTo(PublicationStatus.DRAFT);
    assertThat(draft.isActive()).isFalse();
  }

  @Test
  void rejectsFilesThatAreNotTheDataset() throws Exception {
    try (var wb = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
      sheet(wb, "Sheet1", List.of("A"), List.of("x"));
      wb.write(out);
      assertThatThrownBy(() -> service.upload(new MockMultipartFile("file", "a.xlsx", null, out.toByteArray())))
          .hasMessageContaining("không có sheet nào");
    }
    assertThatThrownBy(() -> service.upload(new MockMultipartFile("file", "a.csv", null, new byte[] {1})))
        .hasMessageContaining(".xlsx");
  }
}
