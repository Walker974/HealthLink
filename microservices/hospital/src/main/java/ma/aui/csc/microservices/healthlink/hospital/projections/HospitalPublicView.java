package ma.aui.csc.microservices.healthlink.hospital.projections;

import io.microhooks.source.Projection;
import lombok.Data;

/**
 * Projection = the list of fields allowed on the "Hospitals" stream.
 * Microhooks copies the Hospital fields that have the SAME NAME as these fields, and drops the rest
 * (id, code, internalNotes). This enforces the need-to-know principle.
 *
 * Careful: these names are a contract with the sinks. Their copy class must use the same names.
 */
@Data
@Projection
public class HospitalPublicView {
    private String name;
    private String city;
    private String address;
    private Double latitude;
    private Double longitude;
}
