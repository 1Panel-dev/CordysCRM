package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * AI 执行日志详情，包含原始输入、响应记录和本次执行的模型用量明细。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "AI执行日志详情")
public class AgentTraceEventResponse extends AgentTraceResponse {

    @Schema(description = "调用IP")
    private String callIp;

    @Schema(description = "输入Token")
    private Long inputTokens;

    @Schema(description = "输出Token")
    private Long outputTokens;

    @Schema(description = "按模型汇总的调用明细")
    private List<AgentTraceModelUsage> modelUsages = List.of();

    @Schema(description = "原始输入")
    private String prompt;

    @Schema(description = "响应内容")
    private String trace;
}
