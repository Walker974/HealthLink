package ma.aui.csc.microservices.healthlink.hospital.rest;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.hospital.entities.StaffMember;
import ma.aui.csc.microservices.healthlink.hospital.repositories.*;
import ma.aui.csc.microservices.healthlink.hospital.services.StaffAccess;
import ma.aui.csc.microservices.healthlink.security.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @RequestMapping("/api/staff") @RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffRestController {
    private final StaffMemberRepository repository;
    private final HospitalRepository hospitals;
    private final StaffAccess access;

    @GetMapping("/me")
    public StaffResponse me() { return StaffResponse.from(access.current()); }

    @GetMapping @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<StaffResponse> list() { return repository.findAll().stream().map(StaffResponse::from).toList(); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public StaffResponse create(@Valid @RequestBody CreateStaff request) {
        if (!KeycloakSecurity.ROLES.contains(request.role())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown staff role");
        boolean hospitalRole = List.of("HOSPITAL_MANAGER", "RADIOLOGY_OPERATOR", "MAINTENANCE_TECHNICIAN").contains(request.role());
        if (hospitalRole != (request.hospitalId() != null) || request.departmentId() != null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hospital staff require a hospital; departments are not implemented in this service");
        if (hospitalRole && !hospitals.existsById(request.hospitalId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hospital not found");
        var member = new StaffMember();
        member.setKeycloakSubject(request.keycloakSubject().strip()); member.setFullName(request.fullName().strip());
        member.setEmail(request.email().strip()); member.setRole(request.role()); member.setHospitalId(request.hospitalId());
        return StaffResponse.from(repository.saveAndFlush(member));
    }

    @PostMapping("/{id}/deactivate") @Transactional @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public StaffResponse deactivate(@PathVariable Long id) {
        var member = repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (member.getKeycloakSubject().equals(CurrentUser.subject())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot deactivate yourself");
        member.setActive(false);
        return StaffResponse.from(repository.saveAndFlush(member));
    }

    public record CreateStaff(@NotBlank @Size(max=255) String keycloakSubject,
            @NotBlank @Size(max=120) String fullName, @NotBlank @Email @Size(max=254) String email,
            @NotBlank String role, @Positive Long hospitalId, Long departmentId) {}
    public record StaffResponse(Long id, String keycloakSubject, String fullName, String email,
            String role, Long hospitalId, Long departmentId, boolean active) {
        static StaffResponse from(StaffMember member) {
            return new StaffResponse(member.getId(), member.getKeycloakSubject(), member.getFullName(), member.getEmail(),
                    member.getRole(), member.getHospitalId(), null, member.isActive());
        }
    }
}
