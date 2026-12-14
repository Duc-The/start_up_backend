package ocop.vn.ocop_tourims_platform.entity;

import jakarta.persistence.*;
import java.util.Objects;
import lombok.Getter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/** A product a signed-in user saved with the heart button. */
@Getter
@Entity
@BatchSize(size = 100)
@Table(
    name = "user_favorite_products",
    uniqueConstraints = @UniqueConstraint(columnNames = {"user_ref_id", "product_ref_id"}))
public class UserFavoriteProduct extends BaseEntity {
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_ref_id", nullable = false, updatable = false)
  @OnDelete(action = OnDeleteAction.CASCADE)
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "product_ref_id", nullable = false, updatable = false)
  @OnDelete(action = OnDeleteAction.CASCADE)
  private Product product;

  protected UserFavoriteProduct() {}

  public UserFavoriteProduct(User user, Product product) {
    this.user = Objects.requireNonNull(user, "Người dùng không được để trống");
    this.product = Objects.requireNonNull(product, "Sản phẩm không được để trống");
  }
}
