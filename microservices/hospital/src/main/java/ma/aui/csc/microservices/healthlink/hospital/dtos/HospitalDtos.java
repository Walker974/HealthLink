package ma.aui.csc.microservices.healthlink.hospital.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;

import ma.aui.csc.microservices.healthlink.hospital.entities.Equipment;
import ma.aui.csc.microservices.healthlink.hospital.entities.EquipmentStatus;
import ma.aui.csc.microservices.healthlink.hospital.entities.Hospital;

/** DTOs (Data Transfer Objects): the JSON shapes that the REST API receives and returns. */
public final class HospitalDtos {

    private HospitalDtos() {
    }

    /** Body of POST /api/hospitals and PUT /api/hospitals/{id} */
    public record HospitalRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String city,
            @NotBlank String address,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            String internalNotes) {
    }

    public record HospitalResponse(
            Long id, String code, String name, String city, String address,
            Double latitude, Double longitude, String internalNotes) {

        public static HospitalResponse from(Hospital h) {
            return new HospitalResponse(h.getId(), h.getCode(), h.getName(), h.getCity(), h.getAddress(),
                    h.getLatitude(), h.getLongitude(), h.getInternalNotes());
        }
    }

    /** Body of POST /api/equipment */
    public record EquipmentRequest(
            @NotBlank String serialNumber,
            @NotBlank String model,
            @NotBlank String imagingType,
            @NotNull @Positive Long hospitalId,
            Double purchaseCost) {
    }

    /** Body of PATCH /api/equipment/{id}/status */
    public record StatusRequest(@NotNull EquipmentStatus status) {
    }

    /** Body of DELETE /api/equipment/{id} (optional): why the machine is retired */
    public record RetireRequest(String reason) {
    }

    public record EquipmentResponse(
            Long id, String serialNumber, String model, String imagingType,
            Long hospitalId, EquipmentStatus status, Long statusUpdatedAt, Double purchaseCost) {

        public static EquipmentResponse from(Equipment e) {
            return new EquipmentResponse(e.getId(), e.getSerialNumber(), e.getModel(), e.getImagingType(),
                    e.getHospitalId(), e.getStatus(), e.getStatusUpdatedAt(), e.getPurchaseCost());
        }
    }
}
