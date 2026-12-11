package br.com.agendafacil.bdd;

import br.com.agendafacil.repository.AppointmentRepository;
import br.com.agendafacil.support.ApiClient;
import br.com.agendafacil.support.ApiClient.ApiResponse;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;
import org.springframework.core.env.Environment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class AgendamentoSteps {

    private final AppointmentRepository appointmentRepository;
    private final Environment environment;

    private ApiClient api;
    private ApiResponse response;
    private Long appointmentId;

    public AgendamentoSteps(AppointmentRepository appointmentRepository, Environment environment) {
        this.appointmentRepository = appointmentRepository;
        this.environment = environment;
    }

    @Before
    public void prepararCenario() {
        appointmentRepository.deleteAll();
        api = new ApiClient(environment.getRequiredProperty("local.server.port", Integer.class));
        response = null;
        appointmentId = null;
    }

    @Dado("que o serviço {string} está cadastrado")
    public void queOServicoEstaCadastrado(String servico) {
        assertThat(api.serviceIdByName(servico)).isNotNull();
    }

    @Dado("que o horário de daqui a {int} dia(s) às {string} está disponível para o serviço {string}")
    public void queOHorarioEstaDisponivel(int dias, String hora, String servico) {
        assertThat(api.isSlotAvailable(api.serviceIdByName(servico), daquiA(dias, hora))).isTrue();
    }

    @Dado("que existe um agendamento ativo do serviço {string} daqui a {int} dia(s) às {string}")
    public void queExisteUmAgendamentoAtivo(String servico, int dias, String hora) {
        ApiResponse created = api.createAppointment("Cliente Existente", "existente@email.com",
                api.serviceIdByName(servico), daquiA(dias, hora));
        assertThat(created.status()).isEqualTo(201);
        appointmentId = ((Number) created.json("$.id")).longValue();
    }

    @Dado("que existe um agendamento cancelado do serviço {string} daqui a {int} dia(s) às {string}")
    public void queExisteUmAgendamentoCancelado(String servico, int dias, String hora) {
        queExisteUmAgendamentoAtivo(servico, dias, hora);
        assertThat(api.patch("/appointments/" + appointmentId + "/cancel").status()).isEqualTo(200);
    }

    @Quando("o cliente consulta os serviços disponíveis")
    public void oClienteConsultaOsServicos() {
        response = api.get("/services");
    }

    @Quando("o cliente {string} com contato {string} solicita o agendamento do serviço {string} daqui a {int} dia(s) às {string}")
    public void oClienteSolicitaAgendamentoFuturo(String nome, String contato, String servico, int dias, String hora) {
        solicitarAgendamento(nome, contato, api.serviceIdByName(servico), daquiA(dias, hora));
    }

    @Quando("o cliente {string} com contato {string} solicita o agendamento do serviço {string} há {int} dia(s) às {string}")
    public void oClienteSolicitaAgendamentoPassado(String nome, String contato, String servico, int dias, String hora) {
        solicitarAgendamento(nome, contato, api.serviceIdByName(servico), daquiA(-dias, hora));
    }

    @Quando("o cliente {string} com contato {string} solicita o agendamento do serviço de código {long} daqui a {int} dia(s) às {string}")
    public void oClienteSolicitaAgendamentoServicoInexistente(String nome, String contato, Long servicoId, int dias, String hora) {
        solicitarAgendamento(nome, contato, servicoId, daquiA(dias, hora));
    }

    @Quando("o cliente solicita o cancelamento desse agendamento")
    public void oClienteSolicitaOCancelamento() {
        response = api.patch("/appointments/" + appointmentId + "/cancel");
    }

    @Quando("o cliente solicita o cancelamento do agendamento de código {long}")
    public void oClienteSolicitaOCancelamentoDoCodigo(Long id) {
        response = api.patch("/appointments/" + id + "/cancel");
    }

    @Entao("o sistema deve responder com o status {int}")
    public void oSistemaDeveResponderComOStatus(int status) {
        assertThat(response.status()).as("corpo da resposta: %s", response.body()).isEqualTo(status);
    }

    @E("o agendamento deve estar com o status {string}")
    public void oAgendamentoDeveEstarComOStatus(String status) {
        assertThat((String) response.json("$.status")).isEqualTo(status);
        Long id = ((Number) response.json("$.id")).longValue();
        assertThat((String) api.get("/appointments/" + id).json("$.status")).isEqualTo(status);
    }

    @E("o código de erro deve ser {string}")
    public void oCodigoDeErroDeveSer(String codigo) {
        assertThat((String) response.json("$.code")).isEqualTo(codigo);
    }

    @E("a mensagem de erro deve ser {string}")
    public void aMensagemDeErroDeveSer(String mensagem) {
        assertThat((String) response.json("$.message")).isEqualTo(mensagem);
    }

    @E("deve(m) existir {int} agendamento(s) ativo(s)")
    public void devemExistirAgendamentosAtivos(int quantidade) {
        assertThat(api.countAppointments("CONFIRMED")).isEqualTo(quantidade);
    }

    @E("nenhum agendamento deve ter sido registrado")
    public void nenhumAgendamentoDeveTerSidoRegistrado() {
        assertThat(api.get("/appointments").<List<Object>>json("$")).isEmpty();
    }

    @E("o horário de daqui a {int} dia(s) às {string} não deve estar disponível para o serviço {string}")
    public void oHorarioNaoDeveEstarDisponivel(int dias, String hora, String servico) {
        assertThat(api.isSlotAvailable(api.serviceIdByName(servico), daquiA(dias, hora))).isFalse();
    }

    @E("o horário de daqui a {int} dia(s) às {string} deve estar disponível para o serviço {string}")
    public void oHorarioDeveEstarDisponivel(int dias, String hora, String servico) {
        assertThat(api.isSlotAvailable(api.serviceIdByName(servico), daquiA(dias, hora))).isTrue();
    }

    @E("um novo cliente consegue agendar o serviço {string} daqui a {int} dia(s) às {string}")
    public void umNovoClienteConsegueAgendar(String servico, int dias, String hora) {
        ApiResponse novo = api.createAppointment("Novo Cliente", "novo@email.com",
                api.serviceIdByName(servico), daquiA(dias, hora));
        assertThat(novo.status()).as("corpo da resposta: %s", novo.body()).isEqualTo(201);
    }

    @E("a lista deve conter os serviços:")
    public void aListaDeveConterOsServicos(DataTable tabela) {
        List<Map<String, Object>> servicos = response.json("$");
        for (Map<String, String> esperado : tabela.asMaps()) {
            Map<String, Object> atual = servicos.stream()
                    .filter(s -> esperado.get("nome").equals(s.get("name")))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Serviço ausente: " + esperado.get("nome")));
            assertThat(new BigDecimal(atual.get("price").toString()))
                    .isEqualByComparingTo(new BigDecimal(esperado.get("preço")));
            assertThat(((Number) atual.get("durationMinutes")).intValue())
                    .isEqualTo(Integer.parseInt(esperado.get("duração (min)")));
            assertThat((String) atual.get("description")).isNotBlank();
        }
    }

    private void solicitarAgendamento(String nome, String contato, Long servicoId, LocalDateTime inicio) {
        response = api.createAppointment(nome, contato, servicoId, inicio);
        if (response.status() == 201) {
            appointmentId = ((Number) response.json("$.id")).longValue();
        }
    }

    private static LocalDateTime daquiA(int dias, String hora) {
        return LocalDate.now().plusDays(dias).atTime(LocalTime.parse(hora));
    }
}
