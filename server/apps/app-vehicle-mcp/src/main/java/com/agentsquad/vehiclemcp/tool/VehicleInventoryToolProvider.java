package com.agentsquad.vehiclemcp.tool;

import com.agentsquad.vehiclemcp.client.VehicleGatewayClient;
import com.agentsquad.vehiclemcp.config.VehicleMcpProperties;
import com.agentsquad.vehiclemcp.support.VehicleInventoryFormatter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 库存车辆领域 MCP 工具提供者
 * <p>
 * 封装库存车辆分页查询（POST /vehicle-inventory/list）与详情查询（GET /vehicle-inventory/detail）。
 */
@Slf4j
@Component
public class VehicleInventoryToolProvider implements VehicleMcpToolProvider {

    private static final String LIST_PATH = "/vehicle-inventory/list";
    private static final String DETAIL_PATH = "/vehicle-inventory/detail";

    private static final String LIST_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "currentPage": {
                  "type": "integer",
                  "description": "页码，从 1 开始，默认 1"
                },
                "pageLength": {
                  "type": "integer",
                  "description": "每页条数，默认 10，最大受服务配置限制（默认 20）"
                },
                "vin": {
                  "type": "string",
                  "description": "车架号（VIN）"
                },
                "plateNo": {
                  "type": "string",
                  "description": "车牌号"
                },
                "brandName": {
                  "type": "string",
                  "description": "车辆品牌名称"
                },
                "assetStatus": {
                  "type": "integer",
                  "description": "资产状态：10-待租售，20-已租，30-已售"
                },
                "centrpurBatchNo": {
                  "type": "string",
                  "description": "集采批次号"
                },
                "custName": {
                  "type": "string",
                  "description": "订单客户姓名（包含匹配）"
                },
                "custPhone": {
                  "type": "string",
                  "description": "订单客户手机号（精确匹配）"
                },
                "stockInTimeStart": {
                  "type": "string",
                  "description": "入库起始时间，格式 yyyy-MM-dd HH:mm:ss"
                },
                "stockInTimeEnd": {
                  "type": "string",
                  "description": "入库截止时间，格式 yyyy-MM-dd HH:mm:ss"
                }
              },
              "additionalProperties": false
            }
            """;

    private static final String DETAIL_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "id": {
                  "type": "string",
                  "description": "库存车辆主键 ID（可从 vehicle_inventory_list 返回的 id 字段获取）"
                }
              },
              "required": ["id"],
              "additionalProperties": false
            }
            """;

    @Resource
    private VehicleGatewayClient vehicleGatewayClient;

    @Resource
    private VehicleMcpProperties vehicleMcpProperties;

    @Resource
    private ObjectMapper objectMapper;

    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> toolSpecifications(McpJsonMapper mcpJsonMapper) {
        McpSchema.ToolAnnotations readOnlyAnnotations = new McpSchema.ToolAnnotations(
                null, true, false, true, false, false);

        McpSchema.Tool listTool = McpSchema.Tool.builder()
                .name("vehicle_inventory_list")
                .title("库存车辆分页查询")
                .description("按车架号、车牌号、品牌、资产状态（10待租售/20已租/30已售）、集采批次号、客户信息或入库时间范围分页查询车辆管理平台的库存车辆列表。")
                .inputSchema(mcpJsonMapper, LIST_SCHEMA)
                .annotations(readOnlyAnnotations)
                .build();

        McpSchema.Tool detailTool = McpSchema.Tool.builder()
                .name("vehicle_inventory_detail")
                .title("库存车辆详情查询")
                .description("根据库存车辆主键 id 查询单车完整库存档案，包括车辆信息、订单客户关系、挂靠资料与交付资料。")
                .inputSchema(mcpJsonMapper, DETAIL_SCHEMA)
                .annotations(readOnlyAnnotations)
                .build();

        return List.of(
                McpStatelessServerFeatures.SyncToolSpecification.builder()
                        .tool(listTool)
                        .callHandler((context, request) -> handleList(request.arguments()))
                        .build(),
                McpStatelessServerFeatures.SyncToolSpecification.builder()
                        .tool(detailTool)
                        .callHandler((context, request) -> handleDetail(request.arguments()))
                        .build()
        );
    }

    /**
     * 执行库存车辆分页查询
     */
    public McpSchema.CallToolResult handleList(Map<String, Object> arguments) {
        Map<String, Object> safeArgs = arguments == null ? Map.of() : arguments;
        try {
            int maxPageSize = Math.max(1, vehicleMcpProperties.getMaxPageSize());
            int currentPage = Math.max(1, parseIntArg(safeArgs.get("currentPage"), 1));
            int rawPageLength = parseIntArg(safeArgs.get("pageLength"), 10);
            int pageLength = Math.min(Math.max(1, rawPageLength), maxPageSize);

            Map<String, Object> filterModel = new LinkedHashMap<>();
            putIfNotBlank(filterModel, "vin", safeArgs.get("vin"));
            putIfNotBlank(filterModel, "plateNo", safeArgs.get("plateNo"));
            putIfNotBlank(filterModel, "brandName", safeArgs.get("brandName"));
            putIfValidInt(filterModel, "assetStatus", safeArgs.get("assetStatus"));
            putIfNotBlank(filterModel, "centrpurBatchNo", safeArgs.get("centrpurBatchNo"));
            putIfNotBlank(filterModel, "custName", safeArgs.get("custName"));
            putIfNotBlank(filterModel, "custPhone", safeArgs.get("custPhone"));
            putIfNotBlank(filterModel, "stockInTimeStart", safeArgs.get("stockInTimeStart"));
            putIfNotBlank(filterModel, "stockInTimeEnd", safeArgs.get("stockInTimeEnd"));

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("currentPage", currentPage);
            payload.put("pageLength", pageLength);
            payload.put("countTotal", true);
            payload.put("filterModel", filterModel);

            JsonNode root = vehicleGatewayClient.postPlatform(LIST_PATH, payload);
            Map<String, Object> formatted = VehicleInventoryFormatter.formatListResponse(root, currentPage, pageLength);
            String json = VehicleInventoryFormatter.truncateIfNeeded(objectMapper.writeValueAsString(formatted));
            return McpSchema.CallToolResult.builder()
                    .addTextContent(json)
                    .isError(false)
                    .build();
        } catch (Exception exception) {
            log.warn("库存车辆分页查询工具执行失败，msg={}", exception.getMessage());
            return errorResult("库存车辆分页查询失败：" + safeMessage(exception));
        }
    }

    /**
     * 执行库存车辆详情查询
     */
    public McpSchema.CallToolResult handleDetail(Map<String, Object> arguments) {
        Map<String, Object> safeArgs = arguments == null ? Map.of() : arguments;
        try {
            Object rawId = safeArgs.get("id");
            String id = rawId == null ? "" : String.valueOf(rawId).trim();
            if (id.isBlank()) {
                return errorResult("参数 id 不能为空");
            }
            String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8);
            JsonNode root = vehicleGatewayClient.getPlatform(DETAIL_PATH + "?id=" + encodedId);
            Map<String, Object> formatted = VehicleInventoryFormatter.formatDetailResponse(root);
            String json = VehicleInventoryFormatter.truncateIfNeeded(objectMapper.writeValueAsString(formatted));
            return McpSchema.CallToolResult.builder()
                    .addTextContent(json)
                    .isError(false)
                    .build();
        } catch (Exception exception) {
            log.warn("库存车辆详情查询工具执行失败，msg={}", exception.getMessage());
            return errorResult("库存车辆详情查询失败：" + safeMessage(exception));
        }
    }

    private McpSchema.CallToolResult errorResult(String message) {
        return McpSchema.CallToolResult.builder()
                .addTextContent(message)
                .isError(true)
                .build();
    }

    private void putIfNotBlank(Map<String, Object> target, String key, Object raw) {
        if (raw == null) {
            return;
        }
        String text = String.valueOf(raw).trim();
        if (!text.isBlank()) {
            target.put(key, text);
        }
    }

    private void putIfValidInt(Map<String, Object> target, String key, Object raw) {
        if (raw == null) {
            return;
        }
        if (raw instanceof Number number) {
            target.put(key, number.intValue());
            return;
        }
        String text = String.valueOf(raw).trim();
        if (!text.isBlank()) {
            target.put(key, Integer.parseInt(text));
        }
    }

    private int parseIntArg(Object raw, int defaultValue) {
        if (raw == null) {
            return defaultValue;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        String text = String.valueOf(raw).trim();
        return text.isBlank() ? defaultValue : Integer.parseInt(text);
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return (message == null || message.isBlank()) ? exception.getClass().getSimpleName() : message;
    }
}
