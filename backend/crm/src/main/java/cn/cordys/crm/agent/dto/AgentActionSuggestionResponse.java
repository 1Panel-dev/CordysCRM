package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "Agent 行动建议列表项")
public class AgentActionSuggestionResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "优先级")
    private Integer priority;

    @Schema(description = "行动主题")
    private String topic;

    @Schema(description = "行动概括")
    private String summary;

    @Schema(description = "多个执行操作项（按钮 label），用逗号分割，如「一键分配,立即跟进」。")
    private String actions;
}
