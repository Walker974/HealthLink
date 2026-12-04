package ma.aui.csc.microservices.healthlink.map.repositories;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ma.aui.csc.microservices.healthlink.map.entities.HospitalCopy;

public interface HospitalCopyRepository extends JpaRepository<HospitalCopy, Long> {

    // "microhooksSourceId" is not written in HospitalCopy.java: the Microhooks Builder adds it to the
    // compiled class. Spring Data reads the compiled class at runtime, so this derived query works.
    Optional<HospitalCopy> findByMicrohooksSourceId(long microhooksSourceId);
}
