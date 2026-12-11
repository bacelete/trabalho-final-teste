# AgendaFácil — Trabalho Final de Teste de Software

## Integrantes

| Nome | Matrícula |
|---|---|
| Arthur Henrique Teixeira | 859123 |
| Kaio de Souza Mayer | 854707 |
| Mateus Rodrigues Costa | 1506296 |

API REST para agendamento de serviços (barbearia/salão), desenvolvida para aplicar três técnicas de teste:

1. **BDD** — cenários em Gherkin (português) automatizados com Cucumber.
2. **Fault Injection** — falhas injetadas nos repositórios com Mockito (`@MockitoSpyBean`).
3. **Teste de Desempenho** — experimentos de carga com k6 (10 e 30 usuários virtuais).

| Camada | Tecnologia |
|---|---|
| Backend | Java 21, Spring Boot 4.2 (Web MVC, Data JPA, Validation) |
| Persistência | H2 em arquivo (`./data/agendafacil`); H2 em memória nos testes |
| Documentação da API | springdoc-openapi (Swagger UI) |
| BDD | Cucumber 8 + JUnit Platform Suite |
| Fault Injection | Mockito (`@MockitoSpyBean`) + Spring Boot Test |
| Desempenho | k6 (`grafana/k6`) em Docker |
| Infra | Docker / Docker Compose (recomendado, usado nos testes de desempenho) |

## Documentação

| Documento | Conteúdo |
|---|---|
| [docs/01-requisitos-e-regras.md](docs/01-requisitos-e-regras.md) | Funcionalidades escolhidas, regras de negócio, endpoints e decisões |
| [docs/02-bdd.md](docs/02-bdd.md) | Desafio 1: cenários BDD, código e evidências |
| [docs/03-fault-injection.md](docs/03-fault-injection.md) | Desafio 2: pontos de injeção, resultados, análise e melhorias |
| [docs/04-desempenho.md](docs/04-desempenho.md) | Desafio 3: experimentos A e B, métricas, comparação e melhorias |
| [docs/05-roteiro-video.md](docs/05-roteiro-video.md) | Roteiro sugerido para o vídeo demonstrativo |

## Estrutura do repositório

```
├── src/main/java/br/com/agendafacil
│   ├── domain/            entidades (ServiceOffering, Appointment, AppointmentStatus)
│   ├── repository/        repositórios Spring Data JPA (pontos de injeção de falha)
│   ├── service/           regras de negócio (AppointmentService, ServiceCatalogService)
│   ├── web/               controllers REST, DTOs e tratamento global de erros
│   └── config/            horário de atendimento, Clock e carga inicial do catálogo
├── src/test/java/br/com/agendafacil
│   ├── bdd/               runner e step definitions do Cucumber
│   ├── faultinjection/    testes de Fault Injection
│   └── support/           cliente HTTP usado pelos testes
├── src/test/resources/features/   cenários BDD (.feature, em português)
├── performance/
│   ├── availability-test.js       script k6
│   ├── run-experiment.ps1         executa um experimento (A ou B) de ponta a ponta
│   └── results/                   métricas e saídas dos experimentos
├── docs/                          documentação e evidências
├── Dockerfile
└── docker-compose.yml
```

## Pré-requisitos

- **JDK 21** (o Maven é baixado automaticamente pelo wrapper `mvnw`).
- **Docker Desktop** (apenas para os testes de desempenho ou para rodar a API em container).

## Como executar a aplicação

Windows (PowerShell):

```powershell
.\mvnw.cmd spring-boot:run
```

Linux/macOS:

```bash
./mvnw spring-boot:run
```

A API sobe em `http://localhost:8080`. Para usar outra porta: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"`.

- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI (JSON): http://localhost:8080/v3/api-docs
- Console do H2: http://localhost:8080/h2-console (JDBC URL `jdbc:h2:file:./data/agendafacil`, usuário `sa`, sem senha)

Os dados ficam em `./data/` e sobrevivem a reinícios. O catálogo de serviços é criado automaticamente na primeira execução.

### Via Docker

```powershell
.\mvnw.cmd package -DskipTests
docker compose up -d --build api
```

Para expor em outra porta: `$env:API_PORT=8081; docker compose up -d --build api`.

### Exemplos de requisição

```bash
curl http://localhost:8080/services

curl -X POST http://localhost:8080/appointments \
  -H "Content-Type: application/json" \
  -d '{"customerName":"Maria Silva","customerContact":"(31) 99999-0000","serviceId":1,"startTime":"2027-01-15T10:00:00"}'

curl "http://localhost:8080/appointments/availability?serviceId=1&date=2027-01-15"
curl -X PATCH http://localhost:8080/appointments/1/cancel
```

## Como executar os testes

Todos os testes automatizados (BDD + Fault Injection):

```powershell
.\mvnw.cmd test
```

Somente BDD:

```powershell
.\mvnw.cmd test "-Dtest=RunCucumberTest"
```

Somente Fault Injection:

```powershell
.\mvnw.cmd test "-Dtest=FaultInjectionTest"
```

Relatórios gerados:

- Cucumber: `target/cucumber-reports/cucumber.html` (também `.json` e `.xml`)
- JUnit/Surefire: `target/surefire-reports/`

Cópias das evidências da última execução estão em [docs/evidencias/](docs/evidencias/).

## Como executar os testes de desempenho

Com o Docker Desktop em execução:

```powershell
.\mvnw.cmd package -DskipTests
```

```powershell
.\performance\run-experiment.ps1 -Experiment A
```

```powershell
.\performance\run-experiment.ps1 -Experiment B
```

Se a porta 8080 estiver ocupada, adicione `-ApiPort 8081`. O script reinicia a API com banco limpo, faz 15 s de aquecimento da JVM, executa o experimento (A = 10 VUs, B = 30 VUs, 1 minuto cada) e grava os resultados em `performance/results/`.

Sem PowerShell (Linux/macOS), o equivalente manual é:

```bash
docker compose down -v && docker compose up -d --build api
docker compose run --rm -e VUS=10 -e DURATION=1m -e EXPERIMENT=experimento-A k6 run availability-test.js
```

## Resumo dos resultados

| Desafio | Resultado |
|---|---|
| BDD | 11 cenários / 66 passos aprovados (sucesso, falha e regras de negócio RN01–RN06) |
| Fault Injection | 4 cenários aprovados: falha na persistência, timeout na checagem de conflito, falha no cancelamento e latência no catálogo |
| Desempenho | A (10 VUs): 2.324 req/s, média 4,1 ms, p95 6,1 ms, 0% erros · B (30 VUs): 1.527 req/s, média 19,3 ms, p95 84,9 ms, 0% erros |
