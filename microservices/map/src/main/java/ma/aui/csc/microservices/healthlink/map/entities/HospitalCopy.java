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
 * The map's COPY of a hospital (a materialized view). USE CASE 1, sink side.
 *
 * @Sink(stream = ...) = "keep this table in sync with the events of that stream".
 * The name is "<source service name>-<stream>", because Microhooks adds the source's name in front.
 *
 * The field names must match the source's projection (HospitalPublicView): name, city, address,
 * latitude, longitude. Microhooks copies the event's data into these fields by name.
 *
 * At build time, the Microhooks Builder adds one more column to this class:
 *   microhooksSourceId (unique) = the id of the ORIGINAL hospital in the Hospital service.
 * That is how an "updated" or "deleted" event finds the right copy.
 */
@Entity
@Table(name = "hospital_copies")
@Sink(stream = "hospital-service-Hospitals")
@Data
@NoArgsConstructor
public class HospitalCopy {

    // The copy's own id in map_db (not the same as the original's id)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String city;
    private String address;
    private Double latitude;
    private Double longitude;
}
