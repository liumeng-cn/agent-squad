package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 飞书子节点分页结果
 * <p>
 * 承载单次 Wiki 子节点分页查询返回的节点列表与下一页游标。
 */
@Data
public class FeishuNodePageBO {
    private List<FeishuNodeBO> items = new ArrayList<>();
    private String pageToken = "";
    private boolean hasMore;
}
