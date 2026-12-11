package br.com.agendafacil.faultinjection;

import br.com.agendafacil.domain.Appointment;
import br.com.agendafacil.domain.AppointmentStatus;
import br.com.agendafacil.domain.ServiceOffering;
import br.com.agendafacil.repository.AppointmentRepository;
import br.com.agendafacil.repository.ServiceOfferingRepository;
import br.com.agendafacil.support.ApiClient;
import br.com.agendafacil.support.ApiClient.ApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("Fault Injection - AgendaFácil")
class FaultInjectionTest {

    private static final long INJECTED_DELAY_MS = 2_000;

    @MockitoSpyBean
    private AppointmentRepository appointmentRepository;

    @MockitoSpyBean
    private ServiceOfferingRepository serviceRepository;

    @Autowired
    private Environment environment;

    private ApiClient api;
    private Long corteId;
    private LocalDateTime horario;

    @BeforeEach
    void setUp() {
        appointmentRepository.deleteAll();
        Mockito.clearInvocations(appointmentRepository, serviceRepository);
        api = new ApiClient(environment.getRequiredProperty("local.server.port", Integer.class));
        corteId = api.serviceIdByName("Corte de cabelo");
        horario = LocalDate.now().plusDays(5).atTime(LocalTime.of(10, 0));
    }

    @Test
    @Order(1)
    @DisplayName("FI-01 [RF02] Falha de banco durante a persistência do agendamento")
    void falhaNaPersistenciaDoAgendamento() {
        doThrow(new DataAccessResourceFailureException("FAULT INJECTION: conexão com o banco perdida durante o INSERT"))
                .when(appointmentRepository).save(any(Appointment.class));

        ApiResponse falha = api.createAppointment("Maria Silva", "31999990000", corteId, horario);
        log("FI-01", "resposta com falha injetada", falha);

        assertThat(falha.status()).isEqualTo(503);
        assertThat((String) falha.json("$.code")).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(falha.retryAfter()).isEqualTo("5");
        assertThat(falha.body()).doesNotContain("FAULT INJECTION").doesNotContain("Exception");
        verify(appointmentRepository).save(any(Appointment.class));
        assertThat(appointmentRepository.count()).isZero();
        assertThat(api.isSlotAvailable(corteId, horario)).isTrue();

        Mockito.reset(appointmentRepository);
        ApiResponse retentativa = api.createAppointment("Maria Silva", "31999990000", corteId, horario);
        log("FI-01", "retentativa após remover a falha", retentativa);

        assertThat(retentativa.status()).isEqualTo(201);
        assertThat(appointmentRepository.count()).isEqualTo(1);
        assertThat(api.isSlotAvailable(corteId, horario)).isFalse();
    }

    @Test
    @Order(2)
    @DisplayName("FI-02 [RF02/RF05] Timeout na verificação de conflitos de horário (RN07)")
    void timeoutNaVerificacaoDeConflitos() {
        doThrow(new QueryTimeoutException("FAULT INJECTION: timeout na consulta de conflitos"))
                .when(appointmentRepository).findOverlapping(any(), any(), any());

        ApiResponse falha = api.createAppointment("João Souza", "joao@email.com", corteId, horario);
        log("FI-02", "agendamento com verificação de conflito indisponível", falha);

        assertThat(falha.status()).isEqualTo(503);
        assertThat((String) falha.json("$.code")).isEqualTo("DATABASE_UNAVAILABLE");
        verify(appointmentRepository, never()).save(any(Appointment.class));
        assertThat(appointmentRepository.count()).isZero();

        ApiResponse disponibilidade = api.get("/appointments/availability?serviceId=" + corteId + "&date=" + horario.toLocalDate());
        log("FI-02", "consulta de disponibilidade com a mesma falha", disponibilidade);
        assertThat(disponibilidade.status()).isEqualTo(503);

        Mockito.reset(appointmentRepository);
        ApiResponse retentativa = api.createAppointment("João Souza", "joao@email.com", corteId, horario);
        log("FI-02", "retentativa após remover a falha", retentativa);
        assertThat(retentativa.status()).isEqualTo(201);
        assertThat(appointmentRepository.count()).isEqualTo(1);
    }

    @Test
    @Order(3)
    @DisplayName("FI-03 [RF04] Falha ao atualizar o status no cancelamento")
    void falhaAoAtualizarStatusNoCancelamento() {
        ApiResponse criado = api.createAppointment("Ana Pereira", "ana@email.com", corteId, horario);
        assertThat(criado.status()).isEqualTo(201);
        Long id = ((Number) criado.json("$.id")).longValue();

        doThrow(new CannotAcquireLockException("FAULT INJECTION: lock timeout ao atualizar o status"))
                .when(appointmentRepository).saveAndFlush(any(Appointment.class));

        ApiResponse falha = api.patch("/appointments/" + id + "/cancel");
        log("FI-03", "cancelamento com falha injetada", falha);

        assertThat(falha.status()).isEqualTo(503);
        assertThat((String) falha.json("$.code")).isEqualTo("DATABASE_UNAVAILABLE");

        ApiResponse consulta = api.get("/appointments/" + id);
        log("FI-03", "estado do agendamento após a falha", consulta);
        assertThat((String) consulta.json("$.status")).isEqualTo("CONFIRMED");
        assertThat((Object) consulta.json("$.cancelledAt")).isNull();
        assertThat(appointmentRepository.findById(id).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(api.isSlotAvailable(corteId, horario)).isFalse();

        ApiResponse conflito = api.createAppointment("Outro Cliente", "outro@email.com", corteId, horario);
        log("FI-03", "novo agendamento no mesmo horário durante a falha", conflito);
        assertThat(conflito.status()).isEqualTo(409);

        Mockito.reset(appointmentRepository);
        ApiResponse retentativa = api.patch("/appointments/" + id + "/cancel");
        log("FI-03", "retentativa do cancelamento após remover a falha", retentativa);
        assertThat(retentativa.status()).isEqualTo(200);
        assertThat((String) retentativa.json("$.status")).isEqualTo("CANCELLED");
        assertThat(api.isSlotAvailable(corteId, horario)).isTrue();
    }

    @Test
    @Order(4)
    @DisplayName("FI-04 [RF01] Latência injetada na consulta do catálogo de serviços")
    void latenciaNaConsultaDeServicos() throws Exception {
        List<ServiceOffering> catalogoReal = serviceRepository.findAllByOrderByNameAsc();
        doAnswer(invocation -> {
            Thread.sleep(INJECTED_DELAY_MS);
            return catalogoReal;
        }).when(serviceRepository).findAllByOrderByNameAsc();

        CompletableFuture<ApiResponse> lenta = CompletableFuture.supplyAsync(() -> api.get("/services"));
        Thread.sleep(200);
        ApiResponse outraRota = api.get("/appointments/availability?serviceId=" + corteId + "&date=" + horario.toLocalDate());
        ApiResponse servicos = lenta.get();
        log("FI-04", "GET /services com atraso de " + INJECTED_DELAY_MS + " ms", servicos);
        log("FI-04", "GET /appointments/availability em paralelo", outraRota);

        assertThat(servicos.status()).isEqualTo(200);
        assertThat(servicos.<List<Object>>json("$")).hasSize(4);
        assertThat(servicos.elapsedMs()).isGreaterThanOrEqualTo(INJECTED_DELAY_MS);
        assertThat(outraRota.status()).isEqualTo(200);
        assertThat(outraRota.elapsedMs()).isLessThan(INJECTED_DELAY_MS);
    }

    private static void log(String id, String descricao, ApiResponse response) {
        System.out.printf("[%s] %s -> HTTP %d em %d ms | %s%n", id, descricao, response.status(),
                response.elapsedMs(), response.body());
    }
}
