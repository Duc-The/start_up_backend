package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import ocop.vn.ocop_tourims_platform.entity.Poi;

/**
 * Reads "Giá vé" lines separated by "|", e.g. "60.000đ/người lớn|Miễn phí trẻ em dưới 6 tuổi". A
 * line without an amount is kept as a label with a null price, so no information is lost.
 */
public final class TicketPriceParser {
  private TicketPriceParser() {}

  public static List<Poi.TicketPrice> parse(String cell) {
    List<Poi.TicketPrice> prices = new ArrayList<>();
    for (String line : PipeList.split(cell)) {
      String lower = line.toLowerCase();
      if (lower.startsWith("miễn phí") || lower.startsWith("free")) {
        prices.add(new Poi.TicketPrice(line, 0L));
        continue;
      }
      // The price is the first amount with a currency unit ("60.000đ"); a bare number counts
      // only when it starts the line ("60000/người lớn"), so "dưới 6 tuổi" is not a price.
      Matcher m = MoneyParser.AMOUNT.matcher(line);
      boolean found = false;
      while (m.find()) {
        if (m.group(2) != null || m.start() == 0) {
          found = true;
          break;
        }
      }
      if (!found) {
        prices.add(new Poi.TicketPrice(line, null));
        continue;
      }
      long amount = MoneyParser.amount(m.group(1), m.group(2), line);
      String label = (line.substring(0, m.start()) + line.substring(m.end())).strip();
      label = label.replaceFirst("^[/:\\-–]+\\s*", "").replaceFirst("\\s*[/:\\-–]+$", "").strip();
      prices.add(new Poi.TicketPrice(label, amount));
    }
    return prices;
  }
}
