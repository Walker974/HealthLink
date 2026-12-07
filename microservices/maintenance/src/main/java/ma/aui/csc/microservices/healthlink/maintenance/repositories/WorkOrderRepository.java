package ma.aui.csc.microservices.healthlink.maintenance.repositories;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrder;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrderStatus;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, Long> {
    List<WorkOrder> findByHospitalIdOrderByOpenedAtDesc(Long hospitalId);
    List<WorkOrder> findByHospitalIdAndStatusOrderByOpenedAtDesc(Long hospitalId, WorkOrderStatus status);

    // Tickets of one machine that are still active (OPEN or IN_PROGRESS)
    List<WorkOrder> findByEquipmentIdAndStatusIn(Long equipmentId, Collection<WorkOrderStatus> statuses);

    List<WorkOrder> findByStatusOrderByOpenedAtDesc(WorkOrderStatus status);

    List<WorkOrder> findAllByOrderByOpenedAtDesc();
}
