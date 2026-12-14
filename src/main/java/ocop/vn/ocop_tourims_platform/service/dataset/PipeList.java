package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Splits dataset cells that hold several values separated by "|". */
public final class PipeList {
  private static final Pattern PIPE = Pattern.compile("\\|");

  private PipeList() {}

  /**
   * Returns the trimmed, non-empty parts in order. Placeholders such as "(để trống)" count as
   * empty.
   */
  public static List<String> split(String cell) {
    if (cell == null) return List.of();
    return Arrays.stream(PIPE.split(cell))
        .map(CellValues::text)
        .filter(part -> !part.isEmpty())
        .toList();
  }
}
