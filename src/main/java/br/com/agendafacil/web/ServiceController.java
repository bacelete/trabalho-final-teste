package br.com.agendafacil.web;

import br.com.agendafacil.service.ServiceCatalogService;
import br.com.agendafacil.web.dto.ServiceResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/services")
@Tag(name = "Serviços")
public class ServiceController {

    private final ServiceCatalogService catalogService;

    public ServiceController(ServiceCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping
    @Operation(summary = "RF01 - Consultar serviços disponíveis")
    public List<ServiceResponse> list() {
        return catalogService.listAll().stream().map(ServiceResponse::from).toList();
    }
}
