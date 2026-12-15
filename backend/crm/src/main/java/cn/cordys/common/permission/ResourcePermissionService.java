package cn.cordys.common.permission;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.form.service.CustomFormService;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 资源权限校验服务
 * <p>
 * 校验角色及数据权限，关联宿主负责人可补充只读授权，审批状态权限继续生效。
 */
@Service
public class ResourcePermissionService {

    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;
    @Resource
    private BaseMapper<ApprovalInstance> approvalInstanceMapper;
    @Resource
    private ExtApprovalInstanceMapper extApprovalInstanceMapper;
    @Resource(name = "extApprovalCommentMapper")
    private ExtApprovalCommentMapper extApprovalCommentMapper;
    @Lazy
    @Resource
    private CustomFormService customFormService;

    @Resource
    private List<ResourceAccessContextProvider> contextProviders;
    private Map<String, ResourceAccessContextProvider> providersByFormType = Map.of();

    @PostConstruct
    void initializeProviders() {
        Map<String, ResourceAccessContextProvider> registry = new HashMap<>();
        for (ResourceAccessContextProvider provider : contextProviders) {
            String formType = provider.getFormType();
            if (StringUtils.isBlank(formType) || registry.putIfAbsent(formType, provider) != null) {
                throw new IllegalStateException("Invalid or duplicate resource permission provider: " + formType);
            }
        }
        providersByFormType = Map.copyOf(registry);
    }

    /**
     * 仅校验角色权限位
     */
    public void checkPermission(String permission) {
        if (!PermissionUtils.hasPermission(permission)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    /**
     * 完整权限校验：(角色权限位 &amp;&amp; 角色数据权限 &amp;&amp; 审批状态权限)
     *
     * @param permission 权限码
     * @param resourceId 资源ID
     * @param formType   表单类型
     * @param userId     当前用户ID
     * @param orgId      组织ID
     */
    public void checkResourcePermission(String permission, String resourceId, String formType, String userId,
            String orgId) {
        checkResourcePermission(permission, resourceId, formType, userId, orgId, false);
    }

    void checkResourcePermission(String permission, String resourceId, String formType, String userId,
            String orgId, boolean allowChangeLogMention) {
        if (StringUtils.isBlank(resourceId)) {
            checkPermission(permission);
            return;
        }

        // 评论提及仅授予关联业务数据的读取权限。
        if (permission != null && permission.endsWith(":READ")
                && hasApprovalCommentMentionPermission(resourceId, userId, orgId, formType, allowChangeLogMention)) {
            checkApprovalGrantIsolation(permission, resourceId, formType, userId, orgId);
            return;
        }

        // 从HTTP请求中获取待办任务ID
        String approvalTaskId = resolveApprovalTaskId();
        if (StringUtils.isNotBlank(approvalTaskId)) {
            boolean canEditFromTask = permission != null && permission.endsWith(":UPDATE")
                    && canEditDuringApproval(approvalTaskId, resourceId, formType, userId, orgId, false);
            if (!canEditFromTask && !isTaskOwner(approvalTaskId, resourceId, userId)) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            // 历史任务仍可查看业务数据，其他未获待办授权的操作继续校验角色权限。
            if (canEditFromTask || (permission != null && permission.endsWith(":READ"))) {
                checkApprovalGrantIsolation(permission, resourceId, formType, userId, orgId);
                return;
            }
        }

        // “我发起的”没有审批任务，只有仍可通过协作读取客户详情时才补充变更记录权限。
        if (allowChangeLogMention && PermissionConstants.CUSTOMER_MANAGEMENT_READ.equals(permission)
                && FormKey.CUSTOMER.getKey().equals(formType)
                && isChangeLogSubmitter(formType, resourceId, userId, orgId)) {
            ResourceAccessContextProvider provider = getProvider(formType);
            ResourceAccessContext context = provider.getAccessContext(resourceId, orgId);
            if (context != null && StringUtils.isNotBlank(context.getOwnerId())
                    && provider.hasAdditionalDataPermission(permission, resourceId, userId)
                    && checkStatusPermission(permission, formType, context.getApprovalStatus(), orgId)) {
                checkApprovalGrantIsolation(permission, resourceId, formType, userId, orgId);
                return;
            }
        }
        checkResourcePermissionWithoutApprovalTask(permission, resourceId, formType, userId, orgId);
    }

    private void checkApprovalGrantIsolation(String permission, String resourceId, String formType, String userId,
            String orgId) {
        if (relatedResourcePermissionService.isIsolatedData(formType, resourceId, userId, orgId)
                && !hasRoleResourcePermission(permission, resourceId, formType, userId, orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    /**
     * 只判断角色功能权限、资源数据范围及审批状态权限。
     */
    public boolean hasRoleResourcePermission(String permission, String resourceId, String formType, String userId,
            String orgId) {
        if (StringUtils.isAnyBlank(permission, resourceId, formType, userId, orgId)
                || !PermissionUtils.hasPermission(permission)) {
            return false;
        }
        ResourceAccessContextProvider provider = providersByFormType.get(formType);
        ResourceAccessContext context = provider == null ? null : provider.getAccessContext(resourceId, orgId);
        return context != null
                && hasOwnerDataPermission(permission, userId, orgId, context.getOwnerId(), provider.requiresOwner())
                && checkStatusPermission(permission, formType, context.getApprovalStatus(), orgId);
    }

    /**
     * 按普通业务权限校验资源，审批待办授权不能替代转换等业务操作的权限。
     *
     * @param permission 权限码
     * @param resourceId 资源ID，不能为空
     * @param formType   表单类型
     * @param userId     当前用户ID
     * @param orgId      组织ID
     */
    public void checkResourcePermissionWithoutApprovalTask(String permission, String resourceId, String formType,
            String userId, String orgId) {
        if (StringUtils.isBlank(resourceId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        ResourceAccessContextProvider provider = getProvider(formType);
        ResourceAccessContext context = provider != null ? provider.getAccessContext(resourceId, orgId) : null;
        boolean permitted = checkRoleAndDataAndStatusPermission(permission, resourceId, formType, userId, orgId,
                context, provider, true);

        if (!permitted) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
    }

    /**
     * 校验资源角色、数据范围及组织归属，但不应用父资源的审批状态限制。
     * 仅用于审批状态不应影响的子资源管理操作。
     */
    public void checkResourcePermissionWithoutApprovalStatus(String permission, String resourceId, String formType,
            String userId, String orgId) {
        if (StringUtils.isBlank(resourceId)) {
            checkPermission(permission);
            return;
        }

        ResourceAccessContextProvider provider = getProvider(formType);
        ResourceAccessContext context = provider != null ? provider.getAccessContext(resourceId, orgId) : null;
        boolean permitted = checkRoleAndDataAndStatusPermission(permission, resourceId, formType, userId, orgId,
                context, provider, false);

        if (!permitted) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    /** 自定义表单变更记录沿用模块查看权限，审批入口额外授予当前记录的只读权限。 */
    public void checkCustomFormChangeLogPermission(String formId, String resourceId, String userId, String orgId) {
        if (PermissionUtils.hasPermission(PermissionConstants.CUSTOM_FORM_READ)) {
            return;
        }
        if (StringUtils.isAnyBlank(formId, resourceId, userId, orgId) || FormKey.ofKey(formId) != null) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        boolean granted = hasApprovalCommentMentionPermission(resourceId, userId, orgId, formId, true)
                || hasCustomFormChangeLogTask(formId, resourceId, userId, orgId);
        if (!granted && isChangeLogSubmitter(formId, resourceId, userId, orgId)
                && relatedResourcePermissionService.hasRelatedReadPermission(formId, resourceId, userId, orgId)) {
            customFormService.checkRelatedReadForm(formId, orgId);
            return;
        }
        if (!granted || relatedResourcePermissionService.isIsolatedData(formId, resourceId, userId, orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    private boolean isChangeLogSubmitter(String formType, String resourceId, String userId, String orgId) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return false;
        }
        HttpServletRequest request = attributes.getRequest();
        String instanceId = request.getParameter("approvalInstanceId");
        return "POST".equalsIgnoreCase(request.getMethod()) && StringUtils.isNoneBlank(instanceId, userId, orgId)
                && extApprovalInstanceMapper.selectInstancesByResourceId(resourceId, orgId).stream()
                        .anyMatch(instance -> instanceId.equals(instance.getId()) && formType.equals(instance.getType())
                                && userId.equals(instance.getSubmitterId()));
    }

    private boolean hasCustomFormChangeLogTask(String formId, String resourceId, String userId, String orgId) {
        String taskId = resolveApprovalTaskId();
        if (taskId == null) {
            return false;
        }
        ApprovalTask task = approvalTaskMapper.selectByPrimaryKey(taskId);
        if (task == null || !userId.equals(task.getApproverId())) {
            return false;
        }
        ApprovalInstance instance = extApprovalInstanceMapper.selectByTaskId(taskId, orgId);
        return instance != null && instance.getId().equals(task.getInstanceId())
                && formId.equals(instance.getType()) && resourceId.equals(instance.getResourceId());
    }

    public boolean hasApprovalTaskPermission(String resourceId, String userId) {
        // 从HTTP请求中获取待办任务ID
        String approvalTaskId = resolveApprovalTaskId();
        if (StringUtils.isNotBlank(approvalTaskId) && isTaskOwner(approvalTaskId, resourceId, userId)) {
            return true;
        }
        return false;
    }

    public boolean hasApprovalViewPermission(String resourceId, String userId, String orgId) {
        return hasApprovalViewPermission(resourceId, userId, orgId, null);
    }

    public boolean hasApprovalViewPermission(String resourceId, String userId, String orgId, String formType) {
        return hasApprovalTaskPermission(resourceId, userId)
                || hasApprovalCommentMentionPermission(resourceId, userId, orgId, formType, false);
    }

    public boolean hasApprovalCommentMentionPermission(String resourceId, String userId, String orgId) {
        return hasApprovalCommentMentionPermission(resourceId, userId, orgId, null, false);
    }

    private boolean hasApprovalCommentMentionPermission(String resourceId, String userId, String orgId, String formType,
            boolean allowChangeLogMention) {
        if (StringUtils.isBlank(resourceId)) {
            return false;
        }
        ApprovalInstance instance = getApprovalCommentMentionInstance(userId, orgId, allowChangeLogMention);
        return instance != null && resourceId.equals(instance.getResourceId())
                && (StringUtils.isBlank(formType) || formType.equals(instance.getType()));
    }

    public boolean hasApprovalCommentMentionFormPermission(String formId, String userId, String orgId) {
        if (StringUtils.isBlank(formId)) {
            return false;
        }
        ApprovalInstance instance = getApprovalCommentMentionInstance(userId, orgId, false);
        return instance != null && formId.equals(instance.getType()) && FormKey.ofKey(instance.getType()) == null;
    }

    private ApprovalInstance getApprovalCommentMentionInstance(String userId, String orgId,
            boolean allowChangeLogMention) {
        if (StringUtils.isAnyBlank(userId, orgId)
                || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !(allowChangeLogMention && "POST".equalsIgnoreCase(method))) {
            return null;
        }
        String mentionId = StringUtils.trimToNull(request.getHeader("Approval-Comment-Mention-Id"));
        if (mentionId == null) {
            mentionId = StringUtils.trimToNull(request.getParameter("commentMentionId"));
        }
        return mentionId == null ? null : extApprovalCommentMapper.selectMentionInstance(mentionId, userId, orgId);
    }

    /**
     * 校验当前用户是否是指定待办任务的所有人，且该任务关联的资源与请求资源一致
     * <p>
     * 能够查看历史的审批任务
     */
    private boolean isTaskOwner(String approvalTaskId, String resourceId, String userId) {
        if (StringUtils.isBlank(approvalTaskId) || StringUtils.isBlank(userId)) {
            return false;
        }

        ApprovalTask task = approvalTaskMapper.selectByPrimaryKey(approvalTaskId);
        if (task == null || !userId.equals(task.getApproverId())) {
            return false;
        }

        if (StringUtils.isBlank(task.getInstanceId())) {
            return false;
        }

        // 校验任务关联的审批实例资源是否与当前请求的资源一致
        ApprovalInstance instance = approvalInstanceMapper.selectByPrimaryKey(task.getInstanceId());
        if (instance == null || !resourceId.equals(instance.getResourceId())) {
            return false;
        }

        return true;
    }

    public boolean canEditDuringApproval(String taskId, String resourceId, String formType, String userId,
            String orgId, boolean lockInstance) {
        if (StringUtils.isAnyBlank(taskId, resourceId, formType, userId, orgId)) {
            return false;
        }
        ApprovalInstance instance = lockInstance
                ? extApprovalInstanceMapper.selectByTaskIdForUpdate(taskId, orgId)
                : extApprovalInstanceMapper.selectByTaskId(taskId, orgId);
        if (instance == null || !resourceId.equals(instance.getResourceId()) || !formType.equals(instance.getType())
                || !ApprovalStatus.APPROVING.name().equals(instance.getApprovalStatus())) {
            return false;
        }
        ApprovalTask task = approvalTaskMapper.selectByPrimaryKey(taskId);
        if (task == null || !userId.equals(task.getApproverId()) || !instance.getId().equals(task.getInstanceId())
                || !ApprovalStatus.APPROVING.name().equals(task.getStatus())
                || ApprovalTaskType.CC.name().equals(task.getType()) || StringUtils.isNotBlank(task.getAction())) {
            return false;
        }

        String nodeId = task.getNodeId();
        Integer nodeRound = task.getNodeRound();
        return StringUtils.isNotBlank(nodeId) && nodeId.equals(instance.getCurrentNodeId())
                && nodeRound != null && nodeRound >= 0
                && nodeRound.equals(extApprovalInstanceMapper.getNodeRound(instance.getId(), nodeId));
    }

    /**
     * 从HTTP请求中提取待办任务ID
     * 优先从请求头 Approval-Task-Id 获取，其次从查询参数 approvalTaskId 获取
     */
    public static String resolveApprovalTaskId() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        String pendingTaskId = request.getHeader("Approval-Task-Id");
        if (pendingTaskId == null || pendingTaskId.isBlank()) {
            pendingTaskId = request.getParameter("approvalTaskId");
        }
        return (pendingTaskId != null && !pendingTaskId.isBlank()) ? pendingTaskId.trim() : null;
    }

    /**
     * 批量权限校验：仅校验角色权限位 + 数据权限（跳过审批状态权限）
     */
    public void checkBatchResourcePermission(String permission, List<String> resourceIds, String formType,
            String userId, String orgId) {
        if (!PermissionUtils.hasPermission(permission)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        if (StringUtils.isNotBlank(formType) && CollectionUtils.isNotEmpty(resourceIds)) {
            ResourceAccessContextProvider provider = getProvider(formType);
            if (!provider.requiresBatchOwner()) {
                var existingIds = provider.batchGetResourceIds(resourceIds, orgId);
                if (existingIds == null || resourceIds.stream()
                        .anyMatch(id -> StringUtils.isBlank(id) || !existingIds.contains(id))) {
                    throw new GenericException(CrmHttpResultCode.FORBIDDEN);
                }
                return;
            }
            Map<String, String> ownerMap = provider.batchGetOwnerIds(resourceIds, orgId);
            if (ownerMap == null || resourceIds.stream()
                    .anyMatch(id -> StringUtils.isBlank(id) || StringUtils.isBlank(ownerMap.get(id)))) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            // 协作授权逐条判断，不能传播给同一负责人名下的其他资源。
            List<String> ownerIds = resourceIds.stream()
                    .filter(id -> !provider.hasAdditionalDataPermission(permission, id, userId))
                    .map(ownerMap::get)
                    .distinct()
                    .toList();
            if (!ownerIds.isEmpty()) {
                dataScopeService.checkDataPermission(userId, orgId, ownerIds, permission);
            }
        }
    }

    /**
     * 校验普通资源权限或关联宿主只读授权，再校验审批状态权限。
     */
    private boolean checkRoleAndDataAndStatusPermission(String permission, String resourceId, String formType,
            String userId, String orgId, ResourceAccessContext context,
            ResourceAccessContextProvider provider, boolean checkApprovalStatus) {
        boolean requiresOwner = provider == null || provider.requiresOwner();
        // 资源必须存在；只有明确声明为组织共享的资源才允许没有负责人。
        if (StringUtils.isNotBlank(formType)
                && (context == null || (requiresOwner && StringUtils.isBlank(context.getOwnerId())))) {
            return false;
        }
        String ownerId = context != null ? context.getOwnerId() : null;
        String approvalStatus = context != null ? context.getApprovalStatus() : null;

        boolean rolePermitted = PermissionUtils.hasPermission(permission);
        boolean roleDataPermitted = rolePermitted && (context == null
                || hasOwnerDataPermission(permission, userId, orgId, ownerId, requiresOwner));
        if (permission != null && permission.endsWith(":READ") && !roleDataPermitted
                && relatedResourcePermissionService.isIsolatedData(formType, resourceId, userId, orgId)) {
            return false;
        }
        boolean roleAndDataPermitted = roleDataPermitted || (rolePermitted
                && provider != null && provider.hasAdditionalDataPermission(permission, resourceId, userId));
        if (!roleAndDataPermitted
                && !(permission != null && permission.endsWith(":READ")
                        && relatedResourcePermissionService.hasRelatedReadPermission(
                        formType, resourceId, userId, orgId))) {
            return false;
        }

        // Check 3: 审批流的状态权限
        if (checkApprovalStatus && StringUtils.isNotBlank(formType)
                && !checkStatusPermission(permission, formType, approvalStatus, orgId)) {
            return false;
        }

        return true;
    }

    private boolean hasOwnerDataPermission(String permission, String userId, String orgId, String ownerId,
            boolean requiresOwner) {
        return !requiresOwner || StringUtils.isNotBlank(ownerId)
                && dataScopeService.hasDataPermission(userId, orgId, ownerId, permission);
    }

    /**
     * 校验审批状态权限
     * 如果审批状态为 NONE 或无审批流配置，默认允许
     */
    private boolean checkStatusPermission(String permission, String formType, String approvalStatus, String orgId) {
        if (StringUtils.isBlank(approvalStatus) || ApprovalStatus.NONE.name().equals(approvalStatus)) {
            return true;
        }

        // 查询状态权限配置
        var setting = approvalFlowService.getStatusPermissionsByFormType(formType, orgId);
        if (setting == null || CollectionUtils.isEmpty(setting.getStatusPermissions())) {
            return true;
        }

        // 查找当前审批状态对应的权限配置
        for (var sp : setting.getStatusPermissions()) {
            if (permission.equals(sp.getPermission()) && approvalStatus.equals(sp.getApprovalStatus())) {
                return Boolean.TRUE.equals(sp.getEnabled());
            }
        }

        // 未找到对应配置，默认允许
        return true;
    }

    /**
     * 根据 formType 获取对应的 ResourceAccessContextProvider
     */
    private ResourceAccessContextProvider getProvider(String formType) {
        if (StringUtils.isBlank(formType)) {
            return null;
        }
        ResourceAccessContextProvider provider = providersByFormType.get(formType);
        if (provider == null) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        return provider;
    }
}
