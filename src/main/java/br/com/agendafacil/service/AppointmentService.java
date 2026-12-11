package br.com.agendafacil.service;

import br.com.agendafacil.config.BusinessHoursProperties;
import br.com.agendafacil.domain.Appointment;
import br.com.agendafacil.domain.AppointmentStatus;
import br.com.agendafacil.domain.ServiceOffering;
import br.com.agendafacil.repository.AppointmentRepository;
import br.com.agendafacil.repository.ServiceOfferingRepository;
import br.com.agendafacil.service.exception.BusinessRuleException;
import br.com.agendafacil.service.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final ServiceOfferingRepository serviceRepository;
    private final BusinessHoursProperties businessHours;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final ReentrantLock scheduleLock = new ReentrantLock(true);

    public AppointmentService(AppointmentRepository appointmentRepository,
                              ServiceOfferingRepository serviceRepository,
                              BusinessHoursProperties businessHours,
                              Clock clock,
                              PlatformTransactionManager transactionManager) {
        this.appointmentRepository = appointmentRepository;
        this.serviceRepository = serviceRepository;
        this.businessHours = businessHours;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public Appointment create(NewAppointmentCommand command) {
        requireCustomerData(command);
        ServiceOffering service = findService(command.serviceId());
        LocalDateTime start = command.startTime();
        LocalDateTime end = start.plusMinutes(service.getDurationMinutes());
        requireFutureDate(start);
        requireWithinBusinessHours(start, end);

        scheduleLock.lock();
        try {
            return transactionTemplate.execute(status -> {
                if (!appointmentRepository.findOverlapping(AppointmentStatus.CONFIRMED, start, end).isEmpty()) {
                    throw new BusinessRuleException("TIME_SLOT_UNAVAILABLE", HttpStatus.CONFLICT,
                            "O horário solicitado não está disponível");
                }
                Appointment appointment = new Appointment(command.customerName().trim(),
                        command.customerContact().trim(), service, start, LocalDateTime.now(clock));
                return appointmentRepository.save(appointment);
            });
        } finally {
            scheduleLock.unlock();
        }
    }

    @Transactional(readOnly = true)
    public List<Appointment> list(AppointmentStatus status) {
        if (status == null) {
            return appointmentRepository.findAllByOrderByStartTimeAsc();
        }
        return appointmentRepository.findByStatusOrderByStartTimeAsc(status);
    }

    @Transactional(readOnly = true)
    public Appointment get(Long id) {
        return appointmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento " + id + " não encontrado"));
    }

    @Transactional
    public Appointment cancel(Long id) {
        Appointment appointment = get(id);
        if (!appointment.isActive()) {
            throw new BusinessRuleException("APPOINTMENT_ALREADY_CANCELLED", HttpStatus.CONFLICT,
                    "O agendamento " + id + " já está cancelado");
        }
        appointment.cancel(LocalDateTime.now(clock));
        return appointmentRepository.saveAndFlush(appointment);
    }

    @Transactional(readOnly = true)
    public Availability availability(Long serviceId, LocalDate date) {
        ServiceOffering service = findService(serviceId);
        LocalDateTime dayStart = date.atTime(businessHours.opening());
        LocalDateTime dayEnd = date.atTime(businessHours.closing());
        List<Appointment> busy = appointmentRepository.findOverlapping(AppointmentStatus.CONFIRMED, dayStart, dayEnd);
        LocalDateTime now = LocalDateTime.now(clock);

        List<AvailabilitySlot> slots = new ArrayList<>();
        LocalDateTime slotStart = dayStart;
        while (!slotStart.plusMinutes(service.getDurationMinutes()).isAfter(dayEnd)) {
            LocalDateTime slotEnd = slotStart.plusMinutes(service.getDurationMinutes());
            boolean free = slotStart.isAfter(now) && overlapsNone(busy, slotStart, slotEnd);
            slots.add(new AvailabilitySlot(slotStart, slotEnd, free));
            slotStart = slotStart.plusMinutes(businessHours.slotIntervalMinutes());
        }
        return new Availability(date, service, slots);
    }

    private boolean overlapsNone(List<Appointment> busy, LocalDateTime start, LocalDateTime end) {
        return busy.stream().noneMatch(a -> a.getStartTime().isBefore(end) && a.getEndTime().isAfter(start));
    }

    private void requireCustomerData(NewAppointmentCommand command) {
        if (isBlank(command.customerName()) || isBlank(command.customerContact())) {
            throw new BusinessRuleException("CUSTOMER_DATA_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Nome e contato do cliente são obrigatórios");
        }
    }

    private ServiceOffering findService(Long serviceId) {
        if (serviceId == null) {
            throw new BusinessRuleException("SERVICE_REQUIRED", HttpStatus.BAD_REQUEST, "O serviço é obrigatório");
        }
        return serviceRepository.findById(serviceId)
                .orElseThrow(() -> new BusinessRuleException("SERVICE_NOT_FOUND", HttpStatus.UNPROCESSABLE_CONTENT,
                        "O serviço " + serviceId + " não está cadastrado"));
    }

    private void requireFutureDate(LocalDateTime start) {
        if (!start.isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("PAST_DATE", HttpStatus.UNPROCESSABLE_CONTENT,
                    "Não é permitido agendar para uma data ou horário passado");
        }
    }

    private void requireWithinBusinessHours(LocalDateTime start, LocalDateTime end) {
        boolean sameDay = start.toLocalDate().equals(end.toLocalDate());
        boolean afterOpening = !start.toLocalTime().isBefore(businessHours.opening());
        boolean beforeClosing = !end.toLocalTime().isAfter(businessHours.closing());
        if (!sameDay || !afterOpening || !beforeClosing) {
            throw new BusinessRuleException("OUTSIDE_BUSINESS_HOURS", HttpStatus.UNPROCESSABLE_CONTENT,
                    "O atendimento deve ocorrer entre " + businessHours.opening() + " e " + businessHours.closing());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
