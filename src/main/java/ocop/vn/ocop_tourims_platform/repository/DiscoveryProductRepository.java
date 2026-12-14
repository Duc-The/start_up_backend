package ocop.vn.ocop_tourims_platform.repository;

import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.Product;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.*;

public interface DiscoveryProductRepository
    extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {
  @Override
  @EntityGraph(
      attributePaths = {
        "productType",
        "manufacturerPoi",
        "manufacturerPoi.geometry",
        "manufacturerPoi.business",
        "business"
      })
  Page<Product> findAll(Specification<Product> spec, Pageable pageable);

  /** Published products made at a place that have no active listing there. */
  @Query(
      "select p from Product p left join p.business b where p.manufacturerPoi.id = :poiId"
          + " and p.active = true and (b is null or b.active = true)"
          + " and not exists (select 1 from ProductListing l where l.product = p"
          + " and l.poi.id = :poiId and l.active = true) order by p.name")
  List<Product> madeAtWithoutListing(UUID poiId);

  /** Published products made at a place and marked featured or given a highlight label. */
  @Query(
      "select p from Product p left join p.business b where p.manufacturerPoi.id = :poiId"
          + " and p.active = true and (b is null or b.active = true)"
          + " and (p.featured = true or trim(p.label) <> '')")
  List<Product> featuredAt(UUID poiId);

  @Query("select distinct p from Product p left join fetch p.images where p.id in :ids")
  List<Product> loadImages(Collection<UUID> ids);

  @Query("select distinct p from Product p left join fetch p.certifications where p.id in :ids")
  List<Product> loadCertificates(Collection<UUID> ids);
}
