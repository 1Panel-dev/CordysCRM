package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * Agent模型用量
 */
@Data
@Table(name = "agent_model_usage")
public class AgentModelUsage {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "模型ID")
    private String modelId;

    @Schema(description = "执行ID")
    private String runId;

    @Schema(description = "用户ID")
    private String userId;

    @Schema(description = "输入消耗")
    private Long inputTokens;

    @Schema(description = "输出消耗")
    private Long outputTokens;

    @Schema(description = "总消耗")
    private Long totalTokens;

    @Schema(description = "调用次数")
    private Long callCount;

    @Schema(description = "降级次数")
    private Long fallbackCount;

    @Schema(description = "成功次数")
    private Long successCount;

    @Schema(description = "失败次数")
    private Long failureCount;

    @Schema(description = "总延迟毫秒")
    private Long totalLatencyMs;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "创建时间")
    private Long createTime;
}
