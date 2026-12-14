package ocop.vn.ocop_tourims_platform.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.response.PlaceSearchResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class Map4dPlaceService {
  private final RestClient client;
  private final String key;

  public Map4dPlaceService(
      @Value("${map4d.route.base-url:https://api.map4d.vn}") String url,
      @Value("${map4d.route.api-key:}") String key) {
    this.key = key;
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    factory.setReadTimeout(Duration.ofSeconds(10));
    client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Location(Double lat, Double lng) {
    boolean valid() {
      return lat != null
          && lng != null
          && Double.isFinite(lat)
          && Double.isFinite(lng)
          && Math.abs(lat) <= 90
          && Math.abs(lng) <= 180;
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Item(String id, String name, String address, Location location) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Response(String code, List<Item> result) {}

  public PlaceSearchResponse search(String keyword, double lat, double lng, int limit) {
    if (key.isBlank()) throw new BusinessException(ErrorCode.PLACE_SEARCH_UNAVAILABLE);
    try {
      var response =
          client
              .get()
              .uri(
                  builder ->
                      builder
                          .path("/sdk/autosuggest")
                          .queryParam("key", key)
                          .queryParam("text", keyword)
                          .queryParam("location", lat + "," + lng)
                          .build())
              .retrieve()
              .body(Response.class);
      if (response == null
          || !("ok".equalsIgnoreCase(response.code())
              || "success".equalsIgnoreCase(response.code()))
          || response.result() == null)
        throw new BusinessException(ErrorCode.PLACE_SEARCH_UNAVAILABLE);
      var unique = new LinkedHashMap<String, PlaceSearchResponse.Place>();
      for (var place : response.result()) {
        if (place.location() == null
            || !place.location().valid()
            || place.name() == null
            || place.name().isBlank()) continue;
        var point = place.location();
        String id =
            "map4d:"
                + (place.id() == null || place.id().isBlank()
                    ? point.lat() + "," + point.lng()
                    : place.id());
        unique.putIfAbsent(
            id,
            new PlaceSearchResponse.Place(
                id,
                place.name(),
                Objects.requireNonNullElse(place.address(), ""),
                point.lat(),
                point.lng(),
                "MAP4D"));
      }
      return new PlaceSearchResponse("MAP4D", unique.values().stream().limit(limit).toList());
    } catch (RestClientException exception) {
      // Never expose provider URLs, credentials or raw upstream errors.
      throw new BusinessException(ErrorCode.PLACE_SEARCH_UNAVAILABLE);
    }
  }
}
