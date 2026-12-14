package ocop.vn.ocop_tourims_platform.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public final class TripResponse {
  private TripResponse() {}

  public record TicketPrice(String label, Long priceVnd) {}

  /**
   * lat/lng are null for a place without coordinates (listed, not drawn on the map). eventName is a
   * published event at the place that is on today, or null.
   */
  public record Stop(
      UUID id,
      String name,
      String address,
      String imageUrl,
      Double lat,
      Double lng,
      BigDecimal ratingAverage,
      int ratingCount,
      int visitMinutes,
      Map<?, ?> openingHours,
      List<TicketPrice> ticketPrices,
      String eventName) {}

  public record Day(int number, LocalDate date, List<Stop> stops) {}

  public record Plan(
      UUID id,
      String title,
      LocalDate startDate,
      LocalDate endDate,
      String travelGroup,
      long budget,
      List<String> interests,
      String notes,
      List<Day> days,
      List<String> warnings,
      // Set when the plan opens a published tour from the database; null for generated plans.
      UUID tourId,
      // The tour's own cover image (first image attached to the tour); null when none.
      String coverUrl) {}
}
