package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/maintenance/notifications") @RequiredArgsConstructor
public class PushRestController {
    private final PushDeviceService service;
    @GetMapping("/status") public Status status() { return new Status(service.enabled()); }
    @PutMapping("/devices") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void register(@Valid @RequestBody Registration body) { service.register(body.installationId(), body.token()); }
    @DeleteMapping("/devices/{installationId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unregister(@PathVariable String installationId) { service.unregister(installationId); }
    @PostMapping("/devices/{installationId}/test") @ResponseStatus(HttpStatus.ACCEPTED)
    public void test(@PathVariable String installationId) { service.test(installationId); }
    public record Status(boolean enabled) {}
    public record Registration(@NotBlank @Pattern(regexp = "[0-9a-fA-F-]{36}") String installationId,
                               @NotBlank @Size(min = 20, max = 4096) String token) {}
}
