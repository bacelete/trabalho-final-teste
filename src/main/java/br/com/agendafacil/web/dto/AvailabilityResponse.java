package br.com.agendafacil.web.dto;

import br.com.agendafacil.service.Availability;
import br.com.agendafacil.service.AvailabilitySlot;

import java.time.LocalDate;
import java.util.List;

public record AvailabilityResponse(LocalDate date, Long serviceId, String serviceName, Integer durationMinutes,
                                   int availableSlots, List<AvailabilitySlot> slots) {

    public static AvailabilityResponse from(Availability availability) {
        int free = (int) availability.slots().stream().filter(AvailabilitySlot::available).count();
        return new AvailabilityResponse(availability.date(), availability.service().getId(),
                availability.service().getName(), availability.service().getDurationMinutes(), free,
                availability.slots());
    }
}
