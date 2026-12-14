package ocop.vn.ocop_tourims_platform.service.dataset;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

/**
 * Reads every sheet of DATASET.xlsx as text. Numbers keep their raw value (so a phone stored as a
 * number reads "905123456" and a date reads as its Excel serial); merged cells repeat their value
 * in every cell they cover; headers lose surrounding and repeated spaces.
 */
public final class DatasetWorkbook {
  public static final int MAX_ROWS = 2000;
  private static final int MAX_COLUMNS = 80;
  private static final int MAX_CELL = 20_000;

  private DatasetWorkbook() {}

  public record RawRow(int row, Map<String, String> cells) {}

  public record RawSheet(String name, List<String> headers, List<RawRow> rows) {}

  public static List<RawSheet> read(InputStream input) {
    try (Workbook workbook = WorkbookFactory.create(input)) {
      List<RawSheet> sheets = new ArrayList<>();
      for (Sheet sheet : workbook) sheets.add(sheet(sheet));
      return sheets;
    } catch (DatasetValueException e) {
      throw e;
    } catch (Exception e) {
      throw new DatasetValueException(
          "Không đọc được file Excel. Hãy lưu lại file dạng .xlsx rồi tải lên lại");
    }
  }

  private static RawSheet sheet(Sheet sheet) {
    String name = sheet.getSheetName().strip();
    Row header = sheet.getRow(sheet.getFirstRowNum());
    if (header == null) return new RawSheet(name, List.of(), List.of());
    if (header.getLastCellNum() > MAX_COLUMNS)
      throw new DatasetValueException("Sheet \"" + name + "\" có quá " + MAX_COLUMNS + " cột");
    Map<Integer, Map<Integer, String>> merged = merged(sheet);
    Map<Integer, String> columns = new LinkedHashMap<>();
    for (Cell cell : header) {
      String title = text(cell, name).replaceAll("\\s+", " ").strip();
      if (!title.isEmpty() && !columns.containsValue(title)) columns.put(cell.getColumnIndex(), title);
    }
    List<RawRow> rows = new ArrayList<>();
    for (int r = header.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
      Row row = sheet.getRow(r);
      Map<String, String> cells = new LinkedHashMap<>();
      boolean data = false;
      for (var column : columns.entrySet()) {
        String value = row == null ? "" : text(row.getCell(column.getKey()), name);
        if (value.isEmpty())
          value = merged.getOrDefault(r, Map.of()).getOrDefault(column.getKey(), "");
        cells.put(column.getValue(), value);
        // A merged block alone (e.g. the "Nguồn" column) does not make a row.
        if (!value.isEmpty() && !merged.getOrDefault(r, Map.of()).containsKey(column.getKey()))
          data = true;
      }
      if (!data) continue;
      if (rows.size() == MAX_ROWS)
        throw new DatasetValueException(
            "Sheet \"" + name + "\" vượt quá " + MAX_ROWS + " dòng dữ liệu, hãy chia thành nhiều file");
      rows.add(new RawRow(r + 1, cells));
    }
    return new RawSheet(name, List.copyOf(columns.values()), rows);
  }

  /** Values of merged regions, by row and column, for every cell except the top-left one. */
  private static Map<Integer, Map<Integer, String>> merged(Sheet sheet) {
    Map<Integer, Map<Integer, String>> values = new LinkedHashMap<>();
    for (CellRangeAddress range : sheet.getMergedRegions()) {
      Row first = sheet.getRow(range.getFirstRow());
      String value = first == null ? "" : text(first.getCell(range.getFirstColumn()), sheet.getSheetName());
      if (value.isEmpty()) continue;
      for (int r = range.getFirstRow(); r <= range.getLastRow(); r++)
        for (int c = range.getFirstColumn(); c <= range.getLastColumn(); c++)
          if (r != range.getFirstRow() || c != range.getFirstColumn())
            values.computeIfAbsent(r, k -> new LinkedHashMap<>()).put(c, value);
    }
    return values;
  }

  private static String text(Cell cell, String sheet) {
    if (cell == null) return "";
    CellType type = cell.getCellType();
    if (type == CellType.FORMULA)
      throw new DatasetValueException(
          "Sheet \""
              + sheet
              + "\" ô "
              + cell.getAddress()
              + " là công thức. Hãy chép và dán dạng giá trị rồi tải lên lại");
    String value =
        switch (type) {
          case STRING -> cell.getStringCellValue();
          case NUMERIC ->
              BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
          case BOOLEAN -> cell.getBooleanCellValue() ? "1" : "0";
          default -> "";
        };
    if (value.length() > MAX_CELL)
      throw new DatasetValueException(
          "Sheet \"" + sheet + "\" ô " + cell.getAddress() + " dài quá " + MAX_CELL + " ký tự");
    return value.strip();
  }
}
