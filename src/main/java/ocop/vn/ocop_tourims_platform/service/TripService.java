package ocop.vn.ocop_tourims_platform.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.request.TripRequest;
import ocop.vn.ocop_tourims_platform.dto.response.TripResponse.*;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TripService {
  private final TripPoiRepository tripPois;
  private final PoiRepository pois;
  private final DiscoveryContentRepository content;

  private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  /**
   * Visiting time that fits in one tour day. A tour longer than this is a multi-day tour and opens
   * as several days; the tour page groups tours with the same rule.
   */
  public static final int DAY_MINUTES = 480;

  private static final int MAX_DAYS = 7;

  private List<Poi> candidates() {
    var all = tripPois.candidates(PublicationStatus.PUBLISHED, PageRequest.of(0, 300));
    var ids = all.stream().map(Poi::getId).toList();
    if (!ids.isEmpty()) {
      pois.loadCategories(ids);
      pois.loadMedia(ids);
    }
    return all.stream()
        .filter(TripService::located)
        .toList();
  }

  private String image(Poi p) {
    return p.getMedia().stream()
        .filter(m -> m.getMediaType() == PoiMedia.Type.IMAGE)
        .map(PoiMedia::getMediaUrl)
        .findFirst()
        .orElse(null);
  }

  private static boolean located(Poi p) {
    var g = p.getGeometry();
    return g != null
        && Double.isFinite(g.getLatitude())
        && Double.isFinite(g.getLongitude())
        && Math.abs(g.getLatitude()) <= 90
        && Math.abs(g.getLongitude()) <= 180;
  }

  /** The first event that is on today at each place. */
  private Map<UUID, String> eventsToday(Collection<UUID> ids) {
    var names = new HashMap<UUID, String>();
    for (var e : content.eventsToday(ids)) names.putIfAbsent(e.getPoi().getId(), e.getName());
    return names;
  }

  private Stop stop(Poi p, int minutes, Map<UUID, String> events) {
    boolean located = located(p);
    return new Stop(
        p.getId(),
        p.getName(),
        p.getAddress(),
        image(p),
        located ? p.getGeometry().getLatitude() : null,
        located ? p.getGeometry().getLongitude() : null,
        p.getRatingAverage(),
        p.getRatingCount(),
        minutes,
        p.getOpeningHours(),
        p.getTicketPrices().stream().map(t -> new TicketPrice(t.label(), t.priceVnd())).toList(),
        events.get(p.getId()));
  }

  /**
   * A published tour from the database as a one-day plan, stops in tour order. Hidden tours, and
   * tours without any public stop, are not found; stops whose place is hidden are skipped, as on the
   * tour page.
   */
  public Plan tour(UUID id) {
    var tour =
        content.tours().stream()
            .filter(t -> t.getId().equals(id))
            .findFirst()
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    // Hidden places are skipped, as on the tour page; a tour with no public stop is not found.
    var links = content.stops(List.of(id)).stream().filter(s -> visible(s.getPoi())).toList();
    if (links.isEmpty()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    var ids = links.stream().map(s -> s.getPoi().getId()).toList();
    if (!ids.isEmpty()) pois.loadMedia(ids);
    var warnings = new ArrayList<String>();
    warnings.add(
        "Lịch trình theo tour \"" + tour.getName() + "\". Bạn có thể đổi thứ tự, xóa hoặc thêm điểm"
            + " trước khi đi.");
    // Stops without coordinates stay in the list; only the map and the route skip them.
    var events = eventsToday(ids);
    var stops = new ArrayList<Stop>();
    for (var link : links) {
      Poi p = link.getPoi();
      if (!located(p))
        warnings.add("\"" + p.getName() + "\" chưa có tọa độ nên chưa hiện trên bản đồ.");
      stops.add(stop(p, link.getVisitDurationMinutes(), events));
    }
    if (stops.isEmpty()) warnings.add("Tour này chưa có điểm dừng nào.");
    // Fill each day up to DAY_MINUTES of visits, keeping tour order; the last day takes the rest.
    var perDay = new ArrayList<List<Stop>>();
    perDay.add(new ArrayList<>());
    int used = 0;
    for (var s : stops) {
      var current = perDay.getLast();
      if (!current.isEmpty() && used + s.visitMinutes() > DAY_MINUTES && perDay.size() < MAX_DAYS) {
        perDay.add(new ArrayList<>());
        used = 0;
      }
      perDay.getLast().add(s);
      used += s.visitMinutes();
    }
    LocalDate today = LocalDate.now(ZONE);
    var days = new ArrayList<Day>();
    for (int i = 0; i < perDay.size(); i++)
      days.add(new Day(i + 1, today.plusDays(i), List.copyOf(perDay.get(i))));
    return new Plan(
        UUID.randomUUID(),
        tour.getName(),
        today,
        today.plusDays(days.size() - 1),
        null,
        0,
        List.of(),
        "",
        days,
        warnings,
        tour.getId(),
        content.media(List.of(tour.getId())).stream()
            .filter(l -> !"video".equals(l.getAsset().getResourceType()))
            .map(l -> l.getAsset().getSecureUrl())
            .findFirst()
            .orElse(null));
  }

  /**
   * Current details (photo, hours, prices, rating, today's event, coordinates) of the places in a
   * saved plan, so the plan page shows what was added since the plan was made. Hidden and unknown
   * places are left out. visitMinutes is 0: the plan keeps its own.
   */
  public List<Stop> stops(List<UUID> ids) {
    if (ids.isEmpty()) return List.of();
    var found = pois.loadMedia(ids).stream().filter(TripService::visible).toList();
    var events = eventsToday(found.stream().map(Poi::getId).toList());
    return found.stream().map(p -> stop(p, 0, events)).toList();
  }

  private static boolean visible(Poi p) {
    return p.isActive()
        && p.getPublicationStatus() == PublicationStatus.PUBLISHED
        && (p.getBusiness() == null || p.getBusiness().isActive());
  }

  public Plan generate(TripRequest request) {
    long count = ChronoUnit.DAYS.between(request.startDate(), request.endDate()) + 1;
    if (count < 1 || count > 7)
      throw new IllegalArgumentException(
          "Chọn ngày kết thúc từ ngày bắt đầu và lịch trình tối đa 7 ngày");
    if (!SearchText.normalize(request.destination()).contains("da nang"))
      throw new IllegalArgumentException(
          "Hiện hệ thống hỗ trợ tạo lịch trình trong khu vực Đà Nẵng");
    var pool = new ArrayList<>(candidates());
    if (pool.isEmpty())
      throw new IllegalArgumentException("Chưa có địa điểm công khai với tọa độ để tạo lịch trình");
    pool.sort(Comparator.comparingInt((Poi p) -> preference(p, request.interests())).reversed());
    var warnings = new ArrayList<String>();
    warnings.add(
        "Lịch trình được gợi ý theo nhu cầu và vị trí địa lý; bạn có thể thay đổi các điểm trước"
            + " khi đi.");
    warnings.add(
        "Ngân sách là mức bạn đặt, chưa phải tổng giá tour. Chưa bao gồm đặt chỗ, vé, ăn uống hoặc"
            + " lưu trú.");
    if (request.interests().contains("HOTEL"))
      warnings.add("Chưa xác nhận được phòng và giá lưu trú; vui lòng đặt trực tiếp với cơ sở.");
    if (request.notes() != null && !request.notes().isBlank())
      warnings.add(
          "Yêu cầu bổ sung được ghi lại để bạn đối chiếu và chỉnh lịch trình, chưa được xử lý tự"
              + " động.");
    var events = eventsToday(pool.stream().map(Poi::getId).toList());
    var days = new ArrayList<Day>();
    Poi previous = null;
    for (int day = 0; day < count; day++) {
      var stops = new ArrayList<Stop>();
      for (int j = 0; j < 3 && !pool.isEmpty(); j++) {
        Poi next = pool.getFirst();
        if (previous != null) {
          final Poi origin = previous;
          next =
              pool.stream()
                  .min(
                      Comparator.comparingDouble(
                          p -> distance(origin, p) / (1 + preference(p, request.interests()) * .3)))
                  .orElseThrow();
        }
        pool.remove(next);
        previous = next;
        stops.add(stop(next, 60, events));
      }
      days.add(new Day(day + 1, request.startDate().plusDays(day), stops));
    }
    if (days.stream().anyMatch(d -> d.stops().size() < 3))
      warnings.add(
          "Số địa điểm phù hợp chưa đủ cho toàn bộ ngày; hãy thêm điểm hoặc rút ngắn lịch trình.");
    return new Plan(
        UUID.randomUUID(),
        "Hành trình Đà Nẵng của bạn",
        request.startDate(),
        request.endDate(),
        request.travelGroup(),
        request.budget(),
        List.copyOf(request.interests()),
        request.notes() == null ? "" : request.notes(),
        days,
        warnings,
        null,
        null);
  }

  private int preference(Poi p, List<String> interests) {
    String text =
        SearchText.normalize(
            p.getName()
                + " "
                + p.getCategoryLinks().stream()
                    .map(l -> l.getCategory().getName())
                    .reduce("", (a, b) -> a + " " + b));
    int score = 0;
    if (interests.contains("SHOPPING") && (text.contains("ban") || text.contains("showroom")))
      score++;
    if (interests.contains("EXPERIENCE")
        && (text.contains("trai nghiem")
            || text.contains("tham quan")
            || text.contains("san xuat"))) score++;
    if (interests.contains("MEAL")
        && (text.contains("nha hang") || text.contains("ca phe") || text.contains("am thuc")))
      score++;
    if (interests.contains("HOTEL") && (text.contains("khach san") || text.contains("luu tru")))
      score++;
    return score;
  }

  static double distance(Poi a, Poi b) {
    double lat1 = Math.toRadians(a.getGeometry().getLatitude()),
        lat2 = Math.toRadians(b.getGeometry().getLatitude()),
        dlat = lat2 - lat1,
        dlng = Math.toRadians(b.getGeometry().getLongitude() - a.getGeometry().getLongitude());
    double h =
        Math.pow(Math.sin(dlat / 2), 2)
            + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dlng / 2), 2);
    return 6371000 * 2 * Math.asin(Math.sqrt(Math.min(1, h)));
  }
}
