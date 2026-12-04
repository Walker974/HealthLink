package ma.aui.csc.microservices.healthlink.hospital.rest;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.HospitalRequest;
import ma.aui.csc.microservices.healthlink.hospital.dtos.HospitalDtos.HospitalResponse;
import ma.aui.csc.microservices.healthlink.hospital.services.HospitalService;

/** REST API for hospitals (COMMANDS go here: this service is the write side). */
@RestController
@RequestMapping("/api/hospitals")
@RequiredArgsConstructor
public class HospitalRestController {

    private final HospitalService hospitalService;

    @GetMapping
    public List<HospitalResponse> list() {
        return hospitalService.findAll().stream().map(HospitalResponse::from).toList();
    }

    @GetMapping("/{id}")
    public HospitalResponse get(@PathVariable Long id) {
        return HospitalResponse.from(hospitalService.findById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HospitalResponse create(@Valid @RequestBody HospitalRequest request) {
        return HospitalResponse.from(hospitalService.create(request));
    }

    @PutMapping("/{id}")
    public HospitalResponse update(@PathVariable Long id, @Valid @RequestBody HospitalRequest request) {
        return HospitalResponse.from(hospitalService.update(id, request));
    }
}
