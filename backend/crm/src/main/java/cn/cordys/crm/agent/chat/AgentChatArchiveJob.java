package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.domain.AgentChatArchive;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 只核对已派发且未归档的原运行。无法证明终态时保留登记，绝不创建运行、回答交互或调用业务工具。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentChatArchiveJob {

    private static final int BATCH_SIZE = 16;
    private static final int WORKERS = 2;
    private final ExtAgentChatRequestMapper requests;
    private final AgentChatDispatchService dispatches;
    private final AgentRunClient client;
    private final AgentChatHistory history;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(WORKERS, WORKERS, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(BATCH_SIZE), Thread.ofPlatform().name("agent-archive-", 0)
            .inheritInheritableThreadLocals(false).daemon(true).factory());

    /**
     * 补绑前核实原请求、会话和派发版本。
     */
    private static String verifyIdentity(AgentChatArchive item, Map<String, Object> result) {
        if (result == null || !item.requestId().equals(result.get("requestId"))
                || !item.conversationId().equals(result.get("conversationId"))
                || !matchesVersion(item.dispatchVersion(), result.get("dispatchVersion"))
                || !(result.get("runId") instanceof String runId) || !matchesRunId(item.runId(), runId)) {
            throw new IllegalStateException("归档快照与登记不匹配");
        }
        return runId;
    }

    private static boolean matchesRunId(String expected, String runId) {
        return AgentChatDispatchService.validRunId(runId) && (expected == null || expected.equals(runId));
    }

    // 不用 Number.longValue()，避免截断小数后误认版本。
    private static boolean matchesVersion(long expected, Object value) {
        return value instanceof Number version && Long.toString(expected).equals(version.toString());
    }

    /**
     * 运行中只能绑定。缺失或损坏的终态既不能绑定，也不能写为失败历史。
     */
    private static String verifyStatus(Map<String, Object> result) {
        String status = String.valueOf(result.get("status"));
        if (!"running".equals(status) && !AgentRunResult.validTerminal(result, status)) {
            throw new IllegalStateException("原运行状态或结果不完整");
        }
        return status;
    }

    /**
     * 不占用正常归档线程等待 HTTP。上一批仍在处理时跳过本轮，候选中不含正文、配置或凭据。
     */
    @Scheduled(initialDelay = 10_000, fixedDelay = 5_000)
    void scan() {
        if (workers.isShutdown() || workers.getActiveCount() != 0 || !workers.getQueue().isEmpty()) {
            return;
        }
        try {
            for (var item : requests.dueArchives(System.currentTimeMillis(), BATCH_SIZE)) {
                workers.execute(() -> reconcile(item));
            }
        } catch (RejectedExecutionException e) {
            // 被拒绝的任务尚未领取，留给下一轮扫描。正常关闭不记为故障。
            if (!workers.isShutdown()) {
                log.warn("[agent-archive] worker queue full, deferring unclaimed requests");
            }
        } catch (RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-archive] scan failed: {}");
        }
    }

    @PreDestroy
    void close() {
        workers.shutdownNow();
    }

    /**
     * 领取时预先写入下一次可补查时间。多实例读到同一批时只有更新成功者允许发起查询。
     */
    void reconcile(AgentChatArchive item) {
        long now = System.currentTimeMillis();
        if (item.archiveDueAt() > now) {
            return;
        }
        long next = now + Math.min(TimeUnit.HOURS.toMillis(3), 30_000L << Math.min(item.archiveAttempts(), 9));
        try {
            if (requests.claimArchive(item, next) != 1) {
                return;
            }
            Map<String, Object> result = client.readArchiveSnapshot(
                    item.runId(), item.requestId(), item.userId(), item.organizationId());
            String runId = verifyIdentity(item, result);
            String status = verifyStatus(result);
            if (item.runId() == null) {
                // 创建响应丢失时，以相同派发版本补绑首个运行。已有取消意向不等于取消终态。
                var run = new AgentRunClient.RunStatus();
                run.setRunId(runId);
                run.setConversationId(item.conversationId());
                run.setRequestId(item.requestId());
                run.setDispatchVersion(item.dispatchVersion());
                dispatches.bind(item.key(), item.conversationId(), item.dispatchVersion(), run);
            }
            if ("running".equals(status)) {
                return;
            }
            // 再查一次确认尚未归档、删除或被新的补查接管，避免提前加载大字段。
            var snapshot = requests.archiveInput(item, runId, next);
            if (snapshot != null) {
                history.archiveSnapshot(item, runId, snapshot, result);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.atWarn().addArgument(item::registrationSeq).addArgument(() -> item.archiveAttempts() + 1)
                    .addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-archive] deferred: seq={} attempt={} error={}");
        }
    }
}
