package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.dto.AgentFeedbackRequest;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 点踩原因与本地说明分开处理，避免将用户的自由文本发给 Agent。
 */
record AgentFeedback(List<AgentFeedbackReason> reasons, String description) {
    static final AgentFeedback EMPTY = new AgentFeedback(List.of(), null);
    private static final Pattern EDGE_SPACE = Pattern.compile("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$");

    /**
     * 调用外部服务前校验并去重。仅旧版无请求体的调用允许不传任何原因。
     */
    static AgentFeedback parse(AgentFeedbackRequest request) {
        if (request == null) {
            return EMPTY;
        }
        List<AgentFeedbackReason> reasons = request.getReasons();
        String description = trim(request.getDescription());
        String legacy = trim(request.getReason());
        if (legacy != null) {
            if (reasons != null) {
                throw new GenericException(Translator.get("agent.feedback.invalid_reasons"));
            }
            reasons = Arrays.stream(legacy.split("[,，]"))
                    .map(AgentFeedback::trim)
                    .filter(Objects::nonNull)
                    .map(AgentFeedbackReason::fromLabel)
                    .toList();
            // 旧接口允许任意文本，无法识别为标签时整段作为本地说明。
            if (reasons.stream().anyMatch(Objects::isNull)) {
                reasons = List.of(AgentFeedbackReason.OTHER);
                description = legacy;
            }
        }
        if (reasons == null || reasons.isEmpty() || reasons.stream().anyMatch(Objects::isNull)) {
            throw new GenericException(Translator.get("agent.feedback.invalid_reasons"));
        }
        // 兼容旧客户端和取消“其他”后仍携带说明的请求，普通原因只保存标签。
        if (!reasons.contains(AgentFeedbackReason.OTHER)) {
            description = null;
        } else if (description == null) {
            throw new GenericException(Translator.get("agent.feedback.description_required"));
        } else if (description.codePointCount(0, description.length()) > 200) {
            throw new GenericException(Translator.get("agent.feedback.description_too_long"));
        }
        // 相同组合按枚举顺序存储，统计时不因用户选择顺序不同而拆成多组。
        return new AgentFeedback(List.copyOf(EnumSet.copyOf(reasons)), description);
    }

    private static String trim(String value) {
        return value == null ? null : StringUtils.trimToNull(EDGE_SPACE.matcher(value).replaceAll(""));
    }

    String codes() {
        return reasons.isEmpty() ? null : reasons.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    String labels() {
        return reasons.isEmpty() ? null : reasons.stream()
                .map(AgentFeedbackReason::getLabel).collect(Collectors.joining(", "));
    }

    @Override
    public String toString() {
        return "AgentFeedback[reasons=" + reasons + "]";
    }
}
