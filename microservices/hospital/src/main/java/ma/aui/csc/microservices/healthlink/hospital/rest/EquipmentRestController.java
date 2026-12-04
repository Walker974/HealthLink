package ma.aui.csc.microservices.healthlink.hospital.rest;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.EquipmentRequest;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.EquipmentResponse;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.RetireRequest;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.StatusRequest;
import ma.aui.csc.microservices.healthlink.hospital.services.EquipmentService;

/** REST API for imaging equipment (write side). */
@RestController
@RequestMapping("/api/equipment")
@RequiredArgsConstructor
public class EquipmentRestController {

    private final EquipmentService equipmentService;

    // GET /api/equipment            → all machines
    // GET /api/equipment?hospitalId=3 → machines of hospital 3
    @GetMapping
    public List<EquipmentResponse> list(@RequestParam(required = false) Long hospitalId) {
        return equipmentService.findAll(hospitalId).stream().map(EquipmentResponse::from).toList();
    }

    @GetMapping("/{id}")
    public EquipmentResponse get(@PathVariable Long id) {
        return EquipmentResponse.from(equipmentService.findById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentResponse create(@Valid @RequestBody EquipmentRequest request) {
        return EquipmentResponse.from(equipmentService.create(request));
    }

    // PATCH /api/equipment/5/status  {"status": "OUT_OF_SERVICE"}
    @PatchMapping("/{id}/status")
    public EquipmentResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return EquipmentResponse.from(equipmentService.changeStatus(id, request.status()));
    }

    // DELETE /api/equipment/5  {"reason": "Replaced by a newer model"}  (body optional)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retire(@PathVariable Long id, @RequestBody(required = false) RetireRequest request) {
        equipmentService.retire(id, request == null ? null : request.reason());
    }
}
