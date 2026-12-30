package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 同步 Chat 接口响应体 —— 一次性返回完整答案与会话 ID。
 */
@Data
@NoArgsConstructor
@Schema(description = "Agent 对话响应")
public class AgentChatResponse {

    @Schema(description = "完整回复内容")
    private String answer;

    @Schema(description = "会话 ID（首次请求由服务端生成）")
    private String conversationId;

    @Schema(description = "本轮 Agent 执行 ID，用于回读模型用量")
    private String runId;

    @Schema(description = "本轮模型 Token 用量")
    private ModelTokenUsage usage;

    @JsonIgnore
    private String modelId;

    public AgentChatResponse(String answer, String conversationId, String runId) {
        this.answer = answer;
        this.conversationId = conversationId;
        this.runId = runId;
    }
}
