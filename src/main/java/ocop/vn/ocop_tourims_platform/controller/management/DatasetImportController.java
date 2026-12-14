package ocop.vn.ocop_tourims_platform.controller.management;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.ApiResponse;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.PageData;
import ocop.vn.ocop_tourims_platform.service.management.DatasetImportService;
import ocop.vn.ocop_tourims_platform.service.management.DatasetImportService.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Bulk import of DATASET.xlsx and its MEDIA folder (Admin only). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/management/dataset-imports")
public class DatasetImportController {
  private final DatasetImportService service;

  @GetMapping
  public ResponseEntity<ApiResponse<PageData<Summary>>> history(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      HttpServletRequest r) {
    return ok(service.history(page, size), r);
  }

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<ApiResponse<View>> upload(
      @RequestPart MultipartFile file, HttpServletRequest r) {
    var body =
        ApiResponse.success(
            HttpStatus.CREATED, "Đã đọc file, hãy kiểm tra bản xem trước", service.upload(file), r.getRequestURI());
    return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(body);
  }

  @GetMapping("/{id}")
  public ResponseEntity<ApiResponse<View>> get(@PathVariable UUID id, HttpServletRequest r) {
    return ok(service.get(id), r);
  }

  @PatchMapping("/{id}/rows")
  public ResponseEntity<ApiResponse<View>> edit(
      @PathVariable UUID id, @Valid @RequestBody EditForm f, HttpServletRequest r) {
    return ok(service.edit(id, f), r);
  }

  @PutMapping("/{id}/media")
  public ResponseEntity<ApiResponse<View>> media(
      @PathVariable UUID id, @Valid @RequestBody MediaForm f, HttpServletRequest r) {
    return ok(service.declareMedia(id, f), r);
  }

  @PostMapping("/{id}/media/upload")
  public ResponseEntity<ApiResponse<UploadStart>> startUpload(
      @PathVariable UUID id, @Valid @RequestBody MediaRef f, HttpServletRequest r) {
    return ok(service.startUpload(id, f), r);
  }

  @PostMapping("/{id}/media/complete")
  public ResponseEntity<ApiResponse<MediaView>> completeUpload(
      @PathVariable UUID id, @Valid @RequestBody MediaRef f, HttpServletRequest r) {
    return ok(service.completeUpload(id, f), r);
  }

  @PostMapping("/{id}/commit")
  public ResponseEntity<ApiResponse<View>> commit(
      @PathVariable UUID id, @Valid @RequestBody CommitForm f, HttpServletRequest r) {
    return ok(service.commit(id, f), r);
  }

  private <T> ResponseEntity<ApiResponse<T>> ok(T data, HttpServletRequest r) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(ApiResponse.success(HttpStatus.OK, "Xử lý yêu cầu thành công", data, r.getRequestURI()));
  }
}
