package br.com.agendafacil.web.dto;

import br.com.agendafacil.service.NewAppointmentCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record AppointmentRequest(
        @Schema(example = "Maria Silva")
        @NotBlank(message = "O nome do cliente é obrigatório")
        @Size(max = 120)
        String customerName,

        @Schema(example = "(31) 99999-0000")
        @NotBlank(message = "O contato do cliente é obrigatório")
        @Size(max = 120)
        String customerContact,

        @Schema(example = "1")
        @NotNull(message = "O serviço é obrigatório")
        Long serviceId,

        @Schema(example = "2027-01-15T10:00:00")
        @NotNull(message = "A data e o horário são obrigatórios")
        LocalDateTime startTime) {

    public NewAppointmentCommand toCommand() {
        return new NewAppointmentCommand(customerName, customerContact, serviceId, startTime);
    }
}
