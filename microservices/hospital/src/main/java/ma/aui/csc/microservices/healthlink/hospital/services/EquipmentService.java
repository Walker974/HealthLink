package ma.aui.csc.microservices.healthlink.hospital.services;

import java.util.List;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.microhooks.common.Event;
import io.microhooks.source.EventProducer;
import ma.aui.csc.microservices.healthlink.hospital.services.NotFoundException;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.EquipmentRequest;
import ma.aui.csc.microservices.healthlink.hospital.entities.Equipment;
import ma.aui.csc.microservices.healthlink.hospital.entities.EquipmentStatus;
import ma.aui.csc.microservices.healthlink.hospital.events.EquipmentAlert;
import ma.aui.csc.microservices.healthlink.hospital.events.EquipmentRetired;
import ma.aui.csc.microservices.healthlink.hospital.repositories.EquipmentRepository;
import ma.aui.csc.microservices.healthlink.hospital.repositories.HospitalRepository;

@Service
@Transactional
public class EquipmentService {

    private final EquipmentRepository equipmentRepository;
    private final HospitalRepository hospitalRepository;
    private final EventProducer eventProducer;

    // Constructor injection. @Lazy: Spring injects a stand-in, and creates the real EventProducer
    // only the first time we use it (after Microhooks has connected to Kafka).
    public EquipmentService(EquipmentRepository equipmentRepository,
                            HospitalRepository hospitalRepository,
                            @Lazy EventProducer eventProducer) {
        this.equipmentRepository = equipmentRepository;
        this.hospitalRepository = hospitalRepository;
        this.eventProducer = eventProducer;
    }

    @Transactional(readOnly = true)
    public List<Equipment> findAll(Long hospitalId) {
        return hospitalId == null ? equipmentRepository.findAll() : equipmentRepository.findByHospitalId(hospitalId);
    }

    @Transactional(readOnly = true)
    public Equipment findById(Long id) {
        return equipmentRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Equipment " + id + " not found"));
    }

    /** USE CASE 1: saving is enough, Microhooks streams the public copy on "Equipment". */
    public Equipment create(EquipmentRequest request) {
        if (!hospitalRepository.existsById(request.hospitalId())) {
            throw new NotFoundException("Hospital " + request.hospitalId() + " not found");
        }
        if (equipmentRepository.existsBySerialNumber(request.serialNumber())) {
            throw new IllegalArgumentException("Serial number already used: " + request.serialNumber());
        }
        Equipment equipment = new Equipment();
        equipment.setSerialNumber(request.serialNumber());
        equipment.setModel(request.model());
        equipment.setImagingType(request.imagingType().trim().toUpperCase());
        equipment.setHospitalId(request.hospitalId());
        equipment.setPurchaseCost(request.purchaseCost());
        equipment.changeStatus(EquipmentStatus.AVAILABLE);
        return equipmentRepository.save(equipment);
    }

    /**
     * USE CASE 1 + 2: we only change the status.
     * At commit, Microhooks:
     *   - streams the new public copy on "Equipment" (the map updates the machine's status),
     *   - runs the two rules in Equipment (equipmentDown / equipmentRestored) and, if one returns
     *     an event, sends it on "Alerts" (Maintenance opens or closes a ticket).
     */
    public Equipment changeStatus(Long id, EquipmentStatus newStatus) {
        Equipment equipment = findById(id);
        equipment.changeStatus(newStatus);
        return equipment;
    }

    /**
     * USE CASE 3: an event published BY HAND from a business method, with the injected EventProducer.
     * Retiring a machine is a business action, not just a field change, so the developer decides
     * when to send "EquipmentRetired" and on which stream.
     */
    public void retire(Long id, String reason) {
        Equipment equipment = findById(id);
        EquipmentAlert payload = EquipmentAlert.of(equipment, equipment.getStatus().name());

        // Deleting the record: Microhooks streams "record deleted" on "Equipment" (the map drops its copy).
        equipmentRepository.delete(equipment);

        // Manual event for Maintenance: cancel any open ticket for this machine.
        // The id (key) is the equipment id; the stream name gets the "hospital-service-" prefix automatically.
        Event<Object> event = new Event<>(new EquipmentRetired(payload, reason), "EquipmentRetired");
        eventProducer.publish(id, event, "Alerts");
    }

}
