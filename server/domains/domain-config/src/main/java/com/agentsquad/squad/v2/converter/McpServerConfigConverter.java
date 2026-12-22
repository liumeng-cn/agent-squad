package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.model.dto.KeyValueDTO;
import com.agentsquad.squad.v2.model.po.McpServerVersionPO;
import com.agentsquad.squad.v2.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * MCP 服务配置转换
 * <p>
 * 把服务目录、版本、引用关系和远程工具投影为管理接口模型；业务ID在接口中以字符串传递。
 */
@Mapper(componentModel = "spring")
public interface McpServerConfigConverter {
    McpServerVO toView(McpServerSummaryBO summary);

    @Mapping(target = "headers", source = "requestHeaders")
    McpServerVersionVO toView(McpServerVersionPO version);

    VersionSummaryVO toView(VersionSummaryBO summary);

    ConfigUsageVO toView(ConfigUsageBO usage);

    McpRemoteToolVO toView(McpRemoteToolBO tool);

    McpServerOptionVO toView(McpServerOptionBO option);

    KeyValueVO toView(KeyValueBO header);

    List<KeyValueBO> toHeaders(List<KeyValueDTO> headers);
}
