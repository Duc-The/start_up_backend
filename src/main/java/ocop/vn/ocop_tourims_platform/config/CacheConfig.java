package ocop.vn.ocop_tourims_platform.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import ocop.vn.ocop_tourims_platform.dto.response.DiscoveryResponse;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse;
import ocop.vn.ocop_tourims_platform.service.PublicCaches;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.type.TypeFactory;

/**
 * Redis cache for the public read APIs (map, discovery, product and story pages).
 *
 * <p>Each cache stores one known DTO type as plain JSON with the application's Jackson 3 mapper,
 * which handles java.time values natively. Typed serializers avoid the polymorphic "@class" type
 * information of the generic serializer: records are final and would otherwise come back as
 * maps, and no class name read from Redis is ever instantiated.
 *
 * <p>Every management write empties these caches (see {@link PublicCaches}), so the TTL only
 * bounds how long an entry lives when nothing changes.
 */
@Slf4j
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

  @Bean
  RedisCacheManagerBuilderCustomizer publicCacheConfigurations(
      RedisConnectionFactory connections,
      ObjectMapper mapper,
      @Value("${app.cache.ttl:20m}") Duration ttl) {
    TypeFactory types = mapper.getTypeFactory();
    Map<String, JavaType> values =
        Map.of(
            PublicCaches.POI_SEARCH, page(types, HomeResponse.PoiCard.class),
            PublicCaches.POI_MAP, page(types, HomeResponse.Marker.class),
            PublicCaches.POI_PRODUCTS, page(types, HomeResponse.ProductCard.class),
            PublicCaches.PRODUCT_GROUPS, list(types, DiscoveryResponse.Group.class),
            PublicCaches.PRODUCT_GROUP, types.constructType(DiscoveryResponse.GroupDetail.class),
            PublicCaches.PRODUCT_SEARCH, page(types, DiscoveryResponse.Product.class),
            PublicCaches.PRODUCT_DETAIL, types.constructType(DiscoveryResponse.ProductDetail.class),
            PublicCaches.PLACE_CONTENT, types.constructType(DiscoveryResponse.PlaceContent.class),
            PublicCaches.TOURS, list(types, DiscoveryResponse.TourView.class));
    return builder -> {
      // SCAN instead of KEYS when a cache is cleared, so eviction never blocks Redis.
      builder.cacheWriter(
          RedisCacheWriter.nonLockingRedisCacheWriter(connections, BatchStrategies.scan(500)));
      values.forEach(
          (name, type) ->
              builder.withCacheConfiguration(
                  name,
                  RedisCacheConfiguration.defaultCacheConfig()
                      .entryTtl(ttl)
                      .prefixCacheNameWith("ocop:cache:")
                      .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()))
                      .serializeValuesWith(
                          SerializationPair.fromSerializer(
                              new JacksonJsonRedisSerializer<>(mapper, type)))));
    };
  }

  private static JavaType page(TypeFactory types, Class<?> item) {
    return types.constructParametricType(HomeResponse.PageData.class, item);
  }

  private static JavaType list(TypeFactory types, Class<?> item) {
    return types.constructCollectionType(List.class, item);
  }

  /** Redis being down or holding an unreadable entry must not break a page: read from Postgres. */
  @Override
  public CacheErrorHandler errorHandler() {
    return new CacheErrorHandler() {
      @Override
      public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
        log.warn("Không đọc được cache {}, lấy dữ liệu gốc: {}", cache.getName(), e.getMessage());
      }

      @Override
      public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
        log.warn("Không ghi được cache {}: {}", cache.getName(), e.getMessage());
      }

      @Override
      public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
        log.warn("Không xóa được một mục cache {}: {}", cache.getName(), e.getMessage());
      }

      @Override
      public void handleCacheClearError(RuntimeException e, Cache cache) {
        log.error("Không xóa được cache {}, dữ liệu cũ có thể còn tới khi hết TTL", cache.getName(), e);
      }
    };
  }
}
