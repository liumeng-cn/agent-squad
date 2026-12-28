package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.po.KnowledgeSourceItemPO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourcePO;
import com.agentsquad.squad.v2.model.po.KnowledgeSourceTaskPO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceItemVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceTaskVO;
import com.agentsquad.squad.v2.model.vo.KnowledgeSourceVO;
import com.agentsquad.squad.v2.utils.ConfigRules;

/**
 * 知识来源模型转换器
 * <p>
 * 纯内存静态转换来源配置、来源任务与来源对象账本为前端展示视图。
 */
public final class KnowledgeSourceConverter {
    private KnowledgeSourceConverter() {
    }

    /**
     * 来源配置转视图
     */
    public static KnowledgeSourceVO toSourceVO(KnowledgeSourcePO source) {
        if (source == null) {
            return null;
        }
        KnowledgeSourceVO view = new KnowledgeSourceVO();
        view.setSourceId(ConfigRules.text(source.getSourceId()));
        view.setKnowledgeId(ConfigRules.text(source.getKnowledgeId()));
        view.setSourceType(source.getSourceType() == null ? "" : source.getSourceType().name());
        view.setSourceName(source.getSourceName());
        view.setScopeType(source.getScopeType() == null ? "" : source.getScopeType().name());
        view.setAuthMode(source.getAuthMode() == null ? "" : source.getAuthMode().name());
        view.setStatus(source.getStatus() == null ? "" : source.getStatus().name());
        view.setRootLocator(source.getRootLocator());
        view.setCreateTime(source.getCreateTime());
        view.setLastUpdateTime(source.getLastUpdateTime());
        return view;
    }

    /**
     * 来源任务转视图
     */
    public static KnowledgeSourceTaskVO toTaskVO(KnowledgeSourceTaskPO task, KnowledgeSourcePO source) {
        if (task == null) {
            return null;
        }
        KnowledgeSourceTaskVO view = new KnowledgeSourceTaskVO();
        view.setTaskId(ConfigRules.text(task.getTaskId()));
        view.setSourceId(ConfigRules.text(task.getSourceId()));
        view.setSourceName(source == null ? "" : source.getSourceName());
        view.setScopeType(source == null || source.getScopeType() == null ? "" : source.getScopeType().name());
        view.setTaskType(task.getTaskType() == null ? "" : task.getTaskType().name());
        view.setStatus(task.getStatus() == null ? "" : task.getStatus().name());
        view.setStage(task.getStage() == null ? "" : task.getStage().name());
        view.setTotalCount(task.getTotalCount());
        view.setSuccessCount(task.getSuccessCount());
        view.setFailedCount(task.getFailedCount());
        view.setErrorMessage(task.getErrorMessage());
        view.setRetryCount(task.getRetryCount());
        view.setStartedAt(task.getStartedAt());
        view.setFinishedAt(task.getFinishedAt());
        view.setCreateTime(task.getCreateTime());
        view.setLastUpdateTime(task.getLastUpdateTime());
        return view;
    }

    /**
     * 来源对象账本转视图
     */
    public static KnowledgeSourceItemVO toItemVO(KnowledgeSourceItemPO item) {
        if (item == null) {
            return null;
        }
        KnowledgeSourceItemVO view = new KnowledgeSourceItemVO();
        view.setItemId(ConfigRules.text(item.getItemId()));
        view.setSourceId(ConfigRules.text(item.getSourceId()));
        view.setDocId(ConfigRules.text(item.getDocId()));
        view.setParentItemId(ConfigRules.text(item.getParentItemId()));
        view.setSourceObjectId(item.getSourceObjectId());
        view.setSourceObjectType(item.getSourceObjectType());
        view.setSourceUrl(item.getSourceUrl());
        view.setTitle(item.getTitle());
        view.setContentType(item.getContentType());
        view.setLocalStatus(item.getLocalStatus() == null ? "" : item.getLocalStatus().name());
        view.setLastError(item.getLastError());
        view.setCreateTime(item.getCreateTime());
        view.setLastUpdateTime(item.getLastUpdateTime());
        return view;
    }
}
