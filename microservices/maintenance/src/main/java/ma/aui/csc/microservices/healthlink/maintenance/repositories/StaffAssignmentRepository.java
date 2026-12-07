package ma.aui.csc.microservices.healthlink.maintenance.repositories;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import ma.aui.csc.microservices.healthlink.maintenance.entities.StaffAssignmentCopy;
public interface StaffAssignmentRepository extends JpaRepository<StaffAssignmentCopy, Long> {
    Optional<StaffAssignmentCopy> findByKeycloakSubjectAndActiveTrue(String subject);
}
