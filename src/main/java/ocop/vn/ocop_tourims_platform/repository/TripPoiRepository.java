package ocop.vn.ocop_tourims_platform.repository;

import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface TripPoiRepository extends JpaRepository<Poi, UUID> {
  @EntityGraph(attributePaths = {"geometry", "business", "area"})
  @Query(
      "select p from Poi p left join p.business b where p.active=true and"
          + " p.publicationStatus=:state and p.geometry is not null and (b.id is null or"
          + " b.active=true) order by p.ratingAverage desc,p.ratingCount desc,p.id")
  List<Poi> candidates(PublicationStatus state, Pageable page);
}
