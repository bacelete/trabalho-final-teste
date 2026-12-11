package br.com.agendafacil.config;

import br.com.agendafacil.domain.ServiceOffering;
import br.com.agendafacil.repository.ServiceOfferingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final ServiceOfferingRepository serviceRepository;

    public DataInitializer(ServiceOfferingRepository serviceRepository) {
        this.serviceRepository = serviceRepository;
    }

    @Override
    public void run(String... args) {
        if (serviceRepository.count() > 0) {
            return;
        }
        serviceRepository.saveAll(List.of(
                new ServiceOffering("Corte de cabelo", "Corte masculino ou feminino com lavagem", new BigDecimal("45.00"), 30),
                new ServiceOffering("Barba", "Barba completa com toalha quente", new BigDecimal("35.00"), 30),
                new ServiceOffering("Corte e barba", "Combo de corte de cabelo e barba", new BigDecimal("70.00"), 60),
                new ServiceOffering("Coloração", "Coloração completa dos cabelos", new BigDecimal("120.00"), 90)
        ));
        log.info("Catálogo inicial de serviços cadastrado");
    }
}
