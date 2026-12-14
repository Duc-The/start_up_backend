package ocop.vn.ocop_tourims_platform.service;

import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.request.ReviewForm;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.MyReview;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.*;
import ocop.vn.ocop_tourims_platform.repository.management.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A signed-in visitor rates a place once (1-5 stars and a comment) and may change or remove it.
 * Every write recomputes the place's rating average and count from its published reviews, and
 * clears the public caches so the new stars show at once.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PoiReviewService {
  private final PoiManagementRepository pois;
  private final PoiReviewRepository reviews;
  private final PoiReviewManagementRepository summaries;
  private final UserRepository users;
  private final HomeCache homeCache;
  private final PublicCaches publicCaches;

  @Transactional(readOnly = true)
  public MyReview mine(UUID poiId, UUID userId) {
    return reviews.findByPoiIdAndAuthorId(poiId, userId).map(PoiReviewService::view).orElse(null);
  }

  public MyReview save(UUID poiId, UUID userId, ReviewForm form) {
    Poi poi = lockVisible(poiId);
    User author =
        users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
    String comment = form.comment() == null ? "" : form.comment().strip();
    var review =
        reviews
            .findByPoiIdAndAuthorId(poiId, userId)
            .map(
                r -> {
                  // A review an admin hid stays hidden when its author edits it.
                  r.updateReview(form.rating(), comment);
                  return r;
                })
            .orElseGet(() -> new PoiReview(author, poi, form.rating(), comment));
    review = reviews.saveAndFlush(review);
    refresh(poi);
    return view(review);
  }

  public void delete(UUID poiId, UUID userId) {
    Poi poi = lockVisible(poiId);
    var review =
        reviews
            .findByPoiIdAndAuthorId(poiId, userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    reviews.delete(review);
    reviews.flush();
    refresh(poi);
  }

  /** Locks the place so two reviews at once cannot write a stale summary. */
  private Poi lockVisible(UUID poiId) {
    return pois.findForUpdate(poiId)
        .filter(Poi::isActive)
        .filter(p -> p.getPublicationStatus() == PublicationStatus.PUBLISHED)
        .filter(p -> p.getBusiness() == null || p.getBusiness().isActive())
        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
  }

  private void refresh(Poi poi) {
    var summary = summaries.ratingSummary(poi.getId());
    poi.updateRatingSummary(
        BigDecimal.valueOf(summary.getAverage()), Math.toIntExact(summary.getTotal()));
    homeCache.invalidate();
    publicCaches.evictAll();
  }

  private static MyReview view(PoiReview r) {
    return new MyReview(
        r.getId(), r.getRating(), r.getComment(), r.getStatus().name(), r.getUpdatedAt());
  }
}
