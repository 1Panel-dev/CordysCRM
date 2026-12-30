package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.client.AgentRunClient;

import java.util.Map;

/**
 * 单次订阅的进度状态。旧事件没有 actionId 时，配对开始与结束帧，重放重置后重新编号。
 */
final class AgentChatProgress {
    private final boolean enabled;
    private final ChatRecordCollector collector;
    private int index;
    private String actionId = "";

    AgentChatProgress(boolean enabled, ChatRecordCollector collector) {
        this.enabled = enabled;
        this.collector = collector;
    }

    void reset() {
        index = 0;
        actionId = "";
    }

    Map<String, Object> step(AgentRunClient.RunEvent event, Map<String, Object> data) {
        if (!enabled) {
            return Map.of();
        }
        long sequence = event.sequence();
        return switch (event.event()) {
            case "reasoning.started" -> AgentChatEventPayload.reasoningProgressData(data, sequence, false);
            case "reasoning.completed" -> AgentChatEventPayload.reasoningProgressData(data, sequence, true);
            case "tool.started" -> tool(data, sequence, false);
            case "tool.completed" -> tool(data, sequence, true);
            default -> Map.of();
        };
    }

    private Map<String, Object> tool(Map<String, Object> data, long sequence, boolean completed) {
        if (data.get("actionId") instanceof String stableId && !stableId.isBlank()) {
            actionId = stableId;
        } else if (!completed || actionId.isEmpty()) {
            actionId = "action-" + ++index;
        }
        Map<String, Object> step = AgentChatEventPayload.toolProgressData(data, actionId, sequence, completed);
        if (completed) {
            collector.recordTool(step);
        }
        return step;
    }
}
