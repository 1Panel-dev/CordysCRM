package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentActionSuggestionRequest {

    @Schema(description = "优先级：1 低、2 中、3 高",
            example = "2",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer priority;

    @Schema(description = "建议主题")
    private String topic;

    @Schema(description = "建议概括")
    private String summary;

    @Schema(description = "执行上下文 JSON，含条件、动作、目标对象等")
    private String content;

    @Schema(description = "执行按钮，多个用逗号分隔，如「一键分配,立即跟进」",
            example = "一键分配,立即跟进")
    private String actions;
}
