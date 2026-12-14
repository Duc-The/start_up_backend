package ocop.vn.ocop_tourims_platform.dto.request;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

public record TripRequest(
    @NotBlank(message = "Bạn chưa nhập điểm đến")
        @Size(max = 100, message = "Điểm đến tối đa 100 ký tự")
        String destination,
    @NotNull(message = "Bạn chưa chọn ngày bắt đầu") LocalDate startDate,
    @NotNull(message = "Bạn chưa chọn ngày kết thúc") LocalDate endDate,
    @NotBlank(message = "Bạn chưa chọn nhóm du lịch")
        @Pattern(regexp = "SOLO|COUPLE|FRIENDS|FAMILY", message = "Nhóm du lịch không hợp lệ")
        String travelGroup,
    @NotNull(message = "Bạn chưa nhập ngân sách")
        @Min(value = 0, message = "Ngân sách không được âm")
        @Max(value = 100000000, message = "Ngân sách tối đa 100 triệu đồng")
        Long budget,
    @NotNull(message = "Danh sách nhu cầu không hợp lệ")
        @Size(max = 4, message = "Chọn tối đa 4 nhu cầu")
        List<
                @NotNull(message = "Nhu cầu không được để trống")
                @Pattern(
                    regexp = "MEAL|HOTEL|SHOPPING|EXPERIENCE",
                    message = "Nhu cầu không hợp lệ")
                String>
            interests,
    @Size(max = 2000, message = "Ghi chú tối đa 2000 ký tự") String notes) {}
