package ocop.vn.ocop_tourims_platform.repository;

import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.UserFavoriteProduct;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface FavoriteProductRepository extends JpaRepository<UserFavoriteProduct, UUID> {
  /** Saved products that are still published, newest first by the caller's pageable. */
  @Query(
      "select f from UserFavoriteProduct f join f.product p left join p.business b where"
          + " f.user.id=:user and p.active=true and (b is null or b.active=true)")
  Page<UserFavoriteProduct> visible(@Param("user") UUID user, Pageable pageable);

  @Query("select f.product.id from UserFavoriteProduct f where f.user.id=:user")
  List<UUID> productIds(@Param("user") UUID user);

  boolean existsByUserIdAndProductId(UUID user, UUID product);

  @Modifying
  @Query("delete from UserFavoriteProduct f where f.user.id=:user and f.product.id=:product")
  int remove(@Param("user") UUID user, @Param("product") UUID product);
}
