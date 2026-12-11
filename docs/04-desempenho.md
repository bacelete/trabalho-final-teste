# Desafio 3 — Teste de Desempenho

## Endpoint escolhido

**`GET /appointments/availability?serviceId={id}&date={data}`** (RF05)

É a rota mais "quente" de um sistema de agendamento: o cliente consulta a grade várias vezes antes de reservar. Ela também faz trabalho real a cada chamada: busca o serviço, consulta os agendamentos ativos do dia no banco, monta a grade de 20 horários (08:00–18:00, a cada 30 min) e calcula a disponibilidade de cada um. `GET /services` seria trivial demais e `POST /appointments` mudaria o estado entre as requisições, o que tornaria A e B incomparáveis.

## Ferramenta e scripts

- **k6** (imagem `grafana/k6`), executado em container.
- [`performance/availability-test.js`](../performance/availability-test.js): script do teste.
  - `setup()`: cria 7 agendamentos para o dia testado (hoje + 7 dias), para que a grade tenha horários ocupados e a verificação de conflito trabalhe.
  - Cenário `constant-vus`: N usuários virtuais em laço **sem tempo de espera** entre requisições (modelo fechado: cada VU só envia a próxima depois de receber a resposta).
  - `check`s de corretude em toda resposta: status 200, grade com 20 horários e **13 horários livres** (prova de que os 7 ocupados foram considerados).
  - `thresholds`: taxa de erro < 1% e p95 < 500 ms.
  - `handleSummary`: grava métricas em JSON e texto em `performance/results/`.
- [`performance/run-experiment.ps1`](../performance/run-experiment.ps1): executa um experimento de ponta a ponta para garantir condições equivalentes:
  1. `docker compose down -v` e `up`: API **reiniciada com banco limpo**;
  2. aquecimento da JVM (15 s, 5 VUs, descartado);
  3. experimento (A = 10 VUs, B = 30 VUs, 1 minuto);
  4. amostragem de CPU/memória do container a cada ~6 s e leitura do `cpu.stat` do cgroup (throttling) antes e depois.

### Condições equivalentes

| Item | Valor (igual em A e B) |
|---|---|
| Endpoint e parâmetros | `GET /appointments/availability?serviceId=1&date=<hoje+7>` |
| Dados | Banco limpo + 4 serviços + 7 agendamentos no dia |
| API | Container `agendafacil:1.0.0`, **limite de 2 CPUs e 1 GiB** (`docker-compose.yml`) |
| JVM | Java 21 (Temurin JRE), `-XX:MaxRAMPercentage=75`, aquecida por 15 s |
| Rede | k6 e API na mesma rede Docker (`http://api:8080`) |
| Duração | 1 minuto |
| Máquina | Notebook Intel Core Ultra 5 125U (14 threads, 15 GB RAM), Windows 11, Docker Desktop (VM com 14 vCPUs) |

### Como reproduzir

```powershell
.\mvnw.cmd package -DskipTests
.\performance\run-experiment.ps1 -Experiment A
.\performance\run-experiment.ps1 -Experiment B
```

## Resultados

| Métrica | **A — 10 VUs** | **B — 30 VUs** | Variação |
|---|---:|---:|---:|
| Requisições em 1 min | 139.680 | 91.718 | −34,3% |
| **RPS (req/s)** | **2.324,4** | **1.527,1** | **−34,3%** |
| **Tempo médio** | **4,11 ms** | **19,31 ms** | **×4,7** |
| Mediana (p50) | 1,22 ms | 4,69 ms | ×3,9 |
| p90 | 3,32 ms | 79,77 ms | ×24 |
| **p95** | **6,07 ms** | **84,89 ms** | **×14** |
| p99 | 72,38 ms | 93,34 ms | ×1,3 |
| Máximo | 88,46 ms | 191,03 ms | ×2,2 |
| **Taxa de erros** | **0,00%** (0) | **0,00%** (0) | = |
| Checks de corretude | 100% | 100% | = |

Uso de recursos da API (coletado pelo script):

| Recurso | A — 10 VUs | B — 30 VUs |
|---|---:|---:|
| CPU durante o teste | ~200% (2 núcleos, o limite) | ~200% (2 núcleos, o limite) |
| Memória | 306–314 MiB de 1 GiB | 298–311 MiB de 1 GiB |
| Threads da JVM | 35–38 | 57–59 |
| CPU consumida | 120,1 s | 120,4 s |
| **CPU por requisição** | **0,86 ms** | **1,31 ms (+53%)** |
| Períodos de 100 ms com throttling | 594 de 689 (86%) | 600 de 684 (88%) |
| **Tempo total em throttling** | **143,1 s** | **307,0 s (×2,1)** |

Sanidade dos números (Lei de Little, concorrência = vazão × tempo de resposta): A: 2.324 × 0,00428 s ≈ 9,9 VUs; B: 1.527 × 0,0196 s ≈ 29,9 VUs. Os valores fecham com 10 e 30 VUs, então as medições são coerentes.

## Comparação e análise

### 1. A aplicação já estava no limite de CPU com 10 usuários

Nos dois experimentos o container usou ~200% de CPU, exatamente o limite de 2 núcleos. Como o teste não tem tempo de espera, 10 VUs já bastam para saturar a CPU disponível. A partir daí, mais usuários **não geram mais vazão**: só aumentam a fila.

### 2. Com 30 usuários a vazão caiu em vez de estabilizar

O esperado num sistema saturado seria o RPS ficar estável e a latência crescer proporcionalmente (×3). Aconteceu algo pior: o RPS **caiu 34%** e cada requisição passou a custar **53% mais CPU** (0,86 → 1,31 ms). Causas:

- **Mais threads disputando 2 núcleos.** Com 30 requisições simultâneas, o Tomcat usou ~58 threads contra ~36. Há mais trocas de contexto e mais pressão no cache da CPU.
- **Disputa pelo pool de conexões.** O HikariCP tem 10 conexões. Com 30 requisições simultâneas, até 20 ficam esperando conexão, o que adiciona sincronização e espera.
- **Banco embarcado.** O H2 roda dentro da mesma JVM, então o trabalho do banco também disputa os 2 núcleos da API.
- **Mais coleta de lixo concorrente.** Mais requisições em andamento geram mais objetos vivos ao mesmo tempo.

### 3. O p95 explodiu por causa do throttling de CPU

A distribuição de B é **bimodal**: a mediana é 4,7 ms, mas o p90 já é 80 ms. Esse salto vem do mecanismo de cota de CPU do Linux (CFS). O container tem direito a 200 ms de CPU a cada período de 100 ms. Quando gasta a cota antes do fim do período, **todas as threads são pausadas** até o próximo. Uma requisição que está em andamento nesse momento espera dezenas de milissegundos.

- Em **A**, poucas requisições caem nessa pausa: só o p99 (72 ms) é afetado, e o p95 fica em 6 ms.
- Em **B**, o tempo total em throttling **dobrou** (143 s → 307 s) e mais de 10% das requisições caem na pausa, o que leva p90 e p95 para ~80–85 ms.

### 4. Taxa de erros: nenhuma

Nenhuma requisição falhou e 100% das respostas tinham a grade correta (20 horários, 13 livres) nos dois experimentos. A degradação foi **só de latência e vazão**, não de corretude. Os *thresholds* (erro < 1% e p95 < 500 ms) foram atendidos nos dois casos.

### 5. A aplicação apresentou limitações?

Sim, mas não falhas:

- **Limitação de capacidade:** com 2 núcleos, o teto é ~2.300 req/s para esta rota, atingido já com 10 usuários sem pausa.
- **Escalabilidade negativa acima da saturação:** triplicar os usuários reduziu a vazão. A aplicação não tem nenhum controle de admissão e aceita toda requisição, mesmo quando isso piora o desempenho de todas.
- **Latência de cauda sensível à carga:** o p95 piorou 14×, enquanto a média piorou 4,7×. Para quem usa o sistema, a experiência dos 5% mais lentos se degrada muito antes da média.

Mesmo assim, 85 ms de p95 continua aceitável para uma consulta de agenda. O sistema degradou de forma previsível e sem erros.

## Propostas de melhoria

| # | Melhoria | Efeito esperado |
|---|---|---|
| 1 | **Cache da disponibilidade** por `(serviço, data)` com Caffeine, invalidado em `POST /appointments` e no cancelamento | A maioria das consultas deixa de ir ao banco e de montar a grade; menos CPU por requisição |
| 2 | **Dimensionar threads e pool à CPU** (`server.tomcat.threads.max` próximo de 2–4× os núcleos; pool Hikari compatível) ou **virtual threads** (`spring.threads.virtual.enabled=true`) | Menos troca de contexto e disputa; vazão estável acima da saturação em vez de cair |
| 3 | **Controle de admissão / rate limiting** (Resilience4j `Bulkhead`/`RateLimiter`), devolvendo 429/503 acima da capacidade | Protege a latência de quem já está sendo atendido |
| 4 | **Mais CPU ou escala horizontal** (várias instâncias atrás de um balanceador) | Aumenta o teto; exige levar a RN04 para o banco (ver [03-fault-injection.md](03-fault-injection.md)) |
| 5 | **Banco externo** (PostgreSQL) em vez de H2 embarcado | Tira o trabalho do banco dos 2 núcleos da API |
| 6 | **Resposta menor**: devolver só os horários livres ou permitir `?onlyAvailable=true` | O payload atual (~1,8 KB por resposta, 4,1 MB/s no experimento A) cai pela metade; menos serialização JSON |
| 7 | **Cabeçalhos de cache HTTP** (`ETag`/`Cache-Control: max-age` curto) | Clientes e proxies reaproveitam respostas recentes |
| 8 | Ajuste de GC (G1 com pausas menores ou ZGC) e revisão do limite de CPU para evitar throttling | Reduz picos de cauda (p99) |

## Limitações do experimento

- k6 e API rodaram **na mesma máquina** (na mesma VM do Docker). O k6 não tinha limite de CPU e havia ~12 vCPUs livres, então ele não foi o gargalo. Mesmo assim, em um cenário ideal o gerador de carga ficaria em outra máquina.
- Notebook com processador de baixo consumo (15 W), sujeito a variações de *turbo* e temperatura. Rodadas repetidas variaram cerca de ±5% no RPS de A (2.324 a 2.503 req/s em execuções anteriores durante a montagem do teste).
- Sem tempo de espera entre requisições: é um teste de estresse dentro dos números de usuários pedidos, mais exigente que o uso real (um usuário humano consulta a grade a cada vários segundos).
- Uma execução por experimento, de 1 minuto, como pedido no enunciado.

### Problema encontrado durante a montagem

Na primeira tentativa, o k6 em container acessava a API no Windows por `host.docker.internal`. Após ~31 s e ~67 mil requisições, a vazão caiu a zero com erros `dial: i/o timeout`, enquanto a API seguia saudável (respondendo em 36 ms e sem erros no log). O gargalo era o encaminhamento de portas do Docker Desktop entre a VM e o Windows, não a aplicação. A solução foi colocar API e k6 na mesma rede Docker (`docker-compose.yml`), o que também deixou as condições mais controladas (limite fixo de CPU e memória). Os resultados dessa tentativa foram descartados.

## Evidências

| Arquivo | Conteúdo |
|---|---|
| [`performance/results/experimento-A-console.txt`](../performance/results/experimento-A-console.txt) | Saída completa do k6 (resumo padrão + métricas) e uso de CPU, experimento A |
| [`performance/results/experimento-B-console.txt`](../performance/results/experimento-B-console.txt) | Idem, experimento B |
| `performance/results/experimento-*-summary.json` / `.txt` | Métricas consolidadas (média, p50, p90, p95, p99, RPS, erros) |
| `performance/results/experimento-*-k6-full.json` | Todas as métricas exportadas pelo k6 |
| `performance/results/experimento-*-docker-stats.txt` | Amostras de CPU, memória e threads do container |
