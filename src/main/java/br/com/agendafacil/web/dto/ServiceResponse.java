package br.com.agendafacil.web.dto;

import br.com.agendafacil.domain.ServiceOffering;

import java.math.BigDecimal;

public record ServiceResponse(Long id, String name, String description, BigDecimal price, Integer durationMinutes) {

    public static ServiceResponse from(ServiceOffering service) {
        return new ServiceResponse(service.getId(), service.getName(), service.getDescription(),
                service.getPrice(), service.getDurationMinutes());
    }
}
