package ocop.vn.ocop_tourims_platform.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.*;

public final class ManagementRequest {
  private ManagementRequest() {}

  public record BusinessForm(
      @NotBlank(message = "Tên cơ sở không được trống") @Size(max = 255) String name,
      @NotNull String introduction,
      @NotNull String representative,
      @NotNull String phone,
      @NotNull @Email(message = "Email không hợp lệ") String email,
      @NotNull String website,
      @NotNull @Size(max = 10) Map<String, String> socialLinks,
      boolean active,
      Long version) {}

  public record PoiForm(
      @NotNull UUID businessId,
      @NotNull UUID areaId,
      @NotBlank(message = "Tên địa điểm không được trống") String name,
      @NotBlank(message = "Địa chỉ không được trống") String address,
      @DecimalMin("-90") @DecimalMax("90") Double lat,
      @DecimalMin("-180") @DecimalMax("180") Double lng,
      @NotNull Map<Poi.Day, List<Poi.OpeningInterval>> openingHours,
      @NotNull @Size(max = 50) Set<UUID> categoryIds,
      @NotNull @Size(max = 50) Set<UUID> activityIds,
      @NotNull @Size(max = 50) Set<UUID> amenityIds,
      /** Ticket lines shown to visitors ("Người lớn" 50000); null keeps the current list. */
      @Size(max = 20) List<@Valid TicketPriceForm> ticketPrices,
      Long version) {}

  /** priceVnd null means the line has no amount (e.g. "Liên hệ"); 0 means free. */
  public record TicketPriceForm(
      @NotBlank(message = "Tên loại vé không được trống") @Size(max = 100) String label,
      @Min(value = 0, message = "Giá vé không được âm") Long priceVnd) {}

  /**
   * label: "Nhãn nổi bật", e.g. "Sản phẩm chủ đạo"; featured: shown under "Sản phẩm nổi bật" of
   * the place story; story: "Câu chuyện sản phẩm". null keeps the current value.
   */
  public record ProductForm(
      @NotNull UUID manufacturerPoiId,
      @NotNull UUID productTypeId,
      @NotBlank(message = "Tên sản phẩm không được trống") String name,
      @NotBlank(message = "Mô tả sản phẩm không được trống") String description,
      @Size(max = 100, message = "Nhãn nổi bật tối đa 100 ký tự") String label,
      Boolean featured,
      @Size(max = 5000, message = "Câu chuyện sản phẩm tối đa 5000 ký tự") String story,
      Long version) {
    public ProductForm(
        UUID manufacturerPoiId, UUID productTypeId, String name, String description, Long version) {
      this(manufacturerPoiId, productTypeId, name, description, null, null, null, version);
    }
  }

  public record ListingForm(
      @NotNull UUID poiId,
      @NotNull UUID productId,
      @Positive(message = "Giá phải lớn hơn 0") long priceVnd,
      /** "Giá cao nhất" of a price range (e.g. by size); null for a single price. */
      @Positive(message = "Giá cao nhất phải lớn hơn 0") Long priceMaxVnd,
      @Min(value = 0, message = "Tồn kho không được âm") Integer stockQuantity,
      boolean active) {
    public ListingForm(
        UUID poiId, UUID productId, long priceVnd, Integer stockQuantity, boolean active) {
      this(poiId, productId, priceVnd, null, stockQuantity, active);
    }
  }

  public record CertificateForm(
      UUID productId,
      UUID poiId,
      @NotNull Certification.Type type,
      @Min(3) @Max(5) Short ocopStars,
      @NotBlank String name,
      @NotBlank String certificateNumber,
      @NotBlank String issuingAuthority,
      @NotNull LocalDate issuedOn,
      LocalDate expiresOn,
      Long version) {}

  /** One production step of a story: heading is the step itself, body an optional detail. */
  public record Section(
      @NotBlank(message = "Bước quy trình cần có nội dung") String heading,
      @NotNull String body,
      @NotNull @Size(max = 20) List<UUID> mediaIds) {}

  public record StoryForm(
      @NotNull UUID poiId,
      @NotBlank String name,
      @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Slug không hợp lệ")
          String slug,
      @NotBlank String introduction,
      @NotNull String founder,
      @Min(1) @Max(2100) Integer foundedYear,
      // The order here is the order of the fields in the Admin form.
      @Size(max = 300) String founderTitle,
      @Size(max = 5000) String founderStory,
      @NotNull @Size(max = 100) List<@Valid Section> sections,
      @Size(max = 300) String experienceName,
      @Size(max = 5000) String experience,
      Long version) {
    /** Founder and experience fields left out (null) keep their current value. */
    public StoryForm(
        UUID poiId,
        String name,
        String slug,
        String introduction,
        String founder,
        Integer foundedYear,
        List<Section> sections,
        Long version) {
      this(
          poiId, name, slug, introduction, founder, foundedYear, null, null, sections, null, null,
          version);
    }
  }

  public record EventForm(
      @NotNull UUID poiId,
      @NotBlank String name,
      @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Slug không hợp lệ")
          String slug,
      @NotBlank String description,
      @NotNull Instant startsAt,
      @NotNull Instant endsAt,
      @NotBlank String organizer,
      @NotNull String registrationUrl,
      @NotNull String recurrence,
      Long version) {}

  /** featured: shown under "Trending Tour"; null keeps the current value. */
  public record TourForm(
      @NotNull UUID businessId,
      @NotBlank String name,
      @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Slug không hợp lệ")
          String slug,
      @NotBlank String description,
      Boolean featured,
      Long version) {}

  public record StopForm(@NotNull UUID poiId, @Min(0) int visitDurationMinutes) {}

  public record StopsForm(
      @NotNull @Size(min = 1, max = 100) List<@Valid StopForm> stops, @NotNull Long version) {}

  public record RouteForm(
      @NotNull UUID fromStopId,
      @NotNull UUID toStopId,
      @NotNull TourRouteSegment.TravelMode travelMode,
      @NotNull @Size(min = 2, max = 10000) List<TourRouteSegment.Coordinate> pathCoordinates,
      @Min(0) int distanceMeters,
      @Min(0) int durationSeconds,
      @NotNull Long version) {}

  public record ReviewDecision(
      @NotBlank(message = "Lý do không được trống") String reason, @NotNull Long version) {}

  public record Version(@NotNull Long version) {}

  public record CatalogForm(
      @NotBlank String name,
      String code,
      String slug,
      String iconUrl,
      @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Mã màu không hợp lệ") String colorHex,
      UUID parentId,
      @Min(0) int sortOrder,
      boolean active,
      @Size(max = 10000, message = "Giới thiệu tối đa 10.000 ký tự") String introduction,
      @Size(max = 20000, message = "Lịch sử tối đa 20.000 ký tự") String history,
      @Size(max = 20000, message = "Quy trình tối đa 20.000 ký tự") String productionProcess) {
    public CatalogForm(
        String name,
        String code,
        String slug,
        String iconUrl,
        String colorHex,
        UUID parentId,
        int sortOrder,
        boolean active) {
      this(name, code, slug, iconUrl, colorHex, parentId, sortOrder, active, null, null, null);
    }

    public CatalogForm {
      code = ocop.vn.ocop_tourims_platform.common.CatalogCodes.normalize(code);
    }
  }

  public record Roles(
      @NotEmpty @Size(max = 3)
          Set<@Pattern(regexp = "CUSTOMER|PARTNER|ADMIN", message = "Vai trò không hợp lệ") String>
              roles) {}

  public record UserStatus(@NotNull User.Status status) {}

  public record OrderStatus(@NotNull Order.Status status) {}

  public record Moderation(@NotNull ReviewStatus status, @NotBlank String reason) {}

  /**
   * businessId null: an Admin-owned asset, for content that belongs to no business (e.g. tourism
   * places imported from the dataset). Only an Admin may upload one.
   */
  public record Upload(
      UUID businessId,
      @NotNull @Pattern(regexp = "image|video", message = "Chỉ hỗ trợ ảnh hoặc video")
          String resourceType,
      @NotNull @Size(max = 500) String altText) {}

  /**
   * roles: optional, one per media id: what the file is for at the target (for a story: business,
   * founder, process or tour). Left out, each file keeps the role it already had there.
   */
  public record MediaAttachment(
      @NotNull @Size(max = 50) List<@NotNull UUID> mediaIds,
      @NotNull Long version,
      @Size(max = 50)
          List<
                  @NotNull @Pattern(regexp = "^[a-z0-9-]{0,30}$", message = "Vai trò ảnh không hợp lệ")
                  String>
              roles) {
    public MediaAttachment(List<UUID> mediaIds, Long version) {
      this(mediaIds, version, null);
    }
  }

  public record Fulfillment(@NotNull OrderItem.FulfillmentStatus status) {}

  public record AltText(@NotNull @Size(max = 500) String altText) {}
}
