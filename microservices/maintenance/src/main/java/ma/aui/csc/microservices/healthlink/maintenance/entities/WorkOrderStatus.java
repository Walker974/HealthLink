package ma.aui.csc.microservices.healthlink.maintenance.entities;

public enum WorkOrderStatus {
    OPEN,          // the machine broke, nobody is on it yet
    IN_PROGRESS,   // a technician is repairing it
    RESOLVED,      // the machine works again (closed by the EquipmentRestored event)
    CANCELLED      // the machine was retired (closed by the EquipmentRetired event)
}
