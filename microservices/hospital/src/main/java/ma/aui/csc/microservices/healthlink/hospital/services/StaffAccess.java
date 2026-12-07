package ma.aui.csc.microservices.healthlink.hospital.services;

import java.util.Objects;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.hospital.entities.StaffMember;
import ma.aui.csc.microservices.healthlink.hospital.repositories.StaffMemberRepository;
import ma.aui.csc.microservices.healthlink.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component @RequiredArgsConstructor
public class StaffAccess {
    private final StaffMemberRepository staff;
    public StaffMember current() {
        var member = staff.findByKeycloakSubjectAndActiveTrue(CurrentUser.subject())
                .orElseThrow(() -> new AccessDeniedException("Ask a platform administrator to link your account to a microservices staff profile"));
        CurrentUser.requireMatchingRole(member.getRole());
        return member;
    }
    public Long hospital() {
        var member = current();
        if (!java.util.List.of("HOSPITAL_MANAGER", "MAINTENANCE_TECHNICIAN").contains(member.getRole()))
            throw new AccessDeniedException("This staff role does not have hospital-wide equipment access");
        if (member.getHospitalId() == null) throw new AccessDeniedException("A hospital assignment is required");
        return member.getHospitalId();
    }
    public void requireRole(String role) {
        if (!current().getRole().equals(role)) throw new AccessDeniedException("The local staff assignment does not allow this role");
    }
    public void requireHospital(Long hospitalId) {
        if (!Objects.equals(hospital(), hospitalId)) throw new AccessDeniedException("This resource belongs to another hospital");
    }
}
