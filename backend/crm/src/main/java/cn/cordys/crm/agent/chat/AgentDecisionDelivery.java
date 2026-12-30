package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentWriteAction;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 只投递已提交的决定。原执行者不再等待同一张卡片时，任何重试都不得重新发起业务操作。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AgentDecisionDelivery {
    private final ExtAgentWriteActionMapper actions;
    private final AgentRunClient client;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private final AtomicBoolean closing = new AtomicBoolean();

    boolean waiting(AgentWriteAction action) {
        try {
            var run = client.readArchiveSnapshot(action.runId(), action.requestId(), action.userId(),
                    action.organizationId());
            return action.active() && action.expiresAt() > System.currentTimeMillis()
                    && "running".equals(run.get("status")) && action.runId().equals(run.get("runId"))
                    && action.requestId().equals(run.get("requestId"))
                    && action.conversationId().equals(run.get("conversationId"))
                    && Long.toString(action.dispatchVersion()).equals(String.valueOf(run.get("dispatchVersion")))
                    && run.get("pendingInteraction") instanceof Map<?, ?> current
                    && "confirmation".equals(current.get("type"))
                    && action.interactionId().equals(current.get("interactionId"))
                    && action.writeId().equals(current.get("writeId"))
                    && Integer.toString(action.previewVersion()).equals(String.valueOf(current.get("previewVersion")))
                    && Long.toString(action.expiresAt()).equals(String.valueOf(current.get("expiresAt")));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("交互核对中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("暂时无法核对当前交互", e);
        }
    }

    /**
     * 单条通知有超时，领取后故障可在下次到期时重投。过期、取消、已处理均不会重新授权。
     */
    void send(AgentWriteAction action) {
        if (action.decision() == null || action.deliveredAt() != null || closing.get()) {
            return;
        }
        try {
            if (actions.claimDelivery(action.writeId(), System.currentTimeMillis()) == 1 && waiting(action)) {
                client.sendDecision(action);
                actions.delivered(action.writeId(), System.currentTimeMillis());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-action] delivery pending: {}");
        }
    }

    @Scheduled(initialDelay = 10_000, fixedDelay = 5_000)
    void retry() {
        if (closing.get() || !scanning.compareAndSet(false, true)) {
            return;
        }
        Thread.ofVirtual().name("agent-decision").inheritInheritableThreadLocals(false).start(() -> {
            try {
                actions.due(System.currentTimeMillis()).forEach(this::send);
            } catch (RuntimeException e) {
                log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                        .log("[agent-action] scan unavailable: {}");
            } finally {
                scanning.set(false);
            }
        });
    }

    @PreDestroy
    void stop() {
        closing.set(true);
    }
}
