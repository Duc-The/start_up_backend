package ocop.vn.ocop_tourims_platform.repository;

import jakarta.persistence.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.entity.*;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DiscoveryContentRepository {
  private final EntityManager em;

  public List<ProductType> types() {
    return em.createQuery(
            "select t from ProductType t left join fetch t.parent where t.active=true order by"
                + " t.sortOrder,t.name,t.id",
            ProductType.class)
        .getResultList();
  }

  public List<Object[]> groupCounts() {
    return em.createQuery(
            "select p.productType.id,p.manufacturerPoi.id,count(p.id) from Product p left join"
                + " p.business b left join p.manufacturerPoi.business mb where p.active=true and"
                + " p.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and p.productType.active=true and p.manufacturerPoi.active=true and"
                + " p.manufacturerPoi.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and (b.id is null or b.active=true) and (mb.id is null or mb.active=true) group"
                + " by p.productType.id,p.manufacturerPoi.id",
            Object[].class)
        .getResultList();
  }

  public List<ProductListing> offers(Collection<UUID> ids) {
    if (ids.isEmpty()) return List.of();
    return em.createQuery(
            "select l from ProductListing l join fetch l.product join fetch l.poi p left join fetch"
                + " p.geometry left join fetch p.business b where l.product.id in :ids and"
                + " l.active=true and p.active=true and"
                + " p.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and (b.id is null or b.active=true) order by l.priceVnd,l.id",
            ProductListing.class)
        .setParameter("ids", ids)
        .getResultList();
  }

  public List<Story> stories(UUID poi) {
    return em.createQuery(
            "select s from Story s left join s.business b where s.poi.id=:id and"
                + " s.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and (b.id is null or b.active=true) order by s.createdAt desc,s.id",
            Story.class)
        .setParameter("id", poi)
        .setMaxResults(10)
        .getResultList();
  }

  public List<TourismEvent> events(UUID poi) {
    return em.createQuery(
            "select e from TourismEvent e left join e.business b where e.poi.id=:id and"
                + " e.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and e.active=true and (e.endsAt is null or e.endsAt>=:now)"
                + " and (b.id is null or b.active=true) order by e.startsAt nulls last,e.id",
            TourismEvent.class)
        .setParameter("id", poi)
        .setParameter("now", java.time.Instant.now())
        .setMaxResults(30)
        .getResultList();
  }

  /** Published events at these places that are on today (Vietnam time), earliest first. */
  public List<TourismEvent> eventsToday(Collection<UUID> pois) {
    if (pois.isEmpty()) return List.of();
    var zone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
    var endOfToday = java.time.LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
    return em.createQuery(
            "select e from TourismEvent e left join e.business b where e.poi.id in :ids and"
                + " e.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and e.active=true and e.startsAt<:endOfToday and (e.endsAt is null or"
                + " e.endsAt>=:now) and (b.id is null or b.active=true) order by e.startsAt",
            TourismEvent.class)
        .setParameter("ids", pois)
        .setParameter("endOfToday", endOfToday)
        .setParameter("now", java.time.Instant.now())
        .getResultList();
  }

  public List<Certification> placeCertificates(UUID poi) {
    return em.createQuery(
            "select c from Certification c where c.poi.id=:id and"
                + " c.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and c.issuedOn<=:day and (c.expiresOn is null or c.expiresOn>=:day) order by"
                + " c.issuedOn desc",
            Certification.class)
        .setParameter("id", poi)
        .setParameter("day", java.time.LocalDate.now())
        .getResultList();
  }

  public List<MediaLink> media(Collection<UUID> ids) {
    if (ids.isEmpty()) return List.of();
    return em.createQuery(
            "select l from MediaLink l join fetch l.asset a where l.targetId in :ids and"
                + " a.status='READY' order by l.sortOrder,l.id",
            MediaLink.class)
        .setParameter("ids", ids)
        .getResultList();
  }

  public List<Tour> tours() {
    return em.createQuery(
            "select t from Tour t left join t.business b where"
                + " t.publicationStatus=ocop.vn.ocop_tourims_platform.entity.PublicationStatus.PUBLISHED"
                + " and t.status=:published and (b.id is null or b.active=true) order by"
                + " t.createdAt desc,t.id",
            Tour.class)
        .setParameter("published", Tour.Status.PUBLISHED)
        .setMaxResults(50)
        .getResultList();
  }

  public List<TourStop> stops(Collection<UUID> ids) {
    if (ids.isEmpty()) return List.of();
    return em.createQuery(
            "select s from TourStop s join fetch s.tour join fetch s.poi p left join fetch"
                + " p.geometry left join fetch p.business where s.tour.id in :ids order by"
                + " s.stopOrder",
            TourStop.class)
        .setParameter("ids", ids)
        .getResultList();
  }
}
