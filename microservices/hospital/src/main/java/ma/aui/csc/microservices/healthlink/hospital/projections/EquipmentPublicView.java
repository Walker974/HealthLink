package ma.aui.csc.microservices.healthlink.hospital.projections;

import io.microhooks.source.Projection;
import lombok.Data;

/**
 * Fields allowed on the "Equipment" stream: what a citizen's map needs to know.
 * serialNumber and purchaseCost are not here, so they never leave the Hospital service.
 *
 * status is a String here (the entity uses an enum): Jackson turns the enum into its name,
 * e.g. "OUT_OF_SERVICE".
 */
@Data
@Projection
public class EquipmentPublicView {
    private Long hospitalId;
    private String imagingType;
    private String model;
    private String status;
    private Long statusUpdatedAt;   // when the status last changed (milliseconds since 1970)
}
