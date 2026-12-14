package ocop.vn.ocop_tourims_platform.service.dataset;

import java.net.URI;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text helpers for the dataset: matching keys, generated codes and slugs, wards, links. */
public final class DatasetText {
  /** Legal-form words that do not identify a business, removed before a code is made. */
  private static final List<String> LEGAL_FORMS =
      List.of(
          "cong ty tnhh mtv",
          "cong ty tnhh",
          "cong ty co phan",
          "cong ty cp",
          "cong ty",
          "hop tac xa",
          "htx",
          "ho kinh doanh",
          "ho kd",
          "co so san xuat",
          "co so",
          "tong dai ly",
          "doanh nghiep tu nhan",
          "dntn");

  private static final Pattern WARD =
      Pattern.compile(
          "^(phường|p\\.|p |xã|x\\.|thị trấn|tt\\.)\\s*(.+)$",
          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  /** Placeholder links used by the template, e.g. "https://.../banner1.jpg". */
  private static final Pattern PLACEHOLDER = Pattern.compile("https?://\\.\\.\\.");

  private DatasetText() {}

  /** Lower case, no diacritics ("đ" → "d"), single spaces: for comparing names. */
  public static String key(String text) {
    if (text == null) return "";
    String value = Normalizer.normalize(text.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD);
    value = value.replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    return value.replaceAll("[^a-z0-9]+", " ").strip();
  }

  /** A dataset code made from a business name, e.g. "Công ty TNHH Sâm Vina" → "SAMVINA". */
  public static String codeFromName(String name) {
    String value = key(name);
    for (String form : LEGAL_FORMS)
      if (value.startsWith(form + " ")) {
        value = value.substring(form.length()).strip();
        break;
      }
    value = value.replace(" ", "").toUpperCase(Locale.ROOT);
    if (value.isEmpty()) value = "COSO";
    if (!Character.isLetterOrDigit(value.charAt(0))) value = "C" + value;
    return value.length() > 24 ? value.substring(0, 24) : value;
  }

  /** A URL slug: "Bún bò Đà Nẵng" → "bun-bo-da-nang". */
  public static String slug(String text) {
    String value = key(text).replace(' ', '-');
    if (value.length() > 80) value = value.substring(0, 80).replaceAll("-+$", "");
    return value.isEmpty() ? "noi-dung" : value;
  }

  /** An Area code: "Phường Cẩm Lệ" → "PHUONG_CAM_LE". */
  public static String areaCode(String name) {
    String value = key(name).replace(' ', '_').toUpperCase(Locale.ROOT);
    if (value.isEmpty() || !Character.isLetter(value.charAt(0))) value = "KV_" + value;
    return value.length() > 60 ? value.substring(0, 60) : value;
  }

  /**
   * The ward or commune named in an address ("…, P. Ngũ Hành Sơn, TP. Đà Nẵng" → "Phường Ngũ
   * Hành Sơn"); empty when the address names none.
   */
  public static Optional<String> ward(String address) {
    if (address == null) return Optional.empty();
    for (String part : address.split(",")) {
      Matcher m = WARD.matcher(part.strip());
      if (!m.matches()) continue;
      String kind = m.group(1).toLowerCase(Locale.ROOT).replace(".", "").strip();
      String prefix =
          switch (kind) {
            case "xã", "x" -> "Xã";
            case "thị trấn", "tt" -> "Thị trấn";
            default -> "Phường";
          };
      String place = m.group(2).strip();
      if (place.isEmpty() || place.matches("\\d.*")) continue;
      return Optional.of(prefix + " " + place);
    }
    return Optional.empty();
  }

  public static boolean inDaNang(String address) {
    return key(address).contains("da nang");
  }

  public static boolean placeholder(String value) {
    return value != null && PLACEHOLDER.matcher(value).find();
  }

  /** True for an absolute http(s) URL with a host. */
  public static boolean webUrl(String value) {
    try {
      URI uri = URI.create(value.strip());
      return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null
          && !uri.getHost().equals("...");
    } catch (RuntimeException e) {
      return false;
    }
  }

  /**
   * Reads "facebook:https://fb.com/x|instagram:https://…" into a map. A bare URL is keyed by its
   * site (facebook, instagram, tiktok, youtube, zalo) or "website".
   */
  public static Map<String, String> socialLinks(String cell) {
    Map<String, String> links = new LinkedHashMap<>();
    for (String part : PipeList.split(cell)) {
      String name = "";
      String url = part;
      int colon = part.indexOf(':');
      if (colon > 0 && !part.substring(0, colon).matches("(?i)https?")) {
        name = key(part.substring(0, colon)).replace(" ", "");
        url = part.substring(colon + 1).strip();
      }
      if (!webUrl(url))
        throw new DatasetValueException(
            "Liên kết \"" + part + "\" phải là đường dẫn http(s), ví dụ facebook:https://…");
      if (name.isEmpty()) name = site(url);
      links.put(name, url);
    }
    return links;
  }

  /** The social site of a URL, or "website". */
  public static String site(String url) {
    String host = URI.create(url.strip()).getHost().toLowerCase(Locale.ROOT);
    for (String s : List.of("facebook", "instagram", "tiktok", "youtube", "zalo"))
      if (host.contains(s) || (s.equals("facebook") && host.equals("fb.com"))) return s;
    return "website";
  }
}
