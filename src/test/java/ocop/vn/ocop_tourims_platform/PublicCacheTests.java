package ocop.vn.ocop_tourims_platform;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import ocop.vn.ocop_tourims_platform.config.ManagementCacheEviction;
import ocop.vn.ocop_tourims_platform.dto.request.PoiFilter;
import ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse;
import ocop.vn.ocop_tourims_platform.service.DiscoveryService;
import ocop.vn.ocop_tourims_platform.service.HomeService;
import ocop.vn.ocop_tourims_platform.service.PublicCaches;
import ocop.vn.ocop_tourims_platform.service.management.ManagementChanges;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@SpringBootTest(properties = "spring.cache.type=redis")
class PublicCacheTests {
  @Autowired CacheManager caches;
  @Autowired PublicCaches publicCaches;
  @Autowired DiscoveryService discovery;
  @Autowired HomeService home;
  @Autowired ManagementCacheEviction eviction;
  @Autowired ManagementChanges changes;

  final PoiFilter filter =
      new PoiFilter(
          "cache-test-" + UUID.randomUUID(), null, null, null, null, null, null, null, null, null,
          null, null, null, null, null, 0, 20);

  @BeforeEach
  @AfterEach
  void empty() {
    publicCaches.evictAll();
  }

  @Test
  void usesRedis() {
    assertInstanceOf(RedisCacheManager.class, caches);
  }

  @Test
  void publicReadsAreStoredAsTypedJsonAndReadBack() {
    var tours = discovery.tours();
    var markers = home.map(filter);

    var cachedTours = caches.getCache(PublicCaches.TOURS).get("all");
    var cachedMarkers = caches.getCache(PublicCaches.POI_MAP).get(filter.toString());
    assertNotNull(cachedTours, "danh sách tour phải được lưu cache");
    assertNotNull(cachedMarkers, "marker bản đồ phải được lưu cache");
    // Values come back from Redis as the DTO types, not as maps.
    assertEquals(tours, cachedTours.get());
    assertInstanceOf(HomeResponse.PageData.class, cachedMarkers.get());
    assertEquals(markers, cachedMarkers.get());
    assertEquals(tours, discovery.tours());
  }

  @Test
  void signedInSearchIsNotShared() {
    home.search(filter, UUID.randomUUID());
    assertNull(caches.getCache(PublicCaches.POI_SEARCH).get(filter.toString()));
    home.search(filter, null);
    assertNotNull(caches.getCache(PublicCaches.POI_SEARCH).get(filter.toString()));
  }

  @Test
  void managementWritesEmptyTheCaches() throws Exception {
    discovery.tours();
    eviction.afterCompletion(
        request("GET"), new MockHttpServletResponse(), new Object(), null);
    assertNotNull(caches.getCache(PublicCaches.TOURS).get("all"), "đọc dữ liệu không xóa cache");

    var failed = new MockHttpServletResponse();
    failed.setStatus(409);
    eviction.afterCompletion(request("PATCH"), failed, new Object(), null);
    assertNotNull(caches.getCache(PublicCaches.TOURS).get("all"), "lệnh lỗi không xóa cache");

    eviction.afterCompletion(request("POST"), new MockHttpServletResponse(), new Object(), null);
    assertNull(caches.getCache(PublicCaches.TOURS).get("all"));

    discovery.groups(null);
    changes.changed(new ManagementChanges.Changed());
    assertNull(caches.getCache(PublicCaches.PRODUCT_GROUPS).get(""));
  }

  @Test
  void productTypeCacheHoldsTheDto() {
    List<DiscoveryResponse.Group> groups = discovery.groups(null);
    assertEquals(groups, caches.getCache(PublicCaches.PRODUCT_GROUPS).get("").get());
  }

  private static MockHttpServletRequest request(String method) {
    return new MockHttpServletRequest(method, "/api/v1/management/products");
  }
}
