package cn.cordys.crm.agent.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.List;

/**
 * 点踩原因以枚举名存储，保留旧版客户端提交的中英文标签映射。
 */
@Getter
@RequiredArgsConstructor
public enum AgentFeedbackReason {
    UNDERSTANDING("理解错误", "Misunderstood"),
    CONTEXT("上下文错误", "Wrong context"),
    UNCLEAR("回答不清晰", "Unclear answer"),
    CODE("代码错误", "Code issue"),
    UNPROFESSIONAL("回答不专业", "Unprofessional answer"),
    CODE_FORMAT("代码格式错误", "Code formatting issue"),
    OTHER("其他", "Other");

    private final String label;
    private final String englishLabel;

    /**
     * 只接受存储格式中的枚举码。旧数据和未识别的内容不参与后续请求。
     */
    public static List<AgentFeedbackReason> fromCodes(String codes) {
        if (codes == null || codes.isBlank()) {
            return List.of();
        }
        var names = Arrays.asList(codes.split(","));
        return Arrays.stream(values()).filter(reason -> names.contains(reason.name())).toList();
    }

    public static AgentFeedbackReason fromLabel(String text) {
        for (var reason : values()) {
            if (reason.label.equals(text) || reason.englishLabel.equals(text) || reason.name().equals(text)) {
                return reason;
            }
        }
        return null;
    }
}
