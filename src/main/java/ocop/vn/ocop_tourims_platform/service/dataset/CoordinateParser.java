package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the Lat/Lng columns. A business with several premises lists one value per premise,
 * separated by "|" (e.g. "21,0280198821125|22,6671707"); values are paired by position. Commas
 * are accepted as decimal separators.
 */
public final class CoordinateParser {
  private CoordinateParser() {}

  public record Coordinate(double latitude, double longitude) {
    /** Rough bounding box of Viet Nam, used to warn about swapped or mistyped values. */
    public boolean inVietnam() {
      return latitude >= 8.0 && latitude <= 23.5 && longitude >= 102.0 && longitude <= 110.0;
    }
  }

  /** The coordinates of the cells, in order; empty when both cells are empty. */
  public static List<Coordinate> parse(String latitudeCell, String longitudeCell) {
    List<String> lats = PipeList.split(latitudeCell);
    List<String> lngs = PipeList.split(longitudeCell);
    if (lats.isEmpty() && lngs.isEmpty()) return List.of();
    if (lats.size() != lngs.size())
      throw new DatasetValueException(
          "Số giá trị Lat ("
              + lats.size()
              + ") và Lng ("
              + lngs.size()
              + ") phải bằng nhau, mỗi cơ sở một cặp, phân tách bằng |");
    List<Coordinate> result = new ArrayList<>();
    for (int i = 0; i < lats.size(); i++) {
      double lat = number(lats.get(i), "Lat");
      double lng = number(lngs.get(i), "Lng");
      if (lat < -90 || lat > 90)
        throw new DatasetValueException("Lat \"" + lats.get(i) + "\" phải nằm trong -90 đến 90");
      if (lng < -180 || lng > 180)
        throw new DatasetValueException(
            "Lng \"" + lngs.get(i) + "\" phải nằm trong -180 đến 180");
      result.add(new Coordinate(lat, lng));
    }
    return result;
  }

  private static double number(String value, String column) {
    try {
      BigDecimal number = CellValues.decimal(value);
      return number.doubleValue();
    } catch (DatasetValueException e) {
      throw new DatasetValueException(column + " \"" + value + "\" phải là số thập phân");
    }
  }
}
