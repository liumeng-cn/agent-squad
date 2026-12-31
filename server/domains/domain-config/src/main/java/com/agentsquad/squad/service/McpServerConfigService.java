package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.agent.mcp.McpClientFactory;
import com.agentsquad.squad.agent.tool.http.HttpToolTemplate;
import com.agentsquad.squad.converter.McpServerConfigConverter;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.mapper.McpServerMapper;
import com.agentsquad.squad.model.bo.*;
import com.agentsquad.squad.model.dto.KeyValueDTO;
import com.agentsquad.squad.model.dto.McpServerProbeDTO;
import com.agentsquad.squad.model.dto.McpServerSaveDTO;
import com.agentsquad.squad.model.po.McpServerPO;
import com.agentsquad.squad.model.vo.*;
import com.agentsquad.squad.utils.ConfigCodeGenerator;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.util.*;

/**
 * MCP 服务配置管理
 * <p>
 * 单表维护远程 MCP 服务配置、启停、逻辑删除与实时探测；仅启用且就绪的 MCP 可被工具关联。
 */
@Slf4j
@Service
public class McpServerConfigService {
    private static final String CONFLICT = "MCP 服务已被其他操作修改，请刷新后重试";

    private static final int MAX_CODE_RETRIES = 5;

    private static final Set<String> FORBIDDEN_HEADERS = Set.of("host", "content-length", "connection",
            "transfer-encoding", "upgrade", "expect");

    @Resource
    private McpServerMapper servers;

    @Resource
    private McpServerConfigConverter converter;

    @Resource
    private CredentialService credentials;

    @Resource
    private McpClientFactory mcpClients;

    /**
     * 查询服务列表
     */
    public List<McpServerVO> list(Long tenantId) {
        return servers.selectSummaries(null, TenantContextUtils.resolveQueryTenantId(tenantId)).stream()
                .map(converter::toView).toList();
    }

    /**
     * 查询服务详情
     */
    public McpServerDetailVO detail(long mcpServerId) {
        McpServerPO entity = requireServer(mcpServerId);
        McpServerDetailVO detail = new McpServerDetailVO();
        detail.setServer(summary(mcpServerId));
        detail.setLatestVersion(converter.toView(entity));
        detail.setVersions(List.of());
        detail.setUsages(servers.selectUsages(mcpServerId).stream().map(converter::toView).toList());
        if (!TenantContextUtils.canWrite(detail.getServer().getTenantId() == null ? null : Long.parseLong(detail.getServer().getTenantId()))
                && detail.getLatestVersion() != null) {
            detail.getLatestVersion().setCredentialRef("");
            detail.getLatestVersion().setHeaders(List.of());
        }
        return detail;
    }

    /**
     * 新增 MCP 服务
     */
    @Transactional
    public McpServerDetailVO create(McpServerSaveDTO request) {
        long actorId = ConfigRules.actor();
        McpServerPO server = new McpServerPO();
        server.setMcpServerId(IdWorker.getId());
        server.setTenantId(TenantContextUtils.resolveCreateTenantId(request.getTenantId()));
        server.setServerName(request.getServerName().trim());
        server.setDescription(trimToEmpty(request.getDescription()));
        server.setStatus(ConfigStatus.ENABLED);
        applyConfigFields(server, request);
        server.setRevision(0L);
        server.setCreatorId(actorId);
        server.setLastUpdaterId(actorId);
        insertWithGeneratedCode(server);

        log.info("MCP服务已创建，mcpServerId={}，code={}，readiness={}",
                server.getMcpServerId(), server.getServerCode(), server.getReadiness());
        return detail(server.getMcpServerId());
    }

    /**
     * 保存 MCP 服务改动（按修订号乐观锁原地更新）
     */
    @Transactional
    public McpServerDetailVO save(long mcpServerId, McpServerSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存配置需要携带修订号");
        }
        McpServerPO existing = requireServer(mcpServerId);
        TenantContextUtils.assertWritable(existing.getTenantId());

        McpServerPO update = new McpServerPO();
        update.setMcpServerId(mcpServerId);
        update.setServerName(request.getServerName().trim());
        update.setDescription(trimToEmpty(request.getDescription()));
        applyConfigFields(update, request);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(servers.updateConfig(update), CONFLICT);

        log.info("MCP服务配置已保存，mcpServerId={}，readiness={}", mcpServerId, update.getReadiness());
        return detail(mcpServerId);
    }

    /**
     * 启用或停用服务
     */
    @Transactional
    public McpServerVO changeStatus(long mcpServerId, ConfigStatus status, long revision) {
        McpServerPO existing = requireServer(mcpServerId);
        TenantContextUtils.assertWritable(existing.getTenantId());

        McpServerPO server = new McpServerPO();
        server.setMcpServerId(mcpServerId);
        server.setStatus(status);
        server.setRevision(revision);
        server.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(servers.updateStatus(server), CONFLICT);
        if (status == ConfigStatus.DISABLED) {
            requireNoActiveUsage(mcpServerId, "停用");
        }

        log.info("MCP服务状态已更新，mcpServerId={}，status={}", mcpServerId, status);
        return summary(mcpServerId);
    }

    /**
     * 逻辑删除服务
     */
    @Transactional
    public void delete(long mcpServerId, long revision) {
        McpServerPO existing = requireServer(mcpServerId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        requireNoAnyUsage(mcpServerId);

        McpServerPO server = new McpServerPO();
        server.setMcpServerId(mcpServerId);
        server.setRevision(revision);
        server.setLastUpdaterId(ConfigRules.actor());
        ConfigRules.requireChanged(servers.softDelete(server), CONFLICT);
        log.info("MCP服务已逻辑删除，mcpServerId={}", mcpServerId);
    }

    /**
     * 实时探测连接
     */
    public McpProbeVO probe(McpServerProbeDTO request) {
        validateEndpointAndHeaders(request.getEndpoint(), request.getHeaders(), request.getCredentialRef(), true);

        McpServerPO temp = new McpServerPO();
        temp.setTransportType(request.getTransportType());
        temp.setEndpoint(request.getEndpoint().trim());
        temp.setCredentialRef(blankToNull(request.getCredentialRef()));
        temp.setRequestHeaders(converter.toHeaders(request.getHeaders()));
        temp.setTimeoutMs(request.getTimeoutMs());

        McpConnectionBO connection = connectionOf("probe", temp);
        long startedAt = System.nanoTime();
        List<McpRemoteToolBO> tools = discover(connection);

        McpProbeVO probe = new McpProbeVO();
        probe.setDurationMs(Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
        probe.setTools(tools.stream().map(converter::toView).toList());
        return probe;
    }

    /**
     * 列出可关联的 MCP 服务（启用且就绪，普通企业仅返回本企业及全局共享）
     */
    public List<McpServerOptionVO> options() {
        Long ownerTenantId = TenantContextUtils.isPlatformAdmin() ? null : TenantContextUtils.currentTenantId();
        return servers.selectUsableOptions(ownerTenantId).stream().map(converter::toView).toList();
    }

    /**
     * 发现指定 MCP 服务的远程工具
     */
    public List<McpRemoteToolVO> remoteTools(long mcpServerId) {
        McpConnectionBO connection = usableConnection(mcpServerId);
        return discover(connection).stream().map(converter::toView).toList();
    }

    /**
     * 解析 MCP 服务可用连接
     */
    public McpConnectionBO usableConnection(long mcpServerId) {
        McpServerPO server = requireUsableServer(mcpServerId);
        return connectionOf(server.getServerCode(), server);
    }

    /**
     * 基于发布快照中的 MCP 连接参数构造运行时连接（解析凭据占位符）
     */
    public McpConnectionBO resolveSnapshotConnection(String clientName, McpServerPO snapshot) {
        return connectionOf(clientName, snapshot);
    }

    /**
     * 校验 MCP 服务处于未删除、启用且就绪状态
     */
    public McpServerPO requireUsableServer(long mcpServerId) {
        McpServerPO server = findActiveServer(mcpServerId);
        if (server == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "所选 MCP 服务不存在或已删除");
        }
        if (server.getStatus() != ConfigStatus.ENABLED) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "MCP 服务 " + server.getServerName() + " 已停用，不可关联");
        }
        if (server.getReadiness() != ConfigReadiness.READY) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "MCP 服务 " + server.getServerName() + " 配置未就绪，不可关联");
        }
        return server;
    }

    /**
     * 发布事务内复核 MCP 服务仍处于启用且就绪状态
     */
    public void lockEnabledReady(long mcpServerId) {
        if (servers.confirmEnabledReady(mcpServerId) != 1) {
            McpServerPO server = findServerIncludingDeleted(mcpServerId);
            String name = server == null ? String.valueOf(mcpServerId) : server.getServerName();
            throw new BusinessException(ApiCode.CONFLICT, "依赖的 MCP 服务 " + name + " 已停用、删除或未就绪，请刷新后重试");
        }
    }

    /**
     * 查询服务展示名称
     */
    public String serverName(long mcpServerId) {
        McpServerPO server = findServerIncludingDeleted(mcpServerId);
        return server == null ? "未知服务" : server.getServerName();
    }

    /**
     * 服务标签（用于试运行摘要）
     */
    public String label(long mcpServerId) {
        McpServerPO server = findServerIncludingDeleted(mcpServerId);
        return server == null ? "未知服务" : server.getServerName();
    }

    private void insertWithGeneratedCode(McpServerPO server) {
        String prefix = ConfigCodeGenerator.mcpServerPrefix();
        for (int attempt = 0; attempt < MAX_CODE_RETRIES; attempt++) {
            String latestCode = servers.selectMaxCodeByPrefix(prefix);
            server.setServerCode(ConfigCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                servers.insert(server);
                return;
            } catch (DuplicateKeyException duplicated) {
                log.warn("自动生成MCP编码发生并发碰撞，准备递增重试，code={}", server.getServerCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成 MCP 服务编码失败，请重试");
    }

    private void applyConfigFields(McpServerPO server, McpServerSaveDTO request) {
        String endpoint = trimToEmpty(request.getEndpoint());
        String credentialRef = blankToNull(request.getCredentialRef());
        List<KeyValueDTO> headers = request.getHeaders() == null ? List.of() : request.getHeaders();

        validateEndpointAndHeaders(endpoint, headers, credentialRef, false);

        boolean ready = request.getTransportType() != null
                && !endpoint.isBlank()
                && (!usesCredential(headers) || credentialRef != null);

        server.setTransportType(request.getTransportType());
        server.setEndpoint(endpoint);
        server.setCredentialRef(credentialRef);
        server.setRequestHeaders(converter.toHeaders(headers));
        server.setTimeoutMs(request.getTimeoutMs() == null ? 30000 : request.getTimeoutMs());
        server.setReadiness(ready ? ConfigReadiness.READY : ConfigReadiness.INCOMPLETE);
    }

    private void validateEndpointAndHeaders(String rawEndpoint, List<KeyValueDTO> headers,
                                            String rawCredentialRef, boolean strict) {
        String endpoint = trimToEmpty(rawEndpoint);
        if (strict && endpoint.isBlank()) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请填写连接地址");
        }
        if (!endpoint.isBlank()) {
            URI uri;
            try {
                uri = URI.create(endpoint);
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "连接地址格式无效");
            }
            boolean httpScheme = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            if (!httpScheme || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "连接地址须为 http/https，且不能包含用户信息或 # 片段");
            }
        }

        for (KeyValueDTO header : headers) {
            if (!header.getName().matches("[A-Za-z0-9-]{1,100}")) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "请求头名称只能包含字母、数字和连字符");
            }
            if (FORBIDDEN_HEADERS.contains(header.getName().toLowerCase(Locale.ROOT))) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "请求头 " + header.getName() + " 由系统维护，不能配置");
            }
        }

        String credentialRef = blankToNull(rawCredentialRef);
        if (strict && usesCredential(headers) && credentialRef == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请求头使用了 {{credential}}，请选择凭据");
        }
        if (credentialRef != null) {
            credentials.requireConfigured(credentialRef);
        }
    }

    private boolean usesCredential(List<KeyValueDTO> headers) {
        String placeholder = "{{" + HttpToolTemplate.CREDENTIAL + "}}";
        for (KeyValueDTO header : headers) {
            if (header.getValue() != null && header.getValue().contains(placeholder)) {
                return true;
            }
        }
        return false;
    }

    private List<McpRemoteToolBO> discover(McpConnectionBO connection) {
        try {
            return mcpClients.discover(connection);
        } catch (RuntimeException failed) {
            String reason = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
            log.warn("MCP连接失败，client={}，原因={}", connection.getClientName(), failed.getClass().getSimpleName());
            throw new BusinessException(ApiCode.SERVICE_UNAVAILABLE,
                    "连接 MCP 服务失败：" + HttpToolTemplate.mask(reason, connection.getCredential()));
        }
    }

    private McpConnectionBO connectionOf(String clientName, McpServerPO server) {
        String credential = credentials.resolve(server.getCredentialRef());
        Map<String, String> resolvedHeaders = new LinkedHashMap<>();
        if (server.getRequestHeaders() != null) {
            for (KeyValueBO header : server.getRequestHeaders()) {
                String value = header.getValue().replace("{{" + HttpToolTemplate.CREDENTIAL + "}}",
                        credential == null ? "" : credential);
                resolvedHeaders.put(header.getName(), value);
            }
        }

        McpConnectionBO connection = new McpConnectionBO();
        connection.setClientName(clientName);
        connection.setTransportType(server.getTransportType());
        connection.setEndpoint(server.getEndpoint());
        connection.setHeaders(resolvedHeaders);
        connection.setTimeoutMs(server.getTimeoutMs());
        connection.setCredential(credential);
        return connection;
    }

    private void requireNoActiveUsage(long mcpServerId, String action) {
        List<String> owners = servers.selectUsages(mcpServerId).stream()
                .filter(ConfigUsageBO::isActive)
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下启用的资源正在使用该 MCP 服务，无法" + action + "：" + String.join("、", owners));
        }
    }

    private void requireNoAnyUsage(long mcpServerId) {
        List<String> owners = servers.selectUsages(mcpServerId).stream()
                .map(usage -> usage.getOwnerName() + "（" + usage.getOwnerCode() + "）")
                .distinct()
                .toList();
        if (!owners.isEmpty()) {
            throw new BusinessException(ApiCode.CONFLICT,
                    "以下资源仍引用该 MCP 服务，请先调整关联并重新发布后再删除：" + String.join("、", owners));
        }
    }

    private McpServerVO summary(long mcpServerId) {
        List<McpServerSummaryBO> summaries = servers.selectSummaries(mcpServerId,
                TenantContextUtils.resolveQueryTenantId(null));
        if (summaries.isEmpty()) {
            throw new BusinessException(ApiCode.NOT_FOUND, "MCP 服务不存在");
        }
        return converter.toView(summaries.get(0));
    }

    private McpServerPO requireServer(long mcpServerId) {
        McpServerPO server = findActiveServer(mcpServerId);
        if (server == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "MCP 服务不存在");
        }
        return server;
    }

    private McpServerPO findActiveServer(long mcpServerId) {
        McpServerPO server = servers.selectOne(Wrappers.<McpServerPO>lambdaQuery()
                .eq(McpServerPO::getMcpServerId, mcpServerId)
                .isNull(McpServerPO::getDeletedAt));
        if (server != null) {
            TenantContextUtils.assertReadable(server.getTenantId());
        }
        return server;
    }

    private McpServerPO findServerIncludingDeleted(long mcpServerId) {
        return servers.selectOne(Wrappers.<McpServerPO>lambdaQuery()
                .eq(McpServerPO::getMcpServerId, mcpServerId));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
