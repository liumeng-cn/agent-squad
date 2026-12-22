package com.agentsquad.squad.v2.converter;

import com.agentsquad.squad.v2.model.po.KnowledgeIndexTaskPO;
import com.agentsquad.squad.v2.utils.ConfigRules;
import com.agentsquad.squad.v2.model.vo.KnowledgeIndexStatusVO;

/**
 * 知识库索引任务转换
 * <p>
 * 投影任务进度与失败原因，切片数量由调用方从切片表统计后传入。
 */
public final class KnowledgeIndexTaskConverter {
    private KnowledgeIndexTaskConverter() {
    }

    /**
     * 投影为任务状态视图
     */
    public static KnowledgeIndexStatusVO toStatusVO(KnowledgeIndexTaskPO task, int segmentCount) {
        KnowledgeIndexStatusVO view = new KnowledgeIndexStatusVO();
        view.setTaskId(ConfigRules.text(task.getTaskId()));
        view.setDocId(ConfigRules.text(task.getDocId()));
        view.setKnowledgeId(ConfigRules.text(task.getKnowledgeId()));
        view.setStatus(task.getStatus());
        view.setStage(task.getStage());
        view.setRetryCount(task.getRetryCount());
        view.setErrorMessage(task.getErrorMessage());
        view.setStartedAt(task.getStartedAt());
        view.setFinishedAt(task.getFinishedAt());
        view.setSegmentCount(segmentCount);
        return view;
    }
}
