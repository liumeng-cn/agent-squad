package com.agentsquad.vehiclemcp.client;

import com.agentsquad.vehiclemcp.config.VehicleMcpProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 车辆管理平台统一网关 HTTP 客户端
 * <p>
 * 封装固定令牌鉴权、超时控制与统一 ApiResult 响应解包，供各业务域 MCP 工具复用。
 */
@Slf4j
@Component
public class VehicleGatewayClient {

    @Resource
    private VehicleMcpProperties vehicleMcpProperties;

    @Resource
    private ObjectMapper objectMapper;

    private volatile HttpClient sharedHttpClient;

    /**
     * 调用平台编排层 POST 接口并返回完整 ApiResult JSON 节点
     */
    public JsonNode postPlatform(String path, Object body) {
        String url = buildPlatformUrl(path);
        String token = requireToken();
        try {
            String requestBody = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("Authorization", token)
                    .header("systype", sysType())
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();
            return sendAndCheck(request, "POST", path);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("序列化或调用车辆平台接口失败：" + describeError(exception), exception);
        }
    }

    /**
     * 调用平台编排层 GET 接口并返回完整 ApiResult JSON 节点
     */
    public JsonNode getPlatform(String pathWithQuery) {
        String url = buildPlatformUrl(pathWithQuery);
        String token = requireToken();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMs()))
                .header("Accept", "application/json")
                .header("Authorization", token)
                .header("systype", sysType())
                .GET()
                .build();
        return sendAndCheck(request, "GET", pathWithQuery);
    }

    private JsonNode sendAndCheck(HttpRequest request, String method, String path) {
        long startNanos = System.nanoTime();
        try {
            HttpResponse<String> response = httpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            int status = response.statusCode();
            String rawBody = response.body() == null ? "" : response.body();
            log.info("车辆平台接口调用完成，method={}，path={}，status={}，耗时={}ms", method, path, status, elapsedMs);
            if (status == 401 || status == 403) {
                throw new IllegalStateException("车辆平台鉴权失败（HTTP " + status + "），请检查或更新 VEHICLE_MCP_TOKEN");
            }
            if (status < 200 || status >= 300) {
                throw new IllegalStateException("车辆平台接口返回异常 HTTP " + status + "：" + truncate(rawBody, 300));
            }
            JsonNode root = objectMapper.readTree(rawBody);
            if (root.has("succeed") && !root.path("succeed").asBoolean(false)) {
                String code = root.path("code").asText("");
                String message = root.path("message").asText("业务调用失败");
                throw new IllegalStateException("车辆平台业务返回失败（" + code + "）：" + message);
            }
            return root;
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new IllegalStateException("车辆平台接口网络异常：" + describeError(exception), exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("车辆平台接口调用被中断", exception);
        }
    }

    private String buildPlatformUrl(String path) {
        String base = trimTrailingSlash(vehicleMcpProperties.getBaseUrl());
        String prefix = normalizePrefix(vehicleMcpProperties.getPlatformPrefix());
        String suffix = path.startsWith("/") ? path : "/" + path;
        return base + prefix + suffix;
    }

    private String requireToken() {
        String raw = vehicleMcpProperties.getToken();
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("尚未配置车辆平台访问令牌（请设置环境变量 VEHICLE_MCP_TOKEN 或配置 vehicle.mcp.token）");
        }
        return raw.trim();
    }

    private String sysType() {
        String raw = vehicleMcpProperties.getSysType();
        return (raw == null || raw.isBlank()) ? "31" : raw.trim();
    }

    private int timeoutMs() {
        return Math.max(1000, vehicleMcpProperties.getTimeoutMs());
    }

    private HttpClient httpClient() {
        HttpClient current = sharedHttpClient;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (sharedHttpClient == null) {
                sharedHttpClient = HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .proxy(HttpClient.Builder.NO_PROXY)
                        .connectTimeout(Duration.ofMillis(timeoutMs()))
                        .build();
            }
            return sharedHttpClient;
        }
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "https://4pltest.10000da.vip/gateway";
        }
        String trimmed = value.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private String normalizePrefix(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        if (!trimmed.startsWith("/")) {
            trimmed = "/" + trimmed;
        }
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }

    private String describeError(Exception exception) {
        String message = exception.getMessage();
        return (message == null || message.isBlank()) ? exception.getClass().getSimpleName() : message;
    }
}
