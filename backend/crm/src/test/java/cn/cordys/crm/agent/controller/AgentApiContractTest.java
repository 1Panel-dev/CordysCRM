package cn.cordys.crm.agent.controller;

import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentChatCancelRequest;
import cn.cordys.crm.agent.dto.AgentStatusRequest;
import cn.cordys.crm.agent.dto.AgentTaskQueryRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentApiContractTest {

    @Test
    void publicOperationsHaveStableNamesAndGetDoesNotMutateResources() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Set<String> ids = new HashSet<>();
        var readers = Set.of("get", "getDetail", "eventDetail", "options", "list", "listChatModels",
                "downloadImportTemplate", "receipts");
        for (var bean : scanner.findCandidateComponents(getClass().getPackageName())) {
            var controller = Class.forName(bean.getBeanClassName());
            for (var method : controller.getDeclaredMethods()) {
                if (method.isAnnotationPresent(GetMapping.class)) {
                    assertTrue(readers.contains(method.getName()), method::toString);
                }
                var operation = method.getAnnotation(Operation.class);
                if (operation != null) {
                    String id = operation.operationId();
                    assertTrue(id.matches("agent[A-Z][A-Za-z0-9]*") && ids.add(id), method::toString);
                }
            }
        }
        assertTrue(ids.containsAll(Set.of("agentAskApproval", "agentNotifyUser", "agentTermDiscoverySave")));
    }

    @Test
    void agentPageValidatesEachSimpleAndCombinedFilter() {
        var request = new AgentTaskQueryRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setFilters(List.of(new FilterCondition()));
        var search = new CombineSearch();
        search.setConditions(List.of(new FilterCondition()));
        request.setCombineSearch(search);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var paths = factory.getValidator().validate(request).stream()
                    .map(violation -> violation.getPropertyPath().toString()).collect(Collectors.toSet());
            assertTrue(paths.containsAll(Set.of("filters[0].name", "combineSearch.conditions[0].name")));
        }
    }

    @Test
    void cancellationAcceptsLegacyRunFieldButRejectsMissingOrInvalidTargets() {
        String runId = "0123456789abcdef0123456789abcdef";
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String field : Set.of("sessionId", "runId")) {
                var request = JSON.parseObject(JSON.toJSONString(Map.of(field, runId)), AgentChatCancelRequest.class);
                assertEquals(runId, request.getRunId());
                assertTrue(validator.validate(request).isEmpty());
            }
            var request = new AgentChatCancelRequest();
            assertFalse(validator.validate(request).isEmpty());
            request.setRequestId("request");
            assertTrue(validator.validate(request).isEmpty());
            request.setRunId("invalid/id");
            assertFalse(validator.validate(request).isEmpty());
            assertFalse(validator.validate(new AgentStatusRequest(null)).isEmpty());
            assertTrue(validator.validate(new AgentStatusRequest(false)).isEmpty());
        }
    }
}
