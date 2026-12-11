# Roteiro do vídeo demonstrativo

Duração sugerida: **12 a 15 minutos**. O enunciado exige evidências reais (tela da aplicação e dos testes rodando), não só slides. Cada bloco abaixo indica **o que mostrar na tela** e **o que falar**.

## Preparação (antes de gravar)

1. Docker Desktop aberto e rodando.
2. `.\mvnw.cmd package -DskipTests` já executado (o jar precisa existir para o Docker).
3. Um terminal na raiz do projeto e a IDE aberta.
4. Se a porta 8080 estiver ocupada, use 8081 em todos os comandos (`-ApiPort 8081` e `--server.port=8081`).
5. Opcional: rodar `.\mvnw.cmd test` uma vez antes, para o download de dependências não aparecer na gravação.

---

## 1. Apresentação do sistema (≈ 2 min)

**Tela:** README → `docs/01-requisitos-e-regras.md` → API rodando no Swagger.

```powershell
.\mvnw.cmd spring-boot:run
```

Abrir http://localhost:8080/swagger-ui.html e demonstrar ao vivo:

1. `GET /services`: catálogo com preço e duração.
2. `POST /appointments` com uma data futura: `201`, status `CONFIRMED`.
3. O mesmo `POST` de novo: `409 TIME_SLOT_UNAVAILABLE`.
4. `GET /appointments/availability`: o horário aparece com `available: false`.
5. `PATCH /appointments/{id}/cancel`: `CANCELLED`; consultar a disponibilidade de novo e o horário aparece livre.

**Falar:**
- O AgendaFácil é uma API de agendamento com uma única agenda (um profissional).
- Os 5 requisitos (RF01–RF05) foram implementados, porque cada um é usado em algum desafio.
- As regras RN01–RN07 e a regra extra do horário de atendimento (08:00–18:00).
- A stack: Java 21, Spring Boot 4, JPA, H2 em arquivo, Swagger, Cucumber, Mockito, k6 e Docker.

## 2. BDD (≈ 3 min)

**Tela:** `src/test/resources/features/realizar_agendamento.feature` e `cancelar_agendamento.feature`, depois `AgendamentoSteps.java`.

**Falar:**
- Os cenários estão em português, com Dado/Quando/Então, e foram escritos a partir das regras de negócio.
- Mostrar os três tipos exigidos: **sucesso** (agendamento realizado), **falha** (data passada) e **regra de negócio** (conflito considerando a duração: "Corte e barba" das 10:00 às 11:00 bloqueia um pedido às 10:30).
- Mostrar o Esquema do Cenário com a tabela de exemplos (RN01).
- Os testes sobem a API inteira e fazem requisições HTTP reais.
- As datas são relativas ("daqui a 2 dias"), então os testes não "vencem".

**Executar:**

```powershell
.\mvnw.cmd test "-Dtest=RunCucumberTest"
```

Mostrar `11 scenarios (11 passed)` e abrir `target/cucumber-reports/cucumber.html` no navegador.

## 3. Fault Injection (≈ 4 min)

**Tela:** `FaultInjectionTest.java` e `docs/03-fault-injection.md`.

**Falar:**
- A falha é injetada na fronteira com o banco, com `@MockitoSpyBean`: o repositório real funciona normalmente, exceto o método escolhido.
- Para cada cenário: ponto de injeção, falha, comportamento esperado e o que o teste verifica **depois** da falha.
  - **FI-01:** queda do banco no INSERT. Resposta 503 sem stack trace, nada gravado, horário livre, retentativa funciona sem duplicar.
  - **FI-02:** timeout na checagem de conflito. RN07: o sistema recusa em vez de confirmar às cegas; `save()` nunca é chamado.
  - **FI-03:** falha no UPDATE do cancelamento. O status continua `CONFIRMED`, o horário continua ocupado e outro cliente recebe 409. A transação protegeu a consistência.
  - **FI-04:** latência de 2 s no catálogo. A resposta continua correta, outra rota não é afetada, mas **não há timeout**, o que é um risco de falha em cascata.

**Executar:**

```powershell
.\mvnw.cmd test "-Dtest=FaultInjectionTest"
```

Destacar no console as linhas `[FI-01]` … `[FI-04]` e o `Tests run: 4, Failures: 0`.

**Discutir as melhorias:** idempotency key, timeout de consulta e circuit breaker, RN04 garantida no banco para várias instâncias, `@Version` no cancelamento, cache do catálogo.

## 4. Teste de Desempenho (≈ 4 min)

**Tela:** `performance/availability-test.js`, `docker-compose.yml`, `run-experiment.ps1`.

**Falar:**
- Endpoint escolhido: disponibilidade, a rota mais consultada e que faz trabalho real.
- Condições equivalentes: banco limpo, aquecimento, mesmo endpoint e dados, API limitada a 2 CPUs.
- Os `check`s garantem que a resposta continua **correta** sob carga (20 horários, 13 livres).

**Executar ao vivo** (pelo menos um; o outro pode ser mostrado pelos arquivos em `performance/results/`):

```powershell
.\performance\run-experiment.ps1 -Experiment A
```

```powershell
.\performance\run-experiment.ps1 -Experiment B
```

**Mostrar a tabela de `docs/04-desempenho.md` e explicar:**

| | A (10 VUs) | B (30 VUs) |
|---|---:|---:|
| RPS | 2.324 | 1.527 |
| Média | 4,1 ms | 19,3 ms |
| p95 | 6,1 ms | 84,9 ms |
| Erros | 0% | 0% |

- A CPU já estava no limite com 10 VUs; mais usuários só aumentam a fila.
- A vazão **caiu** 34% porque cada requisição passou a custar 53% mais CPU (threads, pool de conexões, H2 embarcado).
- O p95 subiu 14× por causa do throttling de CPU do container (143 s → 307 s pausado).
- Zero erros: a aplicação degradou em latência, não em corretude.
- Melhorias: cache da disponibilidade, dimensionar threads/pool ou usar virtual threads, rate limiting, PostgreSQL, resposta menor.
- Mencionar o problema do `host.docker.internal` e como foi resolvido.

## 5. Conclusão (≈ 1 min)

**Falar:**
- **Aprendizados:** BDD aproximou o teste da linguagem de negócio; Fault Injection mostrou que o valor está em verificar a consistência depois da falha; o teste de desempenho mostrou que "mais usuários" pode significar **menos** vazão.
- **Limitações:** uma instância (o lock em memória não escala horizontalmente), H2 embarcado, sem timeouts, k6 na mesma máquina que a API.
- **Melhorias prioritárias:** timeouts e circuit breaker; RN04 garantida no banco; cache da disponibilidade; dimensionamento de threads.
