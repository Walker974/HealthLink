package ma.aui.csc.microservices.healthlink.maintenance.rest;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrder;
import ma.aui.csc.microservices.healthlink.maintenance.entities.WorkOrderStatus;
import ma.aui.csc.microservices.healthlink.maintenance.services.WorkOrderService;

/** REST API for repair tickets. */
@RestController
@RequestMapping("/api/maintenance/work-orders")
@RequiredArgsConstructor
public class WorkOrderRestController {

    private final WorkOrderService workOrderService;

    // GET /api/maintenance/work-orders            → all tickets
    // GET /api/maintenance/work-orders?status=OPEN → only open tickets
    @GetMapping
    public List<WorkOrderResponse> list(@RequestParam(required = false) WorkOrderStatus status) {
        return workOrderService.list(status).stream().map(WorkOrderResponse::from).toList();
    }

    // PATCH /api/maintenance/work-orders/4/start → a technician takes the ticket
    @PatchMapping("/{id}/start")
    public WorkOrderResponse start(@PathVariable Long id) {
        return WorkOrderResponse.from(workOrderService.start(id));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> badRequest(RuntimeException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }

    public record WorkOrderResponse(
            Long id, Long equipmentId, Long hospitalId, String serialNumber, String model,
            String imagingType, WorkOrderStatus status, String note, Instant openedAt, Instant closedAt) {

        static WorkOrderResponse from(WorkOrder o) {
            return new WorkOrderResponse(o.getId(), o.getEquipmentId(), o.getHospitalId(), o.getSerialNumber(),
                    o.getModel(), o.getImagingType(), o.getStatus(), o.getNote(), o.getOpenedAt(), o.getClosedAt());
        }
    }
}
