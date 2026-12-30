package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "对话点踩反馈参数")
public class AgentFeedbackRequest {

    @Size(max = 500, message = "点踩原因长度不能超过 500 个字符")
    @Schema(
            description = "点踩原因，可传理解错误、上下文错误、回答不清晰、代码错误、"
                    + "回答不专业、代码格式错误、其他，也支持其他自由文本；可选，最长 500 个字符",
            example = "理解错误",
            maxLength = 500)
    private String reason;
}
