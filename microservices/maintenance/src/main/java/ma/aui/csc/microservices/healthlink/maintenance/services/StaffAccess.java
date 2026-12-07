package ma.aui.csc.microservices.healthlink.maintenance.services;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.security.access.AccessDeniedException;
import ma.aui.csc.microservices.healthlink.security.CurrentUser;
import ma.aui.csc.microservices.healthlink.maintenance.repositories.StaffAssignmentRepository;

@Component @RequiredArgsConstructor
public class StaffAccess {
    private final StaffAssignmentRepository assignments;
    public Long hospital() {
        var staff = assignments.findByKeycloakSubjectAndActiveTrue(CurrentUser.subject())
                .orElseThrow(() -> new AccessDeniedException("An active staff assignment must reach Maintenance before access is allowed"));
        CurrentUser.requireMatchingRole(staff.getRole());
        if (!java.util.List.of("HOSPITAL_MANAGER", "MAINTENANCE_TECHNICIAN").contains(staff.getRole()))
            throw new AccessDeniedException("This role does not have hospital-wide maintenance access");
        if (staff.getHospitalId() == null) throw new AccessDeniedException("A hospital assignment is required");
        return staff.getHospitalId();
    }
    public void requireHospital(Long id) {
        if (!Objects.equals(hospital(), id)) throw new AccessDeniedException("This work order belongs to another hospital");
    }
    public void requireRole(String role) {
        var staff = assignments.findByKeycloakSubjectAndActiveTrue(CurrentUser.subject())
                .orElseThrow(() -> new AccessDeniedException("An active staff assignment is required"));
        CurrentUser.requireMatchingRole(staff.getRole());
        if (!staff.getRole().equals(role)) throw new AccessDeniedException("The staff assignment does not allow this operation");
    }
}
