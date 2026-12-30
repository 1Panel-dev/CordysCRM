package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.chat.AgentChatRequestFactory.PreparedRun;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.rejected;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.sse;
import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.stopped;

/**
 * 一次原始订阅负责登记、领取、派发和持续消费。重连不会进入这里，创建结果未知时也不重发。
 */
@Slf4j
@RequiredArgsConstructor
final class AgentChatSubmission {

    private final Key key;
    private final AgentRunClient agentRunClient;
    private final AgentConversationService agentConversationService;
    private final AgentChatDispatchService dispatches;
    private final AgentActionService actions;
    private final AgentChatRequestFactory requests;
    private final AgentChatAttachmentService agentChatAttachmentService;

    Flux<ServerSentEvent<String>> submit(AgentChatRequest request, Mono<PreparedRun> preparation,
            ChatRecordCollector collector) {
        return preparation.flatMapMany(prepared -> {
                    var run = prepared.run();
                    collector.setModelId(run.getModel().getId());
                    return Mono.fromCallable(() -> register(request, prepared, collector))
                            .subscribeOn(Schedulers.boundedElastic())
                            .flatMapMany(accepted -> Flux.concat(Flux.just(accepted),
                                    dispatch(run, collector, StringUtils.isNotBlank(request.getConversationId()))));
                })
                .onErrorResume(DuplicateKeyException.class, error -> {
                    // 预取消占位也会导致主键冲突，核对原记录后才能报告停止。
                    AgentChatDispatch original = dispatches.find(key);
                    if (original != null && original.getDispatchState() == State.CANCELLED) {
                        return Flux.just(stopped());
                    }
                    return Flux.just(rejected("请求已登记，请续接原请求"));
                })
                .onErrorResume(error -> {
                    log.atWarn().addArgument(() -> error.getClass().getSimpleName())
                            .log("[agent-chat] register failed: {}");
                    String message =
                            error instanceof GenericException ? error.getMessage() : "登记对话失败，请核对原请求";
                    return Flux.just(rejected(message));
                })
                .takeUntil(event -> Strings.CI.equalsAny(event.event(), "done", "error"));
    }

    private ServerSentEvent<String> register(AgentChatRequest request, PreparedRun prepared,
            ChatRecordCollector collector) {
        var run = prepared.run();
        String conversationId = run.getConversationId();
        if (StringUtils.isNotBlank(request.getConversationId()) && (
                CollectionUtils.isNotEmpty(request.getAttachmentIds())
                        || CollectionUtils.isNotEmpty(request.getPicIds()))) {
            agentConversationService.requireConversation(conversationId, key.userId(), key.organizationId());
        }
        // 文件复制不占用会话行锁。登记事务只核验并持久化正式引用。
        try (var attachments = agentChatAttachmentService.prepareForRegistration(request.getAttachmentIds(),
                request.getPicIds(), key.organizationId(), conversationId, key.userId())) {
            collector.setRegistrationSeq(dispatches.register(key, request, run, attachments));
        }
        // 登记提交后才写偏好，重复请求和预取消占位不能覆盖用户的新选择。
        requests.rememberModel(prepared, key);
        return sse("accepted", JSON.toJSONString(Map.of(
                "requestId", key.requestId(), "conversationId", conversationId)), null);
    }

    /**
     * 此处仅原始 HTTP 订阅可进入。创建、通知与订阅都在数据库事务之外。
     */
    private Flux<ServerSentEvent<String>> dispatch(AgentRunCreateRequest run, ChatRecordCollector collector,
            boolean continuation) {
        String conversationId = run.getConversationId();
        return Flux.defer(() -> {
            String token = UUID.randomUUID().toString().replace("-", "");
            long version = dispatches.claim(key, conversationId, token);
            if (version == 0) {
                return Flux.just(stopped());
            }
            var outbound = run.toBuilder().dispatchVersion(version).dispatchToken(token);
            if (continuation) {
                // 领取派发权后按登记顺序查询。读取失败时省略可选提示，不能因此中断原请求或再次派发。
                try {
                    outbound.feedbackReasons(agentConversationService.previousFeedbackReasons(
                            conversationId, key, collector.getRegistrationSeq()));
                } catch (DataAccessException e) {
                    log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                            .log("[agent-chat] previous feedback unavailable: {}");
                }
            }
            AgentRunClient.RunStatus created;
            try {
                created = agentRunClient.createInteractiveRun(outbound.build(), key.userId(), key.organizationId());
            } catch (IOException e) {
                return handleCreateFailure(version, collector, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Flux.<ServerSentEvent<String>>error(e);
            }
            boolean cancelled = dispatches.bind(key, conversationId, version, created);
            collector.setRunId(created.getRunId());
            if (cancelled) {
                AgentChatCancellation.retryCancellation(agentRunClient, created.getRunId(), key);
            }
            var adapter = new AgentChatEventAdapter(actions, run.isProgress(), run.isAnswerPreview() && !cancelled,
                    collector, key.userId(), key.organizationId(), version);
            return agentRunClient.streamCreatedRun(created.getRunId(), conversationId, key.requestId(),
                            key.userId(), key.organizationId())
                    .concatMap(event -> Flux.fromIterable(adapter.adapt(event)));
        }).subscribeOn(Schedulers.boundedElastic()).onErrorResume(error -> {
            // 包括创建响应丢失、绑定失败。既不重派也不把连接异常作为失败的历史写入。
            log.atWarn().addArgument(() -> error.getClass().getSimpleName())
                    .log("[agent-chat] dispatch or stream interrupted: {}");
            return Flux.just(sse("error", JSON.toJSONString(Map.of(
                    "code", "STREAM_INTERRUPTED", "error", "运行状态待核实，请续接原请求")), null));
        });
    }

    /**
     * 只有明确拒绝才能结束登记。响应丢失时保留派发状态，客户端按原请求续接。
     */
    private Flux<ServerSentEvent<String>> handleCreateFailure(
            long version, ChatRecordCollector collector, IOException failure) {
        if (!AgentRunFailure.isCreateRejected(failure)) {
            return Flux.error(failure);
        }
        dispatches.reject(key, collector.getConversationId(), version);
        // 忙碌时另一条请求仍占用该会话，不能向其插入失败消息。
        if (AgentRunFailure.isConversationBusy(failure)) {
            return Flux.just(rejected("该会话已有运行中的任务，请等当前任务结束后再发送"));
        }
        String message = AgentRunFailure.friendlyMessage(failure, "创建运行被拒绝");
        collector.completeFailure(message, false);
        return Flux.just(rejected(message));
    }
}
