package br.com.agendafacil.service;

import br.com.agendafacil.domain.ServiceOffering;

import java.time.LocalDate;
import java.util.List;

public record Availability(LocalDate date, ServiceOffering service, List<AvailabilitySlot> slots) {
}
