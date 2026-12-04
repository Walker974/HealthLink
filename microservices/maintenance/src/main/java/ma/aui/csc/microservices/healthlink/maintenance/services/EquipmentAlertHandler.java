package ma.aui.csc.microservices.healthlink.maintenance.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

import io.microhooks.common.Event;
import io.microhooks.sink.CustomSink;
import io.microhooks.sink.ProcessEvent;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrderStatus;
import ma.aui.csc.microservices.healthlink.maintenance.services.WorkOrderService;

/**
 * USE CASE 2 (and 3), sink side: a CUSTOM SINK.
 *
 * @CustomSink: "this object has methods that Microhooks must call when events arrive".
 *   At build time, the Builder adds code at the end of the constructor that registers this
 *   object with Microhooks, so Microhooks knows which object to call.
 *
 * @ProcessEvent(stream, label): "call this method for the events of this stream that have this label".
 *   The method must take (long key, Event event): the key is the id of the source record
 *   (here: the equipment id), the event carries the payload, the label and the timestamp.
 *
 * Kafka, subscriptions and JSON parsing are all done by Microhooks. We only write the reaction.
 */
@Component
@CustomSink
public class EquipmentAlertHandler {

    private static final String ALERTS = "hospital-service-Alerts";

    private final WorkOrderService workOrderService;

    // @Autowired is required here. To add its "register me" code, Byte Buddy keeps the original
    // constructor as a second, hidden (private) constructor. With two constructors, Spring needs
    // to be told explicitly which one to use for dependency injection.
    @Autowired
    public EquipmentAlertHandler(WorkOrderService workOrderService) {
        this.workOrderService = workOrderService;
    }

    /** Sent by the rule equipmentDown() in the Hospital service (use case 2). */
    @ProcessEvent(stream = ALERTS, label = "EquipmentDown")
    public void onEquipmentDown(long equipmentId, Event<JsonNode> event) {
        JsonNode alert = event.getPayload();
        workOrderService.openFor(
                equipmentId,
                alert.path("hospitalId").asLong(),
                alert.path("serialNumber").asText(),
                alert.path("model").asText(),
                alert.path("imagingType").asText());
    }

    /** Sent by the rule equipmentRestored() in the Hospital service (use case 2). */
    @ProcessEvent(stream = ALERTS, label = "EquipmentRestored")
    public void onEquipmentRestored(long equipmentId, Event<JsonNode> event) {
        workOrderService.closeFor(equipmentId, WorkOrderStatus.RESOLVED,
                "Closed automatically: the machine is available again");
    }

    /** Sent BY HAND with the EventProducer in EquipmentService.retire() (use case 3). */
    @ProcessEvent(stream = ALERTS, label = "EquipmentRetired")
    public void onEquipmentRetired(long equipmentId, Event<JsonNode> event) {
        String reason = event.getPayload().path("reason").asText("");
        workOrderService.closeFor(equipmentId, WorkOrderStatus.CANCELLED,
                "Cancelled: the machine was retired" + (reason.isBlank() ? "" : " (" + reason + ")"));
    }
}
