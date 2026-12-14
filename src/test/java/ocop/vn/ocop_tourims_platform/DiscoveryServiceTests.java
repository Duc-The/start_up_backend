package ocop.vn.ocop_tourims_platform;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.*;
import java.util.*;
import ocop.vn.ocop_tourims_platform.common.BusinessException;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.service.DiscoveryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Transactional
class DiscoveryServiceTests {
  @PersistenceContext EntityManager em;
  @Autowired DiscoveryService service;

  private ProductType type(String suffix) {
    var t = new ProductType();
    t.setName("Nhóm thử " + suffix);
    t.setSlug("test-" + suffix);
    t.setIconUrl("/icon");
    em.persist(t);
    return t;
  }

  private Poi place(String suffix) {
    var area = new Area();
    area.setName("Test area");
    area.setCode("TEST" + suffix.replace("-", "").toUpperCase());
    em.persist(area);
    var p = new Poi();
    p.setArea(area);
    p.setName("Cơ sở thử " + suffix);
    p.setAddress("Đà Nẵng");
    p.setCoordinates(16, 108);
    p.setPublicationStatus(PublicationStatus.PUBLISHED);
    em.persist(p);
    return p;
  }

  private Product product(String suffix, ProductType t, Poi p, PublicationStatus state) {
    var x = new Product();
    x.setName("Đặc sản thử " + suffix);
    x.setDescription("Mô tả dữ liệu kiểm thử");
    x.setProductType(t);
    x.setManufacturerPoi(p);
    x.setPublicationStatus(state);
    x.addImage("https://example.com/" + suffix + ".jpg", 0);
    em.persist(x);
    return x;
  }

  @Test
  void visibilityHierarchyAndNoInventedPrice() {
    String key = UUID.randomUUID().toString();
    var root = type(key);
    var child = type(key + "-child");
    child.setParent(root);
    var p = place(key);
    var published = product(key, child, p, PublicationStatus.PUBLISHED);
    var draft = product(key + "-draft", child, p, PublicationStatus.DRAFT);
    em.flush();
    em.clear();
    var result = service.search(key, root.getId(), null, 0, 12);
    assertEquals(1, result.total());
    assertEquals(published.getId(), result.items().getFirst().id());
    assertNull(result.items().getFirst().priceFrom());
    var group = service.group(root.getId(), 0, 12);
    assertEquals(1, group.group().productCount());
    assertEquals(1, group.group().producerCount());
    assertEquals(1, group.children().size());
    assertThrows(BusinessException.class, () -> service.product(draft.getId()));
    assertTrue(service.placeContent(p.getId()).reels().isEmpty());
    service.tours();
  }

  @Test
  void datasetFieldsReachPublicViews() {
    String key = UUID.randomUUID().toString();
    var t = type(key);
    t.setSummary("Tóm tắt");
    t.setBenefits(List.of("Bồi bổ", "Giải nhiệt"));
    t.setHistoryStages(List.of(new ProductType.HistoryStage("Trước 2010", "Khởi đầu", List.of())));
    var p = place(key);
    p.setPhone("0905123456");
    p.setSocialLinks(Map.of("facebook", "https://facebook.com/x"));
    p.setTicketPrices(List.of(new Poi.TicketPrice("người lớn", 60_000L)));
    p.setExternalRating(new java.math.BigDecimal("4.6"), 18500, "Google Maps");
    var x = product(key, t, p, PublicationStatus.PUBLISHED);
    x.setOcop(true);
    x.setStory("Câu chuyện sản phẩm");
    var listing = new ProductListing();
    listing.setProduct(x);
    listing.setPoi(p);
    listing.setPriceVnd(80_000);
    listing.setPriceMaxVnd(350_000L);
    listing.setStockStatus(ProductListing.StockStatus.LIMITED);
    em.persist(listing);
    var recurring = event(p, key + "-recurring");
    recurring.setSchedule(null, null, true, "Đầu tháng 6 hàng năm");
    var hidden = event(p, key + "-hidden");
    hidden.setActive(false);
    em.flush();
    em.clear();

    var group = service.group(t.getId(), 0, 12);
    assertEquals(List.of("Bồi bổ", "Giải nhiệt"), group.group().benefits());
    assertEquals("Trước 2010", group.historyStages().getFirst().period());
    var detail = service.product(x.getId());
    assertTrue(detail.product().ocop());
    assertEquals("Câu chuyện sản phẩm", detail.story());
    assertEquals(350_000L, detail.offers().getFirst().priceMaxVnd());
    assertEquals("LIMITED", detail.offers().getFirst().stockStatus());
    var content = service.placeContent(p.getId());
    assertEquals("0905123456", content.contact().phone());
    assertEquals("https://facebook.com/x", content.contact().socialLinks().get("facebook"));
    assertEquals(1, content.events().size());
    assertNull(content.events().getFirst().startsAt());
    assertEquals("Đầu tháng 6 hàng năm", content.events().getFirst().scheduleText());
  }

  private TourismEvent event(Poi p, String suffix) {
    var e = new TourismEvent();
    e.setPoi(p);
    e.setName("Sự kiện thử " + suffix);
    e.setSlug("event-" + suffix);
    e.setDescription("Mô tả");
    e.setOrganizer("Ban tổ chức");
    var now = java.time.Instant.now();
    e.setSchedule(now, now.plusSeconds(3600), false, "");
    e.setPublicationStatus(PublicationStatus.PUBLISHED);
    em.persist(e);
    return e;
  }

  @Test
  void productPageUsesBoundedQueriesAndHiddenManufacturerIsRejected() {
    String key = UUID.randomUUID().toString();
    var t = type(key);
    var p = place(key);
    for (int i = 0; i < 20; i++) product(key + "-" + i, t, p, PublicationStatus.PUBLISHED);
    em.flush();
    em.clear();
    var stats =
        em.getEntityManagerFactory().unwrap(org.hibernate.SessionFactory.class).getStatistics();
    stats.clear();
    assertEquals(20, service.search(key, t.getId(), null, 0, 20).items().size());
    assertTrue(
        stats.getPrepareStatementCount() <= 8, "Product page must batch image/certificate queries");
    var hidden = em.find(Poi.class, p.getId());
    hidden.setPublicationStatus(PublicationStatus.DRAFT);
    em.flush();
    em.clear();
    assertEquals(0, service.search(key, t.getId(), null, 0, 20).total());
    assertThrows(BusinessException.class, () -> service.placeContent(p.getId()));
  }
}
