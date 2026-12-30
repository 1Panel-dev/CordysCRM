package cn.cordys.crm.agent.client;

import cn.cordys.common.util.JSON;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentRunResultTest {

    @Test
    void malformedCompletionNeverBecomesASynchronousAnswer() {
        for (Object output : List.of(Map.of(), Map.of("text", 42), "invalid")) {
            var terminal = new AgentRunClient.RunEvent(1, "run.completed", JSON.toJSONString(Map.of("output", output)));
            assertThrows(IOException.class, () -> AgentRunResult.response(
                    terminal, new AgentRunClient.RunStatus(), null));
        }
    }

    @Test
    void restoredEventsCarryTheOriginalTimestampsAndDispatchIdentity() {
        var snapshot = Map.of("runId", "run", "conversationId", "conv", "requestId", "req",
                "dispatchVersion", 3, "status", "completed", "output", Map.of("text", "完成"),
                "createdAt", "2026-03-02T05:05:00Z", "finishedAt", "2026-03-02T05:05:01.250Z");
        var events = AgentRunResult.restore(snapshot, "run", "conv", "req", false);
        assertEquals(List.of("run.started", "run.completed"),
                events.stream().map(AgentRunClient.RunEvent::event).toList());
        var start = AgentRunResult.eventData(events.getFirst().data());
        assertEquals(snapshot.get("createdAt"), start.get("occurredAt"));
        assertEquals("3", String.valueOf(start.get("dispatchVersion")));
        assertEquals(snapshot.get("finishedAt"), AgentRunResult.eventData(events.getLast().data()).get("finishedAt"));
    }
}
