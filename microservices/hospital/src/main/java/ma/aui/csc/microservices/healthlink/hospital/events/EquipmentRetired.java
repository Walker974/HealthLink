package ma.aui.csc.microservices.healthlink.hospital.events;

/**
 * Payload of the custom event "EquipmentRetired", published BY HAND with the EventProducer
 * in EquipmentService.retire() (use case 3): the machine's data plus the reason.
 */
public record EquipmentRetired(EquipmentAlert equipment, String reason) {
}
