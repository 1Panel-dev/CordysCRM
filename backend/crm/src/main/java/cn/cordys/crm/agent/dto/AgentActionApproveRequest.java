package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Agent 行动审核请求
 */
@Data
public class AgentActionApproveRequest {

    @Schema(description = "审核类型或者审核目的，如数据更新、发送消息。",
            example = "数据更新")
    private String type;

    @NotBlank
    @Schema(description = "审核人：用户ID或姓名（姓名会自动转为用户ID）。",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String userId;

    @NotBlank
    @Schema(description = "审核主题，概括待确认的动作。",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String topic;

    @Schema(description = "审核概括与影响范围，1-2 句。",
            example = "向 30 个 7 天未回款的客户发送催办消息，影响：客户通知中心 + 短信通道。")
    private String summary;

    @Schema(description = "执行上下文 JSON，含执行条件、动作、目标对象等。",
            example = "{\"action\":\"send_reminder\",\"targets\":[{\"customerId\":\"c-001\",\"amount\":12000}]}")
    private String content;
}
