package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads Vietnamese phone numbers. Excel often stores them as numbers, which drops the leading 0
 * and may print them as "9.05123456E8"; both are restored here.
 */
public final class PhoneParser {
  private static final Pattern SEPARATORS = Pattern.compile("[|,;/]|\\s{2,}| - ");
  private static final Pattern NUMERIC = Pattern.compile("\\d+(\\.\\d+)?([eE][+]?\\d+)?");

  private PhoneParser() {}

  /** All numbers in the cell, normalised to digits starting with 0; empty for a blank cell. */
  public static List<String> parse(String cell) {
    List<String> phones = new ArrayList<>();
    for (String part : SEPARATORS.split(CellValues.text(cell))) {
      String raw = part.strip();
      if (raw.isEmpty()) continue;
      String phone = one(raw);
      if (!phones.contains(phone)) phones.add(phone);
    }
    return phones;
  }

  /** The numbers joined for display, e.g. "0912577065, 0975135593". */
  public static String joined(String cell) {
    return String.join(", ", parse(cell));
  }

  private static String one(String raw) {
    String digits;
    if (NUMERIC.matcher(raw).matches() && (raw.contains(".") || raw.toLowerCase().contains("e"))) {
      // A number cell read as text: 9.05123456E8 or 905123456.0
      try {
        digits = new BigDecimal(raw).toBigIntegerExact().toString();
      } catch (ArithmeticException e) {
        throw invalid(raw);
      }
    } else {
      digits = raw.replaceAll("[\\s.()\\-]", "");
    }
    if (digits.startsWith("+84")) digits = "0" + digits.substring(3);
    else if (digits.startsWith("84") && digits.length() == 11) digits = "0" + digits.substring(2);
    if (!digits.matches("\\d+")) throw invalid(raw);
    // Mobile numbers have 10 digits and landlines 11, both with the leading 0.
    if (!digits.startsWith("0") && (digits.length() == 9 || digits.length() == 10))
      digits = "0" + digits;
    if (!digits.startsWith("0") || digits.length() < 10 || digits.length() > 11) throw invalid(raw);
    return digits;
  }

  private static DatasetValueException invalid(String raw) {
    return new DatasetValueException(
        "Số điện thoại \"" + raw + "\" không hợp lệ (cần 10–11 chữ số, bắt đầu bằng 0)");
  }
}
