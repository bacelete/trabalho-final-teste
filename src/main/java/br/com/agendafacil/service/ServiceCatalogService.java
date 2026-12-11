package br.com.agendafacil.service;

import br.com.agendafacil.domain.ServiceOffering;
import br.com.agendafacil.repository.ServiceOfferingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ServiceCatalogService {

    private final ServiceOfferingRepository serviceRepository;

    public ServiceCatalogService(ServiceOfferingRepository serviceRepository) {
        this.serviceRepository = serviceRepository;
    }

    @Transactional(readOnly = true)
    public List<ServiceOffering> listAll() {
        return serviceRepository.findAllByOrderByNameAsc();
    }
}
