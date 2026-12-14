package ocop.vn.ocop_tourims_platform.controller.management;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.dto.response.CustomerResponse.Registration;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.PageData;
import ocop.vn.ocop_tourims_platform.entity.ExperienceRegistration;
import ocop.vn.ocop_tourims_platform.service.management.ExperienceManagementService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/management/experience-registrations")
public class ExperienceManagementController {
  private final ExperienceManagementService service;

  public record StatusForm(@NotNull ExperienceRegistration.Status status) {}

  @GetMapping
  public ResponseEntity<ApiResponse<PageData<Registration>>> list(
      @RequestParam(required = false) ExperienceRegistration.Status status,
      @RequestParam(required = false) String keyword,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      HttpServletRequest r) {
    return ok(service.list(status, keyword, page, size), r);
  }

  @PatchMapping("/{id}/status")
  public ResponseEntity<ApiResponse<Registration>> status(
      @PathVariable UUID id,
      @RequestBody @jakarta.validation.Valid StatusForm form,
      HttpServletRequest r) {
    return ok(service.status(id, form.status()), r);
  }

  private <T> ResponseEntity<ApiResponse<T>> ok(T data, HttpServletRequest r) {
    var body =
        ApiResponse.success(HttpStatus.OK, "Xử lý yêu cầu thành công", data, r.getRequestURI());
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }
}
