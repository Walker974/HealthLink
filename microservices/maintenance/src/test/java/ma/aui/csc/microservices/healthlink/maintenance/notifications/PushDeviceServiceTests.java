package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.util.List;
import java.util.Optional;
import ma.aui.csc.microservices.healthlink.maintenance.services.StaffAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

class PushDeviceServiceTests {
    private final PushDeviceRepository devices = mock(PushDeviceRepository.class);
    private final StaffAccess access = mock(StaffAccess.class);
    private final PushSender sender = mock(PushSender.class);
    private final NotificationOutbox outbox = mock(NotificationOutbox.class);
    private final PushDeviceService service = new PushDeviceService(devices, access, sender, outbox);
    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(
                Jwt.withTokenValue("test").header("alg", "RS256").subject("user-a").build(), List.of()));
        when(access.hospital()).thenReturn(10L); when(sender.ready()).thenReturn(true);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @Test void disabledFirebaseCannotAcceptDeviceTokens() {
        when(sender.ready()).thenReturn(false);
        var error = assertThrows(ResponseStatusException.class, () -> service.register("device", "test-token"));
        assertEquals(503, error.getStatusCode().value()); verifyNoInteractions(devices);
    }
    @Test void cannotClaimAnotherUsersToken() {
        var device = new PushDevice(); device.setSubject("user-b"); device.setId("device");
        when(devices.findByTokenHash(anyString())).thenReturn(Optional.of(device));
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> service.register("device", "test-token")).getStatusCode().value());
        verify(devices, never()).saveAndFlush(any());
    }
    @Test void cannotOverwriteAnotherUsersInstallation() {
        var device = new PushDevice(); device.setSubject("user-b");
        when(devices.findById("device")).thenReturn(Optional.of(device));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.register("device", "test-token")).getStatusCode().value());
        verify(devices, never()).saveAndFlush(any());
    }
    @Test void aDeactivatedStaffMemberCanStillRevokeTheirOwnDevice() {
        var device = new PushDevice(); device.setSubject("user-a");
        when(devices.findById("device")).thenReturn(Optional.of(device));
        service.unregister("device"); verify(devices).delete(device); verifyNoInteractions(access);
    }
    @Test void cannotUnregisterAnotherUsersDevice() {
        var device = new PushDevice(); device.setSubject("user-b");
        when(devices.findById("device")).thenReturn(Optional.of(device));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.unregister("device")).getStatusCode().value());
        verify(devices, never()).delete(any());
    }
}
