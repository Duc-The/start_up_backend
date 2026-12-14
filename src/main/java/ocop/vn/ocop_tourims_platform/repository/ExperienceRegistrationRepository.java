package ocop.vn.ocop_tourims_platform.repository;

import java.util.UUID;
import ocop.vn.ocop_tourims_platform.entity.ExperienceRegistration;
import org.springframework.data.jpa.repository.*;

public interface ExperienceRegistrationRepository
    extends JpaRepository<ExperienceRegistration, UUID>,
        JpaSpecificationExecutor<ExperienceRegistration> {
  org.springframework.data.domain.Page<ExperienceRegistration> findByUserId(
      UUID user, org.springframework.data.domain.Pageable pageable);
}
