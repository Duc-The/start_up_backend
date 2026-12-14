package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import ocop.vn.ocop_tourims_platform.entity.Certification;
import ocop.vn.ocop_tourims_platform.entity.Poi;
import ocop.vn.ocop_tourims_platform.entity.ProductListing;

/** What an import would do: one result per row, and the records to save for the valid rows. */
public final class DatasetPlan {
  public enum Action {
    CREATE,
    UPDATE,
    SKIP,
    ERROR
  }

  /** The kind of record a dataset code names; MEDIA/<code>/ folders are matched by it. */
  public enum Kind {
    POI,
    PRODUCT,
    PRODUCT_TYPE,
    EVENT
  }

  public record RowResult(
      String sheet,
      int row,
      String code,
      String label,
      Action action,
      boolean skip,
      boolean sample,
      List<String> errors,
      List<String> warnings) {}

  public record BusinessRec(
      String code,
      String name,
      String introduction,
      String representative,
      String phone,
      String email,
      String website,
      Map<String, String> socialLinks,
      String zalo,
      Short ocopRank,
      String featuredProducts,
      String dataSource) {}

  public record PoiRec(
      String code,
      String businessCode,
      String name,
      String address,
      String area,
      String category,
      Double lat,
      Double lng,
      String description,
      String industry,
      Long priceMinVnd,
      Long priceMaxVnd,
      Map<Poi.Day, List<Poi.OpeningInterval>> openingHours,
      String openingHoursNote,
      String phone,
      String email,
      String website,
      Map<String, String> socialLinks,
      Integer yearBuilt,
      String managingUnit,
      List<Poi.TicketPrice> ticketPrices,
      String dataSource,
      BigDecimal externalRating,
      Integer externalRatingCount,
      String externalRatingSource) {}

  public record Stage(String period, String description) {}

  public record TypeRec(
      String code,
      String name,
      String slug,
      String parentName,
      String summary,
      String introduction,
      List<String> benefits,
      List<Stage> stages) {}

  public record ProductRec(
      String code,
      String typeCode,
      String poiCode,
      String name,
      String category,
      String description,
      String story,
      boolean ocop,
      String label,
      boolean featured,
      boolean onSale) {}

  public record ListingRec(
      String productCode,
      String poiCode,
      long priceMinVnd,
      Long priceMaxVnd,
      ProductListing.StockStatus stockStatus) {}

  /** productCode for OCOP certificates, poiCode for the others. */
  public record CertRec(
      String productCode,
      String poiCode,
      Certification.Type type,
      Short ocopStars,
      String name,
      String number,
      LocalDate issuedOn,
      LocalDate expiresOn,
      Certification.Status status) {}

  public record Step(String heading, String body) {}

  public record StoryRec(
      String poiCode,
      String introduction,
      Integer foundedYear,
      String founder,
      String founderTitle,
      String founderStory,
      String experience,
      List<Step> steps) {}

  public record EventRec(
      String code,
      String poiCode,
      String name,
      String description,
      Instant startsAt,
      Instant endsAt,
      String scheduleText,
      String organizer,
      String location,
      Long ticketPriceVnd,
      String registrationUrl,
      String website,
      boolean recurring,
      String recurrence,
      boolean active) {}

  public final List<RowResult> rows = new ArrayList<>();
  public final List<BusinessRec> businesses = new ArrayList<>();
  public final List<PoiRec> pois = new ArrayList<>();
  public final List<TypeRec> types = new ArrayList<>();
  public final List<ProductRec> products = new ArrayList<>();
  public final List<ListingRec> listings = new ArrayList<>();
  public final List<CertRec> certifications = new ArrayList<>();
  public final List<StoryRec> stories = new ArrayList<>();
  public final List<EventRec> events = new ArrayList<>();
  /** Areas and POI categories that do not exist yet and will be created. */
  public final Set<String> newAreas = new LinkedHashSet<>();
  public final Set<String> newCategories = new LinkedHashSet<>();
  /** Every code the import will save, with its kind. */
  public final Map<String, Kind> codes = new LinkedHashMap<>();

  public boolean committable() {
    return rows.stream().noneMatch(r -> r.action() == Action.ERROR)
        && rows.stream().anyMatch(r -> r.action() == Action.CREATE || r.action() == Action.UPDATE);
  }
}
