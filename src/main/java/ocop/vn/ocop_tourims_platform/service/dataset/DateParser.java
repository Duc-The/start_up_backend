package ocop.vn.ocop_tourims_platform.service.dataset;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads dates from the dataset: Excel serial numbers ("44835"), "dd/MM/yyyy" with an optional
 * "HH:mm", and ISO "yyyy-MM-dd". Times are local to Viet Nam.
 */
public final class DateParser {
  public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

  /** Day 0 of Excel's 1900 date system, accounting for its fictitious 29/02/1900. */
  private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

  private static final Pattern SERIAL = Pattern.compile("\\d{4,6}(\\.\\d+)?");
  private static final Pattern DMY =
      Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})(?:\\s+(\\d{1,2})[:h](\\d{2}))?");
  private static final DateTimeFormatter ISO =
      DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

  private DateParser() {}

  /** The date in the cell; null when empty. */
  public static LocalDate date(String cell) {
    LocalDateTime value = dateTime(cell);
    return value == null ? null : value.toLocalDate();
  }

  /** The instant in the cell, read as Viet Nam local time; null when empty. */
  public static Instant instant(String cell) {
    LocalDateTime value = dateTime(cell);
    return value == null ? null : value.atZone(VIETNAM).toInstant();
  }

  private static LocalDateTime dateTime(String cell) {
    String value = CellValues.text(cell);
    if (value.isEmpty()) return null;
    if (SERIAL.matcher(value).matches()) return fromSerial(value);
    Matcher m = DMY.matcher(value);
    if (m.matches()) {
      try {
        LocalDate date =
            LocalDate.of(
                Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(1)));
        LocalTime time =
            m.group(4) == null
                ? LocalTime.MIDNIGHT
                : LocalTime.of(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        return date.atTime(time);
      } catch (java.time.DateTimeException e) {
        throw invalid(value);
      }
    }
    try {
      return LocalDate.parse(value, ISO).atStartOfDay();
    } catch (DateTimeParseException e) {
      throw invalid(value);
    }
  }

  private static LocalDateTime fromSerial(String value) {
    BigDecimal serial = new BigDecimal(value);
    long days = serial.longValue();
    // Serial numbers outside 1950–2100 are almost certainly not dates.
    if (days < 18264 || days > 73051) throw invalid(value);
    long seconds =
        serial.subtract(BigDecimal.valueOf(days)).multiply(BigDecimal.valueOf(86400)).longValue();
    return EXCEL_EPOCH.plusDays(days).atStartOfDay().plusSeconds(seconds);
  }

  private static DatasetValueException invalid(String value) {
    return new DatasetValueException(
        "Ngày \"" + value + "\" không hợp lệ (dùng dạng dd/MM/yyyy hoặc dd/MM/yyyy HH:mm)");
  }
}
