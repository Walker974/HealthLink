package ma.aui.csc.microservices.healthlink.hospital.entities;

import io.microhooks.source.Source;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "staff_members")
@Source(mappings = {"StaffAssignments:ma.aui.csc.microservices.healthlink.hospital.projections.StaffAssignmentView"})
@Getter @Setter @NoArgsConstructor
public class StaffMember {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true, length = 255)
    private String keycloakSubject;
    @Column(nullable = false, length = 120)
    private String fullName;
    @Column(nullable = false, unique = true, length = 254)
    private String email;
    @Column(nullable = false, length = 40)
    private String role;
    private Long hospitalId;
    private boolean active = true;
}
