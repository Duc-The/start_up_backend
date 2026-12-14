package ocop.vn.ocop_tourims_platform.service.dataset;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ocop.vn.ocop_tourims_platform.entity.Poi.Day;
import ocop.vn.ocop_tourims_platform.entity.Poi.OpeningInterval;

/**
 * Reads "Giờ mở cửa" such as "T2-CN: 07:00-17:00", "T2-T7: 08:00-17:30 | CN: 08:00-12:00",
 * "Hàng ngày 7h-22h" or "24/7". Text it cannot read is returned as a note instead of failing, so
 * the Admin can still see it and fill the hours in by hand.
 */
public final class OpeningHoursParser {
  private static final Day[] WEEK = Day.values();
  private static final Pattern SEGMENT =
      Pattern.compile(
          "^(?:(?<days>[^:]+?)\\s*[:,]?\\s+)?(?<times>\\d{1,2}(?:[:h]\\d{0,2})?\\s*[-–]\\s*"
              + "\\d{1,2}(?:[:h]\\d{0,2})?(?:\\s*[,;&]\\s*\\d{1,2}(?:[:h]\\d{0,2})?\\s*[-–]\\s*"
              + "\\d{1,2}(?:[:h]\\d{0,2})?)*)$");
  private static final Pattern TIME_RANGE =
      Pattern.compile("(\\d{1,2})(?:[:h](\\d{2})?)?\\s*[-–]\\s*(\\d{1,2})(?:[:h](\\d{2})?)?");
  private static final Pattern DAY_RANGE =
      Pattern.compile("(t[2-7]|th[uứ]\\s*[2-7]|cn|chủ nhật)\\s*[-–]\\s*(t[2-7]|th[uứ]\\s*[2-7]|cn|chủ nhật)");
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private OpeningHoursParser() {}

  /** hours is empty when nothing could be read; note keeps the original text in that case. */
  public record Result(Map<Day, List<OpeningInterval>> hours, String note) {}

  public static Result parse(String cell) {
    String text = CellValues.text(cell);
    Map<Day, List<OpeningInterval>> hours = new EnumMap<>(Day.class);
    if (text.isEmpty()) return new Result(hours, "");
    String lower = text.toLowerCase(Locale.ROOT);
    if (lower.equals("24/7") || lower.contains("24/24") || lower.equals("cả ngày")) {
      for (Day d : WEEK) hours.put(d, new ArrayList<>(List.of(new OpeningInterval("00:00", "23:59"))));
      return new Result(hours, "");
    }
    try {
      for (String segment : lower.split("\\s*[|;\\n]\\s*")) {
        if (segment.isBlank()) continue;
        Matcher m = SEGMENT.matcher(segment.strip());
        if (!m.matches()) return new Result(new EnumMap<>(Day.class), text);
        List<Day> days = days(m.group("days"));
        if (days.isEmpty()) return new Result(new EnumMap<>(Day.class), text);
        List<OpeningInterval> intervals = new ArrayList<>();
        Matcher t = TIME_RANGE.matcher(m.group("times"));
        while (t.find()) intervals.add(interval(t));
        for (Day d : days) {
          List<OpeningInterval> list = hours.computeIfAbsent(d, k -> new ArrayList<>());
          if (!list.isEmpty()) return new Result(new EnumMap<>(Day.class), text);
          list.addAll(intervals);
        }
      }
    } catch (DatasetValueException e) {
      return new Result(new EnumMap<>(Day.class), text);
    }
    return new Result(hours, "");
  }

  private static OpeningInterval interval(Matcher t) {
    LocalTime open = time(t.group(1), t.group(2));
    LocalTime close = time(t.group(3), t.group(4));
    if (!open.isBefore(close)) throw new DatasetValueException("Giờ đóng phải sau giờ mở");
    return new OpeningInterval(open.format(HH_MM), close.format(HH_MM));
  }

  private static LocalTime time(String hour, String minute) {
    int h = Integer.parseInt(hour);
    int m = minute == null ? 0 : Integer.parseInt(minute);
    if (h == 24 && m == 0) return LocalTime.of(23, 59);
    if (h > 23 || m > 59) throw new DatasetValueException("Giờ không hợp lệ");
    return LocalTime.of(h, m);
  }

  /** Days named by "T2-CN", "T2, T4", "Thứ 2 - Thứ 6", "Hàng ngày"; all days when absent. */
  private static List<Day> days(String spec) {
    if (spec == null || spec.isBlank()) return List.of(WEEK);
    String s = spec.strip().replaceAll("[:,]+$", "").strip();
    if (s.matches("hàng ngày|hằng ngày|mỗi ngày|cả tuần|tất cả các ngày|các ngày")) return List.of(WEEK);
    List<Day> days = new ArrayList<>();
    for (String part : s.split("\\s*(?:,|&|và)\\s*")) {
      Matcher r = DAY_RANGE.matcher(part);
      if (r.matches()) {
        int from = index(r.group(1));
        int to = index(r.group(2));
        if (to < from) return List.of();
        for (int i = from; i <= to; i++) days.add(WEEK[i]);
      } else {
        int i = index(part);
        if (i < 0) return List.of();
        days.add(WEEK[i]);
      }
    }
    return days;
  }

  /** monday = 0 … sunday = 6; -1 when the text is not a day. */
  private static int index(String day) {
    String d = day.strip().replaceAll("\\s+", "");
    if (d.equals("cn") || d.equals("chủnhật")) return 6;
    Matcher m = Pattern.compile("^(?:t|thứ|thu)([2-7])$").matcher(d);
    return m.matches() ? Integer.parseInt(m.group(1)) - 2 : -1;
  }

}
