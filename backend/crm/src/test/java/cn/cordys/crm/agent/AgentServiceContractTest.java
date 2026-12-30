package cn.cordys.crm.agent;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.aop.OperationLogAopAdvisor;
import cn.cordys.aspectj.aop.OperationLogSource;
import cn.cordys.crm.agent.service.AgentModelService;
import cn.cordys.crm.agent.service.AgentModelStrategyService;
import cn.cordys.crm.agent.service.AgentTermCatalogService;
import cn.cordys.crm.agent.service.AgentTermService;
import cn.cordys.crm.agent.task.service.AgentTaskService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentServiceContractTest {

    /** 分包后，配置变更方法仍须命中框架的操作日志切面。 */
    @Test
    void auditPointcutCoversEveryLoggedServiceMethod() throws ClassNotFoundException {
        var advisor = new OperationLogAopAdvisor();
        advisor.setOperationLogSource(new OperationLogSource());
        var matcher = advisor.getPointcut().getMethodMatcher();
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Service.class));
        Set<Class<?>> logged = new HashSet<>();
        for (var bean : scanner.findCandidateComponents(getClass().getPackageName())) {
            var type = Class.forName(bean.getBeanClassName());
            for (var method : type.getDeclaredMethods()) {
                if (method.getAnnotationsByType(OperationLog.class).length > 0) {
                    assertTrue(matcher.matches(method, type), method::toString);
                    logged.add(type);
                }
            }
        }
        assertTrue(logged.containsAll(Set.of(AgentModelService.class, AgentModelStrategyService.class,
                AgentTaskService.class, AgentTermCatalogService.class, AgentTermService.class)));
    }
}
