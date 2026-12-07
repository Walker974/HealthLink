package ma.aui.csc.microservices.healthlink.hospital.repositories;

import java.util.Optional;
import ma.aui.csc.microservices.healthlink.hospital.entities.StaffMember;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffMemberRepository extends JpaRepository<StaffMember, Long> {
    Optional<StaffMember> findByKeycloakSubjectAndActiveTrue(String subject);
}
