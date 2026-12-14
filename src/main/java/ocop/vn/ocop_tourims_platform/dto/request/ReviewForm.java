package ocop.vn.ocop_tourims_platform.dto.request;

import jakarta.validation.constraints.*;

/** A visitor's star rating (1-5) and optional comment for a place. */
public record ReviewForm(
    @NotNull(message = "Vui lòng chọn số sao")
        @Min(value = 1, message = "Số sao phải từ 1 đến 5")
        @Max(value = 5, message = "Số sao phải từ 1 đến 5")
        Integer rating,
    @Size(max = 1000, message = "Nhận xét tối đa 1.000 ký tự") String comment) {}
