package cn.cordys.common.response;

import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.mapper.WriteReceiptMapper;
import cn.cordys.common.mapper.WriteReceiptMapper.Module;
import cn.cordys.common.mapper.WriteReceiptMapper.State;
import cn.cordys.common.response.handler.WriteReceipt;
import cn.cordys.common.response.handler.WriteReceipt.Action;
import cn.cordys.common.response.handler.WriteReceipt.Item;
import cn.cordys.common.response.handler.WriteReceipt.Status;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.system.dto.request.PoolBatchRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.BatchAffectResponse;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 标准记录写入的可选回执。只读已授权的请求目标，不修改原有返回、权限判断或事务。
 */
@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class WriteReceiptAspect {
    private static final int MAX_TARGETS = 100;
    private static final Map<String, Route> ROUTES = routes();
    private final WriteReceiptMapper mapper;
    @Resource
    private AgentWriteGuard agentWriteGuard;

    private record Route(Module module, Action action, boolean filteredDelete) {
    }

    private static Map<String, Route> routes() {
        Map<String, Route> result = new HashMap<>();
        for (Module module : Module.values()) {
            String root = "/" + module.getPath();
            result.put(root + "/delete/{id}", new Route(module, Action.DELETE, false));
            boolean pool = module == Module.POOL_ACCOUNT || module == Module.POOL_LEAD;
            if (module == Module.CUSTOM_FORM_DATA) {
                continue;
            }
            result.put(root + (pool ? "/batch-delete" : "/batch/delete"), new Route(module, Action.DELETE, true));
            result.put(root + (pool ? "/batch-update" : "/batch/update"), new Route(module, Action.BATCH_UPDATE, false));
            if (!pool) {
                result.put(root + "/add", new Route(module, Action.CREATE, false));
                result.put(root + "/update", new Route(module, Action.UPDATE, false));
            }
        }
        return Map.copyOf(result);
    }

    /**
     * 在业务方法调用前保留原始目标，防止批量权限筛选修改入参。携带助手授权时强制使用业务事务，无法核验即拒绝。
     */
    @Around("execution(public * cn.cordys.crm..controller.*Controller.add(..)) || "
            + "execution(public * cn.cordys.crm..controller.*Controller.update(..)) || "
            + "execution(public * cn.cordys.crm..controller.*Controller.batchUpdate(..)) || "
            + "execution(public * cn.cordys.crm..controller.*Controller.delete(..)) || "
            + "execution(public * cn.cordys.crm..controller.*Controller.deleteOpportunity(..)) || "
            + "execution(public * cn.cordys.crm..controller.*Controller.batchDelete(..))")
    public Object collect(ProceedingJoinPoint call) throws Throwable {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return call.proceed();
        }
        HttpServletRequest request = attributes.getRequest();
        String grant = request.getHeader(AgentWriteGuard.HEADER);
        if (WriteReceipt.AGENT.equals(request.getHeader(WriteReceipt.HEADER)) && grant == null) {
            throw AgentWriteGuard.invalid();
        }
        if (grant == null && !WriteReceipt.requested(request)) {
            return call.proceed();
        }
        Route route = ROUTES.get(String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)));
        if (route == null || request.getAttribute(WriteReceiptEvidence.KEY) != null) {
            if (grant != null) {
                throw AgentWriteGuard.invalid();
            }
            return call.proceed();
        }

        WriteReceiptEvidence evidence = new WriteReceiptEvidence();
        List<String> targets;
        String orgId;
        String userId;
        try {
            orgId = OrganizationContext.getOrganizationId();
            userId = SessionUtils.getUserId();
            targets = targets(route.action(), call.getArgs(), evidence);
        } catch (RuntimeException e) {
            if (grant != null) {
                throw AgentWriteGuard.invalid();
            }
            log.warn("无法定位回执目标: module={}, error={}", route.module(), e.getClass().getSimpleName());
            return call.proceed();
        }
        if (targets == null) {
            if (grant != null) {
                throw AgentWriteGuard.invalid();
            }
            return call.proceed();
        }
        boolean canRead = StringUtils.isNoneBlank(orgId, userId)
                && !TransactionSynchronizationManager.isActualTransactionActive();
        Map<String, State> before = canRead ? read(route.module(), orgId, targets, false) : null;
        request.setAttribute(WriteReceiptEvidence.KEY, evidence);
        try {
            long started = System.currentTimeMillis();
            Object result = grant == null ? call.proceed()
                    : agentWriteGuard.submit(call, grant, orgId, userId, route.module(), route.action(), targets);
            try {
                WriteReceipt receipt = verify(route, targets, orgId, userId, started, before, result, evidence);
                if (receipt != null) {
                    request.setAttribute(WriteReceipt.class.getName(), receipt);
                }
            } catch (RuntimeException e) {
                log.warn("生成回执失败: module={}, error={}", route.module(), e.getClass().getSimpleName());
            }
            return result;
        } finally {
            request.removeAttribute(WriteReceiptEvidence.KEY);
        }
    }

    private WriteReceipt verify(Route route, List<String> targets, String orgId, String actor, long started,
            Map<String, State> before, Object result, WriteReceiptEvidence evidence) {
        List<String> ids = targets;
        if (route.action() == Action.CREATE) {
            // 新增只信业务返回的 ID，不改变客户端是否传 ID 的规则。
            if (!(result instanceof BaseModel resource) || StringUtils.isBlank(resource.getId())) {
                return null;
            }
            ids = List.of(resource.getId());
        }

        // 批删和负责人变更会过滤无权操作的目标，未参与的 ID 只返回 UNKNOWN。
        boolean transfer = route.action() == Action.BATCH_UPDATE && evidence.targetOwner != null;
        List<String> eligible = ids;
        if (route.filteredDelete()) {
            eligible = ids.stream().filter(evidence.deleteTargets::contains).toList();
        } else if (transfer) {
            eligible = ids.stream().filter(evidence.transferTargets::contains).toList();
        }
        Map<String, State> after = before == null || TransactionSynchronizationManager.isActualTransactionActive()
                ? null : read(route.module(), orgId, eligible, transfer);
        List<Item> items = new ArrayList<>(ids.size());
        for (String id : ids) {
            if (before == null || after == null || !eligible.contains(id)) {
                items.add(new Item(id, Status.UNKNOWN, null));
                continue;
            }
            State current = after.get(id);
            if (ApprovalStatus.UNAPPROVED.name().equals(evidence.approvalStates.get(id))) {
                // 批改可能先审批再写字段，单条编辑也可能回退失败。驳回不等于数据没改。
                boolean retained = route.action() == Action.DELETE && before.containsKey(id)
                        && current != null && ApprovalStatus.UNAPPROVED.name().equals(current.approvalStatus());
                items.add(new Item(id, retained ? Status.REJECTED : Status.UNKNOWN,
                        OperationFailure.APPROVAL_REJECTED.name()));
                continue;
            }
            if (!evidence.fieldsConfirmed(id)) {
                items.add(new Item(id, Status.UNKNOWN, OperationFailure.FIELD_WRITE_UNCONFIRMED.name()));
                continue;
            }
            Status status = status(route.action(), id, before.get(id), current, actor, started, result, evidence);
            items.add(new Item(id, status, null));
        }
        String module = route.module().name().toLowerCase(Locale.ROOT).replace('_', '-');
        return new WriteReceipt(1, route.action(), module, items);
    }

    private List<String> targets(Action action, Object[] args, WriteReceiptEvidence evidence) {
        if (args.length == 0 || args[0] == null) {
            return null;
        }
        if (action == Action.CREATE || action == Action.UPDATE) {
            var fields = PropertyAccessorFactory.forBeanPropertyAccess(args[0]);
            if (fields.isReadableProperty("moduleFields")
                    && fields.getPropertyValue("moduleFields") instanceof List<?> values) {
                for (Object value : values) {
                    // 创建时 MCP 会补全空占位，沿用保存逻辑的有效值判断。编辑时空值可能表示清空。
                    if (value instanceof BaseModuleFieldValue field && (action != Action.CREATE || field.valid())) {
                        evidence.requestedFields.add(field.getFieldId());
                    }
                }
            }
            if (action == Action.CREATE) {
                return List.of();
            }
            Object id = fields.getPropertyValue("id");
            return id instanceof String text && StringUtils.isNotBlank(text) ? List.of(text) : null;
        }
        Object value = switch (action) {
            case BATCH_UPDATE -> args[0] instanceof ResourceBatchEditRequest edit ? edit.getIds() : null;
            case DELETE -> args[0] instanceof PoolBatchRequest pool ? pool.getBatchIds() : args[0];
            default -> null;
        };
        if (value instanceof String id && StringUtils.isNotBlank(id)) {
            return List.of(id);
        }
        if (value instanceof List<?> ids && !ids.isEmpty() && ids.size() <= MAX_TARGETS
                && ids.stream().allMatch(item -> item instanceof String id && StringUtils.isNotBlank(id))) {
            return ids.stream().map(String.class::cast).distinct().toList();
        }
        return null;
    }

    /**
     * 读取失败与查询成功但不存在必须区分，否则删除时会把数据库异常误报为已删除。
     */
    private Map<String, State> read(Module module, String orgId, List<String> ids, boolean withOwner) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return mapper.selectStates(module, orgId, ids, withOwner).stream()
                    .collect(Collectors.toMap(State::id, Function.identity()));
        } catch (RuntimeException e) {
            log.warn("回执核验失败: module={}, error={}", module, e.getClass().getSimpleName());
            return null;
        }
    }

    private static Status status(Action action, String id, State before, State after, String actor, long started,
            Object result, WriteReceiptEvidence evidence) {
        if (action != Action.CREATE && before == null) {
            return Status.UNKNOWN;
        }
        String approval = evidence.approvalStates.get(id);
        if (after == null) {
            if (action != Action.DELETE) {
                return Status.UNKNOWN;
            }
            if (evidence.approvalAttempts.contains(id)) {
                return ApprovalStatus.APPROVED.name().equals(approval) ? Status.APPLIED : Status.UNKNOWN;
            }
            boolean none = result instanceof BatchAffectReasonResponse batch && Integer.valueOf(0).equals(batch.getSuccess())
                    || result instanceof BatchAffectResponse affected && Integer.valueOf(0).equals(affected.getSuccess());
            return none ? Status.UNKNOWN : Status.APPLIED;
        }
        if (ApprovalStatus.APPROVING.name().equals(approval) && approval.equals(after.approvalStatus())) {
            return Status.APPROVAL_PENDING;
        }
        if (action == Action.DELETE) {
            return Status.UNKNOWN;
        }
        boolean transfer = action == Action.BATCH_UPDATE && evidence.transferTargets.contains(id);
        if (transfer) {
            if (!Objects.equals(evidence.targetOwner, after.owner())) {
                return Status.UNKNOWN;
            }
            if (!evidence.transferred.contains(id)) {
                return Status.UNCHANGED;
            }
        } else if (action == Action.BATCH_UPDATE) {
            if (!evidence.batchTimes.containsKey(id)
                    || !Objects.equals(evidence.batchTimes.get(id), after.updateTime())) {
                return Status.UNKNOWN;
            }
        } else if (!(result instanceof BaseModel row) || !id.equals(row.getId())
                || !Objects.equals(row.getUpdateTime(), after.updateTime())
                || action == Action.CREATE && (!actor.equals(after.createUser())
                || !Objects.equals(row.getCreateTime(), after.createTime()))) {
            return Status.UNKNOWN;
        }
        if (result instanceof BatchAffectReasonResponse batch && Integer.valueOf(0).equals(batch.getSuccess())) {
            return Status.UNKNOWN;
        }
        if (!transfer && (!actor.equals(after.updateUser()) || after.updateTime() == null || after.updateTime() < started
                || before != null && Objects.equals(before.updateTime(), after.updateTime()))) {
            return Status.UNKNOWN;
        }
        if (ApprovalStatus.PENDING.name().equals(after.approvalStatus())) {
            return Status.APPROVAL_REQUIRED;
        }
        boolean confirmedApproval = ApprovalStatus.APPROVED.name().equals(approval)
                && approval.equals(after.approvalStatus());
        if (ApprovalStatus.APPROVING.name().equals(after.approvalStatus())
                || evidence.approvalAttempts.contains(id) && !confirmedApproval) {
            return Status.UNKNOWN;
        }
        return Status.APPLIED;
    }
}
