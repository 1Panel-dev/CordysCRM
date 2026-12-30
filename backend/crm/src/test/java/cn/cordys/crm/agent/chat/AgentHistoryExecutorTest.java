package cn.cordys.crm.agent.chat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentHistoryExecutorTest {

    private final AgentHistoryExecutor history = new AgentHistoryExecutor();
    private final ExecutorService submitters = Executors.newFixedThreadPool(2);
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicInteger completed = new AtomicInteger();
    private final AtomicInteger traceWrites = new AtomicInteger();

    @BeforeEach
    void occupyWorkersAndFillQueue() throws InterruptedException {
        CountDownLatch occupied = new CountDownLatch(AgentHistoryExecutor.WORKERS);
        for (int i = 0; i < AgentHistoryExecutor.WORKERS; i++) {
            history.execute(() -> {
                occupied.countDown();
                try {
                    if (release.await(10, TimeUnit.SECONDS)) {
                        completed.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertTrue(occupied.await(5, TimeUnit.SECONDS));
        for (int i = 1; i < AgentHistoryExecutor.QUEUE_CAPACITY; i++) {
            history.execute(completed::incrementAndGet);
        }
        // 最后一条历史即使在关停排空期间才执行，也应有机会提交日志。
        history.execute(() -> {
            completed.incrementAndGet();
            history.executeTrace("run", "org", 1, traceWrites::incrementAndGet);
        });
    }

    @AfterEach
    void cleanup() {
        release.countDown();
        submitters.shutdownNow();
        history.close();
    }

    @Test
    void largeTraceBudgetDoesNotBlockHistoryOrLeakAfterFailure() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        history.executeTrace("large", "org", AgentHistoryExecutor.TRACE_CONTENT_CHARS, () -> {
            started.countDown();
            try {
                finish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("写入失败");
        });
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            history.executeTrace("over", "org", 1, traceWrites::incrementAndGet);
            assertEquals(1, history.rejectedTraceCount());
        } finally {
            finish.countDown();
        }
        // 两个日志线程都已进入下一项任务，失败任务的 finally 此时一定已执行。
        var ready = new java.util.concurrent.CyclicBarrier(AgentHistoryExecutor.TRACE_WORKERS + 1);
        for (int i = 0; i < AgentHistoryExecutor.TRACE_WORKERS; i++) {
            history.executeTrace("barrier", "org", 0, () -> {
                try {
                    ready.await(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        release.countDown();
        history.close();
        assertEquals(1, traceWrites.get());
        assertEquals(1, history.rejectedTraceCount());
    }

    @Test
    void saturatedPoolWaitsForCapacityWithoutRunningWritesOnSubmitter() throws Exception {
        Future<?> pending = submitWhenFull();
        release.countDown();
        pending.get(5, TimeUnit.SECONDS);
        history.close();
        assertEquals(AgentHistoryExecutor.WORKERS + AgentHistoryExecutor.QUEUE_CAPACITY + 1, completed.get());
    }

    @Test
    void shutdownRejectsWaitingSubmissionsAndDrainsAcceptedWrites() throws Exception {
        Future<?> pending = submitWhenFull();
        Future<?> closing = submitters.submit(history::close);
        ExecutionException error = assertThrows(ExecutionException.class, () -> pending.get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, error.getCause());
        assertFalse(closing.isDone());

        release.countDown();
        closing.get(5, TimeUnit.SECONDS);
        assertEquals(AgentHistoryExecutor.WORKERS + AgentHistoryExecutor.QUEUE_CAPACITY, completed.get());
        assertThrows(RejectedExecutionException.class, () -> history.execute(completed::incrementAndGet));
        assertEquals(1, traceWrites.get());
        assertEquals(0, history.rejectedTraceCount());
        history.executeTrace("late", "org", 1, traceWrites::incrementAndGet);
        assertEquals(1, history.rejectedTraceCount());
        assertEquals(1, traceWrites.get());
    }

    private Future<?> submitWhenFull() throws InterruptedException {
        CountDownLatch submitting = new CountDownLatch(1);
        Future<?> pending = submitters.submit(() -> {
            submitting.countDown();
            history.execute(completed::incrementAndGet);
        });
        assertTrue(submitting.await(5, TimeUnit.SECONDS));
        assertThrows(TimeoutException.class, () -> pending.get(150, TimeUnit.MILLISECONDS));
        assertEquals(0, completed.get());
        return pending;
    }
}
