package ocop.vn.ocop_tourims_platform;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.*;
import ocop.vn.ocop_tourims_platform.common.BusinessException;
import ocop.vn.ocop_tourims_platform.dto.request.TripRequest;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.*;
import ocop.vn.ocop_tourims_platform.service.TripService;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;

class TripServiceTests {
  TripPoiRepository source = mock(TripPoiRepository.class);
  PoiRepository pois = mock(PoiRepository.class);
  DiscoveryContentRepository content = mock(DiscoveryContentRepository.class);
  TripService service = new TripService(source, pois, content);
  List<Poi> places = new ArrayList<>();

  @BeforeEach
  void setup() {
    var list = new ArrayList<Poi>();
    for (int i = 0; i < 9; i++) {
      var p = new Poi();
      ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
      p.setName("Địa điểm " + i);
      p.setAddress("Đà Nẵng");
      p.setCoordinates(16 + i * .001, 108 + i * .001);
      list.add(p);
    }
    places = list;
    when(source.candidates(any(), any())).thenReturn(list);
  }

  TripRequest request(int days) {
    return new TripRequest(
        "Đà Nẵng",
        LocalDate.of(2026, 11, 26),
        LocalDate.of(2026, 11, 26).plusDays(days - 1),
        "FRIENDS",
        2000000L,
        List.of("EXPERIENCE"),
        "");
  }

  @Test
  void buildsDistinctDailyStopsAndPreservesBudget() {
    var plan = service.generate(request(3));
    assertEquals(3, plan.days().size());
    assertEquals(
        9,
        plan.days().stream().flatMap(d -> d.stops().stream()).map(s -> s.id()).distinct().count());
    assertEquals(2000000, plan.budget());
    assertEquals(LocalDate.of(2026, 11, 28), plan.days().getLast().date());
    assertFalse(plan.warnings().isEmpty());
    verify(pois, times(1)).loadCategories(any());
    verify(pois, times(1)).loadMedia(any());
  }

  @Test
  void rejectsInvalidDateRangeAndUnsupportedDestination() {
    assertThrows(IllegalArgumentException.class, () -> service.generate(request(8)));
    assertThrows(IllegalArgumentException.class, () -> service.generate(request(0)));
    var r = request(1);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.generate(
                new TripRequest(
                    "Hà Nội",
                    r.startDate(),
                    r.endDate(),
                    r.travelGroup(),
                    r.budget(),
                    r.interests(),
                    "")));
  }

  @Test
  void handlesInsufficientCandidatesWithoutRepeatingOrInventingPlaces() {
    var plan = service.generate(request(7));
    assertEquals(9, plan.days().stream().mapToInt(d -> d.stops().size()).sum());
    assertEquals(7, plan.days().size());
    assertTrue(plan.warnings().stream().anyMatch(w -> w.contains("chưa đủ")));
  }

  @Test
  void emptyDatabaseCannotProduceFakeTours() {
    when(source.candidates(any(), any())).thenReturn(List.of());
    when(content.tours()).thenReturn(List.of());
    assertThrows(IllegalArgumentException.class, () -> service.generate(request(1)));
    assertThrows(BusinessException.class, () -> service.tour(UUID.randomUUID()));
  }

  private Tour tour(String name) {
    var t = new Tour();
    ReflectionTestUtils.setField(t, "id", UUID.randomUUID());
    t.setName(name);
    return t;
  }

  private TourStop stop(Tour t, Poi p, int minutes) {
    return t.addStop(p, minutes);
  }

  @Test
  void opensAPublishedTourWithItsOwnStopsInOrder() {
    var t = tour("Làng nghề Nam Ô");
    when(content.tours()).thenReturn(List.of(t));
    when(content.stops(List.of(t.getId())))
        .thenReturn(List.of(stop(t, places.get(2), 90), stop(t, places.get(0), 45)));
    var plan = service.tour(t.getId());
    assertEquals(t.getId(), plan.tourId());
    assertEquals("Làng nghề Nam Ô", plan.title());
    assertEquals(1, plan.days().size());
    var stops = plan.days().getFirst().stops();
    assertEquals(List.of(places.get(2).getId(), places.get(0).getId()), stops.stream().map(s -> s.id()).toList());
    assertEquals(90, stops.getFirst().visitMinutes());
    assertEquals(0, plan.budget());
  }

  @Test
  void keepsStopsWithoutCoordinatesAndShowsTodaysEvent() {
    var t = tour("Chợ Hàn");
    var noCoordinates = new Poi();
    ReflectionTestUtils.setField(noCoordinates, "id", UUID.randomUUID());
    noCoordinates.setName("Cơ sở chưa có tọa độ");
    noCoordinates.setAddress("Đà Nẵng");
    var event = new TourismEvent();
    event.setName("Lễ hội Cầu Ngư");
    event.setPoi(places.get(0));
    when(content.tours()).thenReturn(List.of(t));
    when(content.stops(List.of(t.getId())))
        .thenReturn(List.of(stop(t, places.get(0), 60), stop(t, noCoordinates, 30)));
    when(content.eventsToday(any())).thenReturn(List.of(event));
    var stops = service.tour(t.getId()).days().getFirst().stops();
    assertEquals(2, stops.size());
    assertEquals("Lễ hội Cầu Ngư", stops.get(0).eventName());
    assertNotNull(stops.get(0).lat());
    assertNull(stops.get(1).lat());
    assertNull(stops.get(1).eventName());
  }

  @Test
  void longToursOpenAsSeveralDaysOfAtMostEightHours() {
    var t = tour("Hai ngày Đà Nẵng");
    when(content.tours()).thenReturn(List.of(t));
    when(content.stops(List.of(t.getId())))
        .thenReturn(
            List.of(
                stop(t, places.get(0), 240),
                stop(t, places.get(1), 240),
                stop(t, places.get(2), 120),
                stop(t, places.get(3), 60)));
    var plan = service.tour(t.getId());
    assertEquals(2, plan.days().size());
    assertEquals(2, plan.days().get(0).stops().size());
    assertEquals(2, plan.days().get(1).stops().size());
    assertEquals(plan.startDate().plusDays(1), plan.endDate());
    assertEquals(places.get(2).getId(), plan.days().get(1).stops().getFirst().id());
  }

  @Test
  void refreshesSavedStopsWithCurrentDetailsAndDropsHiddenPlaces() {
    var hidden = places.get(1);
    hidden.setActive(false);
    var shown = places.get(0);
    when(pois.loadMedia(any())).thenReturn(List.of(shown, hidden));
    var stops = service.stops(List.of(shown.getId(), hidden.getId()));
    assertEquals(List.of(shown.getId()), stops.stream().map(s -> s.id()).toList());
    assertEquals(shown.getName(), stops.getFirst().name());
    assertTrue(service.stops(List.of()).isEmpty());
  }

  @Test
  void hiddenToursAndToursWithHiddenStopsAreNotFound() {
    var t = tour("Tour ẩn");
    when(content.tours()).thenReturn(List.of(t));
    var hidden = places.get(1);
    hidden.setActive(false);
    when(content.stops(List.of(t.getId()))).thenReturn(List.of(stop(t, hidden, 60)));
    assertThrows(BusinessException.class, () -> service.tour(t.getId()));
    assertThrows(BusinessException.class, () -> service.tour(UUID.randomUUID()));
    // One hidden stop no longer hides the whole tour: it is skipped.
    when(content.stops(List.of(t.getId())))
        .thenReturn(List.of(stop(t, hidden, 60), stop(t, places.get(2), 30)));
    var stops = service.tour(t.getId()).days().getFirst().stops();
    assertEquals(List.of(places.get(2).getId()), stops.stream().map(s -> s.id()).toList());
  }
}
