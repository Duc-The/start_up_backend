package ocop.vn.ocop_tourims_platform.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.*;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@Entity
@BatchSize(size = 100)
@Table(name = "stories")
public class Story extends ManagedContent {
  @Generated
  @ColumnDefault("'STO-' || nextval('stories_story_id_seq')::text")
  @Column(name = "story_id", nullable = false, unique = true, insertable = false, updatable = false)
  private String code;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(nullable = false)
  private Poi poi;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false, unique = true)
  private String slug;

  @Column(nullable = false, columnDefinition = "text")
  private String introduction;

  @Column(nullable = false)
  private String founder = "";

  private Integer foundedYear;

  /** "Chức danh" of the founder. */
  @Column(name = "founder_title", nullable = false, columnDefinition = "text")
  @ColumnDefault("''")
  private String founderTitle = "";

  /** "Câu chuyện nhà sáng lập". */
  @Column(name = "founder_story", nullable = false, columnDefinition = "text")
  @ColumnDefault("''")
  private String founderStory = "";

  /** "Mô tả kinh nghiệm". */
  @Column(nullable = false, columnDefinition = "text")
  @ColumnDefault("''")
  private String experience = "";

  /** "Tên trải nghiệm", the headline of the "Trải nghiệm tham quan" block. */
  @Column(name = "experience_name", nullable = false, columnDefinition = "text")
  @ColumnDefault("''")
  private String experienceName = "";

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, columnDefinition = "jsonb")
  private java.util.List<Section> sections = new java.util.ArrayList<>();

  public record Section(String heading, String body, java.util.List<java.util.UUID> mediaIds) {}
}
