package ma.aui.csc.microservices.healthlink.hospital.entities;

import io.microhooks.source.Source;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A hospital. This service owns the real data (it is the "source of truth").
 *
 * USE CASE 1 of the article (materialized view):
 *   @Source maps an output stream to a projection (the fields allowed on that stream).
 *   Every time a Hospital is created, updated or deleted, Microhooks automatically sends
 *   the HospitalPublicView fields on the stream "Hospitals" (real Kafka name:
 *   "hospital-service-Hospitals"). We write no messaging code.
 *
 * Need-to-know principle: "internalNotes" is NOT in the projection, so it never leaves
 * this service.
 */
@Entity
@Table(name = "hospitals")
@Source(mappings = {"Hospitals:ma.aui.csc.microservices.healthlink.hospital.projections.HospitalPublicView"})
@Getter
@Setter
@NoArgsConstructor
public class Hospital {

    // The id is written HERE, not inherited from a parent class: the Microhooks Builder only looks
    // for @Id inside the class itself, to know which record changed ("Hospital #7").
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false, length = 250)
    private String address;

    private Double latitude;

    private Double longitude;

    // Internal information for the Ministry only: never shared with other services.
    @Column(length = 1000)
    private String internalNotes;

    // Note: no java.time fields (Instant, LocalDate) in source entities. Microhooks turns the
    // whole entity into JSON with a plain Jackson ObjectMapper that cannot handle them.
}
