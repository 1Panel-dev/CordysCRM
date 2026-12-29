package cn.cordys.crm.approval.service;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourceAccessContext;
import cn.cordys.common.permission.ResourceAccessContextProvider;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.WriteReceiptEvidence;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.approval.constants.ApprovalNodeTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.domain.ApprovalFlow;
import cn.cordys.crm.approval.domain.ApprovalFlowVersion;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalNode;
import cn.cordys.crm.approval.domain.ApprovalRecord;
import cn.cordys.crm.approval.domain.ApprovalResourceSnapshot;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.ApprovalPushParam;
import cn.cordys.crm.approval.dto.ApprovalResourceBaseParam;
import cn.cordys.crm.approval.dto.ApprovalResourceBatchParam;
import cn.cordys.crm.approval.dto.ApprovalResourceState;
import cn.cordys.crm.approval.dto.ResourceApprovalFieldUpdateParam;
import cn.cordys.crm.approval.dto.ResourceApprovalPostUpdateParam;
import cn.cordys.crm.approval.dto.ResourceSnapshotApprovalParam;
import cn.cordys.crm.approval.dto.WebHookConfig;
import cn.cordys.crm.approval.dto.response.ApprovalNodeApproverResponse;
import cn.cordys.crm.approval.dto.response.ApprovalNodeResponse;
import cn.cordys.crm.approval.dto.response.ApprovalPushResponse;
import cn.cordys.crm.approval.dto.response.ResourceApprovalResponse;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalResourceSnapshotMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.service.CustomFormDataService;
import cn.cordys.crm.integration.common.utils.HttpClientUtils;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.field.PriceSubField;
import cn.cordys.crm.system.dto.field.ProductSubField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.field.base.SubField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.cordys.security.SessionUtils;
import cn.cordys.security.UserApprovalDTO;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class ApprovalResourceService {

    @Resource
    private BaseMapper<ApprovalInstance> approvalInstanceMapper;
    @Resource
    private BaseMapper<ApprovalFlowVersion> approvalFlowVersionMapper;
    @Resource
    private BaseMapper<ApprovalNode> approvalNodeMapper;
    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;
    @Resource
    private BaseMapper<ApprovalRecord> approvalRecordMapper;
    @Resource
    private BaseMapper<User> userMapper;
    @Resource
    private ExtApprovalInstanceMapper extApprovalInstanceMapper;
    @Resource
    private ExtApprovalTaskMapper extApprovalTaskMapper;
    @Resource
    private ExtApprovalResourceSnapshotMapper extApprovalResourceSnapshotMapper;
    @Resource
    private BaseMapper<ApprovalResourceSnapshot> approvalResourceSnapshotMapper;
    @Resource
    private AttachmentService attachmentService;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalResourceQueryService approvalResourceQueryService;
    @Resource
    private ApprovalActionService approvalActionService;
    @Resource
    private LogService logService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private CustomFormDataService customFormDataService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ResourcePermissionService resourcePermissionService;

    @Resource
    private List<ApprovalResourceHandler> approvalResourceHandlers;

    @PostConstruct
    private void initFormService() {
        for (ApprovalResourceHandler handler : approvalResourceHandlers) {
            FormKey formKey = handler.getFormKey();
            if (formKey == null) {
                // 自定义表单处理器（不在 FormKey 枚举中），单独持有
                CUSTOM_FORM_SERVICE = handler;
            } else {
                FORM_SERVICE.put(formKey, handler);
            }
        }
    }

    /**
     * 开启的审批流表单表格映射
     */
    public static final Map<String, String> FORM_APPROVAL_TABLE = new HashMap<>(4);
    public static final Map<FormKey, ApprovalResourceHandler> FORM_SERVICE = new HashMap<>(4);
    /**
     * 自定义表单处理器（FormKey 枚举之外的表单类型统一由它处理）
     */
    public static ApprovalResourceHandler CUSTOM_FORM_SERVICE;
    public static final String NULL_POST_CONFIG = "null";

    static {
        FORM_APPROVAL_TABLE.put(FormKey.CLUE.getKey(), "clue");
        FORM_APPROVAL_TABLE.put(FormKey.CUSTOMER.getKey(), "customer");
        FORM_APPROVAL_TABLE.put(FormKey.OPPORTUNITY.getKey(), "opportunity");
        FORM_APPROVAL_TABLE.put(FormKey.QUOTATION.getKey(), "opportunity_quotation");
        FORM_APPROVAL_TABLE.put(FormKey.CONTRACT.getKey(), "contract");
        FORM_APPROVAL_TABLE.put(FormKey.INVOICE.getKey(), "contract_invoice");
        FORM_APPROVAL_TABLE.put(FormKey.ORDER.getKey(), "sales_order");
    }

    /**
     * 将审批 formType 字符串解析为 FormKey 枚举。
     * 标准枚举 key（quotation/contract/invoice/order）直接匹配；
     * 非标准值（自定义表单的 customFormId）返回 null，统一视为自定义表单处理。
     */
    public static FormKey resolveApprovalFormKey(String formType) {
        return FormKey.ofKey(formType);
    }

    /**
     * 解析审批资源处理器：标准表单按 FormKey 从 {@link #FORM_SERVICE} 取；
     * 自定义表单（formKey 为 null）返回自定义表单处理器。
     */
    public static ApprovalResourceHandler resolveApprovalHandler(FormKey formKey) {
        if (formKey == null) {
            return CUSTOM_FORM_SERVICE;
        }
        return FORM_SERVICE.get(formKey);
    }

    /**
     * 解析审批资源业务表名：标准表单按 FormKey 映射；自定义表单统一为 custom_form_data。
     */
    public static String resolveApprovalTableName(FormKey formKey) {
        if (formKey == null) {
            return "custom_form_data";
        }
        return FORM_APPROVAL_TABLE.get(formKey.getKey());
    }

    @Resource
    private BaseMapper<CustomFormData> customFormDataMapper;

    /**
     * 根据自定义表单数据ID反查 customFormId（用作审批 formType）。
     * 用于 DELETE 等无法从方法参数获取 customFormId 的时机。
     */
    public String resolveCustomFormIdByResourceId(String resourceId) {
        if (StringUtils.isBlank(resourceId)) {
            return null;
        }
        try {
            CustomFormData data = customFormDataMapper.selectByPrimaryKey(resourceId);
            return data != null ? data.getCustomFormId() : null;
        } catch (Exception e) {
            log.warn("反查 customFormId 失败，resourceId={}, error={}", resourceId, e.getMessage());
            return null;
        }
    }

    public ResourceApprovalResponse resourceDetail(String resourceId) {
        // 初始化响应对象，默认返回空审核人列表。
        ResourceApprovalResponse response = new ResourceApprovalResponse();
        response.setResourceId(resourceId);
        response.setApproveUserList(Collections.emptyList());
        if (StringUtils.isBlank(resourceId)) {
            return response;
        }

        // 查询资源最近一次审批实例（由SQL保证倒序并限制1条）。
        ApprovalInstance latestInstance = extApprovalTaskMapper.selectLatestInstanceByResourceId(resourceId);
        if (latestInstance == null) {
            return response;
        }

        // 设置审批状态并校验当前审批节点。
        response.setApproveStatus(latestInstance.getApprovalStatus());
        if (StringUtils.isBlank(latestInstance.getCurrentNodeId())) {
            return response;
        }

        // 只查询当前实例当前节点对应的审批任务。
        LambdaQueryWrapper<ApprovalTask> taskWrapper = new LambdaQueryWrapper<>();
        taskWrapper.eq(ApprovalTask::getInstanceId, latestInstance.getId())
                .eq(ApprovalTask::getStatus, ApprovalStatus.UNAPPROVED.name())
                .eq(ApprovalTask::getNodeId, latestInstance.getCurrentNodeId());
        List<ApprovalTask> tasks = approvalTaskMapper.selectListByLambda(taskWrapper);
        LambdaQueryWrapper<ApprovalRecord> autoRecordWrapper = new LambdaQueryWrapper<>();
        autoRecordWrapper.eq(ApprovalRecord::getInstanceId, latestInstance.getId())
                .eq(ApprovalRecord::getNodeId, latestInstance.getCurrentNodeId());
        List<ApprovalRecord> allRecords = approvalRecordMapper.selectListByLambda(autoRecordWrapper);
        List<ApprovalRecord> autoRecords = allRecords.stream().filter(record -> StringUtils.isBlank(record.getTaskId())
                && Strings.CI.equalsAny(record.getResult(), ApprovalStatus.AUTO_APPROVED.name(),
                        ApprovalStatus.AUTO_UNAPPROVED.name()))
                .toList();
        if (tasks.isEmpty() && autoRecords.isEmpty()) {
            return response;
        }

        // 批量加载审批人基础信息。
        List<String> approverIds = tasks.stream()
                .map(ApprovalTask::getApproverId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        Map<String, User> userMap = approverIds.isEmpty()
                ? Collections.emptyMap()
                : userMapper.selectByIds(approverIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity(), (prev, next) -> prev));

        // 批量加载任务对应审批记录（用于审批意见）。
        List<String> taskIds = tasks.stream()
                .map(ApprovalTask::getId)
                .filter(StringUtils::isNotBlank)
                .toList();
        Map<String, ApprovalRecord> taskRecordMap = Collections.emptyMap();
        if (!taskIds.isEmpty()) {
            LambdaQueryWrapper<ApprovalRecord> recordWrapper = new LambdaQueryWrapper<>();
            recordWrapper.in(ApprovalRecord::getTaskId, taskIds)
                    .orderByAsc(ApprovalRecord::getCreateTime);
            List<ApprovalRecord> records = approvalRecordMapper.selectListByLambda(recordWrapper);
            taskRecordMap = records.stream()
                    .filter(record -> StringUtils.isNotBlank(record.getTaskId()))
                    .collect(Collectors.toMap(ApprovalRecord::getTaskId, Function.identity(), (prev, next) -> next));
        }

        // 组装审核人明细并按审批人去重返回。
        Map<String, UserApprovalDTO> approveUserMap = new LinkedHashMap<>();
        for (ApprovalTask task : tasks) {
            String approverId = task.getApproverId();
            if (StringUtils.isBlank(approverId)) {
                continue;
            }
            UserApprovalDTO userApprove = new UserApprovalDTO();
            userApprove.setId(approverId);
            User user = userMap.get(approverId);
            if (user != null) {
                userApprove.setName(user.getName());
                userApprove.setEmail(user.getEmail());
            }

            userApprove.setApproveResult(StringUtils.defaultIfBlank(task.getStatus(), ApprovalStatus.PENDING.name()));
            ApprovalRecord record = taskRecordMap.get(task.getId());
            if (record != null) {
                userApprove.setApproveReason(record.getComment());
            }
            approveUserMap.put(approverId, userApprove);
        }

        // 追加自动审批的节点
        for (ApprovalRecord autoRecord : autoRecords) {
            UserApprovalDTO userApprove = new UserApprovalDTO();
            userApprove.setId("Cbot");
            userApprove.setName("Cbot");
            userApprove.setApproveResult(autoRecord.getResult());
            userApprove.setApproveReason(autoRecord.getComment());
            approveUserMap.put("auto", userApprove);
        }

        // 回填最终审核人列表。
        response.setApproveUserList(new ArrayList<>(approveUserMap.values()));
        return response;
    }

    /**
     * 更新业务表及快照的审批状态
     *
     * @param formKey        表单类型
     * @param resourceId     资源ID
     * @param approvalStatus 审批状态
     * @param userId         操作人ID
     * @param orgId          组织ID
     */
    public void updateResourceApprovalStatus(FormKey formKey, String resourceId, String approvalStatus, String userId,
            String orgId) {
        String tableName = resolveApprovalTableName(formKey);
        if (StringUtils.isBlank(tableName)) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        // 当前读避免外层事务的旧快照导致状态更新被错误跳过。
        String oldApprovalStatus = extApprovalInstanceMapper.selectApprovalStatusForUpdate(tableName, resourceId);
        if (Strings.CS.equals(approvalStatus, ApprovalStatus.APPROVED.name())) {
            clearPreUpdateSnapshot(formKey, resourceId, userId, orgId);
        }
        if (Strings.CS.equals(approvalStatus, oldApprovalStatus)) {
            return;
        }
        extApprovalInstanceMapper.updateApprovalStatus(tableName, resourceId, approvalStatus);
        if (Strings.CS.equals(approvalStatus, ApprovalStatus.APPROVED.name())) {
            extApprovalInstanceMapper.setApproved(tableName, resourceId);
        }
        // 存在快照表, 需要同步刷新审批状态
        if (formKey != null && formKey.hasSnapshot()) {
            updateSnapshotApprovalStatus(formKey, resourceId, approvalStatus);
        }
        // 记录审批状态变更日志
        saveApprovalStatusLog(formKey, resourceId, oldApprovalStatus, approvalStatus, userId, orgId);
    }

    /**
     * 保存审批状态变更日志
     *
     * @param formKey           表单类型
     * @param resourceId        资源ID
     * @param oldApprovalStatus 旧审批状态
     * @param newApprovalStatus 新审批状态
     * @param userId            操作人ID
     * @param orgId             组织ID
     */
    private void saveApprovalStatusLog(FormKey formKey, String resourceId, String oldApprovalStatus,
            String newApprovalStatus, String userId, String orgId) {
        if (StringUtils.isBlank(userId) || StringUtils.isBlank(orgId)) {
            return;
        }
        String resourceName = getInstanceResourceName(formKey, resourceId);
        if (StringUtils.isBlank(resourceName)) {
            return;
        }
        String logModule = getLogModuleOfFormKey(formKey);
        if (StringUtils.isBlank(logModule)) {
            return;
        }
        LogDTO logDTO = new LogDTO(orgId, resourceId, userId, LogType.UPDATE, logModule, resourceName);
        Map<String, String> oldMap = new HashMap<>(1);
        oldMap.put("approvalStatus", StringUtils.defaultString(oldApprovalStatus));
        logDTO.setOriginalValue(oldMap);
        Map<String, String> newMap = new HashMap<>(1);
        newMap.put("approvalStatus", StringUtils.defaultString(newApprovalStatus));
        logDTO.setModifiedValue(newMap);
        logService.add(logDTO);
    }

    /**
     * 表单类型 => 日志模块
     *
     * @param formKey 表单Key
     * @return 日志模块
     */
    public String getLogModuleOfFormKey(FormKey formKey) {
        if (formKey == null) {
            // 自定义表单（非 FormKey 枚举）
            return LogModule.CUSTOM_FORM_DATA;
        }
        return switch (formKey) {
        case CLUE -> LogModule.LEAD_INDEX;
        case CUSTOMER -> LogModule.CUSTOMER_INDEX;
        case OPPORTUNITY -> LogModule.OPPORTUNITY_INDEX;
        case QUOTATION -> LogModule.OPPORTUNITY_QUOTATION;
        case CONTRACT -> LogModule.CONTRACT_INDEX;
        case INVOICE -> LogModule.CONTRACT_INVOICE;
        case ORDER -> LogModule.ORDER_INDEX;
        default -> null;
        };
    }

    /**
     * 检查资源是否历史上审批通过过
     *
     * @param formKey    表单类型
     * @param resourceId 资源ID
     * @return 是否审批通过过
     */
    public boolean isResourceApproved(FormKey formKey, String resourceId) {
        String tableName = resolveApprovalTableName(formKey);
        if (StringUtils.isBlank(tableName)) {
            return false;
        }
        Boolean approved = extApprovalInstanceMapper.selectApproved(tableName, resourceId);
        return Boolean.TRUE.equals(approved);
    }

    /**
     * 获取审批实例资源名称
     *
     * @param formKey    表单类型
     * @param resourceId 资源ID
     */
    public String getInstanceResourceName(FormKey formKey, String resourceId) {
        String tableName = resolveApprovalTableName(formKey);
        if (StringUtils.isBlank(tableName)) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        return extApprovalInstanceMapper.selectBusinessName(tableName, resourceId);
    }

    /**
     * 获取审批资源负责人，用于审批结果通知中解析 OWNER 接收人
     *
     * @param formType   表单类型（系统表单为 FormKey key，自定义表单为表单ID）
     * @param resourceId 资源ID
     * @param orgId      组织ID
     * @return 资源负责人ID
     */
    public String getResourceOwner(String formType, String resourceId, String orgId) {
        if (StringUtils.isAnyBlank(formType, resourceId, orgId)) {
            return null;
        }
        if (FormKey.ofKey(formType) == null) {
            // 自定义表单
            CustomFormData data = customFormDataMapper.selectByPrimaryKey(resourceId);
            return data == null ? null : data.getOwner();
        }
        ResourceAccessContextProvider provider = getResourceAccessContextProvider(formType);
        ResourceAccessContext context = provider == null ? null : provider.getAccessContext(resourceId, orgId);
        return context == null ? null : context.getOwnerId();
    }

    /**
     * 更新业务快照审批状态值
     *
     * @param formKey        表单类型
     * @param resourceId     资源ID
     * @param approvalStatus 审批状态
     */
    private void updateSnapshotApprovalStatus(FormKey formKey, String resourceId, String approvalStatus) {
        ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        try {
            ResourceSnapshotApprovalParam param = ResourceSnapshotApprovalParam.builder().resourceId(resourceId)
                    .approvalStatus(approvalStatus).build();
            handler.updateSnapshotApprovalStatus(param);
        } catch (Exception e) {
            log.error("更新业务数据快照失败", e);
        }
    }

    /**
     * 保存编辑前的资源数据快照（用于审批驳回/撤回时回退）
     *
     * @param formKey      表单类型
     * @param resourceId   资源ID
     * @param userId       操作人ID
     * @param snapshotData 编辑前请求参数快照(JSON)
     */
    public void savePreUpdateSnapshot(FormKey formKey, String resourceId, String userId, String snapshotData) {
        ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        if (StringUtils.isBlank(snapshotData)) {
            return;
        }
        // 快照保存失败必须中止编辑，避免审批结束时无法恢复原数据。
        ApprovalResourceSnapshot previous = extApprovalResourceSnapshotMapper.selectByResourceId(resourceId);
        extApprovalResourceSnapshotMapper.deleteByResourceId(resourceId);
        ApprovalResourceSnapshot snapshot = new ApprovalResourceSnapshot();
        snapshot.setId(IDGenerator.nextStr());
        // 自定义表单（formKey 为 null）以 customFormId 作为快照 formKey
        snapshot.setFormKey(formKey != null ? formKey.getKey() : resolveCustomFormIdByResourceId(resourceId));
        snapshot.setResourceId(resourceId);
        snapshot.setSnapshotData(snapshotData);
        snapshot.setCreateTime(System.currentTimeMillis());
        snapshot.setCreateUser(userId);
        snapshot.setUpdateTime(System.currentTimeMillis());
        snapshot.setUpdateUser(userId);
        approvalResourceSnapshotMapper.insert(snapshot);
        String orgId = OrganizationContext.getOrganizationId();
        // 先登记新快照引用，再释放旧快照引用，避免仍在快照中的图片进入回收队列。
        richTextImageService.copySnapshotReferences(orgId, resourceId, snapshot.getId(), snapshotData);
        if (previous != null) {
            richTextImageService.removeSnapshot(orgId, previous.getId());
        }
    }

    /**
     * 审批通过后释放编辑前快照，并清理已不再引用的旧附件。
     */
    private void clearPreUpdateSnapshot(FormKey formKey, String resourceId, String userId, String orgId) {
        ApprovalResourceSnapshot snapshot = extApprovalResourceSnapshotMapper.selectByResourceId(resourceId);
        if (snapshot == null) {
            return;
        }
        ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        String currentSnapshotData = handler.getPreUpdateSnapshotData(resourceId, userId, orgId);
        approvalResourceSnapshotMapper.deleteByPrimaryKey(snapshot.getId());
        richTextImageService.removeSnapshot(orgId, snapshot.getId());
        attachmentService.cleanupSnapshotAttachments(snapshot, currentSnapshotData, orgId, userId);
    }

    /**
     * 审批后置字段更新
     *
     * @param formKey    表单Key
     * @param resourceId 资源ID
     * @param postConfig 后置配置
     */
    public void updateApprovalPostField(FormKey formKey, String resourceId, String postConfig, String currentUserId) {
        ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        List<ResourceApprovalFieldUpdateParam> fields = getUpdateFieldOfPostConfig(postConfig);
        fields = fields.stream().filter(ResourceApprovalFieldUpdateParam::isEnable)
                .filter(f -> f.getFieldValue() != null).toList();
        if (CollectionUtils.isEmpty(fields)) {
            return;
        }
        try {
            ResourceApprovalPostUpdateParam postUpdateParam = ResourceApprovalPostUpdateParam.builder().fields(fields)
                    .resourceId(resourceId).operator(currentUserId).build();
            // 标准表单的后置动作直接写字段，需在覆盖关联关系之前捕获旧宿主。
            // 自定义表单由处理器根据实际表单 ID 自行捕获和刷新。
            StatisticHostScope scope = formKey == null ? null : statisticFieldService.captureRelatedHosts(
                    formKey.getKey(), List.of(resourceId), OrganizationContext.getOrganizationId());
            handler.updateApprovalPostField(postUpdateParam);
            if (scope != null) {
                statisticFieldService.refreshAfterRelatedChange(scope, List.of(resourceId));
            }
        } catch (Exception e) {
            log.error("更新业务数据失败", e);
        }
    }

    /**
     * 获取审批流字段更新配置
     *
     * @param postConfig 配置
     * @return 更新配置
     */
    private List<ResourceApprovalFieldUpdateParam> getUpdateFieldOfPostConfig(String postConfig) {
        if (StringUtils.isBlank(postConfig) || Strings.CI.equals(NULL_POST_CONFIG, postConfig)) {
            return new ArrayList<>();
        }
        Map<String, Object> postConfigMap = JSON.parseToMap(postConfig);
        return JSON.parseArray(JSON.toJSONString(postConfigMap.get("fieldUpdateConfigs")),
                ResourceApprovalFieldUpdateParam.class);
    }

    /**
     * 手动提审仅用于尚未通过审批的新增资源。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public ApprovalPushResponse manualPush(ApprovalResourceBaseParam param, String userId, String orgId) {
        if (StringUtils.isBlank(userId)) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("no.operation.permission");
        }
        // 标识先行校验（与 lockResource 一致）, 避免非法入参在提审配置查询处 NPE 或产生多余查询。
        if (param == null || StringUtils.isAnyBlank(param.getResourceId(), param.getFormKey(), orgId)) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        ApprovalFlow flow = approvalFlowService.getEnabledFlow(param.getFormKey(), orgId);
        if (flow == null) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        ApprovalResourceState state = lockResource(param, orgId);
        if (!userId.equals(state.getCreateUser()) && !userId.equals(state.getOwner())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("no.operation.permission"));
        }
        if (ApprovalStatus.APPROVING.name().equals(state.getApprovalStatus())) {
            return new ApprovalPushResponse();
        }
        if (!Boolean.TRUE.equals(flow.getCreateExecute()) || Boolean.TRUE.equals(state.getApproved())
                || !Strings.CS.equalsAny(state.getApprovalStatus(), ApprovalStatus.PENDING.name(),
                        ApprovalStatus.UNAPPROVED.name(), ApprovalStatus.REVOKED.name())) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("no.operation.permission");
        }
        return executePush(ApprovalPushParam.builder().resourceId(param.getResourceId()).formKey(param.getFormKey())
                .orgId(orgId).userId(userId).executeTimingEnum(ExecuteTimingEnum.CREATE).build(), flow);
    }

    /**
     * 批量手动提审, 逐个资源执行 {@link #manualPush}, 与批量同意/驳回一致在单事务内顺序处理,
     * 任一资源不满足提审条件则整批回滚。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void batchManualPush(ApprovalResourceBatchParam param, String userId, String orgId) {
        if (param == null || CollectionUtils.isEmpty(param.getResourceIds())) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        for (String resourceId : param.getResourceIds()) {
            ApprovalResourceBaseParam baseParam = new ApprovalResourceBaseParam();
            baseParam.setResourceId(resourceId);
            baseParam.setFormKey(param.getFormKey());
            manualPush(baseParam, userId, orgId);
        }
    }

    /**
     * 业务操作提审，资源行锁同时保护自动和手动入口。
     */
    public ApprovalPushResponse push(ApprovalPushParam param) {
        String currentOrgId = param.getOrgId();
        WriteReceiptEvidence.approvalExpected(param.getResourceId());
        ApprovalResourceState state = lockResource(param, currentOrgId);
        // 锁定读取最新状态，不依赖外层可重复读事务已经建立的快照。
        if (ApprovalStatus.APPROVING.name().equals(state.getApprovalStatus())) {
            return new ApprovalPushResponse();
        }

        ApprovalFlow approvalFlow = approvalFlowService.getEnabledFlow(param.getFormKey(), currentOrgId);
        if (approvalFlow == null) {
            throw new GenericException(Translator.get("approval_flow.not.exist"));
        }
        return executePush(param, approvalFlow);
    }

    private ApprovalResourceState lockResource(ApprovalResourceBaseParam param, String orgId) {
        if (param == null || StringUtils.isAnyBlank(param.getResourceId(), param.getFormKey(), orgId)) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        String tableName = resolveApprovalTableName(resolveApprovalFormKey(param.getFormKey()));
        if (StringUtils.isBlank(tableName)) {
            throw OperationFailure.INVALID_FORM.exception("module.form.illegal");
        }
        ApprovalResourceState state = extApprovalInstanceMapper.selectResourceForUpdate(tableName,
                param.getResourceId(), orgId, param.getFormKey());
        if (state == null) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("no.operation.permission");
        }
        return state;
    }

    private ApprovalPushResponse executePush(ApprovalPushParam param, ApprovalFlow approvalFlow) {
        String currentOrgId = param.getOrgId();
        String currentUserId = param.getUserId();
        ApprovalInstance previousInstance = extApprovalInstanceMapper.selectLatestByResourceIdForUpdate(
                param.getResourceId(), param.getFormKey(), currentOrgId);
        // 初始化审批实例
        ApprovalInstance instance = initInstance(approvalFlow, param);
        ApprovalPushResponse response = new ApprovalPushResponse();
        ApprovalNodeResponse firstApprovalNode = null;
        // 撤销后仅在尚未离开本轮重审起点时沿用，兼容已有撤销实例。
        boolean resumeRevokedInstance = false;
        if (previousInstance != null && ApprovalStatus.REVOKED.name().equals(previousInstance.getApprovalStatus())
                && StringUtils.isNotBlank(previousInstance.getResubmitStartNodeNumber())) {
            ApprovalNode currentNode = approvalNodeMapper.selectByPrimaryKey(previousInstance.getCurrentNodeId());
            resumeRevokedInstance = currentNode != null
                    && Strings.CS.equals(currentNode.getNumber(), previousInstance.getResubmitStartNodeNumber());
        }
        if (previousInstance != null
                && (ApprovalStatus.UNAPPROVED.name().equals(previousInstance.getApprovalStatus())
                        || resumeRevokedInstance)
                && Strings.CS.equals(previousInstance.getType(), instance.getType())
                && Strings.CS.equals(StringUtils.defaultIfBlank(previousInstance.getExecuteTime(),
                        ExecuteTimingEnum.CREATE.name()), instance.getExecuteTime())
                && StringUtils.isNotBlank(previousInstance.getResubmitStartNodeNumber())) {
            ApprovalFlowVersion previousVersion = approvalFlowVersionMapper
                    .selectByPrimaryKey(previousInstance.getFlowVersionId());
            if (previousVersion != null && Strings.CS.equals(previousVersion.getFlowId(), approvalFlow.getId())) {
                firstApprovalNode = approvalFlowService.getResourceApprovalInstanceResubmitNode(instance,
                        previousInstance.getResubmitStartNodeNumber(), currentOrgId);
                if (firstApprovalNode != null) {
                    instance.setResubmitStartNodeNumber(previousInstance.getResubmitStartNodeNumber());
                }
            }
            response.setResubmitNodeInvalid(firstApprovalNode == null);
        }
        instance.setResubmitNodeInvalid(response.isResubmitNodeInvalid());
        if (firstApprovalNode == null) {
            firstApprovalNode = approvalFlowService.getResourceApprovalInstanceFirstNode(instance, currentOrgId);
        }
        if (firstApprovalNode == null) {
            throw new GenericException(Translator.get("approval_first_node.not.exist"));
        }
        instance.setCurrentNodeId(firstApprovalNode.getId());
        if (ApprovalNodeTypeEnum.valueOf(firstApprovalNode.getNodeType()) == ApprovalNodeTypeEnum.EXCEPTION) {
            // 异常节点, 目前只有自动拒绝的场景, 直接驳回
            updateResourceApprovalStatus(resolveApprovalFormKey(param.getFormKey()), param.getResourceId(),
                    ApprovalStatus.UNAPPROVED.name(), currentUserId, currentOrgId);
            approvalActionService.revertFromSnapshot(resolveApprovalFormKey(param.getFormKey()),
                    instance.getExecuteTime(), param.getResourceId(), currentUserId, currentOrgId);
            instance.setApprovalStatus(ApprovalStatus.UNAPPROVED.name());
            instance.setResubmitStartNodeNumber(null);
            instance.setApprovalTime(System.currentTimeMillis());
            WriteReceiptEvidence.approvalCreated(instance, approvalInstanceMapper.insert(instance));

            sendFinishNotice(currentOrgId, currentUserId, instance);
            return response;
        }
        if (ApprovalNodeTypeEnum.valueOf(firstApprovalNode.getNodeType()) == ApprovalNodeTypeEnum.END) {
            // 直接结束
            updateResourceApprovalStatus(resolveApprovalFormKey(param.getFormKey()), param.getResourceId(),
                    ApprovalStatus.APPROVED.name(), currentUserId, currentOrgId);
            instance.setApprovalStatus(ApprovalStatus.APPROVED.name());
            instance.setApprovalTime(System.currentTimeMillis());
            WriteReceiptEvidence.approvalCreated(instance, approvalInstanceMapper.insert(instance));
            // DELETE审批通过后，执行实际的删除操作
            if (Strings.CI.equals(instance.getExecuteTime(), ExecuteTimingEnum.DELETE.name())) {
                executeDeleteAction(instance.getType(), instance.getResourceId(), currentUserId, currentOrgId);
            }

            sendFinishNotice(currentOrgId, currentUserId, instance);
            return response;
        }
        /*
         * 正常审批流程
         * 1. 更新业务表审批状态为审批中
         * 2. 插入审批实例, 审批待办任务
         */
        updateResourceApprovalStatus(resolveApprovalFormKey(param.getFormKey()), param.getResourceId(),
                ApprovalStatus.APPROVING.name(), currentUserId, currentOrgId);
        WriteReceiptEvidence.approvalCreated(instance, approvalInstanceMapper.insert(instance));
        ApprovalNodeApproverResponse approverNode = (ApprovalNodeApproverResponse) firstApprovalNode;
        approvalActionService.handlerNextNodeApproverTasks(approverNode, instance, currentUserId, null, currentOrgId);
        return response;
    }

    /**
     * 在独立事务中提审
     * <p>
     * 用于业务事务提交后触发提审：afterCommit 回调执行时，原事务的 Connection 仍绑定在线程上，
     * 普通 REQUIRED 会复用已提交的连接，节点条件读取到的仍是旧数据；必须以新事务执行。
     *
     * @param param 提审参数
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ApprovalPushResponse pushInNewTransaction(ApprovalPushParam param) {
        return push(param);
    }

    private void sendFinishNotice(String currentOrgId, String currentUserId, ApprovalInstance instance) {
        String resourceName = getInstanceResourceName(resolveApprovalFormKey(instance.getType()),
                instance.getResourceId());
        if (StringUtils.isBlank(resourceName)) {
            return;
        }
        // 如果中间有自动通过或者驳回，那还是要通知的
        String noticeCurrentUserId = Strings.CS.equals(instance.getSubmitterId(), currentUserId)
                ? InternalUser.ADMIN.name()
                : currentUserId;
        approvalActionService.sendFinishNotice(instance, resourceName, noticeCurrentUserId, currentOrgId);
    }

    /**
     * 撤回审批
     *
     * @param param         参数
     * @param currentUserId 当前用户ID
     * @param currentOrgId  当前组织ID
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void revoke(ApprovalResourceBaseParam param, String currentUserId, String currentOrgId) {
        if (param == null || StringUtils.isAnyBlank(param.getResourceId(), param.getFormKey(), currentUserId,
                currentOrgId)) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        ApprovalInstance instance = extApprovalInstanceMapper.selectLatestByResourceIdForUpdate(param.getResourceId(),
                param.getFormKey(), currentOrgId);
        if (instance == null || !ApprovalStatus.APPROVING.name().equals(instance.getApprovalStatus())
                || !param.getResourceId().equals(instance.getResourceId())
                || !param.getFormKey().equals(instance.getType())) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        FormKey formKey = resolveApprovalFormKey(instance.getType());
        ResourceAccessContext context;
        if (formKey == null) {
            CustomFormData data = customFormDataMapper.selectByPrimaryKey(instance.getResourceId());
            if (data == null || !currentOrgId.equals(data.getOrganizationId())
                    || !instance.getType().equals(data.getCustomFormId())) {
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            context = new ResourceAccessContext();
            context.setOwnerId(data.getOwner());
            context.setApprovalStatus(data.getApprovalStatus());
        } else {
            String tableName = resolveApprovalTableName(formKey);
            if (StringUtils.isBlank(tableName) || !currentOrgId.equals(extApprovalInstanceMapper
                    .selectResourceOrganizationId(tableName, instance.getResourceId()))) {
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            ResourceAccessContextProvider provider = getResourceAccessContextProvider(instance.getType());
            context = provider != null ? provider.getAccessContext(instance.getResourceId(), currentOrgId) : null;
        }
        // 报价的访问上下文以创建人代替负责人，只能按实际提交人授权撤销。
        if (context == null || !ApprovalStatus.APPROVING.name().equals(context.getApprovalStatus())
                || (!currentUserId.equals(instance.getSubmitterId())
                        && (formKey == FormKey.QUOTATION || !currentUserId.equals(context.getOwnerId())))) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        ApprovalFlow flow = approvalFlowService.selectApprovalFlowByFormType(instance.getType(), currentOrgId);
        if (flow == null || (!Boolean.TRUE.equals(flow.getSubmitterCanRevoke())
                && !Boolean.FALSE.equals(approvalResourceQueryService
                        .getApprovingResourceFirstNodeApproved(List.of(instance.getResourceId()), currentOrgId)
                        .get(instance.getResourceId())))) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        updateResourceApprovalStatus(formKey, instance.getResourceId(), ApprovalStatus.REVOKED.name(), currentUserId,
                currentOrgId);
        // 撤回时从快照还原业务数据
        approvalActionService.revertFromSnapshot(formKey, instance.getExecuteTime(), instance.getResourceId(),
                currentUserId, currentOrgId);

        instance.setApprovalStatus(ApprovalStatus.REVOKED.name());
        instance.setApprovalTime(System.currentTimeMillis());
        instance.setUpdateUser(currentUserId);
        instance.setUpdateTime(System.currentTimeMillis());
        approvalInstanceMapper.updateById(instance);
        approvalActionService.loseCurrentNode(instance.getId(), instance.getCurrentNodeId());
    }

    /**
     * 初始化审批实例
     *
     * @param flow  审批流
     * @param param 参数
     * @return 审批实例
     */
    private ApprovalInstance initInstance(ApprovalFlow flow, ApprovalPushParam param) {
        String currentUserId = param.getUserId();
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId(IDGenerator.nextStr());
        instance.setFlowVersionId(flow.getCurrentVersionId());
        instance.setType(param.getFormKey());
        instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
        instance.setResourceId(param.getResourceId());
        // 资源名称按提审时快照落库, 待办/已办等列表据此展示, 避免每次查询 join 业务表
        instance.setResourceName(resolveResourceName(param.getFormKey(), param.getResourceId()));
        instance.setSubmitterId(currentUserId);
        instance.setSubmitTime(System.currentTimeMillis());
        instance.setCreateUser(currentUserId);
        instance.setCreateTime(System.currentTimeMillis());
        instance.setUpdateUser(currentUserId);
        instance.setUpdateTime(System.currentTimeMillis());
        instance.setComment(param.getComment());
        instance.setExecuteTime(param.getExecuteTimingEnum().name());
        instance.setUpdateFields(param.getUpdateFields());
        return instance;
    }

    /**
     * 解析待快照的资源名称
     * <p>
     * 自定义表单表单类型为 customFormId, 解析不到 FormKey 时按 custom_form_data 取名称;
     * 解析失败不影响提审, 仅记录日志。
     *
     * @param formType   表单类型(标准表单为 FormKey key, 自定义表单为 customFormId)
     * @param resourceId 资源ID
     * @return 资源名称, 解析失败返回 null
     */
    private String resolveResourceName(String formType, String resourceId) {
        try {
            return getInstanceResourceName(resolveApprovalFormKey(formType), resourceId);
        } catch (Exception e) {
            log.warn("快照资源名称失败, formType={}, resourceId={}, error={}", formType, resourceId, e.getMessage());
            return null;
        }
    }

    /**
     * DELETE审批通过后，执行实际的删除操作
     *
     * @param formType   表单类型
     * @param resourceId 资源ID
     * @param userId     操作人ID
     * @param orgId      组织ID
     */
    public void executeDeleteAction(String formType, String resourceId, String userId, String orgId) {
        FormKey formKey = resolveApprovalFormKey(formType);
        ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        HitApprovalAspect.executeDeleteSkipApproval(() -> handler.delete(resourceId, userId, orgId));
    }

    /**
     * 批量编辑触发审批流
     * 用于批量编辑多个业务资源时，判断是否开启了编辑触发审批流，
     * 如果资源历史上审批通过过，直接提审（UPDATE时机）；未通过过则设为待提审（CREATE时机）
     *
     * @param resourceIds    资源ID集合
     * @param fieldId        字段ID
     * @param formKey        业务模块（表单类型）
     * @param organizationId 组织ID
     * @param userId         操作人ID
     * @param fieldName      字段显示名称
     * @param fieldValue     字段值
     */
    public void batchEditTriggerApproval(List<String> resourceIds, String fieldId, FormKey formKey,
            String organizationId, String userId, String fieldName, Object fieldValue) {
        if (CollectionUtils.isEmpty(resourceIds) || formKey == null || StringUtils.isBlank(organizationId)) {
            return;
        }

        if (shouldSkipEditApproval(formKey.getKey(), organizationId)) {
            return;
        }

        List<BaseField> fields = moduleFormCacheService.getConfig(formKey.getKey(), organizationId).getFields();
        String valueName = resolveFieldValueName(fields, fieldId, fieldValue);
        triggerUpdateApproval(resourceIds, formKey.getKey(), formKey, fieldId, organizationId, userId,
                Translator.getWithArgs("approval.update.field", fieldName, valueName));
    }

    /**
     * 批量转移触发审批流
     * <p>
     * 转移本质是负责人单个字段的批量编辑, 判定与 {@link #batchEditTriggerApproval} 一致:
     * 历史上审批通过过的资源存编辑前快照后直接提审（UPDATE时机）, 未通过过的置为待提审（CREATE时机）。
     * 区别只在变更字段: 审批流节点条件保存的是业务字段 key（负责人即 {@code owner}）, 批量编辑传的是表单字段 id,
     * 故此处按业务字段 key 写入 updateFields, 否则负责人变更匹配不到条件节点。
     *
     * @param resourceIds    资源ID集合（调用方需先剔除负责人未发生变化的资源）
     * @param ownerField     负责人业务字段
     * @param formKey        业务模块（表单类型）
     * @param organizationId 组织ID
     * @param userId         操作人ID
     * @param fieldValue     转移后的负责人ID
     * @param comment        提交人填写的变更说明, 追加在系统生成的变更说明之后; 批量转移入口不接收, 传 null
     */
    public void batchTransferTriggerApproval(List<String> resourceIds, BusinessModuleField ownerField, FormKey formKey,
            String organizationId, String userId, Object fieldValue, String comment) {
        if (CollectionUtils.isEmpty(resourceIds) || ownerField == null || formKey == null
                || StringUtils.isBlank(organizationId) || fieldValue == null) {
            return;
        }

        if (shouldSkipEditApproval(formKey.getKey(), organizationId)) {
            return;
        }

        List<BaseField> fields = moduleFormCacheService.getConfig(formKey.getKey(), organizationId).getFields();
        String ownerKey = ownerField.getBusinessKey();
        // 负责人字段可能被自定义表单删除, 取不到字段名时退回业务字段 key, 保证审批说明不为空
        String fieldName = fields.stream()
                .filter(field -> Strings.CS.equals(field.getBusinessKey(), ownerKey))
                .map(BaseField::getName)
                .findFirst()
                .orElse(ownerKey);
        String valueName = resolveFieldValueName(fields, ownerKey, fieldValue);
        // 系统文案说明改了什么, 提交人填写的说明补充为什么改, 两条都保留审批人才看得全
        String changeComment = Translator.getWithArgs("approval.update.field", fieldName, valueName);
        String finalComment = StringUtils.isBlank(comment)
                ? changeComment
                : comment;
        triggerUpdateApproval(resourceIds, formKey.getKey(), formKey, ownerKey, organizationId, userId, finalComment);
    }

    /**
     * 按资源逐个触发编辑审批流
     * <p>
     * 历史上审批通过过的资源存编辑前快照后直接提审（UPDATE时机）, 未通过过的置为待提审（CREATE时机）。
     * 快照必须在业务数据变更前落库, 否则审批驳回/撤回时回退到的是变更后的值。
     *
     * @param resourceIds    资源ID集合
     * @param formType       表单类型（标准枚举 key 或自定义表单 customFormId）
     * @param formKey        业务模块（表单类型）, 自定义表单为 null
     * @param updateFieldId  变更字段, 用于审批节点条件匹配
     * @param organizationId 组织ID
     * @param userId         操作人ID
     * @param comment        变更说明
     */
    private void triggerUpdateApproval(List<String> resourceIds, String formType, FormKey formKey, String updateFieldId,
            String organizationId, String userId, String comment) {
        for (String resourceId : resourceIds) {
            boolean approved = isResourceApproved(formKey, resourceId);
            if (approved) {
                // 已审批通过过：UPDATE时机，直接提审
                ApprovalResourceHandler handler = resolveApprovalHandler(formKey);
                if (handler != null) {
                    String snapshotData = handler.getPreUpdateSnapshotData(resourceId, userId, organizationId);
                    if (StringUtils.isNotBlank(snapshotData)) {
                        savePreUpdateSnapshot(formKey, resourceId, userId, snapshotData);
                    }
                }
                ApprovalPushParam pushParam = ApprovalPushParam.builder()
                        .orgId(organizationId)
                        .userId(userId)
                        .resourceId(resourceId)
                        .formKey(formType)
                        .executeTimingEnum(ExecuteTimingEnum.UPDATE)
                        .updateFields(JSON.toJSONString(List.of(updateFieldId)))
                        .comment(comment)
                        .build();
                push(pushParam);
            } else {
                // 未审批通过过：CREATE时机，设为待提审
                updateResourceApprovalStatus(formKey, resourceId, ApprovalStatus.PENDING.name(), userId,
                        organizationId);
            }
        }
    }

    /**
     * 解析字段值的显示名称
     * <p>
     * 审批说明展示的是业务可读值（如负责人显示用户名, 选项字段显示选项名）,
     * 需按字段类型把库里存的原始值转换一次; 字段找不到时退回原始值,
     * 保证字段被删除后审批说明仍可读。
     *
     * @param fields     表单字段集合
     * @param fieldId    字段ID或业务字段 key
     * @param fieldValue 字段值
     * @return 字段值显示名称
     */
    private String resolveFieldValueName(List<BaseField> fields, String fieldId, Object fieldValue) {
        String valueName = fieldValue instanceof List<?> ? JSON.toJSONString(fieldValue) : fieldValue.toString();
        for (BaseField field : fields) {
            if (Strings.CS.equals(field.getId(), fieldId) || Strings.CS.equals(field.getBusinessKey(), fieldId)) {
                var customFieldResolver = ModuleFieldResolverFactory.getFieldResolver(field);
                // 将数据库中的字符串值,转换为对应的对象值
                valueName = customFieldResolver.transformToValue(field, valueName).toString();
            }
        }
        return valueName;
    }

    /**
     * 批量删除触发审批流
     * 用于批量删除多个业务资源时，判断是否开启了删除触发审批流，
     * 如果开启则直接提审（DELETE时机），跳过待提审状态
     *
     * @param resourceIds    资源ID集合
     * @param formKey        业务模块（表单类型）
     * @param organizationId 组织ID
     * @param userId         操作人ID
     * @return 命中审批流的资源ID集合
     */
    public List<String> batchDeleteTriggerApproval(List<String> resourceIds, FormKey formKey, String organizationId,
            String userId, Map<String, String> resourceNameMap) {
        if (CollectionUtils.isEmpty(resourceIds) || formKey == null || StringUtils.isBlank(organizationId)) {
            return Collections.emptyList();
        }

        WriteReceiptEvidence.batchDeleteEligible(resourceIds);
        // 检查是否命中删除审批流
        ApprovalFlow flow = approvalFlowService.getEnabledFlow(formKey.getKey(), organizationId);
        if (flow == null || !Boolean.TRUE.equals(flow.getDeleteExecute())) {
            return Collections.emptyList();
        }

        List<String> approvalResourceIds = new ArrayList<>();
        for (String resourceId : resourceIds) {
            ApprovalPushParam pushParam = ApprovalPushParam.builder()
                    .orgId(organizationId)
                    .userId(userId)
                    .resourceId(resourceId)
                    .formKey(formKey.getKey())
                    .executeTimingEnum(ExecuteTimingEnum.DELETE)
                    .comment(Translator.getWithArgs("approval.delete.resource", getFormKeyDisplayName(formKey),
                            resourceNameMap.get(resourceId)))
                    .build();
            push(pushParam);
            approvalResourceIds.add(resourceId);
        }
        return approvalResourceIds;
    }

    public String getFormKeyDisplayName(FormKey formKey) {
        if (formKey == null) {
            // 自定义表单（非 FormKey 枚举）
            return Translator.get("module.resource_type.custom_form");
        }
        return switch (formKey) {
        case CLUE -> Translator.get("module.resource_type.clue");
        case CUSTOMER -> Translator.get("module.resource_type.customer");
        case OPPORTUNITY -> Translator.get("module.resource_type.opportunity");
        case QUOTATION -> Translator.get("module.resource_type.quotation");
        case CONTRACT -> Translator.get("module.resource_type.contract");
        case INVOICE -> Translator.get("module.resource_type.invoice");
        case ORDER -> Translator.get("module.resource_type.order");
        default -> "";
        };
    }

    /**
     * 仅在审批流明确开启编辑触发时发起审批。查询失败时记录错误并跳过审批。
     *
     * @param formType       表单类型（标准枚举 key 或自定义表单 customFormId）
     * @param organizationId 组织ID
     * @return 是否跳过编辑审批
     */
    private boolean shouldSkipEditApproval(String formType, String organizationId) {
        try {
            ApprovalFlow flow = approvalFlowService.getEnabledFlow(formType, organizationId);
            return flow == null || !Boolean.TRUE.equals(flow.getUpdateExecute());
        } catch (Exception e) {
            log.error("检查是否命中审批流失败, formType:{}", formType, e);
            return true;
        }
    }

    /**
     * 批量编辑触发审批流（自定义表单）
     * 自定义表单的审批 formType 为具体的 customFormId，不在 FormKey 枚举中，
     * 故提供此字符串版入口，逻辑与 {@link #batchEditTriggerApproval} 一致。
     *
     * @param resourceIds    资源ID集合
     * @param fieldId        字段ID
     * @param formType       表单类型（customFormId）
     * @param organizationId 组织ID
     * @param userId         操作人ID
     * @param fieldName      字段显示名称
     * @param fieldValue     字段值
     */
    public void batchEditTriggerApprovalForCustomForm(List<String> resourceIds, String fieldId, String formType,
            String organizationId, String userId, String fieldName, Object fieldValue) {
        if (CollectionUtils.isEmpty(resourceIds) || StringUtils.isBlank(formType)
                || StringUtils.isBlank(organizationId)) {
            return;
        }

        if (shouldSkipEditApproval(formType, organizationId)) {
            return;
        }

        List<BaseField> fields = moduleFormCacheService.getConfig(formType, organizationId).getFields();
        String valueName = resolveFieldValueName(fields, fieldId, fieldValue);
        triggerUpdateApproval(resourceIds, formType, null, fieldId, organizationId, userId,
                Translator.getWithArgs("approval.update.field", fieldName, valueName));
    }

    /**
     * 批量删除触发审批流（自定义表单）
     * 自定义表单的审批 formType 为具体的 customFormId，不在 FormKey 枚举中，
     * 故提供此字符串版入口，逻辑与 {@link #batchDeleteTriggerApproval} 一致。
     *
     * @param resourceIds     资源ID集合
     * @param formType        表单类型（customFormId）
     * @param organizationId  组织ID
     * @param userId          操作人ID
     * @param resourceNameMap 资源ID -> 资源名称映射
     * @return 命中审批流的资源ID集合
     */
    public List<String> batchDeleteTriggerApprovalForCustomForm(List<String> resourceIds, String formType,
            String organizationId, String userId, Map<String, String> resourceNameMap) {
        if (CollectionUtils.isEmpty(resourceIds) || StringUtils.isBlank(formType)
                || StringUtils.isBlank(organizationId)) {
            return Collections.emptyList();
        }

        // 检查是否命中删除审批流
        ApprovalFlow flow = approvalFlowService.getEnabledFlow(formType, organizationId);
        if (flow == null || !Boolean.TRUE.equals(flow.getDeleteExecute())) {
            return Collections.emptyList();
        }

        List<String> approvalResourceIds = new ArrayList<>();
        for (String resourceId : resourceIds) {
            ApprovalPushParam pushParam = ApprovalPushParam.builder()
                    .orgId(organizationId)
                    .userId(userId)
                    .resourceId(resourceId)
                    .formKey(formType)
                    .executeTimingEnum(ExecuteTimingEnum.DELETE)
                    .comment(Translator.getWithArgs("approval.delete.resource", getFormKeyDisplayName(null),
                            resourceNameMap.get(resourceId)))
                    .build();
            push(pushParam);
            approvalResourceIds.add(resourceId);
        }
        return approvalResourceIds;
    }

    /**
     * 异步发送webhook
     */
    @Async
    public void sendWebHook(String postConfig, List<BaseModuleFieldValue> fieldValues, ApprovalInstance instance) {
        ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(instance.getType(),
                OrganizationContext.getOrganizationId());
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
        WebHookConfig webHookConfig;
        try {
            webHookConfig = mapper.readerFor(WebHookConfig.class)
                    .readValue(mapper.readTree(postConfig).get("webHookConfig"));
        } catch (Exception e) {
            throw new GenericException(e.getMessage());
        }
        if (webHookConfig != null && webHookConfig.getWebHookEnable()) {
            switch (webHookConfig.getWebHookMethod()) {
            case "POST" ->
                sendPost(webHookConfig, formConfig.getFields(), fieldValues, false, instance.getResourceId());
            case "GET" ->
                sendGet(webHookConfig, formConfig.getFields(), fieldValues, false, instance.getResourceId());
            default -> {
            }
            }
        }
    }

    /**
     * 发送get 请求
     */
    private HashMap<String, Object> sendGet(WebHookConfig webHookConfig, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, Boolean isTest, String resourceId) {
        Map<String, String> headers = new HashMap<>();
        String url = "";
        try {
            if (StringUtils.isNotBlank(webHookConfig.getWebHookHeader())) {
                headers = JSON.parseMap(webHookConfig.getWebHookHeader());
            }
            if (!isTest) {
                url = getDataParse(webHookConfig, moduleFields, fieldValues, resourceId);
            }
            log.info("GET请求原始参数：{}", webHookConfig.getWebHookUrl());
            log.info("GET请求解析参数：{}", url);
            String body = HttpClientUtils
                    .sendGetRequest(StringUtils.isNotBlank(url) ? url : webHookConfig.getWebHookUrl(), headers);
            log.info("GET请求webhook返回result：{}", body);
            return JSON.parseObject(body, new TypeReference<>() {
            });
        } catch (Exception e) {
            log.error("GET调用WebHook异常", e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 解析get请求 url参数/query参数
     */
    private String getDataParse(WebHookConfig webHookConfig, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, String resourceId) {
        Pattern pattern = Pattern.compile("\\$\\{([^}]+)}");
        Matcher matcher = pattern.matcher(webHookConfig.getWebHookUrl());
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String placeholder = matcher.group(1);
            Object value = getFieldValueRecursive(
                    placeholder.split("\\."),
                    1,
                    moduleFields,
                    fieldValues,
                    resourceId);

            String param = URLEncoder.encode(String.valueOf(value), StandardCharsets.UTF_8);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(param));
        }

        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * 发送post请求
     */
    private HashMap<String, Object> sendPost(WebHookConfig webHookConfig, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, Boolean isTest, String resourceId) {
        Map<String, String> headers = new HashMap<>();
        String queryBody = "";
        try {
            if (StringUtils.isNotBlank(webHookConfig.getWebHookHeader())) {
                headers = JSON.parseMap(webHookConfig.getWebHookHeader());
            }
            if (!isTest) {
                queryBody = postDataParse(webHookConfig, moduleFields, fieldValues, resourceId);
            } else {
                queryBody = webHookConfig.getWebHookBody();
            }
            log.info("POST请求原始参数：{}", webHookConfig.getWebHookBody());
            log.info("POST请求解析参数：{}", queryBody);
            String body = HttpClientUtils.sendPostRequest(webHookConfig.getWebHookUrl(), queryBody, headers);
            log.info("POST请求webhook返回result：{}", body);
            return JSON.parseObject(body, new TypeReference<>() {
            });
        } catch (Exception e) {
            log.error("POST调用WebHook异常", e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * post请求体数据解析
     */
    private String postDataParse(WebHookConfig webHookConfig, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, String resourceId) throws Exception {
        String webHookBody = webHookConfig.getWebHookBody();
        ObjectMapper mapper = JsonMapper.builderWithJackson2Defaults().build();
        JsonNode rootNode = mapper.readTree(webHookBody);
        replacePlaceholders(rootNode, moduleFields, fieldValues, resourceId);
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(rootNode);
    }

    /**
     * 映射${aa.bb}具体值的类型
     */
    private static void replacePlaceholders(JsonNode node, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, String resourceId) {
        if (node.isObject()) {
            ObjectNode objNode = (ObjectNode) node;
            for (Map.Entry<String, JsonNode> entry : objNode.properties()) {
                JsonNode childNode = entry.getValue();
                if (childNode.isString()) {
                    String text = childNode.asString();
                    Object value = replaceText(text, moduleFields, fieldValues, resourceId);
                    switch (value) {
                    case Integer intValue -> objNode.put(entry.getKey(), intValue);
                    case Long longValue -> objNode.put(entry.getKey(), longValue);
                    case Boolean booleanValue -> objNode.put(entry.getKey(), booleanValue);
                    case null, default -> objNode.put(entry.getKey(), String.valueOf(value));
                    }
                } else {
                    replacePlaceholders(childNode, moduleFields, fieldValues, resourceId);
                }
            }
        }
    }

    /**
     * POST 请求体中的字符串取首个占位符对应的字段值，没有占位符时保留原文。
     */
    private static Object replaceText(String text, List<BaseField> moduleFields, List<BaseModuleFieldValue> fieldValues,
            String resourceId) {
        Pattern pattern = Pattern.compile("\\$\\{([^}]+)\\}");
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            String placeholder = matcher.group(1);
            String[] parts = placeholder.split("\\.");
            return getFieldValueRecursive(parts, 1, moduleFields, fieldValues, resourceId);
        }
        return text;
    }

    /**
     * 递归获取${xx.xx}中的具体值
     */
    private static Object getFieldValueRecursive(String[] parts, int index, List<BaseField> moduleFields,
            List<BaseModuleFieldValue> fieldValues, String resourceId) {
        if (index >= parts.length || moduleFields == null || moduleFields.isEmpty()) {
            return null;
        }
        String key = parts[index];
        if (Strings.CI.equals(key, "id")) {
            return resourceId;
        }
        // 找到当前层级的字段
        BaseField field = moduleFields.stream()
                .filter(f -> Strings.CI.equals(f.getName(), key))
                .findFirst()
                .orElse(null);

        if (field == null) {
            return null;
        }

        // 如果还有下一层，递归去 subFields
        if (index < parts.length - 1) {
            SubField subField = Strings.CI.equals(field.getType(), FieldType.SUB_PRICE.name()) ? (PriceSubField) field
                    : (ProductSubField) field;
            BaseModuleFieldValue baseModuleFieldValue = fieldValues.stream()
                    .filter(baseField -> Strings.CI.equals(baseField.getFieldId(), subField.getId())).findFirst()
                    .orElse(null);
            return getFieldValueRecursiveSub(parts, index + 1, subField.getSubFields(), baseModuleFieldValue);
        } else {
            // 最后一层，取对应 fieldValue
            BaseModuleFieldValue moduleFieldValue;
            if (field.hasBusinessKey()) {
                moduleFieldValue = fieldValues.stream()
                        .filter(fv -> Strings.CI.equals(fv.getFieldId(), field.getBusinessKey()))
                        .findFirst().orElse(null);
            } else {
                moduleFieldValue = fieldValues.stream()
                        .filter(fv -> Strings.CI.equals(fv.getFieldId(), field.getId()))
                        .findFirst().orElse(null);
            }
            if (moduleFieldValue != null) {
                return moduleFieldValue.getFieldValue();
            }
        }

        return null;
    }

    private static Object getFieldValueRecursiveSub(String[] parts, int index, List<BaseField> subFields,
            BaseModuleFieldValue baseModuleFieldValue) {
        if (baseModuleFieldValue == null) {
            return null;
        }
        String key = parts[index];

        // 找到当前层级的字段
        BaseField field = subFields.stream()
                .filter(f -> Strings.CI.equals(f.getName(), key))
                .findFirst()
                .orElse(null);

        if (field == null) {
            return null;
        }

        if (baseModuleFieldValue.getFieldValue() instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    if (map.containsKey(field.getId())) {
                        return map.get(field.getId());
                    }
                }
            }
        }
        return null;
    }

    /**
     * 测试连接
     */
    public void testConnect(WebHookConfig webHookConfig) {
        if (webHookConfig != null && webHookConfig.getWebHookEnable()) {
            HashMap<String, Object> resultObj = new HashMap<>();
            switch (webHookConfig.getWebHookMethod()) {
            case "POST" -> {
                resultObj = sendPost(webHookConfig, null, null, true, null);
                if (MapUtils.isEmpty(resultObj)) {
                    throw new GenericException("测试连接不通过");
                }
            }
            case "GET" -> {
                resultObj = sendGet(webHookConfig, null, null, true, null);
                if (MapUtils.isEmpty(resultObj)) {
                    throw new GenericException("测试连接不通过");
                }
            }
            default -> {
            }
            }
        }
    }

    /**
     * 校验用户是否有权限查看审批详情
     */
    public void checkViewPermission(String resourceId) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        if (hasViewPermission(resourceId, userId, orgId)) {
            return;
        }
        ApprovalInstance instance = extApprovalTaskMapper.selectLatestInstanceByResourceId(resourceId);
        if (!hasInstanceViewPermission(instance, userId, orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("no.view.permission"));
        }
    }

    /**
     * 校验用户是否有权限查看审批详情
     */
    public boolean hasViewPermission(String resourceId, String userId, String orgId) {
        if (StringUtils.isBlank(resourceId) || StringUtils.isBlank(userId)) {
            return false;
        }
        // 历史任一审批实例中作为提交人或审批人/抄送人参与过, 直接放行
        if (extApprovalTaskMapper.existsResourceParticipant(resourceId, userId, orgId)) {
            String formType = getFormTypeByResourceId(resourceId);
            return !relatedResourcePermissionService.isIsolatedData(formType, resourceId, userId, orgId)
                    || hasRoleViewPermission(formType, resourceId, userId, orgId);
        }

        // 未参与过任何审批实例时，再校验资源权限
        return hasResourcePermission(resourceId, userId, orgId);
    }

    /**
     * 按指定审批实例校验经办人或业务数据查看权限，不读取资源的最新审批实例。
     */
    public boolean hasInstanceViewPermission(ApprovalInstance instance, String userId, String orgId) {
        if (instance == null || StringUtils.isAnyBlank(instance.getId(), instance.getFlowVersionId(), userId, orgId)) {
            return false;
        }
        ApprovalFlowVersion version = approvalFlowVersionMapper.selectByPrimaryKey(instance.getFlowVersionId());
        if (version == null || !orgId.equals(version.getOrganizationId())) {
            return false;
        }
        if (relatedResourcePermissionService.isIsolatedData(instance.getType(), instance.getResourceId(),
                userId, orgId)) {
            return hasRoleViewPermission(instance.getType(), instance.getResourceId(), userId, orgId);
        }
        if (userId.equals(instance.getSubmitterId()) || hasApprovalTaskPermission(instance, userId)) {
            // 审批流程实例的经办人放行 (提审人, 当前或历史节点的审批人, 抄送人;)
            return true;
        }
        if (relatedResourcePermissionService.hasRelatedReadPermission(instance.getType(), instance.getResourceId(),
                userId, orgId)) {
            return true;
        }

        // 拥有业务数据的数据查看权限放行
        String readPermission = getReadPermissionByFormType(instance.getType());
        if (StringUtils.isBlank(readPermission) || !PermissionUtils.hasPermission(readPermission)) {
            return false;
        }
        if (FormKey.ofKey(instance.getType()) == null) {
            return customFormDataService.hasViewPermission(instance.getResourceId(), userId, orgId);
        }
        ResourceAccessContextProvider provider = getResourceAccessContextProvider(instance.getType());
        ResourceAccessContext context = provider != null ? provider.getAccessContext(instance.getResourceId(), orgId)
                : null;
        return hasResourceDataPermission(provider, context, instance.getResourceId(), userId, orgId, readPermission);
    }

    /**
     * 校验用户是否参与过当前审批实例（包括审批任务和抄送任务）
     */
    private boolean hasApprovalTaskPermission(ApprovalInstance instance, String userId) {
        if (instance == null) {
            return false;
        }

        LambdaQueryWrapper<ApprovalTask> taskWrapper = new LambdaQueryWrapper<>();
        taskWrapper.eq(ApprovalTask::getInstanceId, instance.getId())
                .eq(ApprovalTask::getApproverId, userId);
        return !approvalTaskMapper.selectListByLambda(taskWrapper).isEmpty();
    }

    /**
     * 校验用户是否拥有该资源模块的查看权限
     * 当没有审批实例时，通过遍历所有 ResourceAccessContextProvider 来判断资源归属
     */
    private boolean hasResourcePermission(String resourceId, String userId, String orgId) {
        String formType = getFormTypeByResourceId(resourceId);

        // 没有审批实例时，遍历 Provider 找到资源归属并获取 formType
        if (StringUtils.isBlank(formType)) {
            Map<String, ResourceAccessContextProvider> providers = CommonBeanFactory
                    .getBeansOfType(ResourceAccessContextProvider.class);
            if (MapUtils.isNotEmpty(providers)) {
                for (ResourceAccessContextProvider provider : providers.values()) {
                    ResourceAccessContext context = provider.getAccessContext(resourceId, orgId);
                    if (context != null) {
                        formType = provider.getFormType();
                        break;
                    }
                }
            }
            if (StringUtils.isBlank(formType)) {
                return false;
            }
        }

        if (relatedResourcePermissionService.isIsolatedData(formType, resourceId, userId, orgId)) {
            return hasRoleViewPermission(formType, resourceId, userId, orgId);
        }
        String readPermission = getReadPermissionByFormType(formType);
        if (StringUtils.isBlank(readPermission) || !PermissionUtils.hasPermission(readPermission)) {
            return false;
        }

        ResourceAccessContextProvider provider = getResourceAccessContextProvider(formType);
        if (provider != null) {
            ResourceAccessContext context = provider.getAccessContext(resourceId, orgId);
            return hasResourceDataPermission(provider, context, resourceId, userId, orgId, readPermission);
        }

        return true;
    }

    private boolean hasRoleViewPermission(String formType, String resourceId, String userId, String orgId) {
        String permission = getReadPermissionByFormType(formType);
        if (StringUtils.isBlank(permission)) {
            return false;
        }
        if (FormKey.ofKey(formType) == null) {
            return PermissionUtils.hasPermission(permission)
                    && customFormDataService.hasViewPermission(resourceId, userId, orgId);
        }
        return resourcePermissionService.hasRoleResourcePermission(permission, resourceId, formType, userId, orgId);
    }

    private boolean hasResourceDataPermission(ResourceAccessContextProvider provider, ResourceAccessContext context,
            String resourceId, String userId, String orgId, String readPermission) {
        if (context == null || (provider.requiresOwner() && StringUtils.isBlank(context.getOwnerId()))) {
            return false;
        }
        return !provider.requiresOwner()
                || dataScopeService.hasDataPermission(userId, orgId, context.getOwnerId(), readPermission)
                || provider.hasAdditionalDataPermission(readPermission, resourceId, userId);
    }

    /**
     * 根据 resourceId 获取 formType
     */
    private String getFormTypeByResourceId(String resourceId) {
        ApprovalInstance instance = extApprovalTaskMapper.selectLatestInstanceByResourceId(resourceId);
        return instance != null ? instance.getType() : null;
    }

    /**
     * 根据 formType 获取查看权限常量
     */
    private String getReadPermissionByFormType(String formType) {
        if (StringUtils.isBlank(formType)) {
            return null;
        }
        FormKey key = FormKey.ofKey(formType);
        if (key == null) {
            // 非标准枚举值（自定义表单 customFormId）
            return PermissionConstants.CUSTOM_FORM_READ;
        }
        return switch (key) {
        case CLUE -> PermissionConstants.LEAD_MANAGEMENT_READ;
        case CUSTOMER -> PermissionConstants.CUSTOMER_MANAGEMENT_READ;
        case OPPORTUNITY -> PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        case QUOTATION -> PermissionConstants.OPPORTUNITY_QUOTATION_READ;
        case CONTRACT -> PermissionConstants.CONTRACT_READ;
        case INVOICE -> PermissionConstants.CONTRACT_INVOICE_READ;
        case ORDER -> PermissionConstants.ORDER_READ;
        default -> null;
        };
    }

    /**
     * 获取 ResourceAccessContextProvider
     */
    private ResourceAccessContextProvider getResourceAccessContextProvider(String formType) {
        Map<String, ResourceAccessContextProvider> providers = CommonBeanFactory
                .getBeansOfType(ResourceAccessContextProvider.class);
        return providers.values().stream()
                .filter(p -> formType.equals(p.getFormType()))
                .findFirst()
                .orElse(null);
    }
}
