package br.com.agendafacil.web.dto;

import br.com.agendafacil.domain.Appointment;
import br.com.agendafacil.domain.AppointmentStatus;

import java.time.LocalDateTime;

public record AppointmentResponse(Long id, String customerName, String customerContact, Long serviceId,
                                  String serviceName, LocalDateTime startTime, LocalDateTime endTime,
                                  AppointmentStatus status, LocalDateTime createdAt, LocalDateTime cancelledAt) {

    public static AppointmentResponse from(Appointment a) {
        return new AppointmentResponse(a.getId(), a.getCustomerName(), a.getCustomerContact(),
                a.getService().getId(), a.getService().getName(), a.getStartTime(), a.getEndTime(),
                a.getStatus(), a.getCreatedAt(), a.getCancelledAt());
    }
}
