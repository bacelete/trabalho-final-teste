package br.com.agendafacil.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.LocalTime;

@ConfigurationProperties(prefix = "agendafacil.business-hours")
public record BusinessHoursProperties(LocalTime opening, LocalTime closing, int slotIntervalMinutes) {

    public BusinessHoursProperties {
        if (opening == null) {
            opening = LocalTime.of(8, 0);
        }
        if (closing == null) {
            closing = LocalTime.of(18, 0);
        }
        if (slotIntervalMinutes <= 0) {
            slotIntervalMinutes = 30;
        }
    }
}
