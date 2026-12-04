package ma.aui.csc.microservices.healthlink.maintenance.entities;

import java.time.Instant;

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

/**
 * A repair ticket. This is NOT a Microhooks copy: it is this service's own data, created by our
 * own code when an "EquipmentDown" event arrives (use case 2, sink side).
 */
@Entity
@Table(name = "work_orders")
@Getter
@Setter
@NoArgsConstructor
public class WorkOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Ids from the Hospital service (references by id: no foreign key across databases)
    @Column(nullable = false)
    private Long equipmentId;

    @Column(nullable = false)
    private Long hospitalId;

    private String serialNumber;
    private String model;
    private String imagingType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkOrderStatus status = WorkOrderStatus.OPEN;

    @Column(length = 500)
    private String note;

    @Column(nullable = false)
    private Instant openedAt;

    private Instant closedAt;
}
