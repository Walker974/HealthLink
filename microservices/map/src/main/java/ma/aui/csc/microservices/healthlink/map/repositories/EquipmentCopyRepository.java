package ma.aui.csc.microservices.healthlink.map.repositories;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ma.aui.csc.microservices.healthlink.map.entities.EquipmentCopy;

public interface EquipmentCopyRepository extends JpaRepository<EquipmentCopy, Long> {

    List<EquipmentCopy> findByHospitalId(Long hospitalId);
}
