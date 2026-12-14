package ocop.vn.ocop_tourims_platform.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CustomerResponse {
  private CustomerResponse() {}

  public record OrderLine(
      UUID listingId,
      UUID productId,
      String productName,
      String imageUrl,
      String placeName,
      int quantity,
      long unitPriceVnd,
      long lineTotalVnd) {}

  /** An order as its buyer sees it; status PENDING_PAYMENT, PAID, SHIPPED, COMPLETED, CANCELLED. */
  public record Order(
      UUID id,
      String code,
      String status,
      boolean cashOnDelivery,
      String recipientName,
      String recipientPhone,
      String deliveryAddress,
      long subtotalVnd,
      long shippingFeeVnd,
      long totalVnd,
      Instant createdAt,
      List<OrderLine> items) {}

  /** A product saved with the heart button. */
  public record FavoriteProduct(
      UUID id, String name, String imageUrl, UUID placeId, String placeName, Instant savedAt) {}

  public record Registration(
      UUID id,
      UUID placeId,
      String placeName,
      String fullName,
      String phone,
      LocalDate visitDate,
      String timeSlot,
      int participants,
      String audience,
      String note,
      String status,
      Instant createdAt) {}
}
