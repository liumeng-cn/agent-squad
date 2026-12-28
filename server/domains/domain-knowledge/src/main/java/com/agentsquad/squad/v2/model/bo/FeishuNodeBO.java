package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 飞书节点业务模型
 * <p>
 * 统一封装 Wiki 节点与 Docx 文档的定位信息、父子关系与层级深度。
 */
@Data
public class FeishuNodeBO {
    private String spaceId = "";
    private String nodeToken = "";
    private String objToken = "";
    private String objType = "";
    private String parentNodeToken = "";
    private String title = "";
    private boolean hasChild;
    private String sourceUrl = "";
    private int depth;
}
