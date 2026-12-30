package cn.cordys.crm.agent.dto;

import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.domain.AgentModel;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;
import lombok.ToString;

import java.util.List;

/**
 * Agent v1 创建运行请求。该 DTO 是 CRM 与 Agent 标准契约之间的唯一出站适配点。
 */
@Getter
@Builder(toBuilder = true)
@ToString
public class AgentRunCreateRequest {

    private static final String OPENAI_COMPATIBLE_PROVIDER = "openai-compatible";
    private static final int DEFAULT_CONTEXT_WINDOW = 32768;

    private String conversationId;
    private String requestId;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long dispatchVersion;
    @JsonIgnore
    @ToString.Exclude
    private String dispatchToken;
    @ToString.Exclude
    private String message;
    @ToString.Exclude
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private AgentChatContext context;
    // 仅交互式续聊派发时填入上一轮的标准原因。补充说明不属于运行协议。
    @ToString.Exclude
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<AgentFeedbackReason> feedbackReasons;
    private boolean progress;
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private boolean richAnswer;
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private boolean answerPreview;
    @ToString.Exclude
    private List<AgentRunAttachment> attachments;
    private Model model;
    @ToString.Exclude
    private List<AgentRunMcpServer> mcpServers;

    public static AgentRunCreateRequest from(
            String conversationId,
            String requestId,
            String message,
            AgentModel selected,
            List<AgentRunAttachment> attachments,
            boolean progress) {
        if (selected == null || !selected.isEnable()) {
            throw new IllegalArgumentException("没有可用的模型");
        }
        return AgentRunCreateRequest.builder()
                .conversationId(conversationId)
                .requestId(requestId)
                .message(message)
                .progress(progress)
                .attachments(attachments)
                .model(Model.builder()
                        .id(selected.getId())
                        .version(selected.getUpdateTime())
                        .provider(OPENAI_COMPATIBLE_PROVIDER)
                        .name(selected.getModelName())
                        .baseUrl(selected.getApiUrl())
                        .contextWindow(DEFAULT_CONTEXT_WINDOW)
                        .apiKey(selected.getApiKey())
                        .build())
                .build();
    }

    @Getter
    @Builder
    @ToString
    public static class Model {
        @JsonIgnore
        private String id;
        @JsonIgnore
        private Long version;
        private String provider;
        private String name;
        private String baseUrl;
        private Integer contextWindow;
        @JsonIgnore
        @ToString.Exclude
        private String apiKey;
    }
}
