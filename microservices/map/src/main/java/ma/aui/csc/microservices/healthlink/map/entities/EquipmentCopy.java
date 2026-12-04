package ma.aui.csc.microservices.healthlink.map.entities;

import io.microhooks.sink.Sink;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The map's COPY of an imaging machine. Same fields as the source's EquipmentPublicView.
 * No serial number, no purchase cost: the source never sends them (need-to-know).
 */
@Entity
@Table(name = "equipment_copies")
@Sink(stream = "hospital-service-Equipment")
@Data
@NoArgsConstructor
public class EquipmentCopy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The ORIGINAL hospital's id (= HospitalCopy.microhooksSourceId), used to group machines by hospital
    private Long hospitalId;

    private String imagingType;
    private String model;

    // Kept as text: "AVAILABLE", "OUT_OF_SERVICE" or "UNDER_MAINTENANCE"
    private String status;

    // When the status last changed (milliseconds since 1970), copied from the source
    private Long statusUpdatedAt;
}
