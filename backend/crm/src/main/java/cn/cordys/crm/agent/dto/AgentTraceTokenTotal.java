package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 列表按执行 ID 批量汇总的模型用量，避免加载单个模型明细。
 */
@Data
public class AgentTraceTokenTotal {

    @Schema(description = "runId")
    private String runId;

    @Schema(description = "总Token")
    private Long totalTokens;

    @Schema(description = "模型调用次数")
    private Long callCount;

    @Schema(description = "模型调用失败次数")
    private Long failureCount;

    @Schema(description = "累计模型调用耗时（毫秒）")
    private Long totalLatencyMs;
}
