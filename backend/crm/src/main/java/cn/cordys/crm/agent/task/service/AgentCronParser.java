package cn.cordys.crm.agent.task.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentChatResponse;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.CronParseResponse;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import lombok.RequiredArgsConstructor;
import org.quartz.CronExpression;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;

/**
 * 通过标准 Agent Run 把自然语言解析为 Quartz Cron。
 */
@Component
@RequiredArgsConstructor
public class AgentCronParser {

    private final AgentRunClient agentRunClient;
    private final AgentUsageRecorder agentUsageRecorder;

    private static String prompt(String text, String timezone) {
        return """
                将下面的自然语言调度描述转换为 Quartz Cron 表达式。
                只输出 JSON，不要调用工具，不要输出 Markdown：
                {"cron":"...","explanation":"...","timezone":"%s","warnings":[]}
                Quartz Cron 必须包含秒字段，日期与星期字段之一使用 ?。
                调度描述：%s
                """.formatted(timezone, text);
    }

    private static CronParseResponse parseResponse(String answer, String timezone) throws IOException {
        String json = extractJson(answer);
        CronParseResponse response;
        try {
            response = JSON.parseObject(json, CronParseResponse.class);
        } catch (Exception e) {
            throw new IOException("Agent 返回的 Cron 结果不是合法 JSON", e);
        }
        if (response == null || response.getCron() == null || !CronExpression.isValidExpression(response.getCron())) {
            throw new IOException("Agent 返回的 Cron 表达式无效");
        }
        if (response.getTimezone() == null || response.getTimezone().isBlank()) {
            response.setTimezone(timezone);
        }
        return response;
    }

    private static String extractJson(String answer) throws IOException {
        if (answer == null) {
            throw new IOException("Agent 未返回 Cron 结果");
        }
        int start = answer.indexOf('{');
        int end = answer.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IOException("Agent 返回的 Cron 结果不是 JSON");
        }
        return answer.substring(start, end + 1);
    }

    public CronParseResponse parse(
            String text,
            String timezone,
            AgentModel model,
            String userId,
            String orgId) throws IOException, InterruptedException {
        String id = UUID.randomUUID().toString();
        AgentRunCreateRequest request = AgentRunCreateRequest.from(
                id,
                UUID.randomUUID().toString(),
                prompt(text, timezone),
                model,
                null,
                false);
        AgentChatResponse response = agentRunClient.callSync(request, userId, orgId);
        agentUsageRecorder.recordByModelId(response.getRunId(), AgentUsageRecorder.SYSTEM_USER, orgId,
                response.getModelId(), true, response.getUsage());
        return parseResponse(response.getAnswer(), timezone);
    }
}
