package ocop.vn.ocop_tourims_platform.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.dto.request.TripRequest;
import ocop.vn.ocop_tourims_platform.dto.response.TripResponse.*;
import ocop.vn.ocop_tourims_platform.service.TripService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/trips")
public class TripController {
  private final TripService service;

  /** Opens a published tour as a one-day plan that the map can draw and the user can edit. */
  @GetMapping("/tours/{id}")
  public ResponseEntity<ApiResponse<Plan>> tour(@PathVariable UUID id, HttpServletRequest r) {
    return ResponseEntity.ok(
        ApiResponse.success(
            HttpStatus.OK, "Lấy lịch trình tour thành công", service.tour(id), r.getRequestURI()));
  }

  /** Current details of the places in a saved plan (at most 50 ids), for the plan page. */
  @GetMapping("/stops")
  public ResponseEntity<ApiResponse<java.util.List<Stop>>> stops(
      @RequestParam java.util.List<UUID> ids, HttpServletRequest r) {
    if (ids.size() > 50)
      throw new IllegalArgumentException("Mỗi lần chỉ lấy tối đa 50 địa điểm");
    return ResponseEntity.ok(
        ApiResponse.success(
            HttpStatus.OK, "Lấy thông tin điểm dừng thành công", service.stops(ids), r.getRequestURI()));
  }

  @PostMapping("/generate")
  public ResponseEntity<ApiResponse<Plan>> generate(
      @Valid @RequestBody TripRequest body, HttpServletRequest r) {
    return ResponseEntity.ok(
        ApiResponse.success(
            HttpStatus.OK, "Tạo lịch trình thành công", service.generate(body), r.getRequestURI()));
  }
}
