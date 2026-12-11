package br.com.agendafacil.web;

import br.com.agendafacil.domain.Appointment;
import br.com.agendafacil.domain.AppointmentStatus;
import br.com.agendafacil.service.AppointmentService;
import br.com.agendafacil.web.dto.AppointmentRequest;
import br.com.agendafacil.web.dto.AppointmentResponse;
import br.com.agendafacil.web.dto.AvailabilityResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/appointments")
@Tag(name = "Agendamentos")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @PostMapping
    @Operation(summary = "RF02 - Realizar agendamento")
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody AppointmentRequest request) {
        Appointment created = appointmentService.create(request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(created.getId()).toUri();
        return ResponseEntity.created(location).body(AppointmentResponse.from(created));
    }

    @GetMapping
    @Operation(summary = "RF03 - Consultar agendamentos (filtro opcional por status)")
    public List<AppointmentResponse> list(@RequestParam(required = false) AppointmentStatus status) {
        return appointmentService.list(status).stream().map(AppointmentResponse::from).toList();
    }

    @GetMapping("/availability")
    @Operation(summary = "RF05 - Consultar disponibilidade de horários de um serviço em uma data")
    public AvailabilityResponse availability(@RequestParam Long serviceId,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return AvailabilityResponse.from(appointmentService.availability(serviceId, date));
    }

    @GetMapping("/{id}")
    @Operation(summary = "RF03 - Consultar um agendamento específico")
    public AppointmentResponse get(@PathVariable Long id) {
        return AppointmentResponse.from(appointmentService.get(id));
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "RF04 - Cancelar agendamento")
    public AppointmentResponse cancel(@PathVariable Long id) {
        return AppointmentResponse.from(appointmentService.cancel(id));
    }
}
