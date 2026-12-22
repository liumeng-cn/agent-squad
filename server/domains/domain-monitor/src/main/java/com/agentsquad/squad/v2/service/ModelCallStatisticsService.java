package com.agentsquad.squad.v2.service;

import com.agentsquad.squad.v2.config.properties.ModelCallLogProperties;
import com.agentsquad.squad.v2.enums.ModelCallStatus;
import com.agentsquad.squad.v2.mapper.ModelCallLogMapper;
import com.agentsquad.squad.v2.model.po.ModelCallLogPO;
import com.agentsquad.squad.v2.utils.TenantContextUtils;
import com.agentsquad.squad.v2.model.vo.ModelCallDistributionItemVO;
import com.agentsquad.squad.v2.model.vo.ModelCallMetricCardVO;
import com.agentsquad.squad.v2.model.vo.ModelCallOverviewVO;
import com.agentsquad.squad.v2.model.vo.ModelCallRecentItemVO;
import com.agentsquad.squad.v2.model.vo.ModelCallTrendPointVO;
import com.agentsquad.squad.v2.model.vo.ModelCallUsageItemVO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 模型调用统计服务
 * <p>
 * 在应用侧完成聚合而非数据库分组：日志量级可控，且需要与前端图表结构一一对应，便于扩展与调试。
 */
@Service
public class ModelCallStatisticsService {
    private static final DateTimeFormatter DATE_LABEL = DateTimeFormatter.ofPattern("MM-dd");

    private static final int TOP_MODEL_LIMIT = 8;

    private static final int RECENT_LIMIT = 10;

    @Resource
    private ModelCallLogProperties properties;

    @Resource
    private ModelCallLogMapper logs;

    /**
     * 构建监控总览
     */
    public ModelCallOverviewVO overview(Integer windowDays) {
        int days = resolveWindowDays(windowDays);
        LocalDate start = LocalDate.now().minusDays(days - 1L);
        List<ModelCallLogPO> records = logs.selectWindow(TenantContextUtils.resolveQueryTenantId(null),
                start.atStartOfDay(ZoneId.systemDefault()).toInstant());
        ModelCallOverviewVO view = new ModelCallOverviewVO();
        view.setWindowDays(days);
        view.setMetrics(buildMetrics(records));
        view.setTrend(buildTrend(records, start, days));
        view.setProviderDistribution(buildDistribution(records, ModelCallLogPO::getProvider));
        view.setCallTypeDistribution(buildDistribution(records,
                item -> item.getCallType() == null ? "" : item.getCallType().getCode()));
        view.setSceneDistribution(buildDistribution(records, ModelCallLogPO::getScene));
        view.setTopModels(buildTopModels(records));
        view.setRecentCalls(buildRecentCalls(records));
        return view;
    }

    /**
     * 解析统计窗口，非法值回退默认值并限制上限
     */
    private int resolveWindowDays(Integer windowDays) {
        if (windowDays == null || windowDays <= 0) {
            return properties.getDefaultWindowDays();
        }
        return Math.min(windowDays, properties.getMaxWindowDays());
    }

    /**
     * 指标卡片：调用总量、Token 消耗、平均耗时、成功率
     */
    private List<ModelCallMetricCardVO> buildMetrics(List<ModelCallLogPO> records) {
        long callCount = records.size();
        long tokenCount = records.stream().mapToLong(item -> item.getTotalToken() == null ? 0L : item.getTotalToken()).sum();
        long errorCount = records.stream().filter(item -> item.getStatus() == ModelCallStatus.ERROR).count();
        long avgDuration = (long) records.stream().mapToLong(ModelCallLogPO::getDurationMs).average().orElse(0D);
        double successRate = callCount == 0 ? 100D : (callCount - errorCount) * 100D / callCount;
        List<ModelCallMetricCardVO> metrics = new ArrayList<>();
        metrics.add(metric("调用总量", formatCount(callCount), "统计窗口内的模型调用次数", "primary"));
        metrics.add(metric("Token 消耗", formatCount(tokenCount), "输入与输出 Token 合计", "success"));
        metrics.add(metric("平均耗时", avgDuration + " ms", "单次模型调用的平均响应时间", "warning"));
        metrics.add(metric("调用成功率", String.format("%.1f%%", successRate),
                errorCount == 0 ? "当前窗口无失败调用" : "失败 " + errorCount + " 次",
                errorCount == 0 ? "success" : "error"));
        return metrics;
    }

    /**
     * 构造指标卡片
     */
    private ModelCallMetricCardVO metric(String label, String value, String hint, String tone) {
        ModelCallMetricCardVO card = new ModelCallMetricCardVO();
        card.setLabel(label);
        card.setValue(value);
        card.setHint(hint);
        card.setTone(tone);
        return card;
    }

    /**
     * 按天补齐趋势点，保证图表连续
     */
    private List<ModelCallTrendPointVO> buildTrend(List<ModelCallLogPO> records, LocalDate start, int days) {
        Map<String, long[]> daily = new LinkedHashMap<>();
        for (int offset = 0; offset < days; offset++) {
            daily.put(start.plusDays(offset).format(DATE_LABEL), new long[2]);
        }
        ZoneId zone = ZoneId.systemDefault();
        for (ModelCallLogPO item : records) {
            String label = item.getCreateTime().atZone(zone).toLocalDate().format(DATE_LABEL);
            long[] point = daily.computeIfAbsent(label, key -> new long[2]);
            point[0]++;
            point[1] += item.getTotalToken() == null ? 0L : item.getTotalToken();
        }
        List<ModelCallTrendPointVO> trend = new ArrayList<>();
        daily.forEach((label, point) -> {
            ModelCallTrendPointVO item = new ModelCallTrendPointVO();
            item.setDate(label);
            item.setCallCount(point[0]);
            item.setTokenCount(point[1]);
            trend.add(item);
        });
        return trend;
    }

    /**
     * 按维度聚合分布并降序输出
     */
    private List<ModelCallDistributionItemVO> buildDistribution(List<ModelCallLogPO> records,
                                                               Function<ModelCallLogPO, String> dimension) {
        Map<String, long[]> grouped = new LinkedHashMap<>();
        for (ModelCallLogPO item : records) {
            String name = dimension.apply(item);
            String label = name == null || name.isBlank() ? "未标注" : name;
            long[] counter = grouped.computeIfAbsent(label, key -> new long[2]);
            counter[0]++;
            counter[1] += item.getTotalToken() == null ? 0L : item.getTotalToken();
        }
        return grouped.entrySet().stream()
                .sorted((left, right) -> Long.compare(right.getValue()[0], left.getValue()[0]))
                .map(entry -> {
                    ModelCallDistributionItemVO item = new ModelCallDistributionItemVO();
                    item.setName(entry.getKey());
                    item.setCallCount(entry.getValue()[0]);
                    item.setTokenCount(entry.getValue()[1]);
                    return item;
                }).toList();
    }

    /**
     * 模型消耗排行
     */
    private List<ModelCallUsageItemVO> buildTopModels(List<ModelCallLogPO> records) {
        Map<String, List<ModelCallLogPO>> grouped = records.stream()
                .collect(Collectors.groupingBy(item -> item.getModelName() == null || item.getModelName().isBlank()
                        ? "未标注" : item.getModelName(), LinkedHashMap::new, Collectors.toList()));
        return grouped.entrySet().stream()
                .map(entry -> {
                    List<ModelCallLogPO> items = entry.getValue();
                    ModelCallUsageItemVO item = new ModelCallUsageItemVO();
                    item.setModelName(entry.getKey());
                    item.setModelId(items.get(0).getModelId() == null ? "" : items.get(0).getModelId().toString());
                    item.setProvider(items.get(0).getProvider());
                    item.setCallCount(items.size());
                    item.setTokenCount(items.stream().mapToLong(value -> value.getTotalToken() == null ? 0L : value.getTotalToken()).sum());
                    item.setErrorCount(items.stream().filter(value -> value.getStatus() == ModelCallStatus.ERROR).count());
                    item.setAvgDuration((long) items.stream().mapToLong(ModelCallLogPO::getDurationMs).average().orElse(0D));
                    return item;
                })
                .sorted(Comparator.comparingLong(ModelCallUsageItemVO::getTokenCount).reversed())
                .limit(TOP_MODEL_LIMIT)
                .toList();
    }

    /**
     * 最近调用记录
     */
    private List<ModelCallRecentItemVO> buildRecentCalls(List<ModelCallLogPO> records) {
        return records.stream().limit(RECENT_LIMIT).map(item -> {
            ModelCallRecentItemVO view = new ModelCallRecentItemVO();
            view.setModelName(item.getModelName());
            view.setProvider(item.getProvider());
            view.setCallType(item.getCallType() == null ? "" : item.getCallType().getCode());
            view.setScene(item.getScene());
            view.setStatus(item.getStatus() == null ? "" : item.getStatus().getCode());
            view.setTotalToken(item.getTotalToken());
            view.setDuration(item.getDurationMs());
            view.setCreateTime(item.getCreateTime().toEpochMilli());
            return view;
        }).toList();
    }

    /**
     * 大数值格式化为千分位
     */
    private String formatCount(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }
}
