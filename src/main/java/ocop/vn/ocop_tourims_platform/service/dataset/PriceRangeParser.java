package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.regex.Matcher;

/** Reads "Tầm giá" such as "200.000đ - 2.000.000đ" or "Từ 80.000đ". */
public final class PriceRangeParser {
  private PriceRangeParser() {}

  /** min or max is null when the cell gives only one bound; null when the cell is empty. */
  public record PriceRange(Long min, Long max) {}

  public static PriceRange parse(String cell) {
    String value = CellValues.text(cell);
    if (value.isEmpty()) return null;
    Matcher m = MoneyParser.AMOUNT.matcher(value);
    Long min = null;
    Long max = null;
    int found = 0;
    while (m.find()) {
      long amount = MoneyParser.amount(m.group(1), m.group(2), value);
      if (found == 0) min = amount;
      else if (found == 1) max = amount;
      found++;
    }
    if (found == 0 || found > 2)
      throw new DatasetValueException(
          "Tầm giá \"" + value + "\" không hợp lệ (ví dụ đúng: 80.000đ - 350.000đ)");
    String lower = value.toLowerCase();
    if (found == 1) {
      if (lower.contains("đến") || lower.contains("tối đa") || lower.contains("dưới"))
        return new PriceRange(null, min);
      return new PriceRange(min, lower.startsWith("từ") || lower.contains("trên") ? null : min);
    }
    if (max < min)
      throw new DatasetValueException(
          "Tầm giá \"" + value + "\": giá cao nhất phải lớn hơn hoặc bằng giá thấp nhất");
    return new PriceRange(min, max);
  }
}
