# language: pt
@RF01
Funcionalidade: Consultar serviços disponíveis
  Como cliente do AgendaFácil
  Quero consultar os serviços oferecidos
  Para escolher o que desejo agendar

  Cenário: Listar o catálogo de serviços com nome, descrição, preço e duração
    Quando o cliente consulta os serviços disponíveis
    Então o sistema deve responder com o status 200
    E a lista deve conter os serviços:
      | nome            | preço  | duração (min) |
      | Barba           | 35.00  | 30            |
      | Coloração       | 120.00 | 90            |
      | Corte de cabelo | 45.00  | 30            |
      | Corte e barba   | 70.00  | 60            |
