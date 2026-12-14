package ocop.vn.ocop_tourims_platform.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ocop.vn.ocop_tourims_platform.entity.ExperienceRegistration;

public final class CustomerRequest {
  private CustomerRequest() {}

  private static final String PHONE = "^(\\+?84|0)[0-9]{8,10}$";

  /** "Đặt hàng ngay": cart lines and where to deliver; paid in cash on delivery. */
  public record OrderForm(
      @NotBlank(message = "Vui lòng nhập họ tên người nhận") @Size(max = 100) String recipientName,
      @NotBlank(message = "Vui lòng nhập số điện thoại")
          @Pattern(regexp = PHONE, message = "Số điện thoại chưa đúng, ví dụ 0905123456")
          String recipientPhone,
      @NotBlank(message = "Vui lòng nhập địa chỉ giao hàng") @Size(max = 300)
          String deliveryAddress,
      @NotEmpty(message = "Giỏ hàng đang trống") @Size(max = 50) List<@Valid OrderLine> items) {}

  public record OrderLine(
      @NotNull UUID listingId,
      @Min(value = 1, message = "Số lượng phải từ 1") @Max(value = 99, message = "Số lượng tối đa 99")
          int quantity) {}

  /** "Đăng ký trải nghiệm OCOP". */
  public record ExperienceForm(
      @NotBlank(message = "*Trường thông tin không được để trống.") @Size(max = 100)
          String fullName,
      @NotBlank(message = "*Trường thông tin không được để trống.")
          @Pattern(regexp = PHONE, message = "Số điện thoại chưa đúng, ví dụ 0905123456")
          String phone,
      @NotNull(message = "*Trường thông tin không được để trống.")
          @FutureOrPresent(message = "Chọn ngày trải nghiệm từ hôm nay trở đi")
          LocalDate visitDate,
      @NotBlank(message = "*Trường thông tin không được để trống.")
          @Pattern(regexp = "^([01][0-9]|2[0-3]):[0-5][0-9]$", message = "Giờ chưa đúng, ví dụ 09:30")
          String timeSlot,
      @Min(value = 1, message = "Số người tham gia phải từ 1")
          @Max(value = 500, message = "Số người tham gia tối đa 500")
          int participants,
      ExperienceRegistration.Audience audience,
      @Size(max = 1000, message = "Ghi chú tối đa 1.000 ký tự") String note) {}
}
