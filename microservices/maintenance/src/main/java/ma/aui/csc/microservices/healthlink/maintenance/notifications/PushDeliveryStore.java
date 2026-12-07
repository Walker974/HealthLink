package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class PushDeliveryStore {
    private final PushDeliveryRepository repository;
    private final PushDeviceRepository devices;
    public record Claim(String id, String leaseId, String deviceId, String subject, Long hospitalId, int attempts, Instant createdAt) {}
    @Transactional
    public Claim claim() {
        return repository.nextReady(Instant.now()).map(job -> {
            job.setState("PROCESSING"); job.setLeaseId(UUID.randomUUID().toString());
            job.setLeaseUntil(Instant.now().plusSeconds(90)); job.setAttempts(job.getAttempts() + 1);
            return new Claim(job.getId(), job.getLeaseId(), job.getDeviceId(), job.getSubject(), job.getHospitalId(), job.getAttempts(), job.getCreatedAt());
        }).orElse(null);
    }
    @Transactional
    public void finish(Claim claim, String state) {
        repository.locked(claim.id()).filter(job -> claim.leaseId().equals(job.getLeaseId())).ifPresent(job -> {
            job.setState(state); job.setLeaseUntil(null);
            if (state.equals("PENDING")) job.setNextAttempt(Instant.now().plusSeconds(60L << Math.min(claim.attempts() - 1, 5)));
        });
    }
    @Transactional
    public void purgeHistory() {
        repository.deleteByCreatedAtBeforeAndStateIn(Instant.now().minus(7, ChronoUnit.DAYS), List.of("SENT", "FAILED", "DISCARDED"));
        devices.deleteByLastSeenBefore(Instant.now().minus(30, ChronoUnit.DAYS));
    }
}
