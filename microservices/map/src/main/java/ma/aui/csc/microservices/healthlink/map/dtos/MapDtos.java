package ma.aui.csc.microservices.healthlink.map.dtos;

import java.util.List;
import java.util.Map;

/** JSON shapes returned by the map API. "hospitalId" is always the ORIGINAL id (from the Hospital service). */
public final class MapDtos {

    private MapDtos() {
    }

    /** One search result: a hospital + how many machines of each type are available right now. */
    public record HospitalResult(
            long hospitalId, String name, String city, String address,
            Double latitude, Double longitude, Double distanceKm,
            Map<String, Long> availableMachines,
            String lastStatusChange) {   // ISO date of the latest status change among the counted machines
    }

    public record MachineView(String imagingType, String model, String status, String statusUpdatedAt) {
    }

    public record HospitalDetail(
            long hospitalId, String name, String city, String address,
            Double latitude, Double longitude, List<MachineView> machines) {
    }
}
