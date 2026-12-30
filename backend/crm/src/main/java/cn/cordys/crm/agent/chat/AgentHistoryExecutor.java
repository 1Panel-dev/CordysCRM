package cn.cordys.crm.agent.chat;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 长连接、历史写入和执行日志彼此隔离。每实例最多同时执行 4 个历史事务和 2 个日志事务。
 */
@Slf4j
@Component
public class AgentHistoryExecutor {

    static final int WORKERS = 4;
    static final int QUEUE_CAPACITY = 64;

    static final int TRACE_WORKERS = 2;
    // 排队任务只保留日志快照，避免滞留原始响应、对话上下文和消息缓冲区。
    static final int TRACE_QUEUE_CAPACITY = 128;
    // 条数限制用于短请求突发，另按 UTF-16 单元限制在途输入与回答，正文最多约 32 MiB。
    static final int TRACE_CONTENT_CHARS = 16 * 1024 * 1024;
    private final Semaphore contentBudget = new Semaphore(TRACE_CONTENT_CHARS);

    private final AtomicLong rejectedTraces = new AtomicLong();
    private final ThreadPoolTaskExecutor history = pool("agent-history-", WORKERS, QUEUE_CAPACITY,
            AgentHistoryExecutor::awaitCapacity);
    private final ThreadPoolTaskExecutor traces = pool("agent-trace-", TRACE_WORKERS, TRACE_QUEUE_CAPACITY,
            new ThreadPoolExecutor.AbortPolicy());

    private static ThreadPoolTaskExecutor pool(String prefix, int workers, int capacity,
            RejectedExecutionHandler handler) {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(capacity);
        // 写入任务显式携带用户和组织，避免池线程继承首次提交请求的组织上下文。
        executor.setThreadFactory(Thread.ofPlatform().name(prefix, 0)
                .inheritInheritableThreadLocals(false).daemon(true).factory());
        executor.setRejectedExecutionHandler(handler);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    private static void awaitCapacity(Runnable task, ThreadPoolExecutor pool) {
        try {
            while (!pool.isShutdown()) {
                if (pool.getQueue().offer(task, 100, TimeUnit.MILLISECONDS)) {
                    // 等待期间可能开始关停。若已被工作线程取走，任务仍算提交成功。
                    if (!pool.isShutdown() || !pool.remove(task)) {
                        return;
                    }
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("等待对话历史写入队列时被中断", e);
        }
        throw new RejectedExecutionException("对话历史写入线程池已关闭");
    }

    /**
     * 仅由对话结束回调提交，队列满时等待空位。写入任务不得递归提交到本池。
     *
     * @throws RejectedExecutionException 执行器已关闭或提交线程等待时被中断
     */
    public void execute(Runnable task) {
        history.execute(task);
    }

    /**
     * 日志拥塞时拒绝并告警，历史工作线程不等待队列空位，也不代写日志。
     */
    void executeTrace(String runId, String orgId, int contentChars, Runnable task) {
        if (!contentBudget.tryAcquire(contentChars)) {
            rejectTrace(runId, orgId, "content_limit");
            return;
        }
        try {
            traces.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    log.atWarn().addArgument(runId).addArgument(orgId).addArgument(() -> e.getClass().getSimpleName())
                            .log("[agent-chat] save trace failed: runId={} orgId={} error={}");
                } finally {
                    contentBudget.release(contentChars);
                }
            });
        } catch (RejectedExecutionException e) {
            contentBudget.release(contentChars);
            String reason = traces.getThreadPoolExecutor().isShutdown() ? "shutdown" : "queue_full";
            rejectTrace(runId, orgId, reason);
        }
    }

    private void rejectTrace(String runId, String orgId, String reason) {
        long rejected = rejectedTraces.incrementAndGet();
        log.warn("[agent-chat] trace rejected: runId={} orgId={} reason={} rejectedTotal={}",
                runId, orgId, reason, rejected);
    }

    long rejectedTraceCount() {
        return rejectedTraces.get();
    }

    @PreDestroy
    public void close() {
        // 历史任务完成后仍要提交日志，最后才停止日志接收并等待排空。
        history.shutdown();
        traces.shutdown();
    }
}
