package com.agentsquad.vehiclemcp;

import com.agentsquad.vehiclemcp.client.VehicleGatewayClient;
import com.agentsquad.vehiclemcp.config.VehicleMcpProperties;
import com.agentsquad.vehiclemcp.tool.VehicleInventoryToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 库存车辆 MCP 服务与工具契约测试
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class VehicleInventoryMcpTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @SuppressWarnings("unchecked")
    void shouldBuildPagingPayloadAndTrimListResponse() throws Exception {
        VehicleGatewayClient mockGatewayClient = mock(VehicleGatewayClient.class);
        VehicleMcpProperties properties = new VehicleMcpProperties();
        properties.setMaxPageSize(20);

        VehicleInventoryToolProvider toolProvider = new VehicleInventoryToolProvider();
        ReflectionTestUtils.setField(toolProvider, "vehicleGatewayClient", mockGatewayClient);
        ReflectionTestUtils.setField(toolProvider, "vehicleMcpProperties", properties);
        ReflectionTestUtils.setField(toolProvider, "objectMapper", objectMapper);

        String mockResponse = """
                {
                  "succeed": true,
                  "code": "OK-000",
                  "total": 42,
                  "model": [
                    {
                      "id": "1001",
                      "vin": "LZW12345678900001",
                      "plateNo": "沪A88888",
                      "brandName": "重汽",
                      "assetStatus": 10,
                      "assetStatusName": "待租售",
                      "unusedHeavyField": "should-be-dropped",
                      "customers": [
                        {
                          "orderNo": "ORD-001",
                          "custName": "张三",
                          "internalDebug": "dropped"
                        }
                      ]
                    }
                  ]
                }
                """;
        when(mockGatewayClient.postPlatform(eq("/vehicle-inventory/list"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(objectMapper.readTree(mockResponse));

        Map<String, Object> args = new LinkedHashMap<>();
        args.put("currentPage", 2);
        args.put("pageLength", 50);
        args.put("plateNo", " 沪A88888 ");
        args.put("vin", "   ");
        args.put("assetStatus", 10);

        McpSchema.CallToolResult result = toolProvider.handleList(args);
        assertThat(result.isError()).isFalse();

        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(mockGatewayClient).postPlatform(eq("/vehicle-inventory/list"), payloadCaptor.capture());

        Map<String, Object> payload = payloadCaptor.getValue();
        assertThat(payload.get("currentPage")).isEqualTo(2);
        assertThat(payload.get("pageLength")).isEqualTo(20);
        assertThat(payload.get("countTotal")).isEqualTo(true);

        Map<String, Object> filterModel = (Map<String, Object>) payload.get("filterModel");
        assertThat(filterModel)
                .containsEntry("plateNo", "沪A88888")
                .containsEntry("assetStatus", 10)
                .doesNotContainKey("vin");

        String text = ((McpSchema.TextContent) result.content().get(0)).text();
        JsonNode output = objectMapper.readTree(text);
        assertThat(output.path("total").asInt()).isEqualTo(42);
        assertThat(output.path("items").get(0).path("id").asText()).isEqualTo("1001");
        assertThat(output.path("items").get(0).has("unusedHeavyField")).isFalse();
        assertThat(output.path("items").get(0).path("customers").get(0).path("custName").asText()).isEqualTo("张三");
        assertThat(output.path("items").get(0).path("customers").get(0).has("internalDebug")).isFalse();
    }

    @Test
    void shouldReturnReadableErrorWhenTokenMissing() {
        VehicleMcpProperties properties = new VehicleMcpProperties();
        properties.setToken("");

        VehicleGatewayClient gatewayClient = new VehicleGatewayClient();
        ReflectionTestUtils.setField(gatewayClient, "vehicleMcpProperties", properties);
        ReflectionTestUtils.setField(gatewayClient, "objectMapper", objectMapper);

        VehicleInventoryToolProvider toolProvider = new VehicleInventoryToolProvider();
        ReflectionTestUtils.setField(toolProvider, "vehicleGatewayClient", gatewayClient);
        ReflectionTestUtils.setField(toolProvider, "vehicleMcpProperties", properties);
        ReflectionTestUtils.setField(toolProvider, "objectMapper", objectMapper);

        McpSchema.CallToolResult result = toolProvider.handleDetail(Map.of("id", "1001"));
        assertThat(result.isError()).isTrue();
        String text = ((McpSchema.TextContent) result.content().get(0)).text();
        assertThat(text).contains("VEHICLE_MCP_TOKEN");
    }

    @Test
    void shouldExposeInventoryToolsOverMcpStreamableHttp() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();

        String initRequest = """
                {
                  "jsonrpc": "2.0",
                  "id": 1,
                  "method": "initialize",
                  "params": {
                    "protocolVersion": "2025-03-26",
                    "capabilities": {},
                    "clientInfo": {
                      "name": "test-client",
                      "version": "1.0.0"
                    }
                  }
                }
                """;
        HttpResponse<String> initResponse = sendMcp(httpClient, initRequest);
        assertThat(initResponse.statusCode()).isEqualTo(200);
        JsonNode initJson = parseMcpJson(initResponse.body());
        assertThat(initJson.path("result").path("serverInfo").path("name").asText()).isEqualTo("vehicle-mcp");

        String listToolsRequest = """
                {
                  "jsonrpc": "2.0",
                  "id": 2,
                  "method": "tools/list",
                  "params": {}
                }
                """;
        HttpResponse<String> listResponse = sendMcp(httpClient, listToolsRequest);
        assertThat(listResponse.statusCode()).isEqualTo(200);
        JsonNode listJson = parseMcpJson(listResponse.body());
        JsonNode tools = listJson.path("result").path("tools");
        assertThat(tools).hasSize(2);
        assertThat(tools.toString()).contains("vehicle_inventory_list", "vehicle_inventory_detail");
        for (JsonNode tool : tools) {
            assertThat(tool.path("annotations").path("readOnlyHint").asBoolean()).isTrue();
        }
    }

    private HttpResponse<String> sendMcp(HttpClient httpClient, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private JsonNode parseMcpJson(String body) throws Exception {
        String trimmed = body.trim();
        if (trimmed.startsWith("{")) {
            return objectMapper.readTree(trimmed);
        }
        for (String line : trimmed.split("\n")) {
            if (line.startsWith("data:")) {
                return objectMapper.readTree(line.substring("data:".length()).trim());
            }
        }
        throw new IllegalStateException("无法解析 MCP 响应：" + body);
    }
}
