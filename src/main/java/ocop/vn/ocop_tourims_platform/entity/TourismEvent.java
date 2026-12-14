package ocop.vn.ocop_tourims_platform.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.*;

@Getter
@Setter
@Entity
@BatchSize(size = 100)
@Table(name = "tourism_events")
public class TourismEvent extends ManagedContent {
  @Generated
  @ColumnDefault("'EVT-' || nextval('tourism_events_event_id_seq')::text")
  @Column(name = "event_id", nullable = false, unique = true, insertable = false, updatable = false)
  private String code;

  /** Host place; optional because some events ("Mã POI" empty) belong to no single place. */
  @ManyToOne(fetch = FetchType.LAZY)
  private Poi poi;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false, unique = true)
  private String slug;

  @Column(nullable = false, columnDefinition = "text")
  private String description;

  /** Null together with endsAt for recurring events described only by scheduleText. */
  private java.time.Instant startsAt;

  private java.time.Instant endsAt;

  @Column(nullable = false)
  private String organizer;

  /** "Link mua vé". */
  @Column(nullable = false)
  private String registrationUrl = "";

  /** "Ghi chú định kỳ". */
  @Column(nullable = false)
  private String recurrence = "";

  /** Dataset code ("Mã Sự kiện"), upper case. */
  @Column(name = "source_code", unique = true)
  private String sourceCode;

  /** "Thời gian diễn ra (text)", e.g. "Đầu tháng 6 hàng năm". */
  @Column(name = "schedule_text", nullable = false)
  @ColumnDefault("''")
  private String scheduleText = "";

  /** "Địa điểm" as written, e.g. "Bờ sông Hàn, Đà Nẵng". */
  @Column(nullable = false)
  @ColumnDefault("''")
  private String location = "";

  /** "Giá vé"; 0 means free, null means not stated. */
  @Column(name = "ticket_price_vnd")
  private Long ticketPriceVnd;

  /** "Website sự kiện". */
  @Column(nullable = false)
  @ColumnDefault("''")
  private String website = "";

  /** "Định kỳ". */
  @Column(name = "is_recurring", nullable = false)
  @ColumnDefault("false")
  private boolean recurring;

  /** "Đang hoạt động"; inactive events are hidden from public pages. */
  @Column(name = "is_active", nullable = false)
  @ColumnDefault("true")
  private boolean active = true;

  public void setSourceCode(String sourceCode) {
    this.sourceCode = SourceCodes.normalize(sourceCode);
  }

  /** Sets the dates; both are required unless the event is recurring. */
  public void setSchedule(
      java.time.Instant startsAt, java.time.Instant endsAt, boolean recurring, String text) {
    if ((startsAt == null) != (endsAt == null))
      throw new IllegalArgumentException("Cần nhập đồng thời thời gian bắt đầu và kết thúc");
    if (startsAt == null && !recurring)
      throw new IllegalArgumentException("Sự kiện không định kỳ phải có thời gian bắt đầu");
    if (startsAt != null && !endsAt.isAfter(startsAt))
      throw new IllegalArgumentException("Thời gian kết thúc phải sau thời gian bắt đầu");
    this.startsAt = startsAt;
    this.endsAt = endsAt;
    this.recurring = recurring;
    this.scheduleText = text == null ? "" : text.strip();
  }
}
