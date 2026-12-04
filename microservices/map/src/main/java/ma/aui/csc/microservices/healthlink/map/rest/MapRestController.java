package ma.aui.csc.microservices.healthlink.map.rest;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.map.dtos.MapDtos.HospitalDetail;
import ma.aui.csc.microservices.healthlink.map.dtos.MapDtos.HospitalResult;
import ma.aui.csc.microservices.healthlink.map.services.MapService;

/** Public, read-only API used by the citizens' map (GET only: queries). */
@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapRestController {

    private final MapService mapService;

    // GET /api/map/hospitals?imagingType=MRI&lat=33.97&lng=-6.85   (near the citizen)
    // GET /api/map/hospitals?imagingType=MRI&city=Rabat               (in one city)
    @GetMapping("/hospitals")
    public List<HospitalResult> search(@RequestParam(required = false) String imagingType,
                                       @RequestParam(required = false) String city,
                                       @RequestParam(required = false) Double lat,
                                       @RequestParam(required = false) Double lng) {
        return mapService.search(imagingType, city, lat, lng);
    }

    // GET /api/map/hospitals/1
    @GetMapping("/hospitals/{hospitalId}")
    public HospitalDetail detail(@PathVariable long hospitalId) {
        return mapService.detail(hospitalId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> notFound(IllegalArgumentException ex) {
        return ResponseEntity.status(404).body(Map.of("error", ex.getMessage()));
    }
}
