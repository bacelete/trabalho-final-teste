package br.com.agendafacil.service;

import java.time.LocalDateTime;

public record AvailabilitySlot(LocalDateTime start, LocalDateTime end, boolean available) {
}
