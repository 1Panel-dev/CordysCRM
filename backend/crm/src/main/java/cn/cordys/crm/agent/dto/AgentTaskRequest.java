package cn.cordys.crm.agent.dto;

import cn.cordys.common.groups.Updated;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class AgentTaskRequest {

    @Schema(description = "ID")
    @NotBlank(groups = Updated.class)
    private String id;

    @NotBlank
    @Schema(description = "任务名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank
    @Pattern(regexp = "manual|cron|event")
    @Schema(description = "触发类型", requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"manual", "cron", "event"})
    private String triggerType;

    @Schema(description = "执行条件")
    private String executionCondition;

    @Schema(description = "执行动作")
    private String executionAction;

    @NotBlank
    @Pattern(regexp = "ask|auto|only-analysis")
    @Schema(description = "确认级别", allowableValues = {"ask", "auto", "only-analysis"})
    private String confirmationLevel;

    @Schema(description = "适用模型")
    private String applicableModel;

    @Schema(description = "启用状态")
    private Boolean enable;
}
