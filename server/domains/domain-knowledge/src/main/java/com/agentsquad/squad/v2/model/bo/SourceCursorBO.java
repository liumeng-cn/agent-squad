package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 来源任务执行游标
 * <p>
 * 持久化到 sq_knowledge_source_task.cursor_json，支撑分页遍历与超时回收后的断点续跑。
 */
@Data
public class SourceCursorBO {
    private boolean discoverFinished;
    private List<Map<String, Object>> pendingParents = new ArrayList<>();
    private String activeParentNodeToken = "";
    private Long activeParentItemId;
    private int activeParentDepth;
    private String pageToken = "";
    private Set<String> visitedObjectIds = new LinkedHashSet<>();
    private Set<String> processedObjectIds = new LinkedHashSet<>();
    private List<Long> retryItemIds = new ArrayList<>();

    /**
     * 转为 JSONB 存储映射
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("discoverFinished", discoverFinished);
        map.put("pendingParents", new ArrayList<>(pendingParents));
        map.put("activeParentNodeToken", activeParentNodeToken == null ? "" : activeParentNodeToken);
        map.put("activeParentItemId", activeParentItemId);
        map.put("activeParentDepth", activeParentDepth);
        map.put("pageToken", pageToken == null ? "" : pageToken);
        map.put("visitedObjectIds", new ArrayList<>(visitedObjectIds));
        map.put("processedObjectIds", new ArrayList<>(processedObjectIds));
        map.put("retryItemIds", new ArrayList<>(retryItemIds));
        return map;
    }

    /**
     * 从 JSONB 映射恢复游标对象
     */
    @SuppressWarnings("unchecked")
    public static SourceCursorBO fromMap(Map<String, Object> raw) {
        SourceCursorBO cursor = new SourceCursorBO();
        if (raw == null || raw.isEmpty()) {
            return cursor;
        }
        cursor.setDiscoverFinished(Boolean.TRUE.equals(raw.get("discoverFinished")));
        cursor.setActiveParentNodeToken(stringVal(raw.get("activeParentNodeToken")));
        cursor.setActiveParentItemId(longVal(raw.get("activeParentItemId")));
        cursor.setActiveParentDepth(intVal(raw.get("activeParentDepth")));
        cursor.setPageToken(stringVal(raw.get("pageToken")));
        if (raw.get("pendingParents") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    cursor.getPendingParents().add(new LinkedHashMap<>((Map<String, Object>) map));
                }
            }
        }
        if (raw.get("visitedObjectIds") instanceof List<?> list) {
            for (Object item : list) {
                String value = stringVal(item);
                if (!value.isBlank()) {
                    cursor.getVisitedObjectIds().add(value);
                }
            }
        }
        if (raw.get("processedObjectIds") instanceof List<?> list) {
            for (Object item : list) {
                String value = stringVal(item);
                if (!value.isBlank()) {
                    cursor.getProcessedObjectIds().add(value);
                }
            }
        }
        if (raw.get("retryItemIds") instanceof List<?> list) {
            for (Object item : list) {
                Long id = longVal(item);
                if (id != null) {
                    cursor.getRetryItemIds().add(id);
                }
            }
        }
        return cursor;
    }

    /**
     * 构造待展开父节点条目
     */
    public static Map<String, Object> parentEntry(String nodeToken, Long itemId, int depth) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("nodeToken", nodeToken == null ? "" : nodeToken);
        entry.put("itemId", itemId);
        entry.put("depth", depth);
        return entry;
    }

    public static String stringVal(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    public static Long longVal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : Long.parseLong(text);
    }

    public static int intVal(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return 0;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }
}
