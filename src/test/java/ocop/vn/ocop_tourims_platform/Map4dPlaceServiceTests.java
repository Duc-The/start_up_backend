package ocop.vn.ocop_tourims_platform;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.response.PlaceSearchResponse;
import ocop.vn.ocop_tourims_platform.entity.Poi;
import ocop.vn.ocop_tourims_platform.entity.PoiGeometry;
import ocop.vn.ocop_tourims_platform.repository.PoiRepository;
import ocop.vn.ocop_tourims_platform.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;

class Map4dPlaceServiceTests {
  @Test
  void mapsCoordinatesAndDropsInvalidLocationsAndDuplicates() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    server.createContext(
        "/sdk/autosuggest",
        exchange -> {
          assertTrue(exchange.getRequestURI().getQuery().contains("location=16.0,108.0"));
          byte[] body =
              """
              {"code":"ok","result":[
              {"id":"kem","name":"Kem dừa Thái Lan","address":"Đà Nẵng","location":{"lat":16.03,"lng":108.21}},
              {"id":"kem","name":"Trùng","location":{"lat":16.03,"lng":108.21}},
              {"id":"bad","name":"Sai tọa độ","location":{"lat":1000,"lng":108}},
              {"id":"missing","name":"Thiếu vị trí"}]}
              """
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    try {
      var result =
          new Map4dPlaceService("http://localhost:" + server.getAddress().getPort(), "test-key")
              .search("Kem dừa", 16, 108, 8);
      assertEquals("MAP4D", result.source());
      assertEquals(1, result.items().size());
      assertEquals("map4d:kem", result.items().getFirst().id());
      assertEquals(16.03, result.items().getFirst().lat());
    } finally {
      server.stop(0);
    }
  }

  @SuppressWarnings("unchecked")
  @Test
  void databaseWinsAndMap4dIsOnlyCalledWhenDatabaseHasNoUsablePlaces() {
    var repository = mock(PoiRepository.class);
    var provider = mock(Map4dPlaceService.class);
    var cache = mock(HomeCache.class);
    when(cache.get(anyString(), eq(PlaceSearchResponse.class), any(), any()))
        .thenAnswer(call -> ((Supplier<PlaceSearchResponse>) call.getArgument(3)).get());
    var poi = mock(Poi.class);
    var geometry = mock(PoiGeometry.class);
    when(poi.getId()).thenReturn(java.util.UUID.randomUUID());
    when(poi.getName()).thenReturn("An Phú Farm");
    when(poi.getAddress()).thenReturn("Đà Nẵng");
    when(poi.getGeometry()).thenReturn(geometry);
    when(geometry.getLatitude()).thenReturn(16.0);
    when(geometry.getLongitude()).thenReturn(108.0);
    when(repository.findAll(any(Specification.class), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(poi)));
    var service = new PlaceSearchService(repository, provider, cache);
    assertEquals("DATABASE", service.search("An Phú", null, null, 8).source());
    verifyNoInteractions(provider);
    when(repository.findAll(any(Specification.class), any(Pageable.class)))
        .thenReturn(Page.empty());
    when(provider.search("Kem dừa", 16.0544, 108.2022, 8))
        .thenReturn(new PlaceSearchResponse("MAP4D", List.of()));
    assertEquals("MAP4D", service.search("Kem dừa", null, null, 8).source());
    verify(provider).search("Kem dừa", 16.0544, 108.2022, 8);
  }

  @Test
  void missingKeyIsAnHonestServiceError() {
    var error =
        assertThrows(
            BusinessException.class,
            () -> new Map4dPlaceService("http://localhost", "").search("Kem", 16, 108, 8));
    assertEquals(ErrorCode.PLACE_SEARCH_UNAVAILABLE, error.getErrorCode());
  }
}
