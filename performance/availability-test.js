import http from 'k6/http';
import { check } from 'k6';
import { Trend } from 'k6/metrics';
import { textSummary } from 'https://jslib.k6.io/k6-summary/0.0.2/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const VUS = parseInt(__ENV.VUS || '10', 10);
const DURATION = __ENV.DURATION || '1m';
const EXPERIMENT = __ENV.EXPERIMENT || `vus-${VUS}`;
const SERVICE_NAME = 'Corte de cabelo';

const availabilityDuration = new Trend('availability_duration', true);

export const options = {
  scenarios: {
    availability: {
      executor: 'constant-vus',
      vus: VUS,
      duration: DURATION,
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  thresholds: {
    'http_req_failed{endpoint:availability}': ['rate<0.01'],
    'http_req_duration{endpoint:availability}': ['p(95)<500'],
  },
};

function targetDate() {
  const d = new Date();
  d.setDate(d.getDate() + 7);
  return d.toISOString().slice(0, 10);
}

export function setup() {
  const services = http.get(`${BASE_URL}/services`).json();
  const service = services.find((s) => s.name === SERVICE_NAME);
  const date = targetDate();
  const hours = ['08:00', '09:30', '11:00', '13:00', '14:30', '16:00', '17:00'];
  hours.forEach((h, i) => {
    http.post(
      `${BASE_URL}/appointments`,
      JSON.stringify({
        customerName: `Cliente Carga ${i + 1}`,
        customerContact: `carga${i + 1}@agendafacil.test`,
        serviceId: service.id,
        startTime: `${date}T${h}:00`,
      }),
      {
        headers: { 'Content-Type': 'application/json' },
        tags: { endpoint: 'setup' },
        responseCallback: http.expectedStatuses(201, 409),
      },
    );
  });
  return { serviceId: service.id, date };
}

export default function (data) {
  const res = http.get(
    `${BASE_URL}/appointments/availability?serviceId=${data.serviceId}&date=${data.date}`,
    { tags: { endpoint: 'availability' } },
  );
  availabilityDuration.add(res.timings.duration);
  check(res, {
    'status 200': (r) => r.status === 200,
    'grade com 20 horários': (r) => r.status === 200 && r.json('slots').length === 20,
    'horários ocupados refletidos': (r) => r.status === 200 && r.json('availableSlots') === 13,
  });
}

function metric(data, name, stat) {
  const m = data.metrics[name];
  return m && m.values[stat] !== undefined ? m.values[stat] : NaN;
}

export function handleSummary(data) {
  const summary = {
    experiment: EXPERIMENT,
    endpoint: 'GET /appointments/availability',
    vus: VUS,
    duration: DURATION,
    requests: metric(data, 'iterations', 'count'),
    rps: metric(data, 'iterations', 'rate'),
    avg_ms: metric(data, 'availability_duration', 'avg'),
    med_ms: metric(data, 'availability_duration', 'med'),
    p90_ms: metric(data, 'availability_duration', 'p(90)'),
    p95_ms: metric(data, 'availability_duration', 'p(95)'),
    p99_ms: metric(data, 'availability_duration', 'p(99)'),
    max_ms: metric(data, 'availability_duration', 'max'),
    error_rate: metric(data, 'http_req_failed{endpoint:availability}', 'rate'),
    failed_requests: metric(data, 'http_req_failed{endpoint:availability}', 'passes'),
    checks_rate: metric(data, 'checks', 'rate'),
  };
  const fmt = (v) => (Number.isFinite(v) ? v.toFixed(2) : 'n/a');
  const text = [
    `Experimento ${EXPERIMENT} - ${summary.endpoint}`,
    `Usuários virtuais: ${VUS} | Duração: ${DURATION}`,
    `Requisições: ${summary.requests}`,
    `RPS: ${fmt(summary.rps)}`,
    `Tempo médio: ${fmt(summary.avg_ms)} ms`,
    `Mediana: ${fmt(summary.med_ms)} ms`,
    `p90: ${fmt(summary.p90_ms)} ms`,
    `p95: ${fmt(summary.p95_ms)} ms`,
    `p99: ${fmt(summary.p99_ms)} ms`,
    `Máximo: ${fmt(summary.max_ms)} ms`,
    `Taxa de erros: ${fmt(summary.error_rate * 100)} %`,
    `Checks aprovados: ${fmt(summary.checks_rate * 100)} %`,
    '',
  ].join('\n');
  return {
    stdout: `${textSummary(data, { indent: ' ', enableColors: false })}\n\n${text}`,
    [`results/${EXPERIMENT}-summary.json`]: JSON.stringify(summary, null, 2),
    [`results/${EXPERIMENT}-k6-full.json`]: JSON.stringify(data, null, 2),
    [`results/${EXPERIMENT}-summary.txt`]: text,
  };
}
