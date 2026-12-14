package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads VND amounts: "60.000đ", "60,000 VNĐ", "850000.0", "60k", "1,5 triệu", "Miễn phí". In
 * Vietnamese text "." and "," group thousands, so "60.000" is sixty thousand.
 */
public final class MoneyParser {
  /** A single amount inside free text; group 1 is the number, group 2 the unit. */
  static final Pattern AMOUNT =
      Pattern.compile(
          "(\\d{1,3}(?:[.,]\\d{3})+|\\d+(?:[.,]\\d+)?)"
              + "\\s*(?:(triệu|tr|nghìn|ngàn|k|đồng|đ|vnđ|vnd)(?!\\p{L}))?",
          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final Pattern FREE =
      Pattern.compile("miễn phí|free", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private MoneyParser() {}

  /** The amount in a cell holding one price; null when empty. */
  public static Long parse(String cell) {
    String value = CellValues.text(cell);
    if (value.isEmpty()) return null;
    if (FREE.matcher(value).find()) return 0L;
    Matcher m = AMOUNT.matcher(value);
    if (!m.matches()) throw invalid(value);
    return amount(m.group(1), m.group(2), value);
  }

  /** The first amount found in free text; null when there is none. */
  static Long find(String text) {
    Matcher m = AMOUNT.matcher(text);
    return m.find() ? amount(m.group(1), m.group(2), text) : null;
  }

  static Long amount(String number, String unit, String source) {
    String u = unit == null ? "" : unit.toLowerCase(Locale.ROOT);
    long multiplier =
        switch (u) {
          case "triệu", "tr" -> 1_000_000L;
          case "nghìn", "ngàn", "k" -> 1_000L;
          default -> 1L;
        };
    String digits;
    if (number.matches("\\d{1,3}(?:[.,]\\d{3})+")) {
      // "60.000" / "2.000.000": thousands groups. "1,5" (decimal) falls through below.
      digits = number.replaceAll("[.,]", "");
    } else if (number.matches("\\d+[.,]0+")) {
      digits = number.replaceAll("[.,]0+$", "");
    } else if (number.matches("\\d+[.,]\\d+") && multiplier > 1) {
      return Math.round(Double.parseDouble(number.replace(',', '.')) * multiplier);
    } else if (number.matches("\\d+")) {
      digits = number;
    } else {
      throw invalid(source);
    }
    long value = Long.parseLong(digits) * multiplier;
    if (value < 0) throw invalid(source);
    return value;
  }

  private static DatasetValueException invalid(String value) {
    return new DatasetValueException(
        "Giá \"" + value + "\" không hợp lệ (ví dụ đúng: 60.000đ, 850000, Miễn phí)");
  }
}
