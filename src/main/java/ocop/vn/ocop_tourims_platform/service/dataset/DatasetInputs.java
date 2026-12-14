package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns the sheets read from DATASET.xlsx into stored rows: recognises the 10 sheets, gives each
 * DATA row a generated code the Admin can edit, and skips template sample rows by default.
 */
public final class DatasetInputs {
  private DatasetInputs() {}

  public record Result(List<DatasetPlanner.Input> rows, List<String> notices) {}

  public static Result from(List<DatasetWorkbook.RawSheet> sheets) {
    List<DatasetPlanner.Input> rows = new ArrayList<>();
    List<String> notices = new ArrayList<>();
    Set<DatasetSheet> found = new HashSet<>();
    Set<String> used = new HashSet<>();
    // Codes given in the other sheets, so generated codes never clash with them.
    for (var sheet : sheets)
      for (var row : sheet.rows())
        for (var e : row.cells().entrySet())
          if (DatasetText.key(e.getKey()).startsWith("ma ") && !e.getValue().isBlank())
            used.add(e.getValue().strip().toUpperCase());
    for (var sheet : sheets) {
      var kind = DatasetSheet.byName(sheet.name());
      if (kind.isEmpty()) {
        notices.add("Bỏ qua sheet \"" + sheet.name() + "\" vì không thuộc mẫu DATASET");
        continue;
      }
      DatasetSheet s = kind.get();
      if (!found.add(s)) {
        notices.add("Sheet \"" + sheet.name() + "\" bị lặp, chỉ đọc sheet đầu tiên");
        continue;
      }
      Set<String> headers = new HashSet<>();
      sheet.headers().forEach(h -> headers.add(DatasetText.key(h)));
      List<String> missing =
          s.required.stream().filter(c -> !headers.contains(DatasetText.key(c))).toList();
      if (!missing.isEmpty())
        throw new DatasetValueException(
            "Sheet \"" + sheet.name() + "\" thiếu cột bắt buộc: " + String.join(", ", missing));
      for (var row : sheet.rows()) {
        Map<String, String> cells = new LinkedHashMap<>();
        if (s == DatasetSheet.DATA && !headers.contains(DatasetText.key(DatasetSheet.GENERATED_CODE)))
          cells.put(DatasetSheet.GENERATED_CODE, unique(DatasetText.codeFromName(
              row.cells().getOrDefault("Tên doanh nghiệp/HTX/Hộ KD", "")), used));
        cells.putAll(row.cells());
        boolean sample = cells.values().stream().anyMatch(DatasetText::placeholder);
        rows.add(new DatasetPlanner.Input(s.key, row.row(), cells, sample));
      }
    }
    if (found.isEmpty())
      throw new DatasetValueException(
          "File không có sheet nào của mẫu DATASET (ví dụ \"Poi_business\", \"Product\"). Hãy dùng đúng file mẫu");
    for (DatasetSheet s : DatasetSheet.values())
      if (!found.contains(s)) notices.add("File không có sheet \"" + s.sheetName + "\"");
    long samples = rows.stream().filter(DatasetPlanner.Input::skip).count();
    if (samples > 0)
      notices.add(
          samples
              + " dòng có link mẫu (https://.../) được đánh dấu Bỏ qua. Bỏ chọn nếu đó là dữ liệu thật");
    return new Result(rows, notices);
  }

  private static String unique(String code, Set<String> used) {
    String value = code;
    for (int i = 2; used.contains(value); i++) value = code + i;
    used.add(value);
    return value;
  }
}
