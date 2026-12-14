package ocop.vn.ocop_tourims_platform.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.Objects;
import lombok.Getter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.ColumnDefault;

/**
 * A visitor's request to join an experience at a place (form "Đăng ký trải nghiệm OCOP"). The
 * place's business confirms or cancels it in the management portal.
 */
@Getter
@Entity
@BatchSize(size = 100)
@Table(
    name = "experience_registrations",
    indexes = @Index(name = "ix_experience_registrations_poi", columnList = "poi_ref_id, created_at"),
    check = {
      @CheckConstraint(constraint = "participants BETWEEN 1 AND 500"),
      @CheckConstraint(constraint = "btrim(full_name) <> '' AND btrim(phone) <> ''")
    })
public class ExperienceRegistration extends BaseEntity {
  public enum Audience {
    INDIVIDUAL,
    FAMILY,
    COMPANY,
    TOUR_GROUP,
    SCHOOL
  }

  public enum Status {
    NEW,
    CONFIRMED,
    CANCELLED
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "poi_ref_id", nullable = false, updatable = false)
  private Poi poi;

  /** The signed-in user who sent it; null for a visitor without an account. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "user_ref_id", updatable = false)
  private User user;

  @Column(name = "full_name", nullable = false, columnDefinition = "text")
  private String fullName;

  @Column(nullable = false, columnDefinition = "text")
  private String phone;

  @Column(name = "visit_date", nullable = false)
  private LocalDate visitDate;

  /** Start time chosen by the visitor, "HH:mm". */
  @Column(name = "time_slot", nullable = false)
  private String timeSlot;

  @Column(nullable = false)
  private int participants;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  @ColumnDefault("'INDIVIDUAL'")
  private Audience audience = Audience.INDIVIDUAL;

  @Column(nullable = false, columnDefinition = "text")
  @ColumnDefault("''")
  private String note = "";

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  @ColumnDefault("'NEW'")
  private Status status = Status.NEW;

  protected ExperienceRegistration() {}

  public ExperienceRegistration(
      Poi poi,
      User user,
      String fullName,
      String phone,
      LocalDate visitDate,
      String timeSlot,
      int participants,
      Audience audience,
      String note) {
    this.poi = Objects.requireNonNull(poi, "poi");
    this.user = user;
    this.fullName = fullName.strip();
    this.phone = phone.strip();
    this.visitDate = Objects.requireNonNull(visitDate, "visitDate");
    this.timeSlot = timeSlot;
    this.participants = participants;
    this.audience = audience == null ? Audience.INDIVIDUAL : audience;
    this.note = note == null ? "" : note.strip();
  }

  public void setStatus(Status status) {
    this.status = Objects.requireNonNull(status, "status");
  }
}
