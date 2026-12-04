package ma.aui.csc.microservices.healthlink.hospital.repositories;

import org.springframework.data.jpa.repository.JpaRepository;

import ma.aui.csc.microservices.healthlink.hospital.entities.Hospital;

/** Spring Data generates the implementation at runtime (repository pattern, as in XCommerce). */
public interface HospitalRepository extends JpaRepository<Hospital, Long> {

    boolean existsByCode(String code);
}
