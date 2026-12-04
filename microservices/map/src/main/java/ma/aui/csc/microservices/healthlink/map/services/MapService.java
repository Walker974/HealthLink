package ma.aui.csc.microservices.healthlink.map.services;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.microhooks.internal.Sinkable;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.map.dtos.MapDtos.HospitalDetail;
import ma.aui.csc.microservices.healthlink.map.dtos.MapDtos.HospitalResult;
import ma.aui.csc.microservices.healthlink.map.dtos.MapDtos.MachineView;
import ma.aui.csc.microservices.healthlink.map.entities.EquipmentCopy;
import ma.aui.csc.microservices.healthlink.map.entities.HospitalCopy;
import ma.aui.csc.microservices.healthlink.map.repositories.EquipmentCopyRepository;
import ma.aui.csc.microservices.healthlink.map.repositories.HospitalCopyRepository;

/**
 * The citizen search. QUERIES only (read side of CQRS): everything is read from this service's own
 * copies in map_db. The Hospital service is never called, so the map keeps working even when the
 * Hospital service is down (availability over consistency, eventual consistency).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MapService {

    private static final String AVAILABLE = "AVAILABLE";

    private final HospitalCopyRepository hospitalCopyRepository;
    private final EquipmentCopyRepository equipmentCopyRepository;

    /**
     * Hospitals with at least one AVAILABLE machine of the requested type (or all hospitals if no type),
     * optionally in one city, sorted by distance when the citizen's position is given.
     */
    public List<HospitalResult> search(String imagingType, String city, Double lat, Double lng) {
        // Count the AVAILABLE machines per hospital and per type: {hospitalId -> {"MRI" -> 2, "CT" -> 1}}
        Map<Long, Map<String, Long>> availableByHospital = equipmentCopyRepository.findAll().stream()
                .filter(machine -> AVAILABLE.equals(machine.getStatus()))
                .collect(Collectors.groupingBy(EquipmentCopy::getHospitalId,
                        Collectors.groupingBy(EquipmentCopy::getImagingType, TreeMap::new, Collectors.counting())));

        String wantedType = imagingType == null || imagingType.isBlank() ? null : imagingType.trim().toUpperCase();
        String wantedCity = city == null || city.isBlank() ? null : city.trim();

        // Latest status change per hospital, among the AVAILABLE machines of the wanted type: {hospitalId -> millis}
        Map<Long, Long> lastChange = equipmentCopyRepository.findAll().stream()
                .filter(m -> AVAILABLE.equals(m.getStatus()) && m.getStatusUpdatedAt() != null)
                .filter(m -> wantedType == null || wantedType.equals(m.getImagingType()))
                .collect(Collectors.toMap(EquipmentCopy::getHospitalId, EquipmentCopy::getStatusUpdatedAt, Math::max));

        return hospitalCopyRepository.findAll().stream()
                .filter(copy -> wantedCity == null || wantedCity.equalsIgnoreCase(copy.getCity()))
                .map(copy -> {
                    long hospitalId = sourceId(copy);
                    Map<String, Long> available = availableByHospital.getOrDefault(hospitalId, Map.of());
                    return new HospitalResult(hospitalId, copy.getName(), copy.getCity(), copy.getAddress(),
                            copy.getLatitude(), copy.getLongitude(), distanceKm(lat, lng, copy), available,
                            iso(lastChange.get(hospitalId)));
                })
                .filter(result -> wantedType == null || result.availableMachines().getOrDefault(wantedType, 0L) > 0)
                .sorted(Comparator.comparing(HospitalResult::distanceKm, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(HospitalResult::name))
                .toList();
    }

    /** One hospital and all its machines (with their current status), by the ORIGINAL hospital id. */
    public HospitalDetail detail(long hospitalId) {
        HospitalCopy copy = hospitalCopyRepository.findByMicrohooksSourceId(hospitalId)
                .orElseThrow(() -> new IllegalArgumentException("Hospital " + hospitalId + " is not on the map"));
        List<MachineView> machines = equipmentCopyRepository.findByHospitalId(hospitalId).stream()
                .map(m -> new MachineView(m.getImagingType(), m.getModel(), m.getStatus(), iso(m.getStatusUpdatedAt())))
                .sorted(Comparator.comparing(MachineView::imagingType))
                .toList();
        return new HospitalDetail(hospitalId, copy.getName(), copy.getCity(), copy.getAddress(),
                copy.getLatitude(), copy.getLongitude(), machines);
    }

    /**
     * The id of the ORIGINAL hospital. The getter getMicrohooksSourceId() is added by the Builder at
     * build time, through the Sinkable interface, so we reach it through that interface.
     */
    private static long sourceId(HospitalCopy copy) {
        return ((Sinkable) copy).getMicrohooksSourceId();
    }

    /** Milliseconds since 1970 -> ISO date text (e.g. "2026-12-05T10:42:00Z"), or null. */
    private static String iso(Long millis) {
        return millis == null ? null : Instant.ofEpochMilli(millis).toString();
    }

    /** Straight-line distance in km between the citizen and the hospital (haversine formula). */
    private static Double distanceKm(Double lat, Double lng, HospitalCopy h) {
        if (lat == null || lng == null || h.getLatitude() == null || h.getLongitude() == null) {
            return null;
        }
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(h.getLatitude() - lat);
        double dLng = Math.toRadians(h.getLongitude() - lng);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(h.getLatitude()))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        double km = 2 * earthRadiusKm * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return Math.round(km * 10) / 10.0;   // one decimal
    }
}
