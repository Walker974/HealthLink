package ma.aui.csc.microservices.healthlink.hospital.events;

import ma.aui.csc.microservices.healthlink.hospital.entities.Equipment;

/**
 * The payload (the data) carried by our custom events on the "Alerts" stream:
 * EquipmentDown, EquipmentRestored and EquipmentRetired.
 * Only what the Maintenance service needs to open or close a repair ticket.
 */
public record EquipmentAlert(
        Long equipmentId,
        Long hospitalId,
        String serialNumber,
        String model,
        String imagingType,
        String previousStatus,
        String newStatus
) {

    public static EquipmentAlert of(Equipment equipment, String previousStatus) {
        return new EquipmentAlert(
                equipment.getId(),
                equipment.getHospitalId(),
                equipment.getSerialNumber(),
                equipment.getModel(),
                equipment.getImagingType(),
                previousStatus,
                equipment.getStatus().name());
    }
}
