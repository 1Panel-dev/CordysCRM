package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.CompressUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentTrace;
import cn.cordys.crm.agent.domain.AgentTraceEvent;
import cn.cordys.crm.agent.dto.AgentTraceEventResponse;
import cn.cordys.crm.agent.dto.AgentTraceModelUsage;
import cn.cordys.crm.agent.dto.AgentTraceQueryRequest;
import cn.cordys.crm.agent.dto.AgentTraceResponse;
import cn.cordys.crm.agent.dto.AgentTraceTokenTotal;
import cn.cordys.crm.agent.mapper.AgentTraceTextHandler;
import cn.cordys.crm.agent.mapper.ExtAgentTraceMapper;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentTraceServiceTest {

    @Test
    void writesBothPublishedTraceSchemasAndCachesDetection() {
        verifySchema(true);
        verifySchema(false);
    }

    @Test
    void batchesDistinctPageRunIdsWithoutLoadingModelDetails() {
        CapturingMapper mapper = new CapturingMapper(false);
        mapper.records = List.of(record("a"), record("b"), record("a"), record("  "));
        AgentTraceTokenTotal total = new AgentTraceTokenTotal();
        total.setRunId("a");
        total.setTotalTokens(70L);
        total.setCallCount(3L);
        total.setFailureCount(1L);
        total.setTotalLatencyMs(340L);
        mapper.totals = List.of(total);
        AgentTraceQueryRequest request = new AgentTraceQueryRequest();
        request.setCurrent(1);
        request.setPageSize(20);

        List<AgentTraceResponse> list;
        try {
            list = new AgentTraceService(mapper).page(request, "org").getList();
        } finally {
            // 桩 Mapper 不会触发 PageHelper 的查询拦截器。
            PageHelper.clearPage();
        }

        assertEquals(1, mapper.batchCount);
        assertEquals(List.of("a", "b"), mapper.batchedRunIds);
        assertEquals("org", mapper.usageOrg);
        assertEquals(0, mapper.modelCount);
        assertEquals(70L, list.getFirst().getTotalTokens());
        assertEquals(3L, list.getFirst().getCallCount());
        assertEquals(1L, list.getFirst().getFailureCount());
        assertEquals(340L, list.get(2).getTotalLatencyMs());
        assertNull(list.get(1).getCallCount());
        assertNull(list.get(3).getTotalTokens());
    }

    @Test
    void computesDetailFromOneScopedModelQueryIncludingDeletedModels() {
        CapturingMapper mapper = new CapturingMapper(true);
        mapper.detail.setRunId("run");
        AgentTraceModelUsage first = usage("enabled", 3L, 4L, 1L, 0L, 120L);
        first.setModelName("模型一");
        AgentTraceModelUsage deleted = usage("deleted", 10L, 8L, 2L, 1L, 305L);
        mapper.usages = List.of(first, deleted);

        AgentTraceEventResponse detail = new AgentTraceService(mapper).getEventDetail("log", "org");

        assertEquals("org", mapper.detailOrg);
        assertEquals("org", mapper.usageOrg);
        assertEquals("run", mapper.modelRunId);
        assertEquals(1, mapper.modelCount);
        assertEquals(0, mapper.batchCount);
        assertEquals(2, detail.getModelUsages().size());
        assertEquals("deleted", detail.getModelUsages().getLast().getModelId());
        assertEquals(13L, detail.getInputTokens());
        assertEquals(12L, detail.getOutputTokens());
        assertEquals(25L, detail.getTotalTokens());
        assertEquals(3L, detail.getCallCount());
        assertEquals(1L, detail.getFailureCount());
        assertEquals(425L, detail.getTotalLatencyMs());
    }

    @Test
    void keepsUnknownTotalsDistinctFromRecordedZeros() {
        CapturingMapper mapper = new CapturingMapper(false);
        mapper.detail.setRunId("run");
        AgentTraceService service = new AgentTraceService(mapper);
        AgentTraceEventResponse unknown = service.getEventDetail("empty", "org");
        assertEquals(List.of(), unknown.getModelUsages());
        assertNull(unknown.getTotalTokens());
        assertNull(unknown.getTotalLatencyMs());

        mapper.usages = List.of(usage("model", 0L, 0L, 1L, 1L, 0L));
        AgentTraceEventResponse failed = service.getEventDetail("failed", "org");
        assertEquals(0L, failed.getTotalTokens());
        assertEquals(1L, failed.getFailureCount());
        assertEquals(0L, failed.getTotalLatencyMs());
    }

    private static AgentTraceResponse record(String runId) {
        AgentTraceResponse record = new AgentTraceResponse();
        record.setRunId(runId);
        return record;
    }

    private static AgentTraceModelUsage usage(String id, long input, long output, long calls, long failures,
            long latencyMs) {
        AgentTraceModelUsage usage = new AgentTraceModelUsage();
        usage.setModelId(id);
        usage.setInputTokens(input);
        usage.setOutputTokens(output);
        usage.setTotalTokens(input + output);
        usage.setCallCount(calls);
        usage.setFailureCount(failures);
        usage.setTotalLatencyMs(latencyMs);
        return usage;
    }

    @Test
    void traceZipKeepsPlainHistoryAndRejectsOversizedOrDamagedArchives() throws Exception {
        assertNull(AgentTraceTextHandler.decode(null));
        byte[] small = "PK 正常文本".getBytes(StandardCharsets.UTF_8);
        assertSame(small, AgentTraceTextHandler.encode(small));
        byte[] random = new byte[4096];
        new java.util.Random(17).nextBytes(random);
        assertSame(random, AgentTraceTextHandler.encode(random));

        String message = "查询本周的商机和跟进情况😀\n".repeat(2000);
        byte[] plain = message.getBytes(StandardCharsets.UTF_8);
        byte[] compressed = AgentTraceTextHandler.encode(plain);
        assertTrue(compressed.length < plain.length);
        assertArrayEquals(plain, (byte[]) CompressUtils.unzip(compressed));
        assertEquals(message, AgentTraceTextHandler.decode(plain));
        assertEquals(message, AgentTraceTextHandler.decode(compressed));
        assertThrows(SQLException.class, () -> AgentTraceTextHandler.decode(new byte[]{'P', 'K', 3, 4}));
        byte[] damaged = java.util.Arrays.copyOf(compressed, compressed.length / 2);
        assertThrows(SQLException.class, () -> AgentTraceTextHandler.decode(damaged));
        byte[] tooLarge = AgentTraceTextHandler.encode(new byte[(1 << 20) + 1]);
        assertThrows(SQLException.class, () -> AgentTraceTextHandler.decode(tooLarge));
    }

    @Test
    void longContentRespectsBothLayoutsWithoutShorteningTheConversation() throws Exception {
        String input = "开头" + "客户😀".repeat(8000) + "关键条件";
        String answer = "回复😀".repeat(8000);
        for (boolean legacy : List.of(true, false)) {
            CapturingMapper mapper = new CapturingMapper(legacy);
            var collector = new ChatRecordCollector("r", "c", input, "u", null, null);
            collector.setResponse(Map.of("output", Map.of("text", answer)));
            var trace = new AgentTrace();
            trace.setId("id");
            new AgentTraceService(mapper).saveTraceWithEvent(trace, collector.traceSnapshot());
            Map<?, ?> body = JSON.parseObject(AgentTraceTextHandler.decode(mapper.event.getTrace()), Map.class);
            if (legacy) {
                assertEquals(5000, mapper.prompt.codePointCount(0, mapper.prompt.length()));
                assertEquals("关键条件", mapper.prompt.substring(mapper.prompt.length() - 4));
                assertEquals(true, body.get("promptTruncated"));
                assertEquals(24006, body.get("promptLength"));
                assertEquals(true, body.get("answerTruncated"));
                assertEquals(24000, body.get("answerLength"));
            } else {
                assertEquals(input, AgentTraceTextHandler.decode(mapper.event.getPrompt()));
                assertEquals(answer, body.get("answer"));
                assertNull(body.get("promptTruncated"));
                assertNull(body.get("answerTruncated"));
            }
            assertEquals(input, collector.getUserMessage());
        }
    }

    private static void verifySchema(boolean legacySchema) {
        CapturingMapper mapper = new CapturingMapper(legacySchema);
        AgentTraceService service = new AgentTraceService(mapper);

        AgentTrace first = new AgentTrace();
        first.setId("00000000000000000000000000000001");
        service.saveTraceWithEvent(first, new ChatRecordCollector("r", "c", "客户问题", "u", null, null).traceSnapshot());
        AgentTrace second = new AgentTrace();
        second.setId("00000000000000000000000000000002");
        service.saveTraceWithEvent(second, new ChatRecordCollector("r", "c", "第二次", "u", null, null).traceSnapshot());

        assertNotNull(first.getId());
        assertEquals(32, first.getId().length());
        assertEquals(1, mapper.schemaDetectionCount);
        assertEquals(legacySchema, mapper.traceLegacySchema);
        assertEquals(legacySchema, mapper.eventLegacySchema);
        assertEquals("第二次", mapper.prompt);
        if (legacySchema) {
            assertNull(mapper.event.getPrompt());
        } else {
            assertArrayEquals("第二次".getBytes(StandardCharsets.UTF_8), mapper.event.getPrompt());
        }
        assertArrayEquals("{}".getBytes(StandardCharsets.UTF_8), mapper.event.getTrace());
        assertEquals(mapper.trace.getId(), mapper.event.getId());
    }

    private static final class CapturingMapper implements ExtAgentTraceMapper {
        private final boolean legacySchema;
        private int schemaDetectionCount;
        private boolean traceLegacySchema;
        private boolean eventLegacySchema;
        private String prompt;
        private AgentTrace trace;
        private AgentTraceEvent event;
        private List<AgentTraceResponse> records = List.of();
        private List<AgentTraceTokenTotal> totals = List.of();
        private List<AgentTraceModelUsage> usages = List.of();
        private final AgentTraceEventResponse detail = new AgentTraceEventResponse();
        private List<String> batchedRunIds;
        private String detailOrg;
        private String usageOrg;
        private String modelRunId;
        private int batchCount;
        private int modelCount;

        private CapturingMapper(boolean legacySchema) {
            this.legacySchema = legacySchema;
        }

        @Override
        public TraceStorage traceStorage() {
            schemaDetectionCount++;
            TraceStorage result = new TraceStorage();
            result.setLegacyPromptLimit(legacySchema ? 5000 : 0);
            result.setPromptBytes(legacySchema ? 20000 : 1048576);
            result.setTraceBytes(legacySchema ? 65535 : 1048576);
            return result;
        }

        @Override
        public int insertTrace(AgentTrace trace, byte[] prompt, boolean legacySchema) {
            this.trace = trace;
            this.prompt = new String(prompt, StandardCharsets.UTF_8);
            traceLegacySchema = legacySchema;
            return 1;
        }

        @Override
        public int insertTraceEvent(AgentTraceEvent event, boolean legacySchema) {
            this.event = event;
            eventLegacySchema = legacySchema;
            return 1;
        }

        @Override
        public List<AgentTraceResponse> page(AgentTraceQueryRequest request, String orgId) {
            return records;
        }

        @Override
        public AgentTraceEventResponse selectTraceDetail(String id, String orgId, boolean legacySchema) {
            detailOrg = orgId;
            return detail;
        }

        @Override
        public List<AgentTraceTokenTotal> sumTokensByRunIds(List<String> runIds, String orgId) {
            batchCount++;
            batchedRunIds = runIds;
            usageOrg = orgId;
            return totals;
        }

        @Override
        public List<AgentTraceModelUsage> sumUsageByModel(String runId, String orgId) {
            modelCount++;
            modelRunId = runId;
            usageOrg = orgId;
            return usages;
        }
    }
}
