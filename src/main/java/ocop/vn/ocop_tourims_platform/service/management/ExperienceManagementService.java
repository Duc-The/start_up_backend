package ocop.vn.ocop_tourims_platform.service.management;

import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.response.CustomerResponse.Registration;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.PageData;
import ocop.vn.ocop_tourims_platform.entity.ExperienceRegistration;
import ocop.vn.ocop_tourims_platform.repository.ExperienceRegistrationRepository;
import ocop.vn.ocop_tourims_platform.service.CustomerService;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Experience registrations for the places a manager runs: admins see all, partners their own. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExperienceManagementService {
  private final ManagementAccess access;
  private final ExperienceRegistrationRepository registrations;

  public PageData<Registration> list(
      ExperienceRegistration.Status status, String keyword, int page, int size) {
    boolean admin = access.admin();
    Set<UUID> ids = admin ? Set.of() : access.businessIds();
    Specification<ExperienceRegistration> spec =
        (r, q, b) ->
            b.and(
                admin ? b.conjunction() : r.get("poi").get("business").get("id").in(ids),
                status == null ? b.conjunction() : b.equal(r.get("status"), status),
                keyword == null || keyword.isBlank()
                    ? b.conjunction()
                    : b.or(
                        b.like(b.lower(r.get("fullName")), "%" + keyword.toLowerCase() + "%"),
                        b.like(r.get("phone"), "%" + keyword.strip() + "%"),
                        b.like(b.lower(r.get("poi").get("name")), "%" + keyword.toLowerCase() + "%")));
    var data = registrations.findAll(spec, ManagementService.pageable(page, size));
    return new PageData<>(
        data.getContent().stream().map(CustomerService::registration).toList(),
        data.getTotalElements(),
        page,
        size);
  }

  @Transactional
  public Registration status(UUID id, ExperienceRegistration.Status status) {
    var r =
        registrations
            .findById(id)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    access.content(r.getPoi());
    r.setStatus(status);
    access.stamp(r, false);
    return CustomerService.registration(r);
  }
}
