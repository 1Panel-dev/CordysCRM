package cn.cordys.crm.agent.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentModelUsage;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.HexFormat;
import java.util.List;

import static java.util.Objects.requireNonNullElse;

/**
 * 记录 Agent v1 模型调用及其 Token 用量。
 */
@Slf4j
@Component
public class AgentUsageRecorder {

    /**
     * 全局任务和系统级模型调用统一归入系统用户。
     */
    public static final String SYSTEM_USER = "SYSTEM";

    // DataAccessConfig 根据注入字段的泛型确定持久化实体。
    @Resource
    private BaseMapper<AgentModelUsage> modelUsageMapper;

    /**
     * 已按组织和用户选定的模型 ID 直接计量。成功写入或已计量返回 true，其他情况保留后台恢复记录。
     */
    public boolean recordByModelId(String runId, String userId, String orgId, String modelId,
            boolean successful, ModelTokenUsage tokenUsage) {
        if (StringUtils.isAnyBlank(runId, userId, orgId, modelId)) {
            return false;
        }
        var usage = buildUsage(runId, userId, orgId, modelId, successful, tokenUsage, System.currentTimeMillis());
        try {
            return modelUsageMapper.insert(usage) == 1;
        } catch (DuplicateKeyException replay) {
            // 主键覆盖同一运行、主体和模型的重放。已保存的计数不能被迟到的终态覆盖。
            return true;
        } catch (RuntimeException failure) {
            log.atError().addArgument(runId).addArgument(() -> failure.getClass().getSimpleName())
                    .log("[agent-usage] insert failed: runId={} error={}");
            return false;
        }
    }

    /**
     * 归档与后台调用共用计量口径。仅缺失的计数沿用旧版默认值，保留服务端上报的零次调用。
     * 此处只构造记录，对话消息与用量必须由归档事务一起提交。
     */
    public static AgentModelUsage buildUsage(String runId, String userId, String orgId, String modelId,
            boolean successful, ModelTokenUsage metrics, long now) {
        var usage = new AgentModelUsage();
        // 多实例可能同时消费同一终态，由主键完成原子去重。前缀与旧雪花 ID 区分，不改历史数据。
        String identity = JSON.toJSONString(List.of(orgId, userId, runId, modelId));
        usage.setId("u" + HexFormat.of().formatHex(DigestUtils.sha256(identity), 0, 15));
        usage.setCreateTime(now);
        usage.setRunId(runId);
        usage.setUserId(userId);
        usage.setOrganizationId(orgId);
        usage.setModelId(modelId);
        var reported = metrics == null ? new ModelTokenUsage() : metrics;
        usage.setInputTokens(requireNonNullElse(reported.getInputTokens(), 0L));
        usage.setOutputTokens(requireNonNullElse(reported.getOutputTokens(), 0L));
        usage.setTotalTokens(usage.getInputTokens() + usage.getOutputTokens());
        usage.setCallCount(requireNonNullElse(reported.getCallCount(), 1L));
        usage.setSuccessCount(requireNonNullElse(reported.getSuccessCount(), successful ? 1L : 0L));
        usage.setFailureCount(requireNonNullElse(reported.getFailureCount(), successful ? 0L : 1L));
        usage.setFallbackCount(requireNonNullElse(reported.getFallbackCount(), 0L));
        usage.setTotalLatencyMs(reported.getTotalLatencyMs());
        return usage;
    }
}
