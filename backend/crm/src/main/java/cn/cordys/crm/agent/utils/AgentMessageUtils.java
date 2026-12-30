package cn.cordys.crm.agent.utils;

import org.apache.commons.lang3.StringUtils;

/**
 * Agent 消息处理工具类。
 */
public final class AgentMessageUtils {

    private AgentMessageUtils() {
        // 工具类不应被实例化
    }

    /**
     * 去掉消息里的 MCP 工具引用标记（[[工具名:ID]]），避免其作为普通文本进入执行消息或标题。
     */
    public static String stripMcpRefs(String message) {
        if (StringUtils.isBlank(message)) {
            return message;
        }
        return message.replaceAll("\\[\\[[^]\\[]*]]", StringUtils.EMPTY).trim();
    }
}
