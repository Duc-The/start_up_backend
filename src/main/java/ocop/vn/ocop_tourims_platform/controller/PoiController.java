package ocop.vn.ocop_tourims_platform.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.dto.request.PoiFilter;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.*;
import ocop.vn.ocop_tourims_platform.common.BusinessException;
import ocop.vn.ocop_tourims_platform.common.ErrorCode;
import ocop.vn.ocop_tourims_platform.dto.request.ReviewForm;
import ocop.vn.ocop_tourims_platform.service.HomeService;
import ocop.vn.ocop_tourims_platform.service.PoiReviewService;
import ocop.vn.ocop_tourims_platform.service.CustomerService;
import ocop.vn.ocop_tourims_platform.dto.request.CustomerRequest.ExperienceForm;
import ocop.vn.ocop_tourims_platform.dto.response.CustomerResponse;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/pois")
public class PoiController {
  private final HomeService service;
  private final PoiReviewService reviewService;
  private final CustomerService customer;

  /** "Đăng ký trải nghiệm OCOP" at this place; an account is optional. */
  @PostMapping("/{poiId}/experience-registrations")
  public ResponseEntity<ApiResponse<CustomerResponse.Registration>> register(
      @PathVariable UUID poiId,
      @Valid @RequestBody ExperienceForm form,
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.CREATED,
            "Đăng ký trải nghiệm thành công",
            customer.register(poiId, userId(jwt), form),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @GetMapping
  public ResponseEntity<ApiResponse<PageData<PoiCard>>> search(
      @Valid @ModelAttribute PoiFilter filter,
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Tìm kiếm địa điểm thành công",
            service.search(filter, userId(jwt)),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @GetMapping("/map")
  public ResponseEntity<ApiResponse<PageData<Marker>>> map(
      @Valid @ModelAttribute PoiFilter filter, HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Lấy ghim bản đồ thành công",
            service.map(filter),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @GetMapping("/{poiId}")
  public ResponseEntity<ApiResponse<Detail>> detail(
      @PathVariable UUID poiId, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Lấy địa điểm thành công",
            service.detail(poiId, userId(jwt)),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @GetMapping("/{poiId}/products")
  public ResponseEntity<ApiResponse<PageData<ProductCard>>> products(
      @PathVariable UUID poiId,
      @RequestParam(defaultValue = "0") @Min(value = 0, message = "Trang phải từ 0 trở lên")
          int page,
      @RequestParam(defaultValue = "20")
          @Min(value = 1, message = "Kích thước trang phải lớn hơn 0")
          @Max(value = 100, message = "Kích thước trang tối đa là 100")
          int size,
      HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Lấy sản phẩm thành công",
            service.products(poiId, page, size),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @GetMapping("/{poiId}/reviews")
  public ResponseEntity<ApiResponse<PageData<Review>>> reviews(
      @PathVariable UUID poiId,
      @RequestParam(defaultValue = "0") @Min(value = 0, message = "Trang phải từ 0 trở lên")
          int page,
      @RequestParam(defaultValue = "20")
          @Min(value = 1, message = "Kích thước trang phải lớn hơn 0")
          @Max(value = 100, message = "Kích thước trang tối đa là 100")
          int size,
      HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Lấy đánh giá thành công",
            service.reviews(poiId, page, size),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  /** The signed-in user's own review of this place; data is null when there is none. */
  @GetMapping("/{poiId}/reviews/me")
  public ResponseEntity<ApiResponse<MyReview>> myReview(
      @PathVariable UUID poiId, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Lấy đánh giá của bạn thành công",
            reviewService.mine(poiId, signedIn(jwt)),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  /** Creates or updates the signed-in user's review (1-5 stars and a comment). */
  @PutMapping("/{poiId}/reviews/me")
  public ResponseEntity<ApiResponse<MyReview>> saveReview(
      @PathVariable UUID poiId,
      @Valid @RequestBody ReviewForm form,
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request) {
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Đã lưu đánh giá",
            reviewService.save(poiId, signedIn(jwt), form),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  @DeleteMapping("/{poiId}/reviews/me")
  public ResponseEntity<ApiResponse<Void>> deleteReview(
      @PathVariable UUID poiId, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
    reviewService.delete(poiId, signedIn(jwt));
    var body =
        ApiResponse.<Void>success(
            HttpStatus.OK, "Đã xóa đánh giá", null, request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }

  private UUID signedIn(Jwt jwt) {
    if (jwt == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
    return UUID.fromString(jwt.getSubject());
  }

  private UUID userId(Jwt jwt) {
    return jwt == null ? null : UUID.fromString(jwt.getSubject());
  }
}
