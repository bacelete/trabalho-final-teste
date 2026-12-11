# language: pt
@RF02 @RF05
Funcionalidade: Realizar agendamento
  Como cliente do AgendaFácil
  Quero agendar um serviço informando meus dados, a data e o horário
  Para garantir meu atendimento

  Contexto:
    Dado que o serviço "Corte de cabelo" está cadastrado

  @sucesso
  Cenário: Agendamento realizado com sucesso
    Dado que o horário de daqui a 2 dias às "10:00" está disponível para o serviço "Corte de cabelo"
    Quando o cliente "Maria Silva" com contato "(31) 99999-0000" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "10:00"
    Então o sistema deve responder com o status 201
    E o agendamento deve estar com o status "CONFIRMED"
    E o horário de daqui a 2 dias às "10:00" não deve estar disponível para o serviço "Corte de cabelo"

  @regra-de-negocio @RN04
  Cenário: Impedir agendamento em horário ocupado considerando a duração do serviço
    Dado que existe um agendamento ativo do serviço "Corte e barba" daqui a 2 dias às "10:00"
    Quando o cliente "João Souza" com contato "joao@email.com" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "10:30"
    Então o sistema deve responder com o status 409
    E o código de erro deve ser "TIME_SLOT_UNAVAILABLE"
    E a mensagem de erro deve ser "O horário solicitado não está disponível"
    E deve existir 1 agendamento ativo

  @falha @RN03
  Cenário: Rejeitar agendamento para data passada
    Quando o cliente "Carlos Lima" com contato "carlos@email.com" solicita o agendamento do serviço "Corte de cabelo" há 1 dia às "10:00"
    Então o sistema deve responder com o status 422
    E o código de erro deve ser "PAST_DATE"
    E nenhum agendamento deve ter sido registrado

  @falha @RN01
  Esquema do Cenário: Rejeitar agendamento sem os dados obrigatórios do cliente
    Quando o cliente "<nome>" com contato "<contato>" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "11:00"
    Então o sistema deve responder com o status 400
    E o código de erro deve ser "VALIDATION_ERROR"
    E nenhum agendamento deve ter sido registrado

    Exemplos:
      | nome        | contato         |
      |             | (31) 98888-0000 |
      | Ana Pereira |                 |

  @falha @RN02
  Cenário: Rejeitar agendamento de serviço não cadastrado
    Quando o cliente "Paula Reis" com contato "paula@email.com" solicita o agendamento do serviço de código 9999 daqui a 2 dias às "10:00"
    Então o sistema deve responder com o status 422
    E o código de erro deve ser "SERVICE_NOT_FOUND"
    E nenhum agendamento deve ter sido registrado

  @falha @regra-da-equipe
  Cenário: Rejeitar agendamento fora do horário de atendimento
    Quando o cliente "Rafael Dias" com contato "rafael@email.com" solicita o agendamento do serviço "Corte de cabelo" daqui a 2 dias às "17:45"
    Então o sistema deve responder com o status 422
    E o código de erro deve ser "OUTSIDE_BUSINESS_HOURS"
    E nenhum agendamento deve ter sido registrado
