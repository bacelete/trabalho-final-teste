package br.com.agendafacil.service;

import java.time.LocalDateTime;

public record NewAppointmentCommand(String customerName, String customerContact, Long serviceId,
                                    LocalDateTime startTime) {
}
