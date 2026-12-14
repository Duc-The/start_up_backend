package ocop.vn.ocop_tourims_platform.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.service.DiscoveryService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/discovery")
public class DiscoveryController {
  private final DiscoveryService service;

  private <T> ResponseEntity<ApiResponse<T>> ok(T data, HttpServletRequest request) {
    return ResponseEntity.ok(
        ApiResponse.success(
            HttpStatus.OK, "Lấy nội dung khám phá thành công", data, request.getRequestURI()));
  }

  @GetMapping("/groups")
  public ResponseEntity<?> groups(
      @RequestParam(required = false) @Size(max = 200, message = "Từ khóa tối đa 200 ký tự")
          String keyword,
      HttpServletRequest request) {
    return ok(service.groups(keyword), request);
  }

  @GetMapping("/groups/{id}")
  public ResponseEntity<?> group(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") @Min(value = 0, message = "Trang không được nhỏ hơn 0")
          int page,
      @RequestParam(defaultValue = "20")
          @Min(value = 1, message = "Số bản ghi phải lớn hơn 0")
          @Max(value = 100, message = "Tối đa 100 bản ghi mỗi trang")
          int size,
      HttpServletRequest request) {
    return ok(service.group(id, page, size), request);
  }

  @GetMapping("/products")
  public ResponseEntity<?> products(
      @RequestParam(required = false) @Size(max = 200, message = "Từ khóa tối đa 200 ký tự")
          String keyword,
      @RequestParam(required = false) UUID typeId,
      @RequestParam(required = false) UUID poiId,
      @RequestParam(defaultValue = "0") @Min(value = 0, message = "Trang không được nhỏ hơn 0")
          int page,
      @RequestParam(defaultValue = "20")
          @Min(value = 1, message = "Số bản ghi phải lớn hơn 0")
          @Max(value = 100, message = "Tối đa 100 bản ghi mỗi trang")
          int size,
      HttpServletRequest request) {
    return ok(service.search(keyword, typeId, poiId, page, size), request);
  }

  @GetMapping("/products/{id}")
  public ResponseEntity<?> product(@PathVariable UUID id, HttpServletRequest request) {
    return ok(service.product(id), request);
  }

  @GetMapping("/places/{id}/content")
  public ResponseEntity<?> place(@PathVariable UUID id, HttpServletRequest request) {
    return ok(service.placeContent(id), request);
  }

  @GetMapping("/tours")
  public ResponseEntity<?> tours(HttpServletRequest request) {
    return ok(service.tours(), request);
  }
}
