package cn.cordys.crm.agent.dto;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;

/**
 * 历史消息响应项。与 AgentMessage 字段一致，仅 content 使用 Object，
 * 便于用户消息在纯文本与结构化片段数组之间切换。
 */
@Data
@Schema(description = "历史消息")
public class AgentMessageHistoryItem extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "对话角色")
    private String role;

    @Schema(description = "执行ID")
    private String runId;

    @Schema(description = "对话ID")
    private String conversationId;

    @Schema(description = "本次调用输入")
    private Long inputTokens;

    @Schema(description = "本次调用输出")
    private Long outputTokens;

    @Schema(description = "本次调用总消耗")
    private Long totalTokens;

    @Schema(description = "消息内容：文本或结构化片段数组的JSON字符串")
    private String content;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "点赞/点踩：true 点赞，false 点踩，null 未评价")
    private Boolean helpful;

    @Schema(description = "助手消息状态：done 已完成，stopped 已停止，failed 失败", allowableValues = {"done", "stopped", "failed"})
    private String status;
}
