package ocop.vn.ocop_tourims_platform.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;

/**
 * Names of the Redis caches behind the public read APIs, and the one place that empties them.
 *
 * <p>{@link #evictAll()} runs after every successful management write (create, edit, workflow,
 * archive, media, Excel and DATASET imports): from {@code ManagementCacheEviction} once the HTTP
 * call has returned, and from {@code ManagementChanges} once its transaction has committed.
 * Evicting only after the commit means a concurrent read cannot put the old data back.
 */
@Slf4j
@Component
public class PublicCaches {
  public static final String POI_SEARCH = "public:poi-search";
  public static final String POI_MAP = "public:poi-map";
  public static final String POI_PRODUCTS = "public:poi-products";
  public static final String PRODUCT_GROUPS = "public:product-groups";
  public static final String PRODUCT_GROUP = "public:product-group";
  public static final String PRODUCT_SEARCH = "public:product-search";
  public static final String PRODUCT_DETAIL = "public:product-detail";
  public static final String PLACE_CONTENT = "public:place-content";
  public static final String TOURS = "public:tours";

  @CacheEvict(
      cacheNames = {
        POI_SEARCH,
        POI_MAP,
        POI_PRODUCTS,
        PRODUCT_GROUPS,
        PRODUCT_GROUP,
        PRODUCT_SEARCH,
        PRODUCT_DETAIL,
        PLACE_CONTENT,
        TOURS
      },
      allEntries = true,
      // Spring then calls Cache.invalidate(), which removes the entries before returning;
      // the default Cache.clear() may run later and let a following read see old data.
      beforeInvocation = true)
  public void evictAll() {
    log.debug("Đã xóa cache dữ liệu công khai sau khi nội dung thay đổi");
  }
}
