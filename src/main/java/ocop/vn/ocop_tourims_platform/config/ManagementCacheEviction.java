package ocop.vn.ocop_tourims_platform.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.service.HomeCache;
import ocop.vn.ocop_tourims_platform.service.PublicCaches;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Empties the public caches after every successful write to the management API: create, edit,
 * delete (archive), publication workflow, media and the Excel and DATASET imports.
 *
 * <p>It runs once the controller has returned, so the service transaction has already
 * committed. Services also evict through {@code ManagementChanges} after their commit; this
 * covers any write path that does not record a change, including ones added later.
 */
@Configuration
@RequiredArgsConstructor
public class ManagementCacheEviction implements WebMvcConfigurer, HandlerInterceptor {
  private final PublicCaches publicCaches;
  private final HomeCache homeCache;

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(this).addPathPatterns("/api/v1/management/**");
  }

  @Override
  public void afterCompletion(
      HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
    String method = request.getMethod();
    boolean write =
        !HttpMethod.GET.matches(method)
            && !HttpMethod.HEAD.matches(method)
            && !HttpMethod.OPTIONS.matches(method);
    if (write && ex == null && response.getStatus() < 400) {
      publicCaches.evictAll();
      homeCache.invalidate();
    }
  }
}
