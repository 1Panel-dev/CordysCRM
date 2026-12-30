package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Agent 任务运行期站内消息通知请求
 */
@Data
public class AgentTaskNotifyRequest {

    @NotBlank
    @Schema(description = "接收人：用户ID或姓名（姓名会自动转为用户ID）。",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String receiver;

    @NotBlank
    @Schema(description = "通知标题，如「商机跟进提醒」。",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String subject;

    @NotBlank
    @Schema(description = "通知正文，1-2 句中文。",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String content;
}
