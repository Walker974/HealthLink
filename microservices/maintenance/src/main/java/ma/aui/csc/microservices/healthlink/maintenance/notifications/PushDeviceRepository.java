package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PushDeviceRepository extends JpaRepository<PushDevice, String> {
    Optional<PushDevice> findByTokenHash(String tokenHash);
    long countBySubject(String subject);
    long deleteByLastSeenBefore(Instant before);
    @Query("select d from PushDevice d, StaffAssignmentCopy s where d.subject = s.keycloakSubject " +
           "and s.active = true and s.hospitalId = :hospitalId and d.lastSeen > :since " +
           "and s.role in ('HOSPITAL_MANAGER','MAINTENANCE_TECHNICIAN')")
    List<PushDevice> eligible(Long hospitalId, Instant since);
}
