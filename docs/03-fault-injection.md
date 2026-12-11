# Desafio 2 — Fault Injection: injeção de falhas

## Abordagem

As falhas são injetadas na **camada de repositório** (fronteira entre a aplicação e o banco), que é onde falhas reais de infraestrutura aparecem: queda de conexão, timeout, lock, lentidão.

- **Mecanismo:** `@MockitoSpyBean` substitui os beans `AppointmentRepository` e `ServiceOfferingRepository` por *spies* do Mockito. O spy delega tudo para o repositório real, **exceto** o método escolhido, que é programado para lançar uma exceção ou atrasar.
- **Exceções usadas:** as próprias exceções da hierarquia `DataAccessException` do Spring (`DataAccessResourceFailureException`, `QueryTimeoutException`, `CannotAcquireLockException`), que são as que o Spring Data lançaria em produção.
- **Execução:** a aplicação sobe inteira (`@SpringBootTest(webEnvironment = RANDOM_PORT)`) e os testes usam HTTP real. Assim, avalia-se a resposta que o cliente recebe, não só a exceção.
- **Verificação de consistência:** depois de cada falha, o teste consulta o estado pela própria API (agendamentos, disponibilidade) e pelo repositório, e confere se as regras de negócio continuam valendo.
- **Recuperação:** em FI-01 a FI-03 a falha é removida (`Mockito.reset`) e a mesma operação é repetida, para provar que o sistema volta a funcionar sem intervenção e sem dados duplicados.

Código: [`src/test/java/br/com/agendafacil/faultinjection/FaultInjectionTest.java`](../src/test/java/br/com/agendafacil/faultinjection/FaultInjectionTest.java)

### Comportamento de referência da aplicação

O `GlobalExceptionHandler` converte qualquer `DataAccessException` ou `TransactionException` em:

```
HTTP 503 Service Unavailable
Retry-After: 5
{"status":503,"code":"DATABASE_UNAVAILABLE",
 "message":"Serviço temporariamente indisponível. Nenhuma alteração foi realizada; tente novamente em instantes.", ...}
```

As operações de escrita rodam em transação. Uma exceção dentro dela provoca **rollback**, que é o que garante a consistência observada nos cenários.

## Resumo dos cenários

| ID | Funcionalidade | Ponto de injeção | Falha introduzida | Resultado |
|---|---|---|---|---|
| FI-01 | RF02 Realizar agendamento | `AppointmentRepository.save()` | `DataAccessResourceFailureException` (conexão perdida no INSERT) | ✅ 503, nada gravado, horário continua livre, retentativa cria 1 agendamento |
| FI-02 | RF02/RF05 Verificação de conflito | `AppointmentRepository.findOverlapping()` | `QueryTimeoutException` | ✅ 503, `save()` nunca chamado (RN07), disponibilidade também 503 |
| FI-03 | RF04 Cancelar agendamento | `AppointmentRepository.saveAndFlush()` | `CannotAcquireLockException` (lock timeout no UPDATE) | ✅ 503, status continua `CONFIRMED`, horário continua ocupado, RN04 preservada |
| FI-04 | RF01 Consultar serviços | `ServiceOfferingRepository.findAllByOrderByNameAsc()` | Latência de 2.000 ms | ✅ 200 com dados corretos após ~2 s; outra rota não foi afetada. ⚠️ Sem timeout |

---

## FI-01 — Falha de banco durante a persistência do agendamento

**1. Funcionalidade e ponto de processamento.** RF02. O ponto é a gravação do agendamento (`appointmentRepository.save(...)`), chamada **depois** de todas as validações (RN01–RN04) e **dentro** da transação que também fez a verificação de conflito.

**2. Falha introduzida.**

```java
doThrow(new DataAccessResourceFailureException("FAULT INJECTION: conexão com o banco perdida durante o INSERT"))
        .when(appointmentRepository).save(any(Appointment.class));
```

**3. Comportamento esperado.**
- O cliente recebe `503 DATABASE_UNAVAILABLE` com `Retry-After`, sem detalhes internos (sem stack trace nem a mensagem da exceção).
- Nenhum agendamento fica gravado (rollback).
- O horário continua disponível para outros clientes.
- Sem a falha, a mesma requisição é aceita, e só um agendamento passa a existir.

**4–5. Teste e verificação.** O teste confere status, código, cabeçalho `Retry-After`, ausência de `"Exception"` e da mensagem injetada no corpo, se o `save()` foi realmente chamado (`verify`), `count() == 0` e o horário livre via `/appointments/availability`. Depois faz `Mockito.reset`, repete a requisição e confere `201`, `count() == 1` e horário ocupado.

**Evidência** ([log completo](evidencias/fault-injection/fault-injection-console.log)):

```
[FI-01] resposta com falha injetada -> HTTP 503 em 129 ms | {"status":503,"code":"DATABASE_UNAVAILABLE","message":"Serviço temporariamente indisponível. Nenhuma alteração foi realizada; tente novamente em instantes.","path":"/appointments",...}
[FI-01] retentativa após remover a falha -> HTTP 201 em 20 ms | {"id":1,"customerName":"Maria Silva",...,"status":"CONFIRMED",...}
```

**6. Análise e melhorias.**
- ✅ A aplicação falhou de forma segura: resposta clara, sem vazamento de detalhes internos, sem dado parcial e com recuperação imediata.
- ⚠️ Se a falha acontecesse **depois do commit** (por exemplo, a conexão cai enquanto a resposta volta ao cliente), o cliente receberia erro, tentaria de novo e levaria `409` do próprio agendamento, sem saber que ele foi criado. **Melhoria:** aceitar um cabeçalho `Idempotency-Key` no `POST /appointments` e devolver o mesmo agendamento em retentativas.
- **Melhoria:** retentativa automática com *backoff* para erros transitórios (Spring Retry/Resilience4j), e métricas/alertas sobre a taxa de respostas 503.

---

## FI-02 — Timeout na verificação de conflitos de horário (RN07)

**1. Funcionalidade e ponto de processamento.** RF02 e RF05. O ponto é a consulta de sobreposição (`findOverlapping`), a validação que sustenta a RN04 e é usada tanto na criação quanto na consulta de disponibilidade.

**2. Falha introduzida.**

```java
doThrow(new QueryTimeoutException("FAULT INJECTION: timeout na consulta de conflitos"))
        .when(appointmentRepository).findOverlapping(any(), any(), any());
```

**3. Comportamento esperado.** Pela **RN07**, um agendamento só pode ser confirmado depois de concluir as validações. Se não é possível saber se o horário está livre, o sistema deve **recusar** (falhar fechado) em vez de confirmar às cegas. A consulta de disponibilidade também deve informar indisponibilidade temporária, não uma grade inventada.

**4–5. Teste e verificação.** Confere `503`, `verify(appointmentRepository, never()).save(...)` (prova de que nada chegou a ser gravado), `count() == 0`, disponibilidade respondendo `503` e, após remover a falha, criação normal com `201`.

**Evidência:**

```
[FI-02] agendamento com verificação de conflito indisponível -> HTTP 503 em 10 ms | {"status":503,"code":"DATABASE_UNAVAILABLE",...}
[FI-02] consulta de disponibilidade com a mesma falha -> HTTP 503 em 14 ms | {"status":503,"code":"DATABASE_UNAVAILABLE","path":"/appointments/availability",...}
[FI-02] retentativa após remover a falha -> HTTP 201 em 11 ms | {"id":2,"customerName":"João Souza",...,"status":"CONFIRMED",...}
```

**6. Análise e melhorias.**
- ✅ A RN07 foi preservada: nenhuma confirmação sem validação, então não houve risco de *double booking*.
- ⚠️ Num timeout real, a requisição esperaria o tempo do driver antes de falhar, e a aplicação **não define timeout de consulta**. **Melhoria:** configurar `jakarta.persistence.query.timeout` e um *circuit breaker* (Resilience4j) para responder 503 rapidamente enquanto o banco está degradado, sem acumular threads presas.
- ⚠️ A proteção contra concorrência usa um `ReentrantLock` em memória, que só vale para **uma instância** da API. **Melhoria:** levar a RN04 para o banco (por exemplo, *exclusion constraint* no PostgreSQL sobre `tsrange(start_time, end_time)` com `status = 'CONFIRMED'`), garantindo a regra mesmo com várias instâncias.

---

## FI-03 — Falha ao atualizar o status no cancelamento

**1. Funcionalidade e ponto de processamento.** RF04. O ponto é a gravação do novo status (`saveAndFlush`), depois que o objeto em memória **já foi alterado** para `CANCELLED`. É o cenário mais delicado para consistência: o estado em memória e o do banco divergem no momento da falha.

**2. Falha introduzida.**

```java
doThrow(new CannotAcquireLockException("FAULT INJECTION: lock timeout ao atualizar o status"))
        .when(appointmentRepository).saveAndFlush(any(Appointment.class));
```

**3. Comportamento esperado.**
- O cliente recebe `503`.
- O agendamento continua `CONFIRMED`, com `cancelledAt` nulo (rollback descarta a alteração em memória).
- O horário **continua ocupado**: a RN06 só libera o horário se o cancelamento for efetivado.
- A RN04 continua valendo: outro cliente não consegue reservar o mesmo horário durante a falha.
- Sem a falha, o cancelamento funciona e o horário é liberado.

**4–5. Teste e verificação.** Confere o `503`; consulta `GET /appointments/{id}` (status `CONFIRMED`, `cancelledAt` nulo); confere o mesmo pelo repositório; disponibilidade `false`; tentativa de outro cliente no mesmo horário recebendo `409`; e, após remover a falha, cancelamento `200` com o horário liberado.

**Evidência:**

```
[FI-03] cancelamento com falha injetada -> HTTP 503 em 11 ms | {"status":503,"code":"DATABASE_UNAVAILABLE","path":"/appointments/3/cancel",...}
[FI-03] estado do agendamento após a falha -> HTTP 200 em 10 ms | {"id":3,...,"status":"CONFIRMED",...,"cancelledAt":null}
[FI-03] novo agendamento no mesmo horário durante a falha -> HTTP 409 em 7 ms | {"status":409,"code":"TIME_SLOT_UNAVAILABLE",...}
[FI-03] retentativa do cancelamento após remover a falha -> HTTP 200 em 15 ms | {"id":3,...,"status":"CANCELLED",...,"cancelledAt":"2026-12-11T11:22:20.3155295"}
```

**6. Análise e melhorias.**
- ✅ A transação garantiu que o objeto alterado em memória não chegasse ao banco. Não houve estado intermediário visível nem liberação indevida de horário.
- ⚠️ Dois cancelamentos simultâneos do mesmo agendamento poderiam ler `CONFIRMED` ao mesmo tempo. **Melhoria:** *optimistic locking* com `@Version` na entidade `Appointment`.
- ⚠️ Se o cancelamento for efetivado e só a resposta se perder, a retentativa do cliente recebe `409 APPOINTMENT_ALREADY_CANCELLED`. **Melhoria:** documentar que `409` com esse código significa "já está cancelado" ou tornar o cancelamento idempotente (devolver `200` com o estado atual).

---

## FI-04 — Latência injetada na consulta do catálogo de serviços

**1. Funcionalidade e ponto de processamento.** RF01. O ponto é a leitura do catálogo (`findAllByOrderByNameAsc`).

**2. Falha introduzida.** Atraso de 2.000 ms antes de devolver os dados reais (lidos antes da injeção):

```java
List<ServiceOffering> catalogoReal = serviceRepository.findAllByOrderByNameAsc();
doAnswer(invocation -> {
    Thread.sleep(INJECTED_DELAY_MS);
    return catalogoReal;
}).when(serviceRepository).findAllByOrderByNameAsc();
```

**3. Comportamento esperado.** A resposta deve continuar correta (os 4 serviços), apenas mais lenta. Outras rotas que não dependem dessa consulta não devem ser afetadas. Também se quer **observar** se a aplicação tem algum limite de tempo.

**4–5. Teste e verificação.** `GET /services` é disparado de forma assíncrona; 200 ms depois, `GET /appointments/availability` é chamado em paralelo. O teste confere `200`, 4 itens, tempo ≥ 2.000 ms para o catálogo e tempo < 2.000 ms para a outra rota.

**Evidência:**

```
[FI-04] GET /services com atraso de 2000 ms -> HTTP 200 em 2015 ms | [{"id":2,"name":"Barba",...},{"id":4,"name":"Coloração",...},...]
[FI-04] GET /appointments/availability em paralelo -> HTTP 200 em 20 ms | {"date":"2026-12-16","serviceId":1,...}
```

**6. Análise e melhorias.**
- ✅ A lentidão ficou isolada: a outra rota respondeu em 20 ms enquanto o catálogo esperava, porque cada requisição ocupa sua própria thread do Tomcat.
- ⚠️ **A aplicação não tem nenhum limite de tempo.** O cliente esperou os 2 s inteiros; com 20 s esperaria 20 s. Sob carga, muitas requisições lentas ocupariam todas as threads do Tomcat (200 por padrão) e as conexões do pool (10), e aí **todas** as rotas seriam afetadas (falha em cascata).
- **Melhorias:**
  - O catálogo muda raramente: usar cache (`@Cacheable` com Caffeine), o que tira o banco do caminho dessa rota.
  - Timeout de consulta e de transação (`@Transactional(timeout = ...)`), devolvendo `503` em vez de prender a thread.
  - *Bulkhead* (limite de concorrência por rota) para que uma rota lenta não esgote as threads das demais.

---

## Como executar

```powershell
.\mvnw.cmd test "-Dtest=FaultInjectionTest"
```

## Evidências

| Evidência | Arquivo |
|---|---|
| Linhas `[FI-xx]` com cada resposta observada | [evidencias/fault-injection/fault-injection-console.log](evidencias/fault-injection/fault-injection-console.log) |
| Relatório JUnit (Surefire XML) | [evidencias/fault-injection/](evidencias/fault-injection/) |
| Saída completa do Maven, incluindo os logs `ERROR` do `GlobalExceptionHandler` | [evidencias/execucao-mvn-test.log](evidencias/execucao-mvn-test.log) |

```
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in Fault Injection - AgendaFácil
```

## Aprendizados

- **Provocar a exceção é a parte fácil; o valor está nas verificações depois dela.** Cada teste confere o estado pela API e pelo banco e repete a operação sem a falha.
- O tratamento global de erros mostrou seu valor: a primeira versão do FI-04 usava `callRealMethod()`, que não funciona em spies de interfaces do Spring Data. O erro do Mockito virou `500 INTERNAL_ERROR` com mensagem genérica, sem vazar detalhes. Mesmo um erro imprevisto ficou contido.
- Transações bem delimitadas resolveram a consistência dos três cenários de escrita sem código extra de compensação.
