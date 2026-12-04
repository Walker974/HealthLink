package ma.aui.csc.microservices.healthlink.maintenance.services;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    }

    /** Close every active ticket of a machine (RESOLVED when it works again, CANCELLED when it is retired). */
    public void closeFor(long equipmentId, WorkOrderStatus finalStatus, String note) {
        for (WorkOrder order : workOrderRepository.findByEquipmentIdAndStatusIn(equipmentId, ACTIVE)) {
            order.setStatus(finalStatus);
            order.setNote(note);
            order.setClosedAt(Instant.now());
        }
    }

    @Transactional(readOnly = true)
    public List<WorkOrder> list(WorkOrderStatus status) {
        return status == null
                ? workOrderRepository.findAllByOrderByOpenedAtDesc()
                : workOrderRepository.findByStatusOrderByOpenedAtDesc(status);
    }

    /** A technician takes the ticket. */
    public WorkOrder start(Long id) {
        WorkOrder order = workOrderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Work order " + id + " not found"));
        if (order.getStatus() != WorkOrderStatus.OPEN) {
            throw new IllegalStateException("Only an OPEN work order can be started");
        }
        order.setStatus(WorkOrderStatus.IN_PROGRESS);
        return order;
    }
}
