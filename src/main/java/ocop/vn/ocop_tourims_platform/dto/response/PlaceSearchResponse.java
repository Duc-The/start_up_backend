package ocop.vn.ocop_tourims_platform.dto.response;

import java.util.List;

public record PlaceSearchResponse(String source, List<Place> items) {
  public record Place(
      String id, String name, String address, double lat, double lng, String source) {}
}
