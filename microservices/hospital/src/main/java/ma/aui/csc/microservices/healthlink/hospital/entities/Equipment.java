package ma.aui.csc.microservices.healthlink.hospital.entities;

import java.util.Map;

import io.microhooks.common.Event;
import io.microhooks.source.CustomSource;
import io.microhooks.source.ProduceEventOnUpdate;
import io.microhooks.source.Source;
import io.microhooks.source.Track;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import ma.aui.csc.microservices.healthlink.hospital.events.EquipmentAlert;

/**
 * An imaging machine (MRI, CT, X-ray, ultrasound) in a hospital.
 *
 * This entity shows TWO of the article's use cases at once:
 *
 * USE CASE 1 (@Source): a copy of the public fields is streamed on "Equipment"
 *   after every create / update / delete. The Public map service keeps that copy.
 *
 * USE CASE 2 (@CustomSource + @Track + @ProduceEventOnUpdate): business rules that
 *   react to a change. After every update, Microhooks calls the two methods below and
 *   gives them the OLD value of every tracked field that changed. If a method returns an
 *   event, Microhooks sends it on "Alerts". If it returns null, nothing is sent.
 */
@Entity
@Table(name = "equipment")
@Source(mappings = {"Equipment:ma.aui.csc.microservices.healthlink.hospital.projections.EquipmentPublicView"})
@CustomSource
@Getter
@Setter
@NoArgsConstructor
public class Equipment {

    // Declared here (not inherited), so the Microhooks Builder can find it.
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 60)
    private String serialNumber;

    @Column(nullable = false, length = 120)
    private String model;

    // MRI, CT, XRAY or US (the same codes as in the monolith)
    @Column(nullable = false, length = 30)
    private String imagingType;

    // The hospital that owns the machine. A plain id, not a JPA relation: the projection must be
    // flat, and microservices refer to each other's data by id.
    @Column(nullable = false)
    private Long hospitalId;

    // @Track = "Microhooks, remember this field's old value, so my rules can compare old vs new".
    @Track
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EquipmentStatus status = EquipmentStatus.AVAILABLE;

    // When the status last changed, in milliseconds since 1970 (a plain number, not an Instant:
    // Microhooks turns the entity into JSON with a plain Jackson ObjectMapper that cannot handle java.time).
    private Long statusUpdatedAt;

    // Internal (purchase price): not in the projection, so never shared.
    private Double purchaseCost;

    /** Changes the status and records when it happened. */
    public void changeStatus(EquipmentStatus newStatus) {
        this.status = newStatus;
        this.statusUpdatedAt = System.currentTimeMillis();
    }

    /**
     * Rule 1: "the machine just broke".
     * Microhooks calls this after every update. The map holds, for each tracked field that changed,
     * its OLD value as text (e.g. {"status": "AVAILABLE"}). The current value is in this.status.
     */
    @ProduceEventOnUpdate(streams = "Alerts")
    public Event<EquipmentAlert> equipmentDown(Map<String, String> changedTrackedFieldsWithPreviousValues) {
        if (!changedTrackedFieldsWithPreviousValues.containsKey("status")) {
            return null;                                   // status did not change: send nothing
        }
        if (status != EquipmentStatus.OUT_OF_SERVICE) {
            return null;                                   // changed, but not to "broken": send nothing
        }
        String previousStatus = changedTrackedFieldsWithPreviousValues.get("status");
        // new Event<>(payload, label): the label lets the receiver filter events
        return new Event<>(EquipmentAlert.of(this, previousStatus), "EquipmentDown");
    }

    /**
     * Rule 2: "the machine works again".
     */
    @ProduceEventOnUpdate(streams = "Alerts")
    public Event<EquipmentAlert> equipmentRestored(Map<String, String> changedTrackedFieldsWithPreviousValues) {
        if (!changedTrackedFieldsWithPreviousValues.containsKey("status")) {
            return null;
        }
        if (status != EquipmentStatus.AVAILABLE) {
            return null;
        }
        String previousStatus = changedTrackedFieldsWithPreviousValues.get("status");
        return new Event<>(EquipmentAlert.of(this, previousStatus), "EquipmentRestored");
    }
}
