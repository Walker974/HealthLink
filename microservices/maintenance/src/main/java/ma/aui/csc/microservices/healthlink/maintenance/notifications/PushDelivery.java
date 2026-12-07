package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** A delivery is committed in the same database transaction as the work-order change. */
@Entity @Table(name = "push_deliveries", indexes = @Index(name = "push_delivery_due", columnList = "state,next_attempt"))
@Getter @Setter
public class PushDelivery {
    @Id @Column(length = 36) private String id;
    @Column(nullable = false, unique = true, length = 160) private String dedupeKey;
    @Column(nullable = false, length = 36) private String deviceId;
    @Column(nullable = false, length = 255) private String subject;
    @Column(nullable = false) private Long hospitalId;
    @Column(nullable = false, length = 30) private String kind;
    @Column(nullable = false, length = 20) private String state = "PENDING";
    @Column(nullable = false) private Instant createdAt = Instant.now();
    @Column(nullable = false) private Instant nextAttempt = Instant.now();
    private Instant leaseUntil;
    @Column(length = 36) private String leaseId;
    private int attempts;
    @Version private long version;
}
