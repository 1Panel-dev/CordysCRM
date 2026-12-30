package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import lombok.Data;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

@Data
@Schema(description = "对话请求参数")
public class AgentChatRequest {

    @Schema(description = "对话ID (历史对话需要传递)")
    private String conversationId;

    @Schema(description = "请求级幂等键(本轮唯一,用于未产生 runId 前定位取消与保存);为空时由服务端生成")
    private String requestId;

    @Schema(description = "对话消息，仅发送附件时可为空")
    private String message;

    @Valid
    @ToString.Exclude
    @Schema(description = "当前页面及明确引用的业务对象")
    private AgentChatContext context;

    @Schema(description = "模型名（暂时保留）")
    private String modelName;

    @Schema(description = "本次对话选择的模型ID")
    private String modelId;

    @Schema(description = "是否启用链路事件 (暂时保留)")
    private boolean trace = true;

    @Schema(description = "是否启用执行过程 (暂时保留)")
    private boolean progress = true;

    @Schema(description = "流式聊天客户端是否支持带业务来源的答复")
    private boolean richAnswer;

    @Schema(description = "支持以纯文本替换临时正文预览，最终答复仍以完整 chunk 为准")
    private boolean answerPreview;

    @Schema(description = "对话附件ID集合")
    private List<String> attachmentIds;

    @Schema(description = "对话图片ID集合")
    private List<String> picIds;

    @Schema(description = "对话选择的MCP工具ID集合")
    private List<String> mcpIds;

    @JsonIgnore
    @AssertTrue(message = "选择外部 MCP 时不能携带 CRM 页面上下文")
    public boolean isContextAllowed() {
        return context == null || mcpIds == null || mcpIds.isEmpty();
    }

    @JsonIgnore
    @AssertTrue(message = "消息和附件不能同时为空")
    public boolean isInputPresent() {
        return StringUtils.isNotBlank(message) || (attachmentIds != null && !attachmentIds.isEmpty())
                || (picIds != null && !picIds.isEmpty());
    }
}
