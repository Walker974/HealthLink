package ma.aui.csc.microservices.healthlink.hospital.projections;

import io.microhooks.source.Projection;
import lombok.Data;

/** Only authorization data is shared with Maintenance; no names, emails or credentials. */
@Projection @Data
public class StaffAssignmentView {
    private String keycloakSubject;
    private String role;
    private Long hospitalId;
    private boolean active;
}
