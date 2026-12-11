# Desafio 1 — BDD: especificação e automação de cenários

## Abordagem

- Cenários escritos em **Gherkin em português** (`# language: pt`) com `Funcionalidade`, `Contexto`, `Cenário`, `Esquema do Cenário`, `Dado`, `Quando`, `Então` e `E`.
- Automação com **Cucumber 8** executado pelo JUnit Platform (`RunCucumberTest`) e integrado ao Spring (`cucumber-spring`).
- Os testes são de **caixa-preta**: a aplicação sobe inteira em porta aleatória (`@SpringBootTest(webEnvironment = RANDOM_PORT)`) e os passos fazem requisições HTTP reais. Assim o cenário valida controller, regras, transações e banco juntos.
- As datas são **relativas** ("daqui a 2 dias às 10:00"), para que os cenários continuem válidos em qualquer dia em que forem executados.
- Antes de cada cenário os agendamentos são apagados (`@Before`), garantindo independência entre cenários.
- As tags permitem filtrar a execução: `@sucesso`, `@falha`, `@regra-de-negocio`, `@RF0x`, `@RN0x`.

| Arquivo | Papel |
|---|---|
| [`src/test/resources/features/consultar_servicos.feature`](../src/test/resources/features/consultar_servicos.feature) | RF01 |
| [`src/test/resources/features/realizar_agendamento.feature`](../src/test/resources/features/realizar_agendamento.feature) | RF02, RF05, RN01–RN04 |
| [`src/test/resources/features/cancelar_agendamento.feature`](../src/test/resources/features/cancelar_agendamento.feature) | RF04, RN05, RN06 |
| [`src/test/java/br/com/agendafacil/bdd/AgendamentoSteps.java`](../src/test/java/br/com/agendafacil/bdd/AgendamentoSteps.java) | Step definitions |
| [`src/test/java/br/com/agendafacil/bdd/CucumberSpringConfiguration.java`](../src/test/java/br/com/agendafacil/bdd/CucumberSpringConfiguration.java) | Sobe o contexto Spring para o Cucumber |
| [`src/test/java/br/com/agendafacil/bdd/RunCucumberTest.java`](../src/test/java/br/com/agendafacil/bdd/RunCucumberTest.java) | Runner e plugins de relatório |
| [`src/test/java/br/com/agendafacil/support/ApiClient.java`](../src/test/java/br/com/agendafacil/support/ApiClient.java) | Cliente HTTP usado pelos passos |

## Cenários implementados

São **11 cenários** (o Esquema do Cenário gera 2 exemplos), cobrindo as três exigências do enunciado:

| # | Cenário | Tipo | Regras |
|---|---|---|---|
| 1 | Listar o catálogo de serviços com nome, descrição, preço e duração | Sucesso | RF01 |
| 2 | Agendamento realizado com sucesso | **Sucesso** | RF02, RF05, RN07 |
| 3 | Impedir agendamento em horário ocupado considerando a duração do serviço | **Regra de negócio** | RN04 |
| 4 | Rejeitar agendamento para data passada | **Falha** | RN03 |
| 5–6 | Rejeitar agendamento sem os dados obrigatórios do cliente (sem nome / sem contato) | Falha | RN01 |
| 7 | Rejeitar agendamento de serviço não cadastrado | Falha | RN02 |
| 8 | Rejeitar agendamento fora do horário de atendimento | Falha | Regra da equipe |
| 9 | Cancelar agendamento ativo libera o horário | Sucesso + **regra de negócio** | RN05, RN06 |
| 10 | Impedir o cancelamento de um agendamento já cancelado | Falha | RN05 |
| 11 | Impedir o cancelamento de um agendamento inexistente | Falha | RN05 |

### Cenários principais

**Cenário 2 — Agendamento realizado com sucesso**

```gherkin
Contexto:
  Dado que o serviço "Corte de cabelo" está cadastrado

Cenário: Agendamento realizado com sucesso
  Dado que o horário de daqui a 2 dias às "10:00" está disponível para o serviço "Corte de cabelo"
  Quando o cliente "Maria Silva" com contato "(31) 99999-0000" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "10:00"
  Então o sistema deve responder com o status 201
  E o agendamento deve estar com o status "CONFIRMED"
  E o horário de daqui a 2 dias às "10:00" não deve estar disponível para o serviço "Corte de cabelo"
```

Além da resposta `201`, o cenário confere o status consultando `GET /appointments/{id}` e confirma pela consulta de disponibilidade (RF05) que o horário passou a ficar ocupado.

**Cenário 3 — Impedir agendamento em horário ocupado (RN04)**

```gherkin
Cenário: Impedir agendamento em horário ocupado considerando a duração do serviço
  Dado que existe um agendamento ativo do serviço "Corte e barba" daqui a 2 dias às "10:00"
  Quando o cliente "João Souza" com contato "joao@email.com" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "10:30"
  Então o sistema deve responder com o status 409
  E o código de erro deve ser "TIME_SLOT_UNAVAILABLE"
  E a mensagem de erro deve ser "O horário solicitado não está disponível"
  E deve existir 1 agendamento ativo
```

O conflito não acontece no mesmo horário de início: "Corte e barba" dura 60 minutos (10:00–11:00), então um pedido às 10:30 se sobrepõe. Isso exercita a parte da regra que considera a duração do serviço.

**Cenário 4 — Rejeitar agendamento para data passada (RN03)**

```gherkin
Cenário: Rejeitar agendamento para data passada
  Quando o cliente "Carlos Lima" com contato "carlos@email.com" solicita o agendamento do serviço "Corte de cabelo" há 1 dia às "10:00"
  Então o sistema deve responder com o status 422
  E o código de erro deve ser "PAST_DATE"
  E nenhum agendamento deve ter sido registrado
```

**Cenário 9 — Cancelar agendamento ativo libera o horário (RN05/RN06)**

```gherkin
Cenário: Cancelar agendamento ativo libera o horário
  Dado que existe um agendamento ativo do serviço "Corte de cabelo" daqui a 3 dias às "14:00"
  E o horário de daqui a 3 dias às "14:00" não deve estar disponível para o serviço "Corte de cabelo"
  Quando o cliente solicita o cancelamento desse agendamento
  Então o sistema deve responder com o status 200
  E o agendamento deve estar com o status "CANCELLED"
  E o horário de daqui a 3 dias às "14:00" deve estar disponível para o serviço "Corte de cabelo"
  E um novo cliente consegue agendar o serviço "Corte de cabelo" daqui a 3 dias às "14:00"
```

O último passo prova a liberação do horário de forma efetiva: outro cliente consegue reservá-lo.

**Cenários 5–6 — Esquema do Cenário para RN01**

```gherkin
Esquema do Cenário: Rejeitar agendamento sem os dados obrigatórios do cliente
  Quando o cliente "<nome>" com contato "<contato>" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "11:00"
  Então o sistema deve responder com o status 400
  E o código de erro deve ser "VALIDATION_ERROR"
  E nenhum agendamento deve ter sido registrado

  Exemplos:
    | nome        | contato         |
    |             | (31) 98888-0000 |
    | Ana Pereira |                 |
```

Os demais cenários estão nos arquivos `.feature`.

## Como executar

```powershell
.\mvnw.cmd test "-Dtest=RunCucumberTest"
```

Relatórios em `target/cucumber-reports/` (`cucumber.html`, `cucumber.json`, `cucumber.xml`).

## Evidências

Execução de 11/12/2026 (`.\mvnw.cmd clean test`):

```
11 scenarios (11 passed)
66 steps (66 passed)
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- in br.com.agendafacil.bdd.RunCucumberTest
```

| Evidência | Arquivo |
|---|---|
| Relatório HTML do Cucumber (abrir no navegador) | [evidencias/bdd/cucumber.html](evidencias/bdd/cucumber.html) |
| Relatório JSON / JUnit XML | [evidencias/bdd/cucumber.json](evidencias/bdd/cucumber.json), [evidencias/bdd/cucumber.xml](evidencias/bdd/cucumber.xml) |
| Saída completa do Maven com cada passo | [evidencias/execucao-mvn-test.log](evidencias/execucao-mvn-test.log) |

## Observações

- Durante a automação, o primeiro cenário falhou porque o passo comparava `2026-12-13T10:00` com `2026-12-13T10:00:00` (formato devolvido pela API). O helper passou a formatar datas sempre com segundos. Foi um ajuste no teste, não na aplicação.
- Testar via HTTP real deixa os cenários mais lentos que testes de unidade (cerca de 2 s para os 11 com o contexto já iniciado), mas dá mais confiança de que o comportamento descrito em linguagem de negócio é o comportamento entregue.
