package ocop.vn.ocop_tourims_platform.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.dto.response.PlaceSearchResponse;
import ocop.vn.ocop_tourims_platform.service.PlaceSearchService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/search/places")
public class PlaceSearchController {
  private final PlaceSearchService service;

  @GetMapping
  public ResponseEntity<ApiResponse<PlaceSearchResponse>> search(
      @RequestParam
          @NotBlank(message = "Cần nhập địa chỉ cần tìm")
          @Size(max = 200, message = "Từ khóa tối đa 200 ký tự")
          String keyword,
      @RequestParam(required = false)
          @DecimalMin(value = "-90", message = "Vĩ độ không hợp lệ")
          @DecimalMax(value = "90", message = "Vĩ độ không hợp lệ")
          Double lat,
      @RequestParam(required = false)
          @DecimalMin(value = "-180", message = "Kinh độ không hợp lệ")
          @DecimalMax(value = "180", message = "Kinh độ không hợp lệ")
          Double lng,
      @RequestParam(defaultValue = "8")
          @Min(value = 1, message = "Giới hạn phải lớn hơn 0")
          @Max(value = 20, message = "Tối đa 20 kết quả")
          int limit,
      HttpServletRequest request) {
    if ((lat == null) != (lng == null))
      throw new ocop.vn.ocop_tourims_platform.common.BusinessException(
          ocop.vn.ocop_tourims_platform.common.ErrorCode.VALIDATION_FAILED);
    var body =
        ApiResponse.success(
            HttpStatus.OK,
            "Tìm địa chỉ thành công",
            service.search(keyword, lat, lng, limit),
            request.getRequestURI());
    return ResponseEntity.status(body.status()).body(body);
  }
}
