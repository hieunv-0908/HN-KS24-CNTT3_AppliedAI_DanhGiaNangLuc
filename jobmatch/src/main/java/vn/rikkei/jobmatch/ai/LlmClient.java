package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.rikkei.jobmatch.common.BusinessException;

/** HTTP client gọi API Chat Completions kiểu OpenAI bằng java.net.http. */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);
    private static final int MAX_RETRY_AFTER_SECONDS = 3;
    private static final int DEFAULT_429_WAIT_SECONDS = 1;

    private final LlmProperties props;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public LlmClient(LlmProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        int timeoutSec = Math.max(1, props.getTimeoutSeconds());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSec))
                .build();
    }

    public String chatCompletion(String systemPrompt, String userPrompt) {
        String baseUrl = props.getBaseUrl() == null ? "" : props.getBaseUrl().trim();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (baseUrl.isEmpty()) {
            throw unavailable("Chưa cấu hình địa chỉ dịch vụ AI");
        }

        int timeoutSec = Math.max(1, props.getTimeoutSeconds());
        String payload;
        try {
            Map<String, Object> body = Map.of(
                    "model", props.getModel(),
                    "temperature", 0.2,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", systemPrompt),
                            Map.of("role", "user", "content", userPrompt)));
            payload = objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw unavailable("Không thể tạo yêu cầu gửi dịch vụ AI");
        }

        URI uri;
        try {
            uri = URI.create(baseUrl + "/chat/completions");
        } catch (IllegalArgumentException ex) {
            throw unavailable("Cấu hình địa chỉ dịch vụ AI không hợp lệ");
        }

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(timeoutSec))
                .header("Authorization", "Bearer " + (props.getApiKey() == null ? "" : props.getApiKey()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = sendWithRateLimitRetry(request);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("LLM trả mã HTTP {}", response.statusCode());
            throw unavailable("Dịch vụ AI tạm thời không khả dụng");
        }

        return extractAssistantContent(response.body());
    }

    private HttpResponse<String> sendWithRateLimitRetry(HttpRequest request) {
        HttpResponse<String> response = sendOnce(request);
        if (response.statusCode() == 429) {
            long waitMillis = parseRetryAfterMillis(response);
            if (waitMillis > 0) {
                try {
                    Thread.sleep(waitMillis);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw unavailable("Dịch vụ AI bị gián đoạn");
                }
            }
            response = sendOnce(request);
        }
        return response;
    }

    private HttpResponse<String> sendOnce(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable("Dịch vụ AI bị gián đoạn");
        } catch (IOException ex) {
            log.warn("Lỗi kết nối/quá thời gian khi gọi LLM: {}", ex.getClass().getSimpleName());
            throw unavailable("Dịch vụ AI tạm thời không phản hồi");
        }
    }

    private long parseRetryAfterMillis(HttpResponse<String> response) {
        return response.headers().firstValue("Retry-After")
                .map(String::trim)
                .map(val -> {
                    try {
                        long sec = Long.parseLong(val);
                        if (sec <= 0) {
                            return 0L;
                        }
                        return Math.min(sec, MAX_RETRY_AFTER_SECONDS) * 1000L;
                    } catch (NumberFormatException ex) {
                        return DEFAULT_429_WAIT_SECONDS * 1000L;
                    }
                })
                .orElse(DEFAULT_429_WAIT_SECONDS * 1000L);
    }

    private String extractAssistantContent(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw badOutput();
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw badOutput();
            }
            JsonNode content = choices.get(0).path("message").path("content");
            if (!content.isTextual()) {
                throw badOutput();
            }
            return content.asText();
        } catch (JsonProcessingException ex) {
            throw badOutput();
        }
    }

    private BusinessException unavailable(String message) {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", message);
    }

    private BusinessException badOutput() {
        return new BusinessException(HttpStatus.BAD_GATEWAY, "AI_BAD_OUTPUT", "AI trả kết quả không hợp lệ");
    }
}
