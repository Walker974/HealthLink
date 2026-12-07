package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.aui.csc.microservices.healthlink.maintenance.repositories.StaffAssignmentRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component @RequiredArgsConstructor @Slf4j
public class PushDispatcher {
    private final PushDeliveryStore store;
    private final PushDeviceRepository devices;
    private final StaffAssignmentRepository staff;
    private final PushSender sender;

    @Scheduled(fixedDelayString = "${healthlink.notifications.poll-ms:5000}", initialDelay = 10000)
    public void dispatch() {
        if (!sender.ready()) return;
        for (int count = 0; count < 20; count++) {
            var claim = store.claim();
            if (claim == null) break;
            deliver(claim);
        }
    }

    void deliver(PushDeliveryStore.Claim claim) {
        if (claim.attempts() > 5) { store.finish(claim, "FAILED"); return; }
        var device = devices.findById(claim.deviceId()).orElse(null);
        var assignment = staff.findByKeycloakSubjectAndActiveTrue(claim.subject()).orElse(null);
        if (device == null || assignment == null || !device.getSubject().equals(claim.subject()) ||
                !claim.hospitalId().equals(assignment.getHospitalId()) ||
                !Set.of("HOSPITAL_MANAGER", "MAINTENANCE_TECHNICIAN").contains(assignment.getRole()) ||
                claim.createdAt().isBefore(Instant.now().minus(1, ChronoUnit.HOURS)) ||
                device.getLastSeen().isBefore(Instant.now().minus(30, ChronoUnit.DAYS))) {
            store.finish(claim, "DISCARDED"); return;
        }
        PushSender.Result result;
        try { result = sender.send(device.getToken(), claim.subject(), claim.id()); }
        catch (RuntimeException failure) { result = PushSender.Result.RETRY; }
        if (result == PushSender.Result.INVALID_TOKEN) devices.deleteById(device.getId());
        String state = switch (result) {
            case SENT -> "SENT";
            case INVALID_TOKEN -> "DISCARDED";
            case PERMANENT_FAILURE -> "FAILED";
            case RETRY -> claim.attempts() >= 5 ? "FAILED" : "PENDING";
        };
        store.finish(claim, state);
        if (state.equals("FAILED")) log.warn("Push delivery {} failed after {} attempts; check Firebase configuration and delivery status", claim.id(), claim.attempts());
    }

    @Scheduled(fixedDelay = 86400000, initialDelay = 60000)
    public void purgeHistory() { store.purgeHistory(); }
}
