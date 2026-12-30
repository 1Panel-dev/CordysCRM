package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 一次执行内同一模型的用量汇总，模型被删除时保留历史 ID 和统计值。
 */
@Data
@Schema(description = "AI执行日志模型调用明细")
public class AgentTraceModelUsage {

    @Schema(description = "模型ID")
    private String modelId;

    @Schema(description = "模型展示名称，未配置时使用模型名称")
    private String modelName;

    @Schema(description = "输入Token")
    private Long inputTokens;

    @Schema(description = "输出Token")
    private Long outputTokens;

    @Schema(description = "总Token")
    private Long totalTokens;

    @Schema(description = "模型调用次数")
    private Long callCount;

    @Schema(description = "模型调用失败次数")
    private Long failureCount;

    @Schema(description = "累计模型调用耗时（毫秒）")
    private Long totalLatencyMs;

    @Schema(description = "模型调用成功次数")
    private Long successCount;

    @Schema(description = "模型降级次数")
    private Long fallbackCount;
}
