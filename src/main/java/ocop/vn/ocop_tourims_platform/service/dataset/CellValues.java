package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads single-valued dataset cells: text, flags, whole numbers, decimals, OCOP rank. */
public final class CellValues {
  /** Values people type to mean "nothing here". */
  private static final Set<String> EMPTY =
      Set.of("(để trống)", "để trống", "(trống)", "chưa xác định", "chưa có", "n/a", "-", "--");

  private static final Set<String> TRUE = Set.of("1", "true", "x", "có", "co", "yes", "đúng");
  private static final Set<String> FALSE = Set.of("0", "false", "không", "khong", "no", "sai");
  private static final Pattern RANK = Pattern.compile("^([1-5])(?:[.,]0+)?\\s*(?:sao|★)?$");

  private CellValues() {}

  /** Trimmed text with whitespace runs collapsed; empty for blanks and placeholders. */
  public static String text(String cell) {
    if (cell == null) return "";
    String value = Normalizer.normalize(cell, Normalizer.Form.NFC);
    value = value.replace(' ', ' ').replaceAll("[ \\t]+", " ").strip();
    return EMPTY.contains(value.toLowerCase(Locale.ROOT)) ? "" : value;
  }

  /** Reads 1/0, có/không, true/false; null when the cell is empty. */
  public static Boolean flag(String cell) {
    String value = text(cell).toLowerCase(Locale.ROOT);
    if (value.isEmpty()) return null;
    if (value.matches("[01]\\.0+")) value = value.substring(0, 1);
    if (TRUE.contains(value)) return true;
    if (FALSE.contains(value)) return false;
    throw new DatasetValueException("Giá trị \"" + text(cell) + "\" phải là 1 hoặc 0");
  }

  /** Reads a whole number written as "1915" or "1915.0"; null when empty. */
  public static Integer wholeNumber(String cell) {
    BigDecimal value = decimal(cell);
    if (value == null) return null;
    try {
      return value.stripTrailingZeros().intValueExact();
    } catch (ArithmeticException e) {
      throw new DatasetValueException("Giá trị \"" + text(cell) + "\" phải là số nguyên");
    }
  }

  /** Reads a decimal with "." or "," as the separator, e.g. "4.7" or "4,7"; null when empty. */
  public static BigDecimal decimal(String cell) {
    String value = text(cell).replace(" ", "");
    if (value.isEmpty()) return null;
    if (value.matches("-?\\d+,\\d+")) value = value.replace(',', '.');
    try {
      return new BigDecimal(value);
    } catch (NumberFormatException e) {
      throw new DatasetValueException("Giá trị \"" + text(cell) + "\" phải là số");
    }
  }

  /** Reads an OCOP rank such as "4 sao", "4" or "4.0"; null for empty or "Chưa xác định". */
  public static Short ocopRank(String cell) {
    String value = text(cell).toLowerCase(Locale.ROOT);
    if (value.isEmpty()) return null;
    Matcher m = RANK.matcher(value);
    if (!m.matches())
      throw new DatasetValueException("Hạng OCOP \"" + text(cell) + "\" phải là 3, 4 hoặc 5 sao");
    short stars = Short.parseShort(m.group(1));
    if (stars < 3)
      throw new DatasetValueException("Hạng OCOP chỉ từ 3 đến 5 sao, nhận được " + stars);
    return stars;
  }
}
