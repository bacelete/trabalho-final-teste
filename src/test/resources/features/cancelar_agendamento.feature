# language: pt
@RF04
Funcionalidade: Cancelar agendamento
  Como cliente do AgendaFácil
  Quero cancelar um agendamento
  Para liberar o horário quando não puder comparecer

  @sucesso @regra-de-negocio @RN06
  Cenário: Cancelar agendamento ativo libera o horário
    Dado que existe um agendamento ativo do serviço "Corte de cabelo" daqui a 3 dias às "14:00"
    E o horário de daqui a 3 dias às "14:00" não deve estar disponível para o serviço "Corte de cabelo"
    Quando o cliente solicita o cancelamento desse agendamento
    Então o sistema deve responder com o status 200
    E o agendamento deve estar com o status "CANCELLED"
    E o horário de daqui a 3 dias às "14:00" deve estar disponível para o serviço "Corte de cabelo"
    E um novo cliente consegue agendar o serviço "Corte de cabelo" daqui a 3 dias às "14:00"

  @falha @RN05
  Cenário: Impedir o cancelamento de um agendamento já cancelado
    Dado que existe um agendamento cancelado do serviço "Barba" daqui a 3 dias às "09:00"
    Quando o cliente solicita o cancelamento desse agendamento
    Então o sistema deve responder com o status 409
    E o código de erro deve ser "APPOINTMENT_ALREADY_CANCELLED"

  @falha @RN05
  Cenário: Impedir o cancelamento de um agendamento inexistente
    Quando o cliente solicita o cancelamento do agendamento de código 9999
    Então o sistema deve responder com o status 404
    E o código de erro deve ser "NOT_FOUND"
