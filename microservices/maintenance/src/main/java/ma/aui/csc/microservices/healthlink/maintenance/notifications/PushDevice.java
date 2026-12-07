package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity @Table(name = "push_devices") @Getter @Setter
public class PushDevice {
    @Id @Column(length = 36) private String id;
    @Column(nullable = false, length = 255) private String subject;
    @Column(nullable = false, unique = true, length = 64) private String tokenHash;
    @Column(nullable = false, length = 4096) private String token;
    @Column(nullable = false) private Instant lastSeen;
    private Instant lastTest;
}
