package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
@Schema(description = "恢复流式对话请求")
public class AgentChatReconnectRequest {

    @Schema(description = "对话ID。首帧前断流时可以省略，此时 lastSequence 必须为 0")
    private String conversationId;

    @NotBlank
    @Schema(description = "请求ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String requestId;

    @PositiveOrZero
    @Schema(description = "前端接收的最后事件序号")
    private long lastSequence;

    @Schema(description = "支持以纯文本替换临时正文预览，最终答复仍以完整 chunk 为准")
    private boolean answerPreview;
}
