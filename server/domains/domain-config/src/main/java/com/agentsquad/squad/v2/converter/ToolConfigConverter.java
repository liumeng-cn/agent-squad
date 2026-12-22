package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.model.dto.HttpToolSpecDTO;
import com.agentsquad.squad.v2.model.po.ToolVersionPO;
import com.agentsquad.squad.v2.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 工具配置转换
 * <p>
 * 把工具目录、配置版本、引用关系、可选实现和试运行结果投影为管理接口模型；MCP 服务名称由服务层补充。
 */
@Mapper(componentModel = "spring", uses = McpServerConfigConverter.class)
public interface ToolConfigConverter {
    ToolVO toView(ToolSummaryBO summary);

    @Mapping(target = "mcpServerName", ignore = true)
    ToolVersionVO toView(ToolVersionPO version);

    HttpToolSpecVO toView(HttpToolSpecBO spec);

    VersionSummaryVO toView(VersionSummaryBO summary);

    ConfigUsageVO toView(ConfigUsageBO usage);

    BuiltinToolOptionVO toView(BuiltinToolBO builtin);

    ToolOptionVO toView(ToolOptionBO option);

    ToolTestRunVO toView(ToolRunResultBO result);

    HttpToolSpecBO toSpec(HttpToolSpecDTO spec);
}
