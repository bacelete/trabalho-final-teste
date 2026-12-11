# Funcionalidades, regras de negócio e decisões

## Contexto

O AgendaFácil atende um estabelecimento com **uma única agenda** (um profissional ou uma cadeira): dois agendamentos ativos não podem se sobrepor, independentemente do serviço. O cliente consulta o catálogo, verifica horários livres, agenda e, se necessário, cancela.

## Requisitos funcionais implementados

Todos os cinco requisitos do catálogo foram implementados, porque cada um é usado em pelo menos um dos desafios.

| RF | Descrição | Endpoint | Usado em |
|---|---|---|---|
| RF01 | Consultar serviços (nome, descrição, preço, duração) | `GET /services` | BDD, Fault Injection (FI-04) |
| RF02 | Realizar agendamento | `POST /appointments` | BDD, Fault Injection (FI-01, FI-02) |
| RF03 | Consultar agendamentos | `GET /appointments`, `GET /appointments/{id}` | BDD, Fault Injection (verificação de consistência) |
| RF04 | Cancelar agendamento | `PATCH /appointments/{id}/cancel` | BDD, Fault Injection (FI-03) |
| RF05 | Verificar disponibilidade de horários | `GET /appointments/availability?serviceId=&date=` | BDD, Fault Injection, Desempenho |

`GET /appointments` aceita o filtro opcional `?status=CONFIRMED|CANCELLED`.

## Regras de negócio

| Regra | Descrição | Como foi implementada | Resposta em caso de violação |
|---|---|---|---|
| RN01 | Todo agendamento deve ter nome e contato do cliente | Bean Validation (`@NotBlank`) no DTO e nova checagem no serviço | `400 VALIDATION_ERROR` |
| RN02 | Somente serviços cadastrados podem ser agendados | Busca do serviço por id antes de qualquer outra validação de agenda | `422 SERVICE_NOT_FOUND` |
| RN03 | Não são permitidos agendamentos em datas passadas | Compara o início com o `Clock` da aplicação | `422 PAST_DATE` |
| RN04 | Não podem existir dois agendamentos ativos sobrepostos, considerando a duração | Consulta de sobreposição `inicio < fimNovo AND fim > inicioNovo` sobre agendamentos `CONFIRMED` | `409 TIME_SLOT_UNAVAILABLE` |
| RN05 | Só agendamentos existentes e não cancelados podem ser cancelados | Busca por id e checagem de status | `404 NOT_FOUND` / `409 APPOINTMENT_ALREADY_CANCELLED` |
| RN06 | O cancelamento libera o horário | Só agendamentos `CONFIRMED` entram na verificação de conflito e na disponibilidade | — |
| RN07 | Só confirmar após concluir todas as validações | O agendamento é criado como `CONFIRMED` apenas depois de RN01–RN04 e do horário de atendimento; qualquer falha interrompe antes do `INSERT` | — |

### Regras e decisões adicionadas pela equipe

| Decisão | Justificativa |
|---|---|
| **Horário de atendimento 08:00–18:00** (configurável em `application.properties`). O serviço inteiro precisa caber nesse intervalo. | Torna a grade de disponibilidade finita e realista. Violação: `422 OUTSIDE_BUSINESS_HOURS`. |
| **Grade de disponibilidade em intervalos de 30 minutos** | Cada horário retornado indica `start`, `end` e `available`. Horários no passado aparecem como indisponíveis. |
| **Status do agendamento: `CONFIRMED` e `CANCELLED`** | O agendamento nasce confirmado (RN07). O cancelamento é lógico (o registro é mantido com `cancelledAt`), preservando o histórico. |
| **Cancelamento usa `PATCH`** | O recurso não é apagado; só o status muda. |
| **Serialização das criações** | Um `ReentrantLock` envolve a transação de "verificar conflito + gravar", evitando que duas requisições simultâneas reservem o mesmo horário. Funciona com uma instância da API; ver melhorias em [03-fault-injection.md](03-fault-injection.md). |
| **Falhas de infraestrutura viram `503 DATABASE_UNAVAILABLE` com `Retry-After: 5`** | O cliente recebe uma mensagem clara, sem stack trace, e sabe que pode tentar de novo. A transação é desfeita, então nenhuma alteração parcial fica gravada. |
| **`Clock` injetável** | Permite controlar "agora" nas regras de data (RN03) e na grade de disponibilidade. |

## Modelo de dados

```
services                         appointments
────────────────────────         ─────────────────────────────────
id               PK              id                PK
name             UNIQUE          customer_name     NOT NULL
description                      customer_contact  NOT NULL
price            DECIMAL(10,2)   service_id        FK → services.id
duration_minutes                 start_time        NOT NULL
                                 end_time          NOT NULL  (start + duração)
                                 status            CONFIRMED | CANCELLED
                                 created_at
                                 cancelled_at
                                 INDEX (status, start_time)
```

Catálogo inicial (criado automaticamente se a tabela estiver vazia):

| Serviço | Preço | Duração |
|---|---|---|
| Barba | R$ 35,00 | 30 min |
| Coloração | R$ 120,00 | 90 min |
| Corte de cabelo | R$ 45,00 | 30 min |
| Corte e barba | R$ 70,00 | 60 min |

## Formato de erro

Todos os erros seguem o mesmo corpo:

```json
{
  "timestamp": "2026-12-11T11:00:46.28-03:00",
  "status": 409,
  "code": "TIME_SLOT_UNAVAILABLE",
  "message": "O horário solicitado não está disponível",
  "path": "/appointments",
  "details": []
}
```

| HTTP | Código | Situação |
|---|---|---|
| 400 | `VALIDATION_ERROR` | Campos obrigatórios ausentes (RN01); `details` lista os campos |
| 400 | `BAD_REQUEST` | JSON malformado, data inválida ou parâmetro ausente |
| 404 | `NOT_FOUND` | Agendamento inexistente |
| 409 | `TIME_SLOT_UNAVAILABLE` | Conflito de horário (RN04) |
| 409 | `APPOINTMENT_ALREADY_CANCELLED` | Cancelar algo já cancelado (RN05) |
| 422 | `SERVICE_NOT_FOUND`, `PAST_DATE`, `OUTSIDE_BUSINESS_HOURS` | RN02, RN03 e horário de atendimento |
| 503 | `DATABASE_UNAVAILABLE` | Falha de acesso a dados (cenários de Fault Injection) |
| 500 | `INTERNAL_ERROR` | Erro inesperado |
