package ocop.vn.ocop_tourims_platform.repository.specification;

import jakarta.persistence.criteria.*;
import java.util.*;
import ocop.vn.ocop_tourims_platform.common.SearchText;
import ocop.vn.ocop_tourims_platform.entity.*;
import org.springframework.data.jpa.domain.Specification;

public final class DiscoveryProductSpecification {
  private DiscoveryProductSpecification() {}

  public static Specification<Product> filter(String keyword, Collection<UUID> types, UUID poiId) {
    return (r, q, b) -> {
      List<Predicate> p = new ArrayList<>();
      p.add(b.isTrue(r.get("active")));
      p.add(b.equal(r.get("publicationStatus"), PublicationStatus.PUBLISHED));
      Join<Product, Business> owner = r.join("business", JoinType.LEFT);
      p.add(b.or(b.isNull(owner.get("id")), b.isTrue(owner.get("active"))));
      Join<Product, Poi> maker = r.join("manufacturerPoi");
      Join<Poi, Business> makerOwner = maker.join("business", JoinType.LEFT);
      p.add(b.isTrue(maker.get("active")));
      p.add(b.equal(maker.get("publicationStatus"), PublicationStatus.PUBLISHED));
      p.add(b.or(b.isNull(makerOwner.get("id")), b.isTrue(makerOwner.get("active"))));
      p.add(b.isTrue(r.get("productType").get("active")));
      if (types != null) p.add(r.get("productType").get("id").in(types));
      if (keyword != null && !keyword.isBlank())
        p.add(
            b.or(
                b.like(normalized(b, r.get("name")), SearchText.pattern(keyword), '!'),
                b.like(
                    normalized(b, r.get("productType").get("name")),
                    SearchText.pattern(keyword),
                    '!')));
      if (poiId != null) {
        Subquery<Integer> sale = q.subquery(Integer.class);
        Root<ProductListing> l = sale.from(ProductListing.class);
        sale.select(b.literal(1))
            .where(
                b.equal(l.get("product"), r),
                b.isTrue(l.get("active")),
                b.equal(l.get("poi").get("id"), poiId));
        p.add(b.or(b.equal(maker.get("id"), poiId), b.exists(sale)));
      }
      return b.and(p.toArray(Predicate[]::new));
    };
  }

  private static Expression<String> normalized(CriteriaBuilder b, Expression<String> value) {
    return b.function(
        "translate",
        String.class,
        b.lower(value),
        b.literal(SearchText.ACCENTS),
        b.literal(SearchText.PLAIN));
  }
}
