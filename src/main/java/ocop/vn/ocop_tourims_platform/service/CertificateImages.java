package ocop.vn.ocop_tourims_platform.service;

import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.entity.Certification;
import ocop.vn.ocop_tourims_platform.repository.DiscoveryContentRepository;
import org.springframework.stereotype.Component;

/**
 * The scanned certificate an admin attached to a certification (Ảnh / video of the certification
 * form): the first image by sort order, looked up for many certifications in one query.
 */
@Component
@RequiredArgsConstructor
public class CertificateImages {
  private final DiscoveryContentRepository content;

  public Map<UUID, String> of(Collection<Certification> certifications) {
    var ids = certifications.stream().map(Certification::getId).distinct().toList();
    var images = new HashMap<UUID, String>();
    for (var link : content.media(ids))
      if (!"video".equals(link.getAsset().getResourceType()))
        images.putIfAbsent(link.getTargetId(), link.getAsset().getSecureUrl());
    return images;
  }
}
