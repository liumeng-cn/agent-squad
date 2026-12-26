package com.agentsquad.squad.controller;

import com.agentsquad.squad.common.model.ApiResult;
import com.agentsquad.squad.user.api.enums.PermissionCode;
import com.agentsquad.squad.user.server.annotation.RequirePermission;
import com.agentsquad.squad.v2.service.ModelCallStatisticsService;
import com.agentsquad.squad.v2.model.vo.ModelCallOverviewVO;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模型调用监控接口
 * <p>
 * 返回指标卡片、趋势、分布、消耗排行与最近调用，供监控总览页一次性渲染。
 */
@RestController
@RequestMapping("/model-call-monitors")
public class ModelCallMonitorController {
    @Resource
    private ModelCallStatisticsService statisticsService;

    /**
     * 查询监控总览
     */
    @RequirePermission(PermissionCode.MONITOR_QUERY)
    @GetMapping("/overview")
    public ApiResult<ModelCallOverviewVO> overview(@RequestParam(required = false) Integer windowDays) {
        return ApiResult.success(statisticsService.overview(windowDays));
    }
}
