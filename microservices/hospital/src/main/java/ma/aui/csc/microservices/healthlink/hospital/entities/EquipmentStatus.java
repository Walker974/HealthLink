package ma.aui.csc.microservices.healthlink.hospital.entities;

/** Same three states as in the monolith. */
public enum EquipmentStatus {
    AVAILABLE,          // working, can be used
    OUT_OF_SERVICE,     // broken, cannot be used
    UNDER_MAINTENANCE   // a technician is repairing it
}
