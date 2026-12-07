package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface PushDeliveryRepository extends JpaRepository<PushDelivery, String> {
    boolean existsByDedupeKey(String key);
    @Query(value = "select * from push_deliveries where " +
            "(state = 'PENDING' and next_attempt <= :now) or " +
            "(state = 'PROCESSING' and lease_until < :now) " +
            "order by next_attempt limit 1 for update skip locked", nativeQuery = true)
    Optional<PushDelivery> nextReady(Instant now);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PushDelivery d where d.id = :id")
    Optional<PushDelivery> locked(String id);
    long deleteByCreatedAtBeforeAndStateIn(Instant before, java.util.Collection<String> states);
}
