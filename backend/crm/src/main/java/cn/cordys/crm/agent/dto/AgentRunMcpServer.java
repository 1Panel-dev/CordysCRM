package cn.cordys.crm.agent.dto;

import java.util.Map;

/**
 * 仅用于当前运行的远程 MCP 配置，不写入对话历史或日志。
 */
public record AgentRunMcpServer(String name, String type, String url, Map<String, String> headers) {
    @Override
    public String toString() {
        return "AgentRunMcpServer[配置已隐藏]";
    }
}
