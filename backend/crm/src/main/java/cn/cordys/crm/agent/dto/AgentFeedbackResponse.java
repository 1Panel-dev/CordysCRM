package cn.cordys.crm.agent.dto;

import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "当前有效的点踩反馈")
public record AgentFeedbackResponse(String id, long feedbackTime, String userName, List<AgentFeedbackReason> reasons,
                                    String description, String modelName, String conversationTitle) {

    @Schema(description = "反馈总数及各标签命中数，一条反馈可命中多个标签")
    public record Stats(long total, Map<AgentFeedbackReason, Long> counts) {
    }

    @Schema(description = "反馈对应的一轮问答及可用的工具执行摘要")
    public record Detail(String question, String answer,
                         @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Progress> progress) {

        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "工具执行展示帧，按原事件序号排列")
        public record Progress(int schemaVersion, long sequence, String actionId, String actionTitle, String stage,
                               String status, Details details, Long durationMs) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "工具输入和输出的公开摘要")
        public record Details(String input, String output) {
        }
    }
}
