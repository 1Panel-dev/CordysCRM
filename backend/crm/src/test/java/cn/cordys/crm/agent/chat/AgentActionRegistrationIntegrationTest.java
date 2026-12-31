package cn.cordys.crm.agent.chat;

import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.aop.MethodBeforeAdvice;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;

/** 使用容器中的 InnoDB 验证提案首次登记的并发性与同一派发的幂等性。 */
class AgentActionRegistrationIntegrationTest extends BaseTest {
    @Resource
    private ExtAgentChatRequestMapper requests;
    @Resource
    private ExtAgentWriteActionMapper actions;
    @Resource
    private AgentChatDispatchService dispatches;
    @Resource
    private PlatformTransactionManager transactionManager;
    @Resource
    private JdbcTemplate jdbc;

    @Test
    void registersIndependentProposalsConcurrentlyAndReusesTheSameRequest() throws Exception {
        String org = UUID.randomUUID().toString().replace("-", "");
        var service = synchronizeInserts();
        // 不在测试线程开启事务，两个独立登记事务必须能读到已提交的派发记录。
        try (var pool = Executors.newFixedThreadPool(3)) {
            var first = prepare(org);
            var second = prepare(org);
            var a = pool.submit(() -> service.register(first, first.runId(), "owner", org));
            var b = pool.submit(() -> service.register(second, second.runId(), "owner", org));
            var replay = pool.submit(() -> service.register(first, first.runId(), "owner", org));
            var registered = a.get(10, TimeUnit.SECONDS);
            var other = b.get(10, TimeUnit.SECONDS);
            assertNotEquals(registered.writeId(), other.writeId());
            assertEquals(registered, replay.get(10, TimeUnit.SECONDS));
            assertEquals(List.of(registered.writeId(), other.writeId()), jdbc.queryForList("""
                    select i.write_id from agent_chat_request r
                    left join agent_chat_action a on a.registration_seq = r.registration_seq
                    left join agent_chat_action_item i on i.write_id = a.write_id
                    where r.organization_id = ? order by r.registration_seq
                    """, String.class, org));
        } finally {
            jdbc.update("""
                    delete i, a, r from agent_chat_request r
                    left join agent_chat_action a on a.registration_seq = r.registration_seq
                    left join agent_chat_action_item i on i.write_id = a.write_id
                    where r.organization_id = ?
                    """, org);
        }
    }

    private AgentActionRequest prepare(String org) {
        String run = UUID.randomUUID().toString().replace("-", "");
        var key = new AgentChatDispatch.Key(org, "owner", run);
        requests.register(key, run, "{}", "{}", System.currentTimeMillis(), DigestUtils.sha256Hex("{}"),
                new AgentChatDispatch());
        dispatches.claim(key, run, run);
        var item = new AgentActionRequest.Item("crm_record_create", "{\"module\":\"lead\"}", Map.of());
        return new AgentActionRequest(run, run, run, 1, "proposal", run, item.tool(), "{}", List.of(item));
    }

    /** 让两个事务都查到提案不存在后再插入，稳定覆盖间隙锁竞争。真实 SQL 和生产事务注解保持不变。 */
    private AgentActionService synchronizeInserts() {
        var barrier = new CyclicBarrier(2);
        var mapper = new ProxyFactory(actions);
        mapper.addAdvice((MethodBeforeAdvice) (method, args, target) -> {
            if ("register".equals(method.getName())) {
                barrier.await(2, TimeUnit.SECONDS);
            }
        });
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var service = new ProxyFactory(new AgentActionService((ExtAgentWriteActionMapper) mapper.getProxy(),
                dispatches, null, mock(ResourcePermissionService.class)));
        service.addAdvice(interceptor);
        return (AgentActionService) service.getProxy();
    }
}
