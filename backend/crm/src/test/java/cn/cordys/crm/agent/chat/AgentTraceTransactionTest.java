package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.domain.AgentTrace;
import cn.cordys.crm.agent.mapper.ExtAgentTraceMapper;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.MethodBeforeAdvice;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 使用真实 Spring 事务代理和受控 JDBC 连接，验证对话历史与执行日志的提交顺序。 */
class AgentTraceTransactionTest {

    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    private final RecordingDataSource dataSource = new RecordingDataSource();
    private final DataSourceTransactionManager manager = new DataSourceTransactionManager(dataSource);
    private final AgentHistoryExecutor executor = new AgentHistoryExecutor();
    private String failAt;
    private boolean replay;

    @AfterEach
    void cleanup() {
        executor.close();
    }

    @Test
    void historyCommitsAndReleasesBeforeTrace() {
        save(archiver());
        executor.close();

        assertEquals(List.of("borrow", "history", "commit", "close",
                "borrow", "traceStorage", "insertTrace", "insertTraceEvent", "commit", "close"), calls);
    }

    @Test
    void replayDoesNotWriteAnotherTrace() {
        replay = true;
        save(archiver());
        executor.close();

        assertEquals(List.of("borrow", "history", "commit", "close"), calls);
    }

    @Test
    void detailFailureRollsBackOnlyTrace() {
        failAt = "insertTraceEvent";
        save(archiver());
        executor.close();

        assertEquals(List.of("borrow", "history", "commit", "close",
                "borrow", "traceStorage", "insertTrace", "insertTraceEvent", "rollback", "close"), calls);
    }

    @Test
    void failedHistoryDoesNotWriteSuccessTrace() {
        failAt = "history";
        save(archiver());
        executor.close();

        assertEquals(List.of("borrow", "history", "rollback", "close"), calls);
    }

    @Test
    void concurrentFirstWritesReadStorageOnce() throws Exception {
        var service = archiver();
        int sessions = 4;
        var ready = new CyclicBarrier(sessions);
        try (var pool = Executors.newFixedThreadPool(sessions)) {
            List<Future<?>> writes = new ArrayList<>();
            for (int i = 0; i < sessions; i++) {
                writes.add(pool.submit(() -> {
                    ready.await(5, TimeUnit.SECONDS);
                    save(service);
                    return null;
                }));
            }
            for (Future<?> write : writes) {
                write.get(10, TimeUnit.SECONDS);
            }
        }
        executor.close();
        assertEquals(1, Collections.frequency(calls, "traceStorage"));
        assertEquals(sessions, Collections.frequency(calls, "insertTraceEvent"));
        assertEquals(sessions * 2, Collections.frequency(calls, "commit"));
        assertEquals(sessions * 2, Collections.frequency(calls, "close"));
    }

    @Test
    void lockedTraceTableAndFullQueueDoNotDelayHistory() throws Exception {
        var locked = new CountDownLatch(AgentHistoryExecutor.TRACE_WORKERS);
        var release = new CompletableFuture<Void>();
        var service = archiver(() -> {
            locked.countDown();
            release.orTimeout(10, TimeUnit.SECONDS).join();
        });
        int accepted = AgentHistoryExecutor.TRACE_WORKERS + AgentHistoryExecutor.TRACE_QUEUE_CAPACITY;
        var histories = new CountDownLatch(accepted + 1);
        try {
            for (int i = 0; i < accepted + 1; i++) {
                executor.execute(() -> {
                    save(service);
                    histories.countDown();
                });
            }
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            assertTrue(histories.await(2, TimeUnit.SECONDS));
            assertEquals(accepted + 1, Collections.frequency(calls, "history"));
            assertEquals(accepted + 1, Collections.frequency(calls, "commit"));
            assertEquals(AgentHistoryExecutor.TRACE_WORKERS, Collections.frequency(calls, "insertTrace"));
            assertEquals(1, executor.rejectedTraceCount());
        } finally {
            release.complete(null);
            executor.close();
        }
        assertEquals(accepted, Collections.frequency(calls, "insertTraceEvent"));
    }

    private static void save(AgentChatHistory service) {
        var collector = new ChatRecordCollector("request", "conversation", "问题", "user", null, null);
        collector.setRunId("run");
        collector.completeAnswer(Map.of(), "答复");
        service.saveHistory(collector, "user", "org");
    }

    private AgentChatHistory archiver() {
        return archiver(() -> {});
    }

    private AgentChatHistory archiver(Runnable insertTrace) {
        // 保留生产方法的事务注解，仅替换事务内的消息和用量写入，避免依赖全局 ID 生成器。
        var history = transactional(new AgentConversationService());
        history.addAdvice((MethodInterceptor) invocation -> {
            assertEquals("saveHistory", invocation.getMethod().getName());
            assertTrue(TransactionSynchronizationManager.hasResource(dataSource));
            record("history");
            return !replay;
        });
        var trace = transactional(new AgentTraceService(mapper(insertTrace)));
        trace.addAdvice((MethodBeforeAdvice) (method, args, target) -> ((AgentTrace) args[0]).setId("trace"));

        var archiver = new AgentChatHistory((AgentConversationService) history.getProxy(), executor,
                (AgentTraceService) trace.getProxy(), null);
        return (AgentChatHistory) transactional(archiver).getProxy();
    }

    private ProxyFactory transactional(Object target) {
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource(false));
        var factory = new ProxyFactory(target);
        factory.addAdvice(interceptor);
        return factory;
    }

    private ExtAgentTraceMapper mapper(Runnable insertTrace) {
        return stub(ExtAgentTraceMapper.class, (proxy, method, args) -> {
            var holder = (ConnectionHolder) TransactionSynchronizationManager.getResource(dataSource);
            assertTrue(holder != null && holder.hasTimeout() && holder.getTimeToLiveInSeconds() <= 3);
            record(method.getName());
            return switch (method.getName()) {
                case "traceStorage" -> {
                    var storage = new ExtAgentTraceMapper.TraceStorage();
                    storage.setLegacyPromptLimit(0);
                    storage.setPromptBytes(65_535);
                    storage.setTraceBytes(65_535);
                    yield storage;
                }
                case "insertTrace" -> {
                    insertTrace.run();
                    yield 1;
                }
                case "insertTraceEvent" -> 1;
                default -> throw new AssertionError(method);
            };
        });
    }

    private void record(String step) {
        calls.add(step);
        if (step.equals(failAt)) {
            throw new IllegalStateException("模拟失败 " + step);
        }
    }

    private final class RecordingDataSource extends AbstractDataSource {
        @Override
        public Connection getConnection() {
            record("borrow");
            return stub(Connection.class, (proxy, method, args) -> switch (method.getName()) {
                case "getAutoCommit" -> true;
                case "getTransactionIsolation" -> Connection.TRANSACTION_REPEATABLE_READ;
                case "setTransactionIsolation" -> null;
                case "isReadOnly" -> false;
                case "setAutoCommit" -> null;
                case "toString" -> "trace-test";
                case "commit", "close", "rollback" -> {
                    record(method.getName());
                    yield null;
                }
                default -> throw new AssertionError(method);
            });
        }

        @Override
        public Connection getConnection(String username, String password) {
            return getConnection();
        }
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
