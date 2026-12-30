package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;

@Data
@Table(
        name = "agent_message",
        indexes = {
                @Index(name = "idx_conversation_id", columnList = "conversation_id ASC")
        }
)
public class AgentMessage extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "对话角色")
    private String role;

    @Schema(description = "执行ID")
    private String runId;

    @Schema(description = "登记顺序，同轮用户和助手消息共用，旧消息为空")
    private Long registrationSeq;

    @Schema(description = "对话ID")
    private String conversationId;

    @Schema(description = "本次调用输入")
    private Long inputTokens;

    @Schema(description = "本次调用输出")
    private Long outputTokens;

    @Schema(description = "本次调用总消耗")
    private Long totalTokens;

    @Schema(description = "消息内容")
    private String content;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "点赞/点踩：true 点赞，false 点踩，null 未评价")
    private Boolean helpful;

    @Schema(description = "助手消息状态：done 已完成，stopped 已停止，failed 失败", allowableValues = {"done", "stopped", "failed"})
    private String status;
}
