package br.com.agendafacil.web.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record ErrorResponse(OffsetDateTime timestamp, int status, String code, String message, String path,
                            List<String> details) {
}
