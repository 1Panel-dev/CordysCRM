package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.INVALID_REPLAY;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.rejected;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.runFrame;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.sse;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.stopped;

/**
 * 一次只读续接。只在尚无首帧、尚未确认派发时重查原请求，不重新创建、提交或保存历史。
 */
@Slf4j
@RequiredArgsConstructor
final class AgentChatReplay {

    private final Key key;
    private final AgentRunClient agentRunClient;
    private final AgentConversationService agentConversationService;
    private final AgentChatDispatchService dispatches;
    private final AgentActionService actions;

    Flux<ServerSentEvent<String>> reconnect(String conversationId, long lastSequence, boolean answerPreview) {
        String requestedConversation = StringUtils.isBlank(conversationId) ? null : conversationId;
        return Flux.defer(() -> resumeRegistered(requestedConversation, lastSequence, answerPreview))
                .subscribeOn(Schedulers.boundedElastic())
                // accepted 可能早于 Cockpit 建立索引。只在输出首帧之前重查原登记，不重试创建或订阅。
                .retryWhen(Retry.backoff(3, Duration.ofMillis(200))
                        .filter(DispatchPendingException.class::isInstance)
                        .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
                .onErrorResume(DispatchPendingException.class,
                        error -> Flux.just(sse("error", "请求已登记，尚未派发", null)))
                .onErrorResume(error -> Flux.just(sse("error", "恢复对话流失败，请稍后重试", conversationId)))
                .takeUntil(event -> Strings.CI.equalsAny(event.event(), "done", "error"));
    }

    private Flux<ServerSentEvent<String>> resumeRegistered(
            String conversationId, long lastSequence, boolean answerPreview) {
        AgentChatDispatch entry = dispatches.find(key);
        if (entry == null || (entry.getDispatchState() == State.CANCELLED && entry.getConversationId() == null)) {
            // 仅凭提前取消的占位无法判断旧运行是否已经停止，只读查询原运行。
            return resumeLegacy(conversationId, lastSequence);
        }
        if (conversationId != null && entry.getConversationId() != null
                && !conversationId.equals(entry.getConversationId())) {
            return Flux.just(sse("error", INVALID_REPLAY, null));
        }
        return replay(entry, conversationId, lastSequence, answerPreview);
    }

    private Flux<ServerSentEvent<String>> replay(
            AgentChatDispatch entry, String conversationId, long lastSequence, boolean answerPreview) {
        return switch (entry.getDispatchState()) {
            case CANCELLED -> Flux.just(stopped());
            case REJECTED -> Flux.just(rejected("原请求未被受理"));
            case DELETED -> Flux.just(sse("error", INVALID_REPLAY, null));
            case REGISTERED -> Flux.error(new DispatchPendingException());
            case BOUND, DISPATCHING -> {
                if (entry.getDispatchState() == State.BOUND && entry.isSaved()) {
                    String id = entry.getConversationId();
                    agentConversationService.requireConversation(id, key.userId(), key.organizationId());
                    yield initialFrames(conversationId, id, entry.getRunId(), true);
                }
                yield resume(conversationId, lastSequence, entry, answerPreview);
            }
        };
    }

    private Flux<ServerSentEvent<String>> resumeLegacy(String conversationId, long lastSequence) {
        if (conversationId == null) {
            return resumeByRequest();
        }
        return Mono.fromCallable(() -> agentConversationService.savedConversations(
                        List.of(key.requestId()), key.userId(), key.organizationId()))
                .doOnError(e -> log.warn("[agent-chat] history lookup failed: {}", e.getClass().getSimpleName()))
                .onErrorReturn(RuntimeException.class, Map.of())
                .flatMapMany(saved -> {
                    String savedId = saved.get(key.requestId());
                    if (savedId == null) {
                        return resume(conversationId, lastSequence, null, false);
                    }
                    return Flux.just(savedId.equals(conversationId)
                            ? reconnectStatus(conversationId, true) : sse("error", INVALID_REPLAY, conversationId));
                });
    }

    /**
     * 首帧丢失时直接核验已保存的原运行，不依赖 Cockpit 的保留期。
     */
    private Flux<ServerSentEvent<String>> resumeByRequest() {
        return Mono.fromCallable(
                        () -> agentConversationService.savedRun(key.requestId(), key.userId(), key.organizationId()))
                .doOnError(e -> log.warn("[agent-chat] saved run lookup failed: {}", e.getClass().getSimpleName()))
                .onErrorComplete(RuntimeException.class)
                .flatMapMany(saved -> {
                    if (StringUtils.isAnyBlank(saved.getConversationId(), saved.getRunId())) {
                        return Flux.just(sse("error", INVALID_REPLAY, null));
                    }
                    return Flux.just(runFrame(saved.getConversationId(), saved.getRunId(), null),
                            reconnectStatus(saved.getConversationId(), true));
                })
                .switchIfEmpty(resume(null, 0, null, false));
    }

    private Flux<ServerSentEvent<String>> resume(
            String conversationId, long lastSequence, AgentChatDispatch entry, boolean answerPreview) {
        return Mono.fromCallable(() -> agentRunClient.findRunByRequest(
                        key.requestId(), key.userId(), key.organizationId()))
                .onErrorMap(error -> entry != null && entry.getDispatchState() == State.DISPATCHING
                                && AgentRunFailure.isNotFound(error),
                        error -> new DispatchPendingException())
                .switchIfEmpty(Mono.error(() -> new GenericException(INVALID_REPLAY)))
                .flatMapMany(run -> verifyAndSubscribe(run, conversationId, lastSequence, entry, answerPreview));
    }

    private Flux<ServerSentEvent<String>> verifyAndSubscribe(AgentRunClient.RunStatus run,
            String conversationId, long lastSequence, AgentChatDispatch entry, boolean answerPreview) {
        if (!AgentChatDispatchService.matchesRun(run, key.requestId(), conversationId)) {
            return Flux.just(sse("error", INVALID_REPLAY, conversationId));
        }
        if (entry == null && run.getDispatchVersion() != null) {
            return Flux.just(sse("error", INVALID_REPLAY, null));
        }
        // CRM 删除会话后 Cockpit 仍可能保留事件。核验成功前不得发出运行标识或订阅事件。
        try {
            agentConversationService.requireConversation(run.getConversationId(), key.userId(), key.organizationId());
        } catch (RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] replay conversation check failed: {}");
            return Flux.just(sse("error", "暂时无法核验原会话，请稍后重试恢复", conversationId));
        }
        boolean cancelled = reconcileDispatch(entry, run);
        boolean running = "running".equals(run.getStatus());
        if (cancelled && running) {
            AgentChatCancellation.retryCancellation(agentRunClient, run.getRunId(), key);
        }
        return subscribe(run, conversationId, lastSequence, answerPreview && !cancelled && running);
    }

    private Flux<ServerSentEvent<String>> subscribe(AgentRunClient.RunStatus run, String conversationId,
            long lastSequence, boolean preview) {
        var collector = new ChatRecordCollector(
                key.requestId(), run.getConversationId(), "", key.userId(), null, null);
        collector.setRunId(run.getRunId());
        var adapter = new AgentChatEventAdapter(actions, true, preview, collector, key.userId(), key.organizationId(),
                run.getDispatchVersion());
        var initial = initialFrames(conversationId, run.getConversationId(), run.getRunId(), false);
        return Flux.concat(initial,
                agentRunClient.streamRunEvents(run.getRunId(), lastSequence, key.userId(), key.organizationId())
                        .concatMap(event -> Flux.fromIterable(adapter.adapt(event))));
    }

    private static Flux<ServerSentEvent<String>> initialFrames(
            String requestedId, String resolvedId, String runId, boolean finished) {
        var status = reconnectStatus(resolvedId, finished);
        return requestedId == null ? Flux.just(runFrame(resolvedId, runId, null), status) : Flux.just(status);
    }

    private static ServerSentEvent<String> reconnectStatus(String conversationId, boolean finished) {
        return ServerSentEvent.<String>builder()
                .id(conversationId)
                .event("reconnect")
                .data(JSON.toJSONString(Map.of("finished", finished)))
                .build();
    }

    /**
     * 创建回执可能丢失，仅补绑相同请求的原始运行。返回原请求是否已有取消意向。
     */
    private boolean reconcileDispatch(AgentChatDispatch entry, AgentRunClient.RunStatus run) {
        if (entry == null) {
            return false;
        }
        if (entry.getDispatchState() == State.DISPATCHING) {
            return dispatches.bind(key, entry.getConversationId(), entry.getDispatchVersion(), run);
        }
        if (!AgentChatDispatchService.matchesBinding(entry, run)) {
            throw new GenericException(INVALID_REPLAY);
        }
        return entry.isCancelRequested();
    }

    private static final class DispatchPendingException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
