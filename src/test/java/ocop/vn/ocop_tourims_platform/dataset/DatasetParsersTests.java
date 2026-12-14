package ocop.vn.ocop_tourims_platform.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import ocop.vn.ocop_tourims_platform.entity.Poi.Day;
import ocop.vn.ocop_tourims_platform.entity.Poi.OpeningInterval;
import ocop.vn.ocop_tourims_platform.entity.Poi.TicketPrice;
import ocop.vn.ocop_tourims_platform.entity.SourceCodes;
import ocop.vn.ocop_tourims_platform.service.dataset.CellValues;
import ocop.vn.ocop_tourims_platform.service.dataset.CoordinateParser;
import ocop.vn.ocop_tourims_platform.service.dataset.CoordinateParser.Coordinate;
import ocop.vn.ocop_tourims_platform.service.dataset.DatasetValueException;
import ocop.vn.ocop_tourims_platform.service.dataset.DateParser;
import ocop.vn.ocop_tourims_platform.service.dataset.MoneyParser;
import ocop.vn.ocop_tourims_platform.service.dataset.OpeningHoursParser;
import ocop.vn.ocop_tourims_platform.service.dataset.PhoneParser;
import ocop.vn.ocop_tourims_platform.service.dataset.PipeList;
import ocop.vn.ocop_tourims_platform.service.dataset.PriceRangeParser;
import ocop.vn.ocop_tourims_platform.service.dataset.PriceRangeParser.PriceRange;
import ocop.vn.ocop_tourims_platform.service.dataset.TicketPriceParser;
import org.junit.jupiter.api.Test;

/** Values below are copied from DATASET.xlsx so the parsers are checked against real input. */
class DatasetParsersTests {

  @Test
  void cellValuesTreatPlaceholdersAsEmpty() {
    assertThat(CellValues.text("  (để trống) ")).isEmpty();
    assertThat(CellValues.text("Chưa xác định")).isEmpty();
    assertThat(CellValues.text(" Bảo tàng   Chăm  ")).isEqualTo("Bảo tàng Chăm");
    assertThat(CellValues.flag("1.0")).isTrue();
    assertThat(CellValues.flag("0")).isFalse();
    assertThat(CellValues.flag("")).isNull();
    assertThatThrownBy(() -> CellValues.flag("có lẽ")).isInstanceOf(DatasetValueException.class);
    assertThat(CellValues.wholeNumber("1915.0")).isEqualTo(1915);
    assertThat(CellValues.decimal("4,7")).isEqualByComparingTo("4.7");
    assertThat(CellValues.ocopRank("4 sao")).isEqualTo((short) 4);
    assertThat(CellValues.ocopRank("Chưa xác định")).isNull();
    assertThatThrownBy(() -> CellValues.ocopRank("2 sao"))
        .isInstanceOf(DatasetValueException.class);
  }

  @Test
  void pipeListSplitsAndDropsBlanks() {
    assertThat(PipeList.split("a.jpg | b.jpg ||(để trống)| c.jpg"))
        .containsExactly("a.jpg", "b.jpg", "c.jpg");
    assertThat(PipeList.split(null)).isEmpty();
  }

  @Test
  void sourceCodesAreUpperCaseAndValidated() {
    assertThat(SourceCodes.normalize(" baotangcham ")).isEqualTo("BAOTANGCHAM");
    assertThat(SourceCodes.normalize("  ")).isNull();
    assertThatThrownBy(() -> SourceCodes.normalize("Mã có dấu"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void phonesRestoreLeadingZeroAndSplit() {
    assertThat(PhoneParser.parse("9.05123456E8")).containsExactly("0905123456");
    assertThat(PhoneParser.parse("905123456.0")).containsExactly("0905123456");
    assertThat(PhoneParser.parse("0912 577 065 | 0975.135.593"))
        .containsExactly("0912577065", "0975135593");
    assertThat(PhoneParser.parse("+84 236 3822 111")).containsExactly("02363822111");
    assertThat(PhoneParser.joined("0905123456, 0905123456")).isEqualTo("0905123456");
    assertThat(PhoneParser.parse("")).isEmpty();
    assertThatThrownBy(() -> PhoneParser.parse("12345"))
        .isInstanceOf(DatasetValueException.class);
  }

  @Test
  void datesReadExcelSerialsAndVietnameseFormat() {
    assertThat(DateParser.date("44835.0")).isEqualTo(LocalDate.of(2022, 10, 1));
    assertThat(DateParser.date("45931")).isEqualTo(LocalDate.of(2025, 10, 1));
    assertThat(DateParser.date("15/03/2023")).isEqualTo(LocalDate.of(2023, 3, 15));
    assertThat(DateParser.instant("20/01/2026 08:00"))
        .isEqualTo(Instant.parse("2026-01-20T01:00:00Z"));
    assertThat(DateParser.date("2024-02-29")).isEqualTo(LocalDate.of(2024, 2, 29));
    assertThat(DateParser.date("")).isNull();
    assertThatThrownBy(() -> DateParser.date("31/02/2024"))
        .isInstanceOf(DatasetValueException.class);
    assertThatThrownBy(() -> DateParser.date("Đầu tháng 6 hàng năm"))
        .isInstanceOf(DatasetValueException.class);
  }

  @Test
  void moneyAndPriceRanges() {
    assertThat(MoneyParser.parse("60.000đ")).isEqualTo(60_000L);
    assertThat(MoneyParser.parse("850000.0")).isEqualTo(850_000L);
    assertThat(MoneyParser.parse("60k")).isEqualTo(60_000L);
    assertThat(MoneyParser.parse("1,5 triệu")).isEqualTo(1_500_000L);
    assertThat(MoneyParser.parse("Miễn phí")).isZero();
    assertThat(MoneyParser.parse("0.0")).isZero();
    assertThatThrownBy(() -> MoneyParser.parse("liên hệ"))
        .isInstanceOf(DatasetValueException.class);

    assertThat(PriceRangeParser.parse("200.000đ - 2.000.000đ"))
        .isEqualTo(new PriceRange(200_000L, 2_000_000L));
    assertThat(PriceRangeParser.parse("80.000đ - 350.000đ"))
        .isEqualTo(new PriceRange(80_000L, 350_000L));
    assertThat(PriceRangeParser.parse("Từ 50.000đ")).isEqualTo(new PriceRange(50_000L, null));
    assertThat(PriceRangeParser.parse("")).isNull();
    assertThatThrownBy(() -> PriceRangeParser.parse("500.000đ - 100.000đ"))
        .isInstanceOf(DatasetValueException.class);
  }

  @Test
  void ticketPricesKeepEveryLine() {
    assertThat(TicketPriceParser.parse("60.000đ/người lớn|Miễn phí trẻ em dưới 6 tuổi"))
        .containsExactly(
            new TicketPrice("người lớn", 60_000L),
            new TicketPrice("Miễn phí trẻ em dưới 6 tuổi", 0L));
    assertThat(TicketPriceParser.parse("850.000đ/người lớn|750.000đ/trẻ em"))
        .containsExactly(
            new TicketPrice("người lớn", 850_000L), new TicketPrice("trẻ em", 750_000L));
    assertThat(TicketPriceParser.parse("Trẻ em dưới 6 tuổi: 30.000đ"))
        .containsExactly(new TicketPrice("Trẻ em dưới 6 tuổi", 30_000L));
    assertThat(TicketPriceParser.parse("Liên hệ trước"))
        .containsExactly(new TicketPrice("Liên hệ trước", null));
  }

  @Test
  void openingHoursReadDayRanges() {
    var weekdays = OpeningHoursParser.parse("T2-T7: 08:00-17:30");
    assertThat(weekdays.note()).isEmpty();
    assertThat(weekdays.hours()).containsOnlyKeys(
        Day.monday, Day.tuesday, Day.wednesday, Day.thursday, Day.friday, Day.saturday);
    assertThat(weekdays.hours().get(Day.monday))
        .containsExactly(new OpeningInterval("08:00", "17:30"));

    assertThat(OpeningHoursParser.parse("T2-CN: 07:00-17:00").hours()).hasSize(7);

    var split = OpeningHoursParser.parse("T2-T6: 7h-11h30, 13h-17h | CN: 08:00-12:00");
    assertThat(split.hours().get(Day.friday))
        .containsExactly(
            new OpeningInterval("07:00", "11:30"), new OpeningInterval("13:00", "17:00"));
    assertThat(split.hours().get(Day.sunday))
        .containsExactly(new OpeningInterval("08:00", "12:00"));
    assertThat(split.hours()).doesNotContainKey(Day.saturday);

    assertThat(OpeningHoursParser.parse("Hàng ngày 7h-22h").hours()).hasSize(7);
    assertThat(OpeningHoursParser.parse("24/7").hours().get(Day.sunday))
        .containsExactly(new OpeningInterval("00:00", "23:59"));

    var unreadable = OpeningHoursParser.parse("Mở cửa theo mùa vụ");
    assertThat(unreadable.hours()).isEmpty();
    assertThat(unreadable.note()).isEqualTo("Mở cửa theo mùa vụ");
    assertThat(OpeningHoursParser.parse("").note()).isEmpty();
  }

  @Test
  void coordinatesPairByPositionAndAcceptCommas() {
    assertThat(CoordinateParser.parse("16.073596", "108.166272"))
        .containsExactly(new Coordinate(16.073596, 108.166272));
    List<Coordinate> two =
        CoordinateParser.parse("21,0280198821125|22,6671707", "105,813891425312|106,2601603");
    assertThat(two).hasSize(2);
    assertThat(two.get(0).latitude()).isEqualTo(21.0280198821125);
    assertThat(two.get(1).longitude()).isEqualTo(106.2601603);
    assertThat(two).allMatch(Coordinate::inVietnam);
    assertThat(CoordinateParser.parse("", "")).isEmpty();
    assertThatThrownBy(() -> CoordinateParser.parse("16.07|16.08", "108.16"))
        .isInstanceOf(DatasetValueException.class);
    assertThatThrownBy(() -> CoordinateParser.parse("108.16", "16.07"))
        .isInstanceOf(DatasetValueException.class);
    assertThat(new Coordinate(48.85, 2.35).inVietnam()).isFalse();
  }

  @Test
  void externalRatingIsSeparateAndValidated() {
    var poi = new ocop.vn.ocop_tourims_platform.entity.Poi();
    poi.setExternalRating(new BigDecimal("4.66"), 18500, "Google Maps");
    assertThat(poi.getExternalRating()).isEqualByComparingTo("4.66");
    assertThat(poi.getRatingCount()).isZero();
    assertThatThrownBy(() -> poi.setExternalRating(new BigDecimal("6"), 1, "x"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
