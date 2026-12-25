package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.v2.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.v2.model.bo.SkillFrontmatterBO;
import com.agentsquad.squad.v2.model.bo.SkillPackageBO;
import com.agentsquad.squad.v2.config.properties.SkillProperties;
import com.agentsquad.squad.v2.converter.SkillConverter;
import com.agentsquad.squad.v2.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.v2.model.dto.SkillSaveDTO;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.ModelCallScene;
import com.agentsquad.squad.v2.mapper.SkillMapper;
import com.agentsquad.squad.v2.mapper.SkillVersionMapper;
import com.agentsquad.squad.v2.model.po.SkillPO;
import com.agentsquad.squad.v2.model.po.SkillVersionPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.model.vo.SkillVO;
import com.agentsquad.squad.v2.model.vo.SkillVersionVO;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 技能目录管理
 * <p>
 * 维护技能包安装、配置版本历史、启停与逻辑删除；每次安装生成新版本并定格 frontmatter，
 * 与 Agent 配置版本的发布依赖检查使用同一套版本语义。
 */
@Slf4j
@Service
public class SkillService {
    private static final String CONFLICT = "技能已被其他操作修改，请刷新后重试";

    @Resource
    private SkillMapper skills;

    @Resource
    private SkillVersionMapper versions;

    @Resource
    private SkillPackageService packageService;

    @Resource
    private SkillProperties properties;

    @Resource
    private ModelCallRecorder modelCallRecorder;

    /**
     * 查询技能列表
     */
    public List<SkillVO> list(Long tenantId) {
        Long queryTenantId = TenantContextUtils.resolveQueryTenantId(tenantId);
        return skills.selectActiveList(queryTenantId).stream().map(SkillConverter::toVO).toList();
    }

    /**
     * 查询技能详情
     */
    public SkillVO detail(long skillId) {
        return SkillConverter.toVO(requireSkill(skillId));
    }

    /**
     * 查询技能版本历史
     */
    public List<SkillVersionVO> versions(long skillId) {
        requireSkill(skillId);
        return versions.selectBySkill(skillId).stream().map(SkillConverter::toVersionVO).toList();
    }

    /**
     * 安装技能包（统一写入 FileStorageAdapter 文件存储，数据库只保存元数据与 storageKey；超管可指定所属公司）
     */
    @Transactional
    public SkillVO install(byte[] zipBytes, String filename, String tags, Long requestedTenantId) {
        SkillPackageBO pkg = packageService.parsePackage(zipBytes);
        SkillFrontmatterBO frontmatter = pkg.getFrontmatter();
        long tenantId = TenantContextUtils.resolveCreateTenantId(requestedTenantId);
        SkillPO skill = skills.selectActiveByCode(frontmatter.getName(), tenantId);
        boolean created = skill == null;
        if (created) {
            skill = newSkill(tenantId, frontmatter, tags);
            // 版本表外键指向技能目录，先落主表骨架，包信息在版本插入后条件更新回填
            skills.insert(skill);
        }
        int versionNo = skill.getLatestVersionNo() + 1;
        String storageKey = "skills/" + tenantId + "/" + skill.getSkillId() + "/" + versionNo + "/package.zip";
        packageService.putPackage(storageKey, zipBytes, pkg);
        long versionId = insertVersion(skill, versionNo, frontmatter, pkg, storageKey, zipBytes.length);
        applyPackage(skill, frontmatter, pkg, pkg.getFileCount(), filename, storageKey, versionId, versionNo);
        ConfigRules.requireChanged(skills.updatePackageByRevision(skill), CONFLICT);
        log.info("技能包已安装，tenantId={}，skillId={}，code={}，versionNo={}，storageKey={}",
                tenantId, skill.getSkillId(), skill.getSkillCode(), versionNo, storageKey);
        return detail(skill.getSkillId());
    }

    /**
     * 兼容旧签名：按当前登录用户归属企业安装技能包
     */
    @Transactional
    public SkillVO install(byte[] zipBytes, String filename, String tags) {
        return install(zipBytes, filename, tags, null);
    }

    /**
     * 保存技能展示信息
     */
    @Transactional
    public SkillVO save(long skillId, SkillSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存技能需要携带修订号");
        }
        SkillPO existing = requireSkill(skillId);
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setTitle(request.getTitle());
        update.setDescription(request.getDescription());
        update.setTags(request.getTags());
        update.setStatus(request.getEnabled() ? ConfigStatus.ENABLED : ConfigStatus.DISABLED);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(skills.updateByRevision(update), CONFLICT);
        return detail(skillId);
    }

    /**
     * 启用或停用技能
     */
    @Transactional
    public SkillVO setEnabled(long skillId, boolean enabled, ConfigRevisionDTO request) {
        SkillPO existing = requireSkill(skillId);
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setStatus(enabled ? ConfigStatus.ENABLED : ConfigStatus.DISABLED);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(skills.updateStatusByRevision(update), CONFLICT);
        return detail(skillId);
    }

    /**
     * 逻辑删除技能
     */
    @Transactional
    public void delete(long skillId, ConfigRevisionDTO request) {
        SkillPO existing = requireSkill(skillId);
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(skills.softDeleteByRevision(update), CONFLICT);
    }

    /**
     * 后台预览技能文档（支持按技能ID或企业+编码读取，全量从数据库版本 JSONB 读取）
     */
    public String readDocument(String skillCode, String path, Long requestedTenantId) {
        Long queryTenantId = TenantContextUtils.resolveQueryTenantId(requestedTenantId);
        SkillPO skill = skills.selectActiveByCode(skillCode, queryTenantId);
        if (skill == null || skill.getStatus() != ConfigStatus.ENABLED || skill.getLatestVersionId() == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能不存在或未启用");
        }
        TenantContextUtils.assertReadable(skill.getTenantId());
        return readVersionDocument(skill.getTenantId(), skill.getLatestVersionId(), path, false);
    }

    /**
     * 按显式企业 ID 与技能编码读取最新版本文档，供运行链路后台线程调用（不依赖 HTTP ThreadLocal）
     */
    public String readDocumentForTenant(long tenantId, String skillCode, String path) {
        SkillPO skill = skills.selectActiveByCode(skillCode, tenantId);
        if (skill == null || skill.getStatus() != ConfigStatus.ENABLED || skill.getLatestVersionId() == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能不存在或未启用");
        }
        return readVersionDocument(tenantId, skill.getLatestVersionId(), path, true);
    }

    /**
     * 按显式企业 ID 与定格版本 ID 读取技能文档，供 Agent 发布快照运行时调用（不依赖 HTTP ThreadLocal）
     */
    public String readVersionDocument(long tenantId, long skillVersionId, String path) {
        return readVersionDocument(tenantId, skillVersionId, path, true);
    }

    /**
     * 兼容旧方法：按当前请求租户读取技能文档
     */
    public String readDocument(String skillCode, String path) {
        return readDocumentForTenant(TenantContextUtils.currentTenantId(), skillCode, path);
    }

    /**
     * 按显式企业 ID 与定格版本 ID 读取技能包全部文本文件，供 AgentScope 原生 SkillRepository 装载
     */
    public Map<String, String> readVersionFiles(long tenantId, long skillVersionId) {
        SkillVersionPO version = versions.selectById(skillVersionId);
        if (version == null || !Long.valueOf(tenantId).equals(version.getTenantId())) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能版本不存在");
        }
        return packageService.readAllTextFiles(version.getStorageKey());
    }

    /**
     * 按企业与技能ID集合批量查询可用技能，供 Agent 绑定校验与发布定格使用
     */
    public List<SkillPO> listActiveByIds(long tenantId, List<Long> skillIds) {
        if (skillIds == null || skillIds.isEmpty()) {
            return List.of();
        }
        return skills.selectActiveByIds(tenantId, skillIds);
    }

    private String readVersionDocument(long tenantId, long skillVersionId, String path, boolean recordInvoke) {
        SkillVersionPO version = versions.selectById(skillVersionId);
        if (version == null || !Long.valueOf(tenantId).equals(version.getTenantId())) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能版本不存在");
        }
        String content = packageService.readDocument(
                version.getStorageKey(), path, properties.getMaxDocumentChars());
        if (recordInvoke && modelCallRecorder != null) {
            ModelCallRecordBO record = new ModelCallRecordBO();
            record.setScene(ModelCallScene.SKILL_INVOKE);
            record.setItemCount(1);
            modelCallRecorder.record(record);
        }
        return content;
    }

    /**
     * 读取可操作的技能
     */
    public SkillPO requireSkill(long skillId) {
        SkillPO skill = skills.selectActiveById(skillId, TenantContextUtils.resolveQueryTenantId(null));
        if (skill == null) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能不存在");
        }
        TenantContextUtils.assertReadable(skill.getTenantId());
        return skill;
    }

    /**
     * 纯内存构造新技能目录
     */
    private SkillPO newSkill(long tenantId, SkillFrontmatterBO frontmatter, String tags) {
        long actorId = ConfigRules.actor();
        SkillPO skill = new SkillPO();
        skill.setSkillId(IdWorker.getId());
        skill.setTenantId(tenantId);
        skill.setSkillCode(frontmatter.getName());
        skill.setTitle(frontmatter.getTitle() == null || frontmatter.getTitle().isBlank()
                ? frontmatter.getName() : frontmatter.getTitle());
        skill.setDescription(frontmatter.getDescription() == null ? "" : frontmatter.getDescription());
        skill.setLicense(frontmatter.getLicense() == null ? "" : frontmatter.getLicense());
        skill.setTags(tags == null || tags.isBlank()
                ? (frontmatter.getTags() == null ? "" : frontmatter.getTags()) : tags);
        skill.setEntryFile("SKILL.md");
        skill.setStatus(ConfigStatus.ENABLED);
        skill.setLatestVersionId(null);
        skill.setLatestVersionNo(0);
        skill.setLatestReadiness(ConfigReadiness.INCOMPLETE);
        skill.setRevision(0L);
        skill.setCreatorId(actorId);
        skill.setCreatorName("");
        skill.setLastUpdaterId(actorId);
        skill.setLastUpdaterName("");
        return skill;
    }

    /**
     * 插入技能版本定格记录
     */
    private long insertVersion(SkillPO skill, int versionNo, SkillFrontmatterBO frontmatter,
                              SkillPackageBO pkg, String storageKey, long packageSize) {
        long actorId = ConfigRules.actor();
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("name", frontmatter.getName());
        snapshot.put("title", skill.getTitle());
        snapshot.put("description", skill.getDescription());
        snapshot.put("version", frontmatter.getVersion() == null ? "" : frontmatter.getVersion());
        snapshot.put("license", frontmatter.getLicense() == null ? "" : frontmatter.getLicense());
        snapshot.put("tags", skill.getTags());
        SkillVersionPO version = new SkillVersionPO();
        version.setSkillVersionId(IdWorker.getId());
        version.setTenantId(skill.getTenantId());
        version.setSkillId(skill.getSkillId());
        version.setVersionNo(versionNo);
        version.setTitle(skill.getTitle());
        version.setDescription(skill.getDescription());
        version.setEntryFile(pkg.getEntryFile());
        version.setFrontmatterJson(snapshot);
        version.setStorageKey(storageKey);
        version.setPackageSize(packageSize);
        version.setFileCount(pkg.getFileCount());
        version.setReadiness(ConfigReadiness.READY);
        version.setRevision(0L);
        version.setCreatorId(actorId);
        version.setCreatorName("");
        version.setLastUpdaterId(actorId);
        version.setLastUpdaterName("");
        versions.insert(version);
        return version.getSkillVersionId();
    }

    /**
     * 纯内存回填包信息
     */
    private void applyPackage(SkillPO skill, SkillFrontmatterBO frontmatter, SkillPackageBO pkg,
                             int storedFileCount, String filename, String storageKey,
                             long versionId, int versionNo) {
        skill.setTitle(frontmatter.getTitle() == null || frontmatter.getTitle().isBlank()
                ? skill.getTitle() : frontmatter.getTitle());
        skill.setDescription(frontmatter.getDescription() == null
                ? skill.getDescription() : frontmatter.getDescription());
        skill.setEntryFile(pkg.getEntryFile());
        skill.setPackageSize((long) pkg.getEntries().values().stream().mapToInt(value -> value.length).sum());
        skill.setFileCount(storedFileCount);
        skill.setStorageKey(storageKey);
        skill.setPackageFilename(filename == null ? "skill.zip" : filename);
        skill.setLatestVersionId(versionId);
        skill.setLatestVersionNo(versionNo);
        skill.setLatestReadiness(ConfigReadiness.READY);
        skill.setLastUpdaterId(ConfigRules.actor());
        skill.setLastUpdaterName("");
    }
}
