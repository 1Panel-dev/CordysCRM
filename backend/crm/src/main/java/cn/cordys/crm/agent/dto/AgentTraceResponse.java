package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * AI 执行日志
 */
@Data
@Schema(description = "AI执行日志列表项")
public class AgentTraceResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "名称")
    private String name;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "操作人")
    private String operator;

    @Schema(description = "操作人名称")
    private String operatorName;

    @Schema(description = "操作时间")
    private Long callTime;

    @Schema(description = "runId")
    private String runId;

    @Schema(description = "消耗Token")
    private Long totalTokens;

    @Schema(description = "模型调用次数")
    private Long callCount;

    @Schema(description = "模型调用失败次数")
    private Long failureCount;

    @Schema(description = "累计模型调用耗时（毫秒）")
    private Long totalLatencyMs;
}
