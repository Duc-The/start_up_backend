package ocop.vn.ocop_tourims_platform.service;

import java.time.Duration;
import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.dto.request.PoiFilter;
import ocop.vn.ocop_tourims_platform.dto.response.PlaceSearchResponse;
import ocop.vn.ocop_tourims_platform.repository.PoiRepository;
import ocop.vn.ocop_tourims_platform.repository.specification.PoiSpecification;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlaceSearchService {
  private final PoiRepository pois;
  private final Map4dPlaceService map4d;
  private final HomeCache cache;

  public PlaceSearchResponse search(String keyword, Double lat, Double lng, int limit) {
    String text = keyword.strip();
    if (text.length() < 2) return new PlaceSearchResponse("DATABASE", List.of());
    // Bias nearby results to the supplied map/GPS position; default to Đà Nẵng.
    double latitude = lat == null ? 16.0544 : lat;
    double longitude = lng == null ? 108.2022 : lng;
    String key =
        "places:v1:"
            + Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (text.toLowerCase(Locale.ROOT) + ":" + latitude + ":" + longitude + ":" + limit)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    return cache.get(
        key,
        PlaceSearchResponse.class,
        Duration.ofSeconds(30),
        () -> {
          var filter =
              new PoiFilter(
                  text,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  null,
                  "relevance",
                  0,
                  limit);
          var matches =
              pois.findAll(
                  PoiSpecification.filter(filter, null, List.of(), true), PageRequest.of(0, limit));
          var items =
              matches.getContent().stream()
                  .map(
                      p ->
                          new PlaceSearchResponse.Place(
                              p.getId().toString(),
                              p.getName(),
                              p.getAddress(),
                              p.getGeometry().getLatitude(),
                              p.getGeometry().getLongitude(),
                              "DATABASE"))
                  .toList();
          if (!items.isEmpty()) return new PlaceSearchResponse("DATABASE", items);
          return map4d.search(text, latitude, longitude, limit);
        });
  }
}
