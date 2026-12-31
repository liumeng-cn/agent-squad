package com.agentsquad.squad.service;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import com.agentsquad.squad.config.properties.SkillProperties;
import com.agentsquad.squad.converter.SkillConverter;
import com.agentsquad.squad.enums.ConfigReadiness;
import com.agentsquad.squad.enums.ConfigStatus;
import com.agentsquad.squad.enums.ModelCallScene;
import com.agentsquad.squad.mapper.SkillMapper;
import com.agentsquad.squad.model.bo.ModelCallRecordBO;
import com.agentsquad.squad.model.bo.SkillFrontmatterBO;
import com.agentsquad.squad.model.bo.SkillPackageBO;
import com.agentsquad.squad.model.dto.ConfigRevisionDTO;
import com.agentsquad.squad.model.dto.SkillSaveDTO;
import com.agentsquad.squad.model.po.SkillPO;
import com.agentsquad.squad.model.vo.SkillVO;
import com.agentsquad.squad.utils.ConfigRules;
import com.agentsquad.squad.utils.ResourceCodeGenerator;
import com.agentsquad.squad.utils.TenantContextUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 技能目录管理
 * <p>
 * 维护技能包安装、展示信息、启停与逻辑删除；每次安装生成新的不可变 storageKey 写入文件存储并更新主表，
 * Agent 发布快照直接定格 storageKey，无需维护独立中间版本表。
 */
@Slf4j
@Service
public class SkillService {
    private static final String CONFLICT = "技能已被其他操作修改，请刷新后重试";

    @Resource
    private SkillMapper skills;

    @Resource
    private ConfigReferenceGuard configReferenceGuard;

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
     * 安装技能包（统一写入 FileStorageAdapter 文件存储，数据库只保存元数据与 storageKey；超管可指定所属公司）
     */
    @Transactional
    public SkillVO install(byte[] zipBytes, String filename, String tags, Long requestedTenantId) {
        SkillPackageBO pkg = packageService.parsePackage(zipBytes);
        SkillFrontmatterBO frontmatter = pkg.getFrontmatter();
        long tenantId = TenantContextUtils.resolveCreateTenantId(requestedTenantId);
        SkillPO skill = skills.selectActiveByPackageName(frontmatter.getName(), tenantId);
        boolean created = skill == null;
        if (created) {
            skill = newSkill(tenantId, frontmatter, tags);
        }
        long nextSeq = (skill.getRevision() == null ? 0L : skill.getRevision()) + 1L;
        String storageKey = "skills/" + tenantId + "/" + skill.getSkillId() + "/" + nextSeq + "/package.zip";
        packageService.putPackage(storageKey, zipBytes, pkg);
        applyPackage(skill, frontmatter, pkg, pkg.getFileCount(), filename, storageKey, tags);
        if (created) {
            insertWithGeneratedCode(skill);
        } else {
            String previousKey = skill.getStorageKey();
            ConfigRules.requireChanged(skills.updatePackageByRevision(skill), CONFLICT);
            if (previousKey != null && !previousKey.equals(storageKey)) {
                packageService.evict(previousKey);
            }
        }
        log.info("技能包已安装，tenantId={}，skillId={}，code={}，packageName={}，storageKey={}",
                tenantId, skill.getSkillId(), skill.getSkillCode(), skill.getPackageName(), storageKey);
        return detail(skill.getSkillId());
    }

    private void insertWithGeneratedCode(SkillPO skill) {
        String prefix = ResourceCodeGenerator.skillPrefix();
        for (int attempt = 0; attempt < 5; attempt++) {
            String latestCode = skills.selectLatestCodeByPrefix(prefix);
            skill.setSkillCode(ResourceCodeGenerator.nextCode(prefix, latestCode, attempt));
            try {
                skills.insert(skill);
                return;
            } catch (DuplicateKeyException ignored) {
                log.warn("自动生成技能编码发生并发碰撞，准备递增重试，code={}", skill.getSkillCode());
            }
        }
        throw new BusinessException(ApiCode.CONFLICT, "生成技能编码失败，请重试");
    }

    /**
     * 保存技能展示信息（启停统一走 enable/disable 接口，避免绕过引用守卫）
     */
    @Transactional
    public SkillVO save(long skillId, SkillSaveDTO request) {
        if (request.getRevision() == null) {
            throw new BusinessException(ApiCode.BAD_REQUEST, "保存技能需要携带修订号");
        }
        SkillPO existing = requireSkill(skillId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setTitle(request.getTitle());
        update.setDescription(request.getDescription() == null ? "" : request.getDescription());
        update.setTags(request.getTags() == null ? "" : request.getTags());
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
        TenantContextUtils.assertWritable(existing.getTenantId());
        if (!enabled) {
            configReferenceGuard.assertSkillCanDisable(skillId);
        }
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setStatus(enabled ? ConfigStatus.ENABLED : ConfigStatus.DISABLED);
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(skills.updateStatusByRevision(update), CONFLICT);
        if (!enabled) {
            packageService.evict(existing.getStorageKey());
        }
        return detail(skillId);
    }

    /**
     * 逻辑删除技能
     */
    @Transactional
    public void delete(long skillId, ConfigRevisionDTO request) {
        SkillPO existing = requireSkill(skillId);
        TenantContextUtils.assertWritable(existing.getTenantId());
        configReferenceGuard.assertSkillCanDelete(skillId);
        SkillPO update = new SkillPO();
        update.setSkillId(skillId);
        update.setTenantId(existing.getTenantId());
        update.setRevision(request.getRevision());
        update.setLastUpdaterId(ConfigRules.actor());
        update.setLastUpdaterName("");
        ConfigRules.requireChanged(skills.softDeleteByRevision(update), CONFLICT);
        packageService.evict(existing.getStorageKey());
    }

    /**
     * 后台预览技能文档（支持按 skillId 精确定位；兼容按 skillCode/packageName 查询，管理台允许预览已停用技能）
     */
    public String readDocument(Long skillId, String skillCode, String path, Long requestedTenantId) {
        SkillPO skill;
        if (skillId != null) {
            skill = requireSkill(skillId);
        } else if (!isBlank(skillCode)) {
            Long queryTenantId = TenantContextUtils.resolveQueryTenantId(requestedTenantId);
            List<SkillPO> matched = skills.selectActiveListByCode(skillCode, queryTenantId);
            if (matched.isEmpty()) {
                throw new BusinessException(ApiCode.NOT_FOUND, "技能不存在");
            }
            if (matched.size() > 1) {
                throw new BusinessException(ApiCode.BAD_REQUEST, "存在多个企业同名技能，请指定 skillId 或 tenantId");
            }
            skill = matched.get(0);
            TenantContextUtils.assertReadable(skill.getTenantId());
        } else {
            throw new BusinessException(ApiCode.BAD_REQUEST, "请提供 skillId 或 skillCode");
        }
        if (isBlank(skill.getStorageKey())) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包尚未上传");
        }
        return readDocumentByStorageKey(skill.getTenantId(), skill.getStorageKey(), path, false);
    }

    /**
     * 按显式企业 ID 与技能编码读取文档，供运行链路后台线程调用（未找到时自动回退全局共享技能）
     */
    public String readDocumentForTenant(long tenantId, String skillCode, String path) {
        SkillPO skill = skills.selectActiveByCode(skillCode, tenantId);
        if (skill == null && tenantId != TenantContextUtils.PLATFORM_SHARED_TENANT_ID) {
            skill = skills.selectActiveByCode(skillCode, TenantContextUtils.PLATFORM_SHARED_TENANT_ID);
        }
        if (skill == null || skill.getStatus() != ConfigStatus.ENABLED || isBlank(skill.getStorageKey())) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能不存在或未启用");
        }
        return readDocumentByStorageKey(skill.getTenantId(), skill.getStorageKey(), path, true);
    }

    /**
     * 按定格的 storageKey 读取技能文档，供 Agent 发布快照运行时调用
     */
    public String readDocumentByStorageKey(long tenantId, String storageKey, String path, boolean recordInvoke) {
        if (isBlank(storageKey)) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包存储键缺失");
        }
        String content = packageService.readDocument(storageKey, path, properties.getMaxDocumentChars());
        if (recordInvoke && modelCallRecorder != null) {
            ModelCallRecordBO record = new ModelCallRecordBO();
            record.setTenantId(tenantId);
            record.setScene(ModelCallScene.SKILL_INVOKE);
            record.setItemCount(1);
            modelCallRecorder.record(record);
        }
        return content;
    }

    /**
     * 按定格的 storageKey 读取技能包全部文本文件，供 AgentScope 原生 SkillRepository 装载
     */
    public Map<String, String> readFilesByStorageKey(String storageKey) {
        if (isBlank(storageKey)) {
            throw new BusinessException(ApiCode.NOT_FOUND, "技能包存储键缺失");
        }
        return packageService.readAllTextFiles(storageKey);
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

    private SkillPO newSkill(long tenantId, SkillFrontmatterBO frontmatter, String tags) {
        long actorId = ConfigRules.actor();
        SkillPO skill = new SkillPO();
        skill.setSkillId(IdWorker.getId());
        skill.setTenantId(tenantId);
        skill.setPackageName(frontmatter.getName());
        skill.setTitle(frontmatter.getTitle() == null || frontmatter.getTitle().isBlank()
                ? frontmatter.getName() : frontmatter.getTitle());
        skill.setDescription(frontmatter.getDescription() == null ? "" : frontmatter.getDescription());
        skill.setLicense(frontmatter.getLicense() == null ? "" : frontmatter.getLicense());
        skill.setTags(tags == null || tags.isBlank()
                ? (frontmatter.getTags() == null ? "" : frontmatter.getTags()) : tags);
        skill.setEntryFile("SKILL.md");
        skill.setStatus(ConfigStatus.ENABLED);
        skill.setLatestReadiness(ConfigReadiness.INCOMPLETE);
        skill.setRevision(0L);
        skill.setCreatorId(actorId);
        skill.setCreatorName("");
        skill.setLastUpdaterId(actorId);
        skill.setLastUpdaterName("");
        return skill;
    }

    private void applyPackage(SkillPO skill, SkillFrontmatterBO frontmatter, SkillPackageBO pkg,
                              int storedFileCount, String filename, String storageKey, String requestTags) {
        skill.setPackageName(frontmatter.getName());
        skill.setTitle(frontmatter.getTitle() == null || frontmatter.getTitle().isBlank()
                ? skill.getTitle() : frontmatter.getTitle());
        skill.setDescription(frontmatter.getDescription() == null
                ? skill.getDescription() : frontmatter.getDescription());
        if (frontmatter.getLicense() != null && !frontmatter.getLicense().isBlank()) {
            skill.setLicense(frontmatter.getLicense());
        }
        if (requestTags != null && !requestTags.isBlank()) {
            skill.setTags(requestTags);
        } else if (frontmatter.getTags() != null && !frontmatter.getTags().isBlank()) {
            skill.setTags(frontmatter.getTags());
        }
        skill.setEntryFile(pkg.getEntryFile());
        skill.setPackageSize((long) pkg.getEntries().values().stream().mapToInt(value -> value.length).sum());
        skill.setFileCount(storedFileCount);
        skill.setStorageKey(storageKey);
        skill.setPackageFilename(filename == null ? "skill.zip" : filename);
        skill.setLatestReadiness(ConfigReadiness.READY);
        skill.setLastUpdaterId(ConfigRules.actor());
        skill.setLastUpdaterName("");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
