package ocop.vn.ocop_tourims_platform.entity;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Dataset codes ("Mã POI", "Mã Product", "Mã Product Type", "Mã Sự kiện") join the sheets of an
 * import. They are stored upper case so that uniqueness is case-insensitive.
 */
public final class SourceCodes {
  private static final Pattern VALID = Pattern.compile("[A-Z0-9][A-Z0-9._-]{0,63}");

  private SourceCodes() {}

  /** Returns the stored form of a code: trimmed and upper case; blank becomes null. */
  public static String normalize(String code) {
    if (code == null || code.isBlank()) return null;
    String value = code.strip().toUpperCase(Locale.ROOT);
    if (!VALID.matcher(value).matches())
      throw new IllegalArgumentException(
          "Mã chỉ gồm chữ không dấu, số, dấu chấm, gạch ngang, gạch dưới và tối đa 64 ký tự");
    return value;
  }
}
