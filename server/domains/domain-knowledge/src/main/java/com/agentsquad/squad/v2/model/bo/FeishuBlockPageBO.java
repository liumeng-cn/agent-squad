package com.agentsquad.squad.v2.model.bo;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 飞书文档块分页结果
 * <p>
 * 承载单次 Docx Block 分页查询返回的原始块列表与下一页游标。
 */
@Data
public class FeishuBlockPageBO {
    private List<JsonNode> blocks = new ArrayList<>();
    private String pageToken = "";
    private boolean hasMore;
}
