package com.agentsquad.vehiclemcp.support;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 库存车辆响应裁剪工具
 * <p>
 * 只保留核心业务字段并控制输出体量，避免大 JSON 触发 AgentSquad 工具响应截断。
 */
public final class VehicleInventoryFormatter {

    private static final int MAX_OUTPUT_CHARS = 6000;

    private static final String[] LIST_FIELDS = {
            "id", "vin", "plateNo", "plateColor", "brandName",
            "assetStatus", "assetStatusName", "ownerLv1CompanyName", "ownerLv2CompanyName",
            "centrpurBatchNo", "affilCompanyName", "insuranceStatusName", "stockInTime"
    };

    private static final String[] VEHICLE_DETAIL_FIELDS = {
            "id", "vin", "plateNo", "brandName", "vehTypeName", "vehModelName",
            "fuelTypeName", "assetStatusName", "ownerLv1CompanyName", "ownerLv2CompanyName",
            "centrpurBatchNo", "stockInTime"
    };

    private static final String[] CUSTOMER_FIELDS = {
            "orderNo", "subOrderNo", "custName", "custPhone", "orderTypeName", "statusName"
    };

    private VehicleInventoryFormatter() {
    }

    /**
     * 裁剪库存车辆分页响应
     */
    public static Map<String, Object> formatListResponse(JsonNode root, int currentPage, int pageLength) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", root.path("total").asInt(0));
        result.put("currentPage", currentPage);
        result.put("pageLength", pageLength);

        List<Map<String, Object>> items = new ArrayList<>();
        JsonNode model = root.path("model");
        if (model.isArray()) {
            for (JsonNode row : model) {
                Map<String, Object> item = pickFields(row, LIST_FIELDS);
                JsonNode customers = row.path("customers");
                if (customers.isArray() && !customers.isEmpty()) {
                    item.put("customers", pickArray(customers, CUSTOMER_FIELDS, 5));
                }
                items.add(item);
            }
        }
        result.put("items", items);
        return result;
    }

    /**
     * 裁剪库存车辆详情响应
     */
    public static Map<String, Object> formatDetailResponse(JsonNode root) {
        Map<String, Object> result = new LinkedHashMap<>();
        JsonNode model = root.path("model");
        if (model.isMissingNode() || model.isNull()) {
            result.put("vehicle", Map.of());
            return result;
        }
        JsonNode vehicle = model.path("vehicle");
        if (vehicle.isObject()) {
            result.put("vehicle", pickFields(vehicle, VEHICLE_DETAIL_FIELDS));
        } else {
            result.put("vehicle", pickFields(model, VEHICLE_DETAIL_FIELDS));
        }
        putIfPresent(result, "customerRelations", model.path("customerRelations"));
        putIfPresent(result, "affiliation", model.path("affiliation"));
        putIfPresent(result, "delivery", model.path("delivery"));
        return result;
    }

    /**
     * 截断超长 JSON 文本，确保控制在 LLM 工具安全预算内
     */
    public static String truncateIfNeeded(String json) {
        if (json == null) {
            return "";
        }
        if (json.length() <= MAX_OUTPUT_CHARS) {
            return json;
        }
        return json.substring(0, MAX_OUTPUT_CHARS) + "\n...(内容过长已截断，请缩小筛选条件或减小 pageLength)";
    }

    private static Map<String, Object> pickFields(JsonNode node, String[] fields) {
        Map<String, Object> picked = new LinkedHashMap<>();
        if (node == null || !node.isObject()) {
            return picked;
        }
        for (String field : fields) {
            JsonNode value = node.path(field);
            if (!value.isMissingNode() && !value.isNull()) {
                if (value.isTextual()) {
                    picked.put(field, value.asText());
                } else if (value.isNumber()) {
                    picked.put(field, value.numberValue());
                } else if (value.isBoolean()) {
                    picked.put(field, value.asBoolean());
                } else {
                    picked.put(field, value);
                }
            }
        }
        return picked;
    }

    private static List<Map<String, Object>> pickArray(JsonNode arrayNode, String[] fields, int maxItems) {
        List<Map<String, Object>> list = new ArrayList<>();
        int limit = Math.min(arrayNode.size(), maxItems);
        for (int index = 0; index < limit; index++) {
            JsonNode element = arrayNode.get(index);
            Map<String, Object> item = pickFields(element, fields);
            if (item.isEmpty() && element.isObject()) {
                element.fields().forEachRemaining(entry -> {
                    JsonNode val = entry.getValue();
                    if (!val.isNull() && (val.isValueNode())) {
                        item.put(entry.getKey(), val.isTextual() ? val.asText() : val.toString());
                    }
                });
            }
            list.add(item);
        }
        return list;
    }

    private static void putIfPresent(Map<String, Object> target, String key, JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }
        if (node.isArray() && node.isEmpty()) {
            return;
        }
        if (node.isObject() && node.isEmpty()) {
            return;
        }
        target.put(key, node);
    }
}
