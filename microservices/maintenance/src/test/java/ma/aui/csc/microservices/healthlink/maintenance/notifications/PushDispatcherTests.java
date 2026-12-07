package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.Optional;
import ma.aui.csc.microservices.healthlink.maintenance.entities.StaffAssignmentCopy;
import ma.aui.csc.microservices.healthlink.maintenance.repositories.StaffAssignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PushDispatcherTests {
    private final PushDeliveryStore store = mock(PushDeliveryStore.class);
    private final PushDeviceRepository devices = mock(PushDeviceRepository.class);
    private final StaffAssignmentRepository staff = mock(StaffAssignmentRepository.class);
    private final PushSender sender = mock(PushSender.class);
    private final PushDispatcher dispatcher = new PushDispatcher(store, devices, staff, sender);
    private final PushDeliveryStore.Claim claim = new PushDeliveryStore.Claim("event", "lease", "device", "user-a", 10L, 1, Instant.now());
    private PushDevice device;
    private StaffAssignmentCopy member;

    @BeforeEach void setup() {
        device = new PushDevice(); device.setId("device"); device.setSubject("user-a"); device.setToken("private-test-token"); device.setLastSeen(Instant.now());
        member = new StaffAssignmentCopy(); member.setKeycloakSubject("user-a"); member.setActive(true); member.setHospitalId(10L); member.setRole("MAINTENANCE_TECHNICIAN");
        when(devices.findById("device")).thenReturn(Optional.of(device));
        when(staff.findByKeycloakSubjectAndActiveTrue("user-a")).thenReturn(Optional.of(member));
    }
    @Test void sendsOnlyToTheActiveAssignedRecipient() {
        when(sender.send("private-test-token", "user-a", "event")).thenReturn(PushSender.Result.SENT);
        dispatcher.deliver(claim); verify(store).finish(claim, "SENT");
    }
    @Test void deactivationCancelsAnAlreadyQueuedPush() {
        when(staff.findByKeycloakSubjectAndActiveTrue("user-a")).thenReturn(Optional.empty());
        dispatcher.deliver(claim); verifyNoInteractions(sender); verify(store).finish(claim, "DISCARDED");
    }
    @Test void hospitalReassignmentCancelsTheOldHospitalsQueuedPush() {
        member.setHospitalId(20L);
        dispatcher.deliver(claim); verifyNoInteractions(sender); verify(store).finish(claim, "DISCARDED");
    }
    @Test void anOperatorCannotReceiveHospitalWideMaintenancePush() {
        member.setRole("RADIOLOGY_OPERATOR");
        dispatcher.deliver(claim); verifyNoInteractions(sender); verify(store).finish(claim, "DISCARDED");
    }
    @Test void switchingDeviceOwnerCannotLeakThePreviousUsersMessage() {
        device.setSubject("user-b");
        dispatcher.deliver(claim); verifyNoInteractions(sender); verify(store).finish(claim, "DISCARDED");
    }
    @Test void unregisteredFirebaseTokensAreRemoved() {
        when(sender.send(anyString(), anyString(), anyString())).thenReturn(PushSender.Result.INVALID_TOKEN);
        dispatcher.deliver(claim); verify(devices).deleteById("device"); verify(store).finish(claim, "DISCARDED");
    }
    @Test void transientFailuresAreRetriedButBounded() {
        when(sender.send(anyString(), anyString(), anyString())).thenReturn(PushSender.Result.RETRY);
        dispatcher.deliver(claim); verify(store).finish(claim, "PENDING");
        var last = new PushDeliveryStore.Claim("event", "lease", "device", "user-a", 10L, 5, Instant.now());
        dispatcher.deliver(last); verify(store).finish(last, "FAILED");
    }
}
