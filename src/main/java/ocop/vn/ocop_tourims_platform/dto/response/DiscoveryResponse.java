package ocop.vn.ocop_tourims_platform.dto.response;

import java.time.Instant;
import java.util.*;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.*;

public final class DiscoveryResponse {
  private DiscoveryResponse() {}

  public record Group(
      UUID id,
      String name,
      String imageUrl,
      String introduction,
      long productCount,
      long producerCount,
      UUID parentId,
      String summary,
      List<String> benefits) {}

  public record GroupDetail(
      Group group,
      String history,
      String productionProcess,
      List<Group> children,
      PageData<Product> products,
      List<HistoryStage> historyStages) {}

  public record HistoryStage(String period, String description, List<Media> media) {}

  public record Place(UUID id, String name, String address, Double lat, Double lng) {}

  public record Product(
      UUID id,
      String name,
      String description,
      UUID groupId,
      String groupName,
      String imageUrl,
      Place manufacturer,
      Long priceFrom,
      Short ocopStars,
      String category,
      boolean ocop,
      String label,
      boolean featured,
      boolean onSale) {}

  /** stockStatus is IN_STOCK, LIMITED, OUT_OF_STOCK or null when not stated. */
  public record Offer(
      UUID listingId,
      Place place,
      long priceVnd,
      Long priceMaxVnd,
      Integer stockQuantity,
      String stockStatus) {}

  public record ProductDetail(
      Product product,
      List<String> images,
      List<Certificate> certifications,
      List<Offer> offers,
      String story) {}

  public record Contact(
      String introduction,
      String phone,
      String website,
      String email,
      String zalo,
      Map<String, String> socialLinks) {}

  public record StoryView(
      UUID id,
      String name,
      String introduction,
      String founder,
      Integer foundedYear,
      String founderTitle,
      String founderStory,
      String experience,
      String experienceName,
      List<StorySection> sections,
      List<StoryMedia> media) {}

  /**
   * A story file with its role: business (introduction), founder, process, tour (experience),
   * logo, step-N, or empty when not set.
   */
  public record StoryMedia(UUID id, String type, String url, int sortOrder, String role) {}

  /** A product the place shows under "Sản phẩm nổi bật"; label e.g. "Sản phẩm chủ đạo". */
  public record FeaturedProduct(
      UUID id, String name, String imageUrl, String label, String story, String description) {}

  public record StorySection(String heading, String body, List<Media> media) {}

  public record Event(
      UUID id,
      String name,
      String description,
      Instant startsAt,
      Instant endsAt,
      String organizer,
      String registrationUrl,
      List<Media> media,
      String scheduleText,
      String location,
      Long ticketPriceVnd,
      String website,
      boolean recurring,
      String recurrence) {}

  public record PlaceContent(
      Contact contact,
      List<StoryView> stories,
      List<Event> events,
      List<Certificate> certifications,
      List<Media> reels,
      List<FeaturedProduct> featuredProducts) {}

  public record Stop(int order, int visitMinutes, Place place) {}

  /** featured: picked by an admin for "Trending Tour". */
  public record TourView(
      UUID id,
      String name,
      String description,
      boolean featured,
      List<Stop> stops,
      List<Media> media) {}
}
