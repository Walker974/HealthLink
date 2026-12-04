package ma.aui.csc.microservices.healthlink.hospital.repositories;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ma.aui.csc.microservices.healthlink.hospital.entities.Equipment;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    // Derived query: Spring builds "SELECT ... WHERE hospital_id = ?" from the method name
    List<Equipment> findByHospitalId(Long hospitalId);

    boolean existsBySerialNumber(String serialNumber);
}
