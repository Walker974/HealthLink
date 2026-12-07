package ma.aui.csc.microservices.healthlink.hospital.services;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.security.access.prepost.PreAuthorize;
import ma.aui.csc.microservices.healthlink.security.CurrentUser;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.hospital.services.NotFoundException;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.HospitalRequest;
import ma.aui.csc.microservices.healthlink.hospital.entities.Hospital;
import ma.aui.csc.microservices.healthlink.hospital.repositories.HospitalRepository;

/**
 * Business logic for hospitals. Notice: no Kafka, no events, no messaging code at all.
 * Saving a Hospital is enough: Microhooks (through the JPA listener the Builder added to Hospital)
 * streams the public copy to the sinks by itself.
 */
@Service
@RequiredArgsConstructor   // Lombok: constructor injection of the final fields (dependency injection)
@Transactional
public class HospitalService {

    private final HospitalRepository hospitalRepository;
    private final StaffAccess access;

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','HOSPITAL_MANAGER','MAINTENANCE_TECHNICIAN')")
    public List<Hospital> findAll() {
        return CurrentUser.hasRole("PLATFORM_ADMIN") ? hospitalRepository.findAll() : List.of(findById(access.hospital()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','HOSPITAL_MANAGER','MAINTENANCE_TECHNICIAN')")
    public Hospital findById(Long id) {
        if (!CurrentUser.hasRole("PLATFORM_ADMIN")) access.requireHospital(id);
        return hospitalRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Hospital " + id + " not found"));
    }

    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public Hospital create(HospitalRequest request) {
        if (hospitalRepository.existsByCode(request.code())) {
            throw new IllegalArgumentException("Hospital code already used: " + request.code());
        }
        Hospital hospital = new Hospital();
        apply(hospital, request);
        return hospitalRepository.save(hospital);   // → INSERT → @PostPersist → event "record created"
    }

    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public Hospital update(Long id, HospitalRequest request) {
        Hospital hospital = findById(id);
        apply(hospital, request);
        return hospital;   // saved automatically at commit → UPDATE → @PostUpdate → event "record updated"
    }

    private void apply(Hospital hospital, HospitalRequest request) {
        if ((request.latitude() == null) != (request.longitude() == null)) {
            throw new IllegalArgumentException("Latitude and longitude must be provided together");
        }
        hospital.setCode(request.code());
        hospital.setName(request.name());
        hospital.setCity(request.city());
        hospital.setAddress(request.address());
        hospital.setLatitude(request.latitude());
        hospital.setLongitude(request.longitude());
        hospital.setInternalNotes(request.internalNotes());
    }
}
