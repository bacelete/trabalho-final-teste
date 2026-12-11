package br.com.agendafacil.support;

import com.jayway.jsonpath.JsonPath;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class ApiClient {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String baseUrl;

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public ApiResponse get(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET());
    }

    public ApiResponse post(String path, String json) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    public ApiResponse patch(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .method("PATCH", HttpRequest.BodyPublishers.noBody()));
    }

    public ApiResponse createAppointment(String name, String contact, Long serviceId, LocalDateTime start) {
        String json = "{"
                + "\"customerName\":" + quote(name) + ","
                + "\"customerContact\":" + quote(contact) + ","
                + "\"serviceId\":" + serviceId + ","
                + "\"startTime\":\"" + ISO.format(start) + "\""
                + "}";
        return post("/appointments", json);
    }

    public Long serviceIdByName(String name) {
        List<Map<String, Object>> services = get("/services").json("$[?(@.name == '" + name + "')]");
        if (services.isEmpty()) {
            throw new IllegalStateException("Serviço não cadastrado: " + name);
        }
        return ((Number) services.get(0).get("id")).longValue();
    }

    public boolean isSlotAvailable(Long serviceId, LocalDateTime start) {
        ApiResponse response = get("/appointments/availability?serviceId=" + serviceId + "&date=" + start.toLocalDate());
        List<Boolean> match = response.json("$.slots[?(@.start == '" + ISO.format(start) + "')].available");
        if (match.isEmpty()) {
            throw new IllegalStateException("Horário fora da grade de atendimento: " + start);
        }
        return match.get(0);
    }

    public int countAppointments(String status) {
        List<Object> items = get("/appointments?status=" + status).json("$");
        return items.size();
    }

    private ApiResponse send(HttpRequest.Builder builder) {
        try {
            long begin = System.nanoTime();
            HttpResponse<String> response = http.send(builder.timeout(Duration.ofSeconds(30)).build(),
                    HttpResponse.BodyHandlers.ofString());
            long elapsedMs = (System.nanoTime() - begin) / 1_000_000;
            return new ApiResponse(response.statusCode(), response.body(), elapsedMs,
                    response.headers().firstValue("Retry-After").orElse(null));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String quote(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    public record ApiResponse(int status, String body, long elapsedMs, String retryAfter) {

        public <T> T json(String path) {
            return JsonPath.read(body, path);
        }
    }
}
