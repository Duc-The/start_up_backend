package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.Map;
import java.util.Set;

/**
 * What the database already holds, as far as an import needs to know. Codes are upper case;
 * names are compared with {@link DatasetText#key}.
 */
public record DatasetExisting(
    Set<String> businesses,
    Map<String, PoiState> pois,
    Map<String, Boolean> productsArchived,
    Map<String, String> productBusinesses,
    Set<String> types,
    Map<String, String> typeSlugs,
    Set<String> typeNames,
    Map<String, Boolean> eventsArchived,
    Set<String> areaNames,
    Set<String> categoryNames,
    Set<String> listings,
    Set<String> certifications,
    Set<String> storyPois) {

  /** hasBusiness: the POI belongs to a business (needed for products and OCOP listings). */
  public record PoiState(boolean hasBusiness, boolean archived) {}

  public static DatasetExisting empty() {
    return new DatasetExisting(
        Set.of(), Map.of(), Map.of(), Map.of(), Set.of(), Map.of(), Set.of(), Map.of(), Set.of(),
        Set.of(), Set.of(), Set.of(), Set.of());
  }

  public static String listingKey(String productCode, String poiCode) {
    return productCode + "|" + poiCode;
  }

  public static String ocopKey(String productCode, short stars) {
    return "OCOP|" + productCode + "|" + stars;
  }

  public static String poiCertKey(String poiCode, String name) {
    return "POI|" + poiCode + "|" + DatasetText.key(name);
  }
}
