package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AgentActionSuggestionSubmitRequest {

    @Schema(description = "用户点选的执行按钮文案",
            example = "查看线索列表",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "label 不能为空")
    private String label;
}
