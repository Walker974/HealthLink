package ma.aui.csc.microservices.healthlink.maintenance.services;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;

import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrder;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrderStatus;
import ma.aui.csc.microservices.healthlink.maintenance.repositories.WorkOrderRepository;

/** Business logic for repair tickets. Called by the event handler and by the REST controller. */
@Service
@RequiredArgsConstructor
@Transactional
public class WorkOrderService {

    private static final Set<WorkOrderStatus> ACTIVE = Set.of(WorkOrderStatus.OPEN, WorkOrderStatus.IN_PROGRESS);

    private final WorkOrderRepository workOrderRepository;
    private final StaffAccess access;
    private final ma.aui.csc.microservices.healthlink.maintenance.notifications.NotificationOutbox notifications;

    /** A machine broke: open a ticket, unless one is already active for it (same event twice = one ticket). */
    public void openFor(long equipmentId, long hospitalId, String serialNumber, String model, String imagingType) {
        if (!workOrderRepository.findByEquipmentIdAndStatusIn(equipmentId, ACTIVE).isEmpty()) {
            return;
        }
        WorkOrder order = new WorkOrder();
        order.setEquipmentId(equipmentId);
        order.setHospitalId(hospitalId);
        order.setSerialNumber(serialNumber);
        order.setModel(model);
        order.setImagingType(imagingType);
        order.setStatus(WorkOrderStatus.OPEN);
        order.setNote("Opened automatically: the machine was reported out of service");
        order.setOpenedAt(Instant.now());
        workOrderRepository.save(order);
        notifications.enqueue(hospitalId, order.getId(), "OPENED");
    }

    /** Close every active ticket of a machine (RESOLVED when it works again, CANCELLED when it is retired). */
    public void closeFor(long equipmentId, WorkOrderStatus finalStatus, String note) {
        for (WorkOrder order : workOrderRepository.findByEquipmentIdAndStatusIn(equipmentId, ACTIVE)) {
            order.setStatus(finalStatus);
            order.setNote(note);
            order.setClosedAt(Instant.now());
            notifications.enqueue(order.getHospitalId(), order.getId(), finalStatus.name());
        }
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('HOSPITAL_MANAGER','MAINTENANCE_TECHNICIAN')")
    public List<WorkOrder> list(WorkOrderStatus status) {
        Long hospitalId = access.hospital();
        return status == null
                ? workOrderRepository.findByHospitalIdOrderByOpenedAtDesc(hospitalId)
                : workOrderRepository.findByHospitalIdAndStatusOrderByOpenedAtDesc(hospitalId, status);
    }

    /** A technician takes the ticket. */
    @PreAuthorize("hasRole('MAINTENANCE_TECHNICIAN')")
    public WorkOrder start(Long id) {
        access.requireRole("MAINTENANCE_TECHNICIAN");
        WorkOrder order = workOrderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Work order " + id + " not found"));
        access.requireHospital(order.getHospitalId());
        if (order.getStatus() != WorkOrderStatus.OPEN) {
            throw new IllegalStateException("Only an OPEN work order can be started");
        }
        order.setStatus(WorkOrderStatus.IN_PROGRESS);
        notifications.enqueue(order.getHospitalId(), order.getId(), "STARTED");
        return order;
    }
}
