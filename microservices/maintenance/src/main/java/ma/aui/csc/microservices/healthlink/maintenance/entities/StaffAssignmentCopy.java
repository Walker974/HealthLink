package ma.aui.csc.microservices.healthlink.maintenance.entities;

import io.microhooks.sink.Sink;
import jakarta.persistence.*;
import lombok.*;

@Entity @Table(name = "staff_assignment_copies")
@Sink(stream = "hospital-service-StaffAssignments")
@Getter @Setter @NoArgsConstructor
public class StaffAssignmentCopy {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(unique = true, nullable = false)
    private String keycloakSubject;
    private String role;
    private Long hospitalId;
    private boolean active;
}
