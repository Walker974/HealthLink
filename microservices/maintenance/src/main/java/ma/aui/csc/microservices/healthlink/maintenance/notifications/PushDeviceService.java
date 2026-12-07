package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.maintenance.services.StaffAccess;
import ma.aui.csc.microservices.healthlink.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service @RequiredArgsConstructor
public class PushDeviceService {
    private final PushDeviceRepository devices;
    private final StaffAccess access;
    private final PushSender sender;
    private final NotificationOutbox outbox;

    public boolean enabled() { access.hospital(); return sender.ready(); }
    @Transactional
    public void register(String installationId, String token) {
        access.hospital();
        requireEnabled();
        String subject = CurrentUser.subject();
        String hash = hash(token);
        var existingToken = devices.findByTokenHash(hash);
        if (existingToken.isPresent() && (!existingToken.get().getSubject().equals(subject) || !existingToken.get().getId().equals(installationId)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reset notifications on this device before linking it again");
        var device = devices.findById(installationId).orElse(null);
        if (device != null && !device.getSubject().equals(subject)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (device == null) {
            if (devices.countBySubject(subject) >= 20) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Device limit reached");
            device = new PushDevice(); device.setId(installationId); device.setSubject(subject);
        }
        device.setToken(token); device.setTokenHash(hash); device.setLastSeen(Instant.now());
        devices.saveAndFlush(device);
    }
    @Transactional
    public void unregister(String installationId) {
        // A deactivated staff member can still revoke their own device with a valid JWT.
        devices.findById(installationId).ifPresent(device -> {
            if (!device.getSubject().equals(CurrentUser.subject())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            devices.delete(device);
        });
    }
    @Transactional
    public void test(String installationId) {
        Long hospitalId = access.hospital(); requireEnabled();
        var device = devices.findById(installationId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!device.getSubject().equals(CurrentUser.subject())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (device.getLastTest() != null && device.getLastTest().isAfter(Instant.now().minusSeconds(60)))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Wait one minute before testing again");
        device.setLastTest(Instant.now());
        outbox.add(device, hospitalId, UUID.randomUUID().toString(), "TEST");
    }
    private void requireEnabled() {
        if (!sender.ready()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firebase notifications are not configured yet");
    }
    private static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
