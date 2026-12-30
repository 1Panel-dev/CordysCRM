package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

import java.util.List;
import java.util.Map;

@Data
@Schema(description = "打断问题回复参数")
public class AgentConfirmRequest {

    @Schema(description = "版本化写入确认的授权编号")
    private String writeId;

    @Schema(description = "当前预览版本")
    private Integer previewVersion;

    @NotNull
    @Schema(
            description = "回复结果：普通问答为 ANSWERED，危险操作确认为 CONFIRMED，取消为 CANCELLED",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "ANSWERED")
    private Outcome outcome;

    @NotNull
    @Size(max = 4)
    @Schema(
            description = "答案映射：ANSWERED 时键为 items[].prompt，值为选项 label 或输入内容；"
                    + "多选使用选项字符串数组；CONFIRMED/CANCELLED 时必须为空对象",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "{\"客户类型\":\"最终客户\",\"意向产品\":[\"产品 A\",\"产品 B\"]}")
    @ToString.Exclude
    private Map<@NotBlank String, Object> answers;

    private static boolean validAnswer(Object answer) {
        if (answer instanceof String text) {
            return !text.isBlank() && text.length() <= 2000;
        }
        // 保留完整选项名，选项中可能含有逗号。字段和候选项由 Agent 对照本次实时表单核验。
        return answer instanceof List<?> choices && !choices.isEmpty()
                && choices.stream().allMatch(item -> item instanceof String label && !label.isBlank())
                && choices.stream().distinct().count() == choices.size();
    }

    @JsonIgnore
    @AssertTrue(message = "请填写有效的回答，确认或取消时答案必须为空")
    public boolean isAnswerFormatValid() {
        if (answers == null || outcome == null) {
            return true; // 必填项由 @NotNull 校验。
        }
        if (outcome != Outcome.ANSWERED) {
            return answers.isEmpty();
        }
        return !answers.isEmpty() && answers.values().stream().allMatch(AgentConfirmRequest::validAnswer);
    }

    public enum Outcome {
        ANSWERED,
        CONFIRMED,
        CANCELLED
    }
}
