package ma.aui.csc.microservices.healthlink.maintenance.notifications;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class NotificationOutbox {
    private final PushSender sender;
    private final PushDeviceRepository devices;
    private final PushDeliveryRepository deliveries;

    @Transactional
    public void enqueue(Long hospitalId, Long orderId, String kind) {
        if (!sender.ready()) return;
        for (var device : devices.eligible(hospitalId, Instant.now().minus(30, ChronoUnit.DAYS)))
            add(device, hospitalId, orderId + ":" + kind, kind);
    }

    void add(PushDevice device, Long hospitalId, String eventKey, String kind) {
        String key = eventKey + ":" + device.getId();
        if (deliveries.existsByDedupeKey(key)) return;
        var delivery = new PushDelivery();
        delivery.setId(UUID.randomUUID().toString()); delivery.setDedupeKey(key);
        delivery.setDeviceId(device.getId()); delivery.setSubject(device.getSubject());
        delivery.setHospitalId(hospitalId); delivery.setKind(kind);
        deliveries.save(delivery);
    }
}
