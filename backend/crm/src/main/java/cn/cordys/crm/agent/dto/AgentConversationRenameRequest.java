package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 对话重命名请求
 */
@Data
public class AgentConversationRenameRequest {

    @NotBlank(message = "标题不能为空")
    @Schema(description = "对话标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;
}
