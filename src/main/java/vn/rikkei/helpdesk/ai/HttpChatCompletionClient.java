package vn.rikkei.helpdesk.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.helpdesk.common.BusinessException;

@Component
public class HttpChatCompletionClient implements ChatCompletionClient {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String endpoint;
    private final String apiKey;
    private final String model;
    private final Duration timeout;

    public HttpChatCompletionClient(ObjectMapper objectMapper,
                                    @Value("${llm.base-url}") String baseUrl,
                                    @Value("${llm.api-key}") String apiKey,
                                    @Value("${llm.model}") String model,
                                    @Value("${llm.timeout-seconds}") long timeoutSeconds) {
        this.objectMapper = objectMapper;
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
        this.endpoint = baseUrl.replaceAll("/+$", "") + "/chat/completions";
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public String complete(String systemMessage, String userMessage) {
        try {
            Request payload = new Request(model,
                    List.of(new Message("system", systemMessage), new Message("user", userMessage)),
                    new ResponseFormat("json_object"));
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = send(request);
            if (response.statusCode() == 429) {
                Duration delay = response.headers().firstValue("Retry-After")
                        .map(this::retryDelay).orElse(Duration.ofMillis(250));
                if (delay.compareTo(timeout) > 0 || delay.compareTo(Duration.ofSeconds(2)) > 0) {
                    throw unavailable("Dịch vụ AI tạm thời không khả dụng");
                }
                Thread.sleep(delay.toMillis());
                response = send(request);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw unavailable("Dịch vụ AI tạm thời không khả dụng");
            }
            Response parsed = objectMapper.readValue(response.body(), Response.class);
            if (parsed == null || parsed.choices() == null || parsed.choices().isEmpty()
                    || parsed.choices().get(0) == null
                    || parsed.choices().get(0).message() == null
                    || parsed.choices().get(0).message().content() == null) {
                throw unavailable("Dịch vụ AI trả về phản hồi không đầy đủ");
            }
            return parsed.choices().get(0).message().content();
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable("Dịch vụ AI tạm thời không khả dụng");
        } catch (IOException | ExecutionException | TimeoutException ex) {
            throw unavailable("Dịch vụ AI tạm thời không khả dụng");
        } catch (RuntimeException ex) {
            throw unavailable("Dịch vụ AI tạm thời không khả dụng");
        }
    }

    private HttpResponse<String> send(HttpRequest request)
            throws InterruptedException, ExecutionException, TimeoutException {
        var pending = httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            return pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException | TimeoutException ex) {
            pending.cancel(true);
            throw ex;
        }
    }

    private Duration retryDelay(String value) {
        try {
            return Duration.ofSeconds(Math.max(0, Long.parseLong(value.trim())));
        } catch (NumberFormatException ignored) {
            try {
                Duration delay = Duration.between(ZonedDateTime.now(),
                        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME));
                return delay.isNegative() ? Duration.ZERO : delay;
            } catch (DateTimeParseException ex) {
                return Duration.ofMillis(250);
            }
        }
    }

    private BusinessException unavailable(String message) {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", message);
    }
}
