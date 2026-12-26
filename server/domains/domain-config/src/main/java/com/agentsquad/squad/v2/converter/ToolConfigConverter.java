package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.model.dto.HttpToolSpecDTO;
import com.agentsquad.squad.v2.model.po.ToolPO;
import com.agentsquad.squad.v2.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 工具配置转换
 */
@Mapper(componentModel = "spring", uses = McpServerConfigConverter.class)
public interface ToolConfigConverter {
    ToolVO toView(ToolSummaryBO summary);

    @Mapping(target = "toolVersionId", source = "toolId")
    @Mapping(target = "versionNo", expression = "java(tool.getRevision() == null ? 1 : tool.getRevision().intValue() + 1)")
    @Mapping(target = "mcpServerName", ignore = true)
    ToolVersionVO toView(ToolPO tool);

    HttpToolSpecVO toView(HttpToolSpecBO spec);

    ConfigUsageVO toView(ConfigUsageBO usage);

    BuiltinToolOptionVO toView(BuiltinToolBO builtin);

    ToolOptionVO toView(ToolOptionBO option);

    ToolTestRunVO toView(ToolRunResultBO result);

    HttpToolSpecBO toSpec(HttpToolSpecDTO spec);
}
