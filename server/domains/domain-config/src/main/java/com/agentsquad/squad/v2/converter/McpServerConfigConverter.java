package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.bo.*;
import com.agentsquad.squad.v2.model.dto.KeyValueDTO;
import com.agentsquad.squad.v2.model.po.McpServerPO;
import com.agentsquad.squad.v2.model.vo.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * MCP 服务配置转换
 */
@Mapper(componentModel = "spring")
public interface McpServerConfigConverter {
    McpServerVO toView(McpServerSummaryBO summary);

    @Mapping(target = "mcpServerVersionId", source = "mcpServerId")
    @Mapping(target = "versionNo", expression = "java(server.getRevision() == null ? 1 : server.getRevision().intValue() + 1)")
    @Mapping(target = "headers", source = "requestHeaders")
    McpServerVersionVO toView(McpServerPO server);

    ConfigUsageVO toView(ConfigUsageBO usage);

    McpRemoteToolVO toView(McpRemoteToolBO tool);

    McpServerOptionVO toView(McpServerOptionBO option);

    KeyValueVO toView(KeyValueBO header);

    List<KeyValueBO> toHeaders(List<KeyValueDTO> headers);
}
