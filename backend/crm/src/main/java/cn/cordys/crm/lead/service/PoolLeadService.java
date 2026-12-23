package cn.cordys.crm.lead.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.TimeUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.annotation.HitApproval;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.lead.constants.LeadStatus;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadField;
import cn.cordys.crm.lead.domain.LeadFieldBlob;
import cn.cordys.crm.lead.domain.LeadOwner;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolHiddenField;
import cn.cordys.crm.lead.domain.LeadPoolPickRule;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.LeadPoolDTO;
import cn.cordys.crm.lead.dto.LeadPoolPickRuleDTO;
import cn.cordys.crm.lead.dto.LeadPoolRecycleRuleDTO;
import cn.cordys.crm.lead.dto.request.LeadPoolImportRequest;
import cn.cordys.crm.lead.dto.request.PoolLeadPickRequest;
import cn.cordys.crm.lead.mapper.ExtLeadCapacityMapper;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.mapper.ExtLeadPoolMapper;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.RuleConditionDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.PoolBatchAssignRequest;
import cn.cordys.crm.system.dto.request.PoolBatchPickRequest;
import cn.cordys.crm.system.dto.request.PoolFreezeRequest;
import cn.cordys.crm.system.dto.request.PoolListStatisticRequest;
import cn.cordys.crm.system.dto.request.PoolUnfreezeRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Slf4j
public class PoolLeadService {

    public static final long DAY_MILLIS = 24 * 60 * 60 * 1000;
    private static final String AUTO_UNFREEZE_REASON = "冻结到期，自动解冻";
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private BaseMapper<LeadOwner> ownerMapper;
    @Resource
    private BaseMapper<LeadPool> poolMapper;
    @Resource
    private BaseMapper<User> userMapper;
    @Resource
    private BaseMapper<LeadPoolPickRule> pickRuleMapper;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> recycleRuleMapper;
    @Resource
    private ExtLeadCapacityMapper extLeadCapacityMapper;
    @Resource
    private UserExtendService userExtendService;
    @Resource
    private LogService logService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private ExtLeadPoolMapper extLeadPoolMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private LeadFieldService leadFieldService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private BaseMapper<LeadField> leadFieldMapper;
    @Resource
    private BaseMapper<LeadFieldBlob> leadFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private BaseService baseService;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;

    /**
     * 调用前须校验线索池成员权限，汇总只覆盖指定池内可见字段。
     */
    public ListStatisticResponse searchStatistic(PoolListStatisticRequest request, String userId, String orgId) {
        var hiddenFields = leadPoolService.getLeadPoolHiddenFieldsByPoolIds(List.of(request.getPoolId()));
        request.excludeHiddenFields(hiddenFields.stream().map(LeadPoolHiddenField::getFieldId).toList());
        return listStatisticService.aggregate(FormKey.CLUE, request, userId, orgId, null,
                extLeadPoolMapper, new ListStatisticResponse());
    }

    /**
     * 获取当前用户线索池选项
     *
     * @param currentUser  当前用户ID
     * @param currentOrgId 当前组织ID
     * @return 线索池选项
     */
    public List<LeadPoolDTO> getPoolOptions(String currentUser, String currentOrgId) {
        List<LeadPoolDTO> options = new ArrayList<>();
        LambdaQueryWrapper<LeadPool> poolWrapper = new LambdaQueryWrapper<>();
        poolWrapper.eq(LeadPool::getEnable, true).eq(LeadPool::getOrganizationId, currentOrgId);
        poolWrapper.orderByDesc(LeadPool::getUpdateTime);
        List<LeadPool> pools = poolMapper.selectListByLambda(poolWrapper);
        if (CollectionUtils.isEmpty(pools)) {
            return new ArrayList<>();
        }

        List<String> userIds = pools.stream().flatMap(pool -> Stream.of(pool.getCreateUser(), pool.getUpdateUser()))
                .toList();
        List<User> createOrUpdateUsers = userMapper.selectByIds(userIds.toArray(new String[0]));
        Map<String, String> userMap = createOrUpdateUsers.stream()
                .collect(Collectors.toMap(User::getId, User::getName));

        List<String> poolIds = pools.stream()
                .map(LeadPool::getId)
                .toList();

        LambdaQueryWrapper<LeadPoolPickRule> pickRuleWrapper = new LambdaQueryWrapper<>();
        pickRuleWrapper.in(LeadPoolPickRule::getPoolId, poolIds);

        List<LeadPoolPickRule> pickRules = pickRuleMapper.selectListByLambda(pickRuleWrapper);
        Map<String, LeadPoolPickRule> pickRuleMap = pickRules.stream()
                .collect(Collectors.toMap(LeadPoolPickRule::getPoolId, pickRule -> pickRule));

        LambdaQueryWrapper<LeadPoolRecycleRule> recycleRuleWrapper = new LambdaQueryWrapper<>();
        recycleRuleWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);

        List<LeadPoolRecycleRule> recycleRules = recycleRuleMapper.selectListByLambda(recycleRuleWrapper);
        Map<String, LeadPoolRecycleRule> recycleRuleMap = recycleRules.stream()
                .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, recycleRule -> recycleRule));

        Map<String, List<LeadPoolHiddenField>> hiddenFieldMap = leadPoolService
                .getLeadPoolHiddenFieldsByPoolIds(poolIds)
                .stream()
                .collect(Collectors.groupingBy(LeadPoolHiddenField::getPoolId));

        List<BaseField> fields = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(), currentOrgId)
                .getFields();

        pools.forEach(pool -> {
            List<String> scopeIds = userExtendService.getScopeOwnerIds(JSON.parseArray(pool.getScopeId(), String.class),
                    currentOrgId);
            List<String> ownerIds = userExtendService.getScopeOwnerIds(JSON.parseArray(pool.getOwnerId(), String.class),
                    currentOrgId);
            if (scopeIds.contains(currentUser) || ownerIds.contains(currentUser)
                    || Strings.CS.equals(currentUser, InternalUser.ADMIN.getValue())) {
                LeadPoolDTO poolDTO = new LeadPoolDTO();
                BeanUtils.copyBean(poolDTO, pool);
                poolDTO.setMembers(userExtendService.getScope(JSON.parseArray(pool.getScopeId(), String.class)));
                poolDTO.setOwners(userExtendService.getScope(JSON.parseArray(pool.getOwnerId(), String.class)));
                poolDTO.setCreateUserName(userMap.get(pool.getCreateUser()));
                poolDTO.setUpdateUserName(userMap.get(pool.getUpdateUser()));

                LeadPoolPickRuleDTO pickRule = new LeadPoolPickRuleDTO();
                if (pickRuleMap.get(pool.getId()) != null) {
                    BeanUtils.copyBean(pickRule, pickRuleMap.get(pool.getId()));
                }

                LeadPoolRecycleRuleDTO recycleRule = new LeadPoolRecycleRuleDTO();
                LeadPoolRecycleRule leadPoolRecycleRule = recycleRuleMap.get(pool.getId());
                if (leadPoolRecycleRule != null) {
                    BeanUtils.copyBean(recycleRule, leadPoolRecycleRule);
                    recycleRule
                            .setConditions(JSON.parseArray(leadPoolRecycleRule.getCondition(), RuleConditionDTO.class));
                }

                poolDTO.setPickRule(pickRule);
                poolDTO.setRecycleRule(recycleRule);
                poolDTO.setEditable(ownerIds.contains(currentUser));

                Set<String> hiddenFieldIds;
                if (hiddenFieldMap.get(pool.getId()) != null) {
                    hiddenFieldIds = hiddenFieldMap.get(pool.getId()).stream()
                            .map(LeadPoolHiddenField::getFieldId)
                            .collect(Collectors.toSet());
                } else {
                    hiddenFieldIds = Set.of();
                }

                poolDTO.setFieldConfigs(leadPoolService.getLeadPoolFieldConfigs(fields, hiddenFieldIds));
                options.add(poolDTO);
            }
        });
        return options;
    }

    /**
     * 领取线索
     *
     * @param request      请求参数
     * @param currentUser  当前用户ID
     * @param currentOrgId 当前组织ID
     */
    public void pick(PoolLeadPickRequest request, String currentUser, String currentOrgId) {
        validateNotFrozen(request.getClueId(), request.getPoolId(), currentOrgId);
        LeadPool pool = poolMapper.selectByPrimaryKey(request.getPoolId());
        validateCapacity(1, currentUser, currentOrgId);
        LambdaQueryWrapper<LeadPoolPickRule> pickRuleWrapper = new LambdaQueryWrapper<>();
        pickRuleWrapper.eq(LeadPoolPickRule::getPoolId, request.getPoolId());
        List<LeadPoolPickRule> leadPoolPickRules = pickRuleMapper.selectListByLambda(pickRuleWrapper);
        LeadPoolPickRule pickRule = leadPoolPickRules.getFirst();
        boolean poolAdmin = userExtendService.isPoolAdmin(JSON.parseArray(pool.getOwnerId(), String.class), currentUser,
                currentOrgId);
        if (!poolAdmin) {
            validateDailyPickNum(1, currentUser, pickRule);
        }
        ownLead(request.getClueId(), currentUser, pickRule, currentUser, LogType.PICK, currentOrgId, poolAdmin);
    }

    /**
     * 分配线索
     *
     * @param id           客户ID
     * @param assignUserId 分配用户ID
     */
    @OperationLog(module = LogModule.LEAD_POOL_INDEX, type = LogType.ASSIGN, resourceId = "{#request.clueId}")
    public void assign(String id, String assignUserId, String currentOrgId, String currentUser) {
        validateNotFrozen(id, null, currentOrgId);
        validateCapacity(1, assignUserId, currentOrgId);
        ownLead(id, assignUserId, null, currentUser, LogType.ASSIGN, currentOrgId, false);
    }

    /**
     * 删除线索（带审批校验）
     * <p>
     * 线索池数据就是线索表里的一行, 审批同样走线索的 formType, 命中删除审批时由切面提审并跳过删除。
     *
     * @param id     线索ID
     * @param userId 用户ID
     * @param orgId  组织ID
     */
    @HitApproval(formKey = FormKey.CLUE, executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        CommonBeanFactory.getBean(PoolLeadService.class).delete(id);
    }

    /**
     * 删除线索
     *
     * @param id 客户ID
     */
    @OperationLog(module = LogModule.LEAD_POOL_INDEX, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        // 统计字段: 公海删线索走的是这条路径, 不经过 LeadService, 所以这里要单独挂一次。
        // 本类没有类级 @Transactional, 捕获、删除、重算各自独立提交 —— 删除失败时重算按「数据还在」的口径算, 值仍然是对的。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CLUE.getKey(), List.of(id), OrganizationContext.getOrganizationId());
        LambdaQueryWrapper<Lead> leadWrapper = new LambdaQueryWrapper<>();
        leadWrapper.eq(Lead::getId, id);
        leadMapper.deleteByLambda(leadWrapper);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        // 设置操作对象
        OperationLogContext.setResourceName(lead.getName());
    }

    /**
     * 批量领取线索
     *
     * @param request      请求参数
     * @param currentUser  当前用户ID
     * @param currentOrgId 当前组织ID
     */
    public void batchPick(PoolBatchPickRequest request, String currentUser, String currentOrgId) {
        validateBatchNotFrozen(request.getBatchIds(), request.getPoolId(), currentOrgId);
        LeadPool pool = poolMapper.selectByPrimaryKey(request.getPoolId());
        validateCapacity(request.getBatchIds().size(), currentUser, currentOrgId);
        LambdaQueryWrapper<LeadPoolPickRule> pickRuleWrapper = new LambdaQueryWrapper<>();
        pickRuleWrapper.eq(LeadPoolPickRule::getPoolId, request.getPoolId());
        List<LeadPoolPickRule> leadPoolPickRules = pickRuleMapper.selectListByLambda(pickRuleWrapper);
        LeadPoolPickRule pickRule = leadPoolPickRules.getFirst();
        boolean poolAdmin = userExtendService.isPoolAdmin(JSON.parseArray(pool.getOwnerId(), String.class), currentUser,
                currentOrgId);
        if (!poolAdmin) {
            validateDailyPickNum(request.getBatchIds().size(), currentUser, pickRule);
        }
        request.getBatchIds()
                .forEach(id -> ownLead(id, currentUser, pickRule, currentUser, LogType.PICK, currentOrgId, poolAdmin));
    }

    /**
     * 批量分配线索
     *
     * @param request      请求参数
     * @param assignUserId 分配用户ID
     * @param currentOrgId 当前组织ID
     */
    public void batchAssign(PoolBatchAssignRequest request, String assignUserId, String currentOrgId,
            String currentUser) {
        validateBatchNotFrozen(request.getBatchIds(), null, currentOrgId);
        validateCapacity(request.getBatchIds().size(), assignUserId, currentOrgId);
        request.getBatchIds()
                .forEach(id -> ownLead(id, assignUserId, null, currentUser, LogType.ASSIGN, currentOrgId, false));
    }

    /**
     * 批量删除线索
     *
     * @param ids    线索ID集合
     * @param userId 用户ID
     * @param orgId  组织ID
     * @return 删除结果: success 实际删除数, skip 已提交审批数, fail 不存在或无权操作数
     */
    public BatchAffectReasonResponse batchDelete(List<String> ids, String userId, String orgId) {
        List<Lead> leads = leadMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(leads)) {
            return BatchAffectReasonResponse.builder().success(0).fail(ids.size()).skip(0)
                    .errorMessages(Translator.get("clue.not.exist")).build();
        }
        // 状态权限校验: 与线索批量删除一致, 过滤出当前用户有权删除的线索。
        // 审批流的状态权限配置里登记的是 CLUE_MANAGEMENT:*, 线索池权限是另一个分组, 故按资源查线索权限、按角色校验线索池权限
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                leads,
                PermissionConstants.LEAD_MANAGEMENT_DELETE,
                orgId,
                Lead::getId,
                Lead::getApprovalStatus,
                PermissionConstants.LEAD_MANAGEMENT_POOL_DELETE);
        int fail = leads.size() - permittedIds.size();
        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(fail).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }

        // 命中删除审批流的线索不直接删除, 走审批
        Map<String, String> nameMap = leads.stream()
                .filter(lead -> permittedIds.contains(lead.getId()))
                .collect(Collectors.toMap(Lead::getId, Lead::getName, (a, b) -> a));
        List<String> approvalIds = CommonBeanFactory.getBean(ApprovalResourceService.class)
                .batchDeleteTriggerApproval(permittedIds, FormKey.CLUE, orgId, userId, nameMap);
        List<String> deleteIds = permittedIds.stream().filter(id -> !approvalIds.contains(id)).toList();

        if (!CollectionUtils.isEmpty(deleteIds)) {
            // 统计字段: 见 delete —— 公海这条路不经过 LeadService
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.CLUE.getKey(), deleteIds, orgId);
            LambdaQueryWrapper<Lead> leadWrapper = new LambdaQueryWrapper<>();
            leadWrapper.in(Lead::getId, deleteIds);
            leadMapper.deleteByLambda(leadWrapper);
            // 清理审批待办
            approvalTodoService.deletePendingTasksByResourceIds(deleteIds);
            statisticFieldService.refreshAfterRelatedDelete(statisticScope);

            List<LogDTO> logs = leads.stream()
                    .filter(lead -> deleteIds.contains(lead.getId()))
                    .map(lead -> new LogDTO(orgId, lead.getId(), userId, LogType.DELETE, LogModule.LEAD_POOL_INDEX,
                            lead.getName()))
                    .toList();
            logService.batchAdd(logs);
        }

        return BatchAffectReasonResponse.builder()
                .success(deleteIds.size()).fail(fail).skip(approvalIds.size())
                .errorMessages(Translator.get("batch.operate.reason")).build();
    }

    public void freeze(PoolFreezeRequest request, String userId, String orgId) {
        Lead lead = getPoolLead(request.getId(), orgId);
        long now = System.currentTimeMillis();
        if (isFrozen(lead, now)) {
            throw new GenericException(Translator.getWithArgs("pool.resource.already_frozen", lead.getName()));
        }
        unfreezeExpired(lead, now);

        Long unfreezeTime = request.isPermanentFreeze()
                ? null
                : now + request.getFreezeDays() * DAY_MILLIS;
        if (extLeadMapper.freeze(lead.getId(), orgId, request.getReason(), unfreezeTime) == 0) {
            throw new GenericException(Translator.getWithArgs("pool.resource.already_frozen", lead.getName()));
        }
        addFreezeLog(lead, orgId, userId, LogType.FREEZE, request.getReason());
    }

    public void unfreeze(PoolUnfreezeRequest request, String userId, String orgId) {
        Lead lead = getPoolLead(request.getId(), orgId);
        long now = System.currentTimeMillis();
        if (!isFrozen(lead, now)) {
            if (unfreezeExpired(lead, now)) {
                return;
            }
            throw new GenericException(Translator.getWithArgs("pool.resource.not_frozen", lead.getName()));
        }
        if (extLeadMapper.unfreeze(lead.getId(), orgId, now, false) == 0) {
            Lead current = leadMapper.selectByPrimaryKey(lead.getId());
            if (current != null && unfreezeExpired(current, System.currentTimeMillis())) {
                return;
            }
            throw new GenericException(Translator.getWithArgs("pool.resource.not_frozen", lead.getName()));
        }
        addFreezeLog(lead, orgId, userId, LogType.UNFREEZE, request.getReason());
    }

    public void unfreezeExpired() {
        long now = System.currentTimeMillis();
        extLeadMapper.selectExpiredFrozen(now).forEach(lead -> unfreezeExpired(lead, now));
    }

    /**
     * 校验库容
     *
     * @param processCount 处理数量
     * @param ownUserId    负责人用户ID
     * @param currentOrgId 当前组织ID
     */
    public void validateCapacity(int processCount, String ownUserId, String currentOrgId) {
        // 实际可处理条数 = 负责人库容容量 - 所领取的数量 < 处理数量, 提示库容不足.
        Integer capacity = getUserCapacity(ownUserId, currentOrgId);
        int ownCount = (int) extLeadMapper.getOwnerCount(ownUserId);
        if (capacity != null && capacity - ownCount < processCount) {
            throw new GenericException(
                    Translator.getWithArgs("customer.capacity.over", Math.max(capacity - ownCount, 0)));
        }
    }

    /**
     * 校验每日领取数量
     *
     * @param pickingCount 领取数量
     * @param ownUserId    负责人用户ID
     * @param pickRule     领取规则
     */
    public void validateDailyPickNum(int pickingCount, String ownUserId, LeadPoolPickRule pickRule) {
        if (pickRule.getLimitOnNumber()) {
            LambdaQueryWrapper<Lead> leadWrapper = new LambdaQueryWrapper<>();
            leadWrapper
                    .eq(Lead::getOwner, ownUserId)
                    .eq(Lead::getInSharedPool, false)
                    .between(Lead::getCollectionTime, TimeUtils.getTodayStart(),
                            TimeUtils.getTodayStart() + DAY_MILLIS);
            List<Lead> leads = leadMapper.selectListByLambda(leadWrapper);
            int pickedCount = leads.size();
            if (pickingCount + pickedCount > pickRule.getPickNumber()) {
                throw new GenericException(Translator.get("customer.daily.pick.over"));
            }
        }
    }

    /**
     * 获取用户库容
     *
     * @param userId         用户ID
     * @param organizationId 组织ID
     * @return 库容
     */
    public Integer getUserCapacity(String userId, String organizationId) {
        List<String> scopeIds = userExtendService.getUserScopeIds(userId, organizationId);
        return extLeadCapacityMapper.getCapacityByScopeIds(scopeIds, organizationId);
    }

    /**
     * 拥有客户
     *
     * @param leadId  线索ID
     * @param ownerId 拥有人ID
     */
    private void ownLead(String leadId, String ownerId, LeadPoolPickRule pickRule, String operateUserId, String logType,
            String currentOrgId, boolean isPoolAdmin) {
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        if (lead == null) {
            throw new IllegalArgumentException(Translator.get("clue.not.exist"));
        }
        validatePoolResource(lead, pickRule == null ? null : pickRule.getPoolId(), currentOrgId);
        if (!lead.getInSharedPool()) {
            throw new GenericException(Translator.getWithArgs("clue.pool.occupied", lead.getName()));
        }
        validateNotFrozen(lead);
        if (!isPoolAdmin && pickRule != null && pickRule.getLimitNew()) {
            LocalDateTime joinPoolTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(lead.getUpdateTime()),
                    ZoneId.systemDefault());
            LocalDateTime releaseDate = joinPoolTime.plusDays(pickRule.getNewPickInterval());
            if (releaseDate.isAfter(LocalDateTime.now())) {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
                throw new GenericException(
                        Translator.getWithArgs("pool.data.release.date", releaseDate.format(formatter)));
            }
        }
        if (pickRule != null && pickRule.getLimitPreOwner()) {
            LambdaQueryWrapper<LeadOwner> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(LeadOwner::getClueId, leadId);
            List<LeadOwner> leadOwners = ownerMapper.selectListByLambda(queryWrapper);
            if (CollectionUtils.isNotEmpty(leadOwners)) {
                leadOwners.sort(Comparator.comparingLong(LeadOwner::getCollectionTime).reversed());
                LeadOwner lastOwner = leadOwners.getFirst();
                if (Strings.CS.equals(lastOwner.getOwner(), ownerId) &&
                        System.currentTimeMillis() < pickRule.getPickIntervalDays() * DAY_MILLIS
                                + lastOwner.getEndTime()) {
                    LocalDateTime nextPickTime = LocalDateTime.ofInstant(
                            Instant.ofEpochMilli(pickRule.getPickIntervalDays() * DAY_MILLIS + lastOwner.getEndTime()),
                            ZoneId.systemDefault());
                    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
                    throw new GenericException(
                            Translator.getWithArgs("customer.pre_owner.pick.limit", nextPickTime.format(formatter)));
                }
            }
        }
        String poolId = lead.getPoolId();
        lead.setPoolId(null);
        lead.setInSharedPool(false);
        lead.setOwner(ownerId);
        lead.setCollectionTime(System.currentTimeMillis());
        lead.setStage(LeadStatus.FOLLOWING.name());
        lead.setUpdateUser(ownerId);
        lead.setUpdateTime(System.currentTimeMillis());
        if (extLeadMapper.updateIncludeNullById(lead, poolId) == 0) {
            Lead current = leadMapper.selectByPrimaryKey(leadId);
            if (current != null && Boolean.TRUE.equals(current.getInSharedPool())) {
                validatePoolResource(current, poolId, currentOrgId);
                validateNotFrozen(current);
            }
            throw new GenericException(Translator.getWithArgs("clue.pool.occupied", lead.getName()));
        }

        // 日志
        LogDTO logDTO = new LogDTO(currentOrgId, lead.getId(), operateUserId, logType, LogModule.LEAD_POOL_INDEX,
                lead.getName());
        logService.add(logDTO);

        // 领取/分配通知: 分配通知新负责人(CLUE_DISTRIBUTED), 领取通知线索池管理员(CLUE_RECEIVE)
        if (Strings.CS.equals(logType, LogType.ASSIGN) || Strings.CS.equals(logType, LogType.PICK)) {
            String event = Strings.CS.equals(logType, LogType.ASSIGN)
                    ? NotificationConstants.Event.CLUE_DISTRIBUTED
                    : NotificationConstants.Event.CLUE_RECEIVE;
            Map<String, Object> values = new HashMap<>(4);
            values.put("id", lead.getId());
            values.put("name", lead.getName());
            values.put("owner", lead.getOwner());
            // 线索已移出池, 保留原池ID供线索池管理员(CLUE_SEAS_OWNER)接收人解析
            values.put("poolId", poolId);
            commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                    .taskType(NotificationConstants.Module.CLUE)
                    .action(event)
                    .operatorId(operateUserId)
                    .organizationId(currentOrgId)
                    .resourceId(lead.getId())
                    .resourceName(lead.getName())
                    .newValues(values)
                    .excludeSelf(true)
                    .eventOnly(true)
                    .build());
        }
    }

    public void checkPoolPermissionByLeadId(String leadId, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        if (!lead.getInSharedPool() || StringUtils.isBlank(lead.getPoolId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        checkPoolMember(lead.getPoolId(), userId, orgId);
    }

    /**
     * 校验当前用户是否为线索池成员（成员或管理员均可访问）
     *
     * @param poolId 线索池ID
     * @param userId 当前用户ID
     * @param orgId  组织ID
     */
    public void checkPoolMember(String poolId, String userId, String orgId) {
        LeadPool pool = poolMapper.selectByPrimaryKey(poolId);
        if (pool == null) {
            throw new GenericException(Translator.get("clue_pool_not_exist"));
        }
        List<String> scopeIds = userExtendService.getScopeOwnerIds(JSON.parseArray(pool.getScopeId(), String.class),
                orgId);
        List<String> ownerIds = userExtendService.getScopeOwnerIds(JSON.parseArray(pool.getOwnerId(), String.class),
                orgId);
        if (!scopeIds.contains(userId) && !ownerIds.contains(userId)
                && !Strings.CS.equals(userId, InternalUser.ADMIN.getValue())) {
            throw new GenericException(Translator.get("clue_pool_member_access_fail"));
        }
    }

    /**
     * 根据线索ID获取所属线索池ID
     *
     * @param leadId 线索ID
     * @return 线索池ID
     */
    public String getPoolIdByLeadId(String leadId) {
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        if (lead == null) {
            throw new GenericException(Translator.get("clue.not.exist"));
        }
        return lead.getPoolId();
    }

    private Lead getPoolLead(String id, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        if (lead == null || !Objects.equals(lead.getOrganizationId(), orgId)) {
            throw new GenericException(Translator.get("clue.not.exist"));
        }
        if (!Boolean.TRUE.equals(lead.getInSharedPool())) {
            throw new GenericException(Translator.getWithArgs("clue.pool.occupied", lead.getName()));
        }
        return lead;
    }

    private void validatePoolResource(Lead lead, String poolId, String orgId) {
        if (StringUtils.isBlank(orgId) || !orgId.equals(lead.getOrganizationId())
                || (poolId != null && !poolId.equals(lead.getPoolId()))) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    private void validateNotFrozen(String id, String poolId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        if (lead == null) {
            throw new IllegalArgumentException(Translator.get("clue.not.exist"));
        }
        validatePoolResource(lead, poolId, orgId);
        validateNotFrozen(lead);
    }

    private void validateNotFrozen(Lead lead) {
        long now = System.currentTimeMillis();
        if (isFrozen(lead, now)) {
            throw new GenericException(Translator.getWithArgs("pool.resource.frozen", lead.getName()));
        }
        unfreezeExpired(lead, now);
    }

    private void validateBatchNotFrozen(List<String> ids, String poolId, String orgId) {
        Map<String, Lead> leadMap = leadMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(Lead::getId, Function.identity()));
        for (String id : ids) {
            if (!leadMap.containsKey(id)) {
                throw new IllegalArgumentException(Translator.get("clue.not.exist"));
            }
            validatePoolResource(leadMap.get(id), poolId, orgId);
        }

        long now = System.currentTimeMillis();
        Map<String, String> messageDetail = new LinkedHashMap<>();
        ids.forEach(id -> {
            Lead lead = leadMap.get(id);
            if (isFrozen(lead, now)) {
                messageDetail.put(id, Translator.getWithArgs("pool.resource.frozen", lead.getName()));
            } else {
                unfreezeExpired(lead, now);
            }
        });
        if (!messageDetail.isEmpty()) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED, messageDetail);
        }
    }

    private boolean isFrozen(Lead lead, long now) {
        return Boolean.TRUE.equals(lead.getFrozen())
                && (lead.getUnfreezeTime() == null || lead.getUnfreezeTime() > now);
    }

    private boolean unfreezeExpired(Lead lead, long now) {
        if (!Boolean.TRUE.equals(lead.getFrozen()) || lead.getUnfreezeTime() == null
                || lead.getUnfreezeTime() > now) {
            return false;
        }
        if (extLeadMapper.unfreeze(lead.getId(), lead.getOrganizationId(), now, true) == 0) {
            return false;
        }
        addFreezeLog(lead, lead.getOrganizationId(), InternalUser.ADMIN.getValue(),
                LogType.UNFREEZE, AUTO_UNFREEZE_REASON);
        return true;
    }

    private void addFreezeLog(Lead lead, String orgId, String userId, String type, String reason) {
        LogDTO log = new LogDTO(orgId, lead.getId(), userId, type, LogModule.LEAD_POOL_INDEX, lead.getName());
        log.setDetail(StringUtils.trimToNull(reason));
        logService.add(log);
    }

    public BatchAffectReasonResponse batchUpdate(ResourceBatchEditRequest request, String userId,
            String organizationId) {
        BaseField field = leadFieldService.getAndCheckField(request.getFieldId(), organizationId);
        List<Lead> originLeads = leadMapper.selectByIds(request.getIds());
        if (CollectionUtils.isEmpty(originLeads)) {
            return BatchAffectReasonResponse.builder().success(0).fail(request.getIds().size()).skip(0)
                    .errorMessages(Translator.get("clue.not.exist")).build();
        }
        // 状态权限校验: 与线索批量编辑一致。放在负责人分支之前, 否则处于无权编辑状态(如审批中)的数据会从那条路径绕过去。
        // 审批流的状态权限配置里登记的是 CLUE_MANAGEMENT:*, 线索池权限是另一个分组, 故按资源查线索权限、按角色校验线索池权限
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                originLeads,
                PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                organizationId,
                Lead::getId,
                Lead::getApprovalStatus,
                PermissionConstants.LEAD_MANAGEMENT_POOL_UPDATE);
        int fail = originLeads.size() - permittedIds.size();
        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(fail).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }

        if (Strings.CS.equals(field.getBusinessKey(), BusinessModuleField.CLUE_OWNER.getBusinessKey())) {
            // 修改负责人就是一次分配, 分配不接审批, 走批量分配的接口
            PoolBatchAssignRequest batchAssignRequest = new PoolBatchAssignRequest();
            batchAssignRequest.setBatchIds(permittedIds);
            batchAssignRequest.setAssignUserId(request.getFieldValue().toString());
            batchAssign(batchAssignRequest, batchAssignRequest.getAssignUserId(), organizationId, userId);
            return BatchAffectReasonResponse.builder().success(permittedIds.size()).fail(fail).skip(0)
                    .errorMessages(Translator.get("batch.update.reason")).build();
        }

        // 快照须在写库前落库, 否则审批驳回/撤回时回退到的是改后的值
        ResourceBatchEditRequest filteredRequest = new ResourceBatchEditRequest();
        filteredRequest.setIds(permittedIds);
        filteredRequest.setFieldId(request.getFieldId());
        filteredRequest.setFieldValue(request.getFieldValue());
        List<Lead> permittedLeads = originLeads.stream()
                .filter(lead -> permittedIds.contains(lead.getId()))
                .toList();

        CommonBeanFactory.getBean(ApprovalResourceService.class)
                .batchEditTriggerApproval(permittedIds, request.getFieldId(), FormKey.CLUE, organizationId, userId,
                        field.getName(), request.getFieldValue());
        leadFieldService.batchUpdate(filteredRequest, field, permittedLeads, Lead.class, LogModule.LEAD_POOL_INDEX,
                extLeadMapper::batchUpdate, userId, organizationId, true);

        return BatchAffectReasonResponse.builder().success(permittedIds.size()).fail(fail).skip(0)
                .errorMessages(Translator.get("batch.update.reason")).build();
    }

    /**
     * 下载导入模板
     */
    public void downloadImportTpl(HttpServletResponse response, String orgId) {
        List<List<String>> headList = moduleFormService.getCustomImportHeadsNoRefAndOwner(FormKey.CLUE.getKey(), orgId);
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response,
                headList,
                Translator.get("clue_pool.import_tpl.name"), Translator.get(SheetKey.DATA),
                Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(
                        moduleFormService.getAllCustomImportFieldsNoOwner(FormKey.CLUE.getKey(), orgId)),
                new CustomHeadColWidthStyleStrategy());
    }

    /**
     * 导入校验
     */
    public ImportResponse importPreCheck(MultipartFile file, LeadPoolImportRequest request, String orgId) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        LeadPool pool = poolMapper.selectByPrimaryKey(request.getPoolId());
        if (pool == null) {
            throw new GenericException(Translator.get("clue_pool_not_exist"));
        }
        return checkImportExcel(file, request.getImportType(), orgId);
    }

    private ImportResponse checkImportExcel(MultipartFile file, String importType, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(FormKey.CLUE.getKey(), currentOrg);
            fields.removeIf(baseField -> Strings.CI.equals(baseField.getBusinessKey(),
                    BusinessModuleField.CLUE_OWNER.getBusinessKey()));
            CustomFieldCheckEventListener eventListener = new CustomFieldCheckEventListener(fields, "clue",
                    "clue_field", currentOrg, importType);
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(1).ignoreEmptyRow(true).sheet()
                    .doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("lead import pre-check error: {}", e.getMessage());
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 导入
     */
    public ImportResponse realImport(MultipartFile file, LeadPoolImportRequest request, String orgId, String userId) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(FormKey.CLUE.getKey(), orgId);
            fields.removeIf(baseField -> Strings.CI.equals(baseField.getBusinessKey(),
                    BusinessModuleField.CLUE_OWNER.getBusinessKey()));
            CustomImportAfterDoConsumer<Lead, BaseResourceSubField> afterDo = (leads, leadFields, leadFieldBlobs) -> {
                List<LogDTO> logs = new ArrayList<>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                case ADD -> {
                    leads.forEach(lead -> {
                        lead.setStage(LeadStatus.NEW.name());
                        lead.setInSharedPool(true);
                        lead.setPoolId(request.getPoolId());
                        lead.setFrozen(false);
                        lead.setApprovalStatus(ApprovalStatus.NONE.name());
                        logs.add(new LogDTO(orgId, lead.getId(), userId, LogType.ADD, LogModule.LEAD_POOL_INDEX,
                                lead.getName()));
                    });
                    leadMapper.batchInsert(leads);
                    leadFieldMapper.batchInsert(
                            leadFields.stream().map(field -> BeanUtils.copyBean(new LeadField(), field)).toList());
                    leadFieldBlobMapper.batchInsert(leadFieldBlobs.stream()
                            .map(field -> BeanUtils.copyBean(new LeadFieldBlob(), field)).toList());
                    // 日志
                    logService.batchAdd(logs);
                }
                case UPDATE -> {
                    List<String> ids = leads.stream().map(Lead::getId).toList();
                    if (CollectionUtils.isEmpty(ids)) {
                        break;
                    }
                    //原数据
                    List<Lead> originLeadList = leadMapper.selectByIds(ids);
                    if (CollectionUtils.isEmpty(originLeadList)) {
                        break;
                    }
                    Map<String, Lead> originLeadMaps = originLeadList.stream()
                            .collect(Collectors.toMap(Lead::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> originFieldValueMap = leadFieldService
                            .getResourceFieldMap(ids, true);

                    List<LeadField> insertField = new ArrayList<>();
                    List<LeadFieldBlob> insertFieldBlob = new ArrayList<>();
                    SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                    ExtLeadMapper leadBatchMapper = sqlSession.getMapper(ExtLeadMapper.class);
                    CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);
                    //更新
                    if (CollectionUtils.isNotEmpty(leads)) {
                        leads.forEach(lead -> {
                            lead.setInSharedPool(true);
                            lead.setPoolId(request.getPoolId());
                            leadBatchMapper.updateLead(lead);
                        });
                    }

                    if (CollectionUtils.isNotEmpty(leadFields)) {
                        List<LeadField> fieldList = leadFieldMapper
                                .selectByIds(leadFields.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, LeadField> fieldMap = fieldList.stream()
                                .collect(Collectors.toMap(LeadField::getId, Function.identity()));
                        leadFields.forEach(leadField -> {
                            if (fieldMap.containsKey(leadField.getId())) {
                                commonMapper.updateCustomerField("clue_field", leadField);
                            } else {
                                insertField.add(BeanUtils.copyBean(new LeadField(), leadField));
                            }
                        });
                    }

                    if (CollectionUtils.isNotEmpty(leadFieldBlobs)) {
                        List<LeadFieldBlob> blobList = leadFieldBlobMapper
                                .selectByIds(leadFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, LeadFieldBlob> blobMap = blobList.stream()
                                .collect(Collectors.toMap(LeadFieldBlob::getId, Function.identity()));
                        leadFieldBlobs.forEach(leadFieldBlob -> {
                            if (blobMap.containsKey(leadFieldBlob.getId())) {
                                commonMapper.updateCustomerField("clue_field_blob", leadFieldBlob);
                            } else {
                                insertFieldBlob.add(BeanUtils.copyBean(new LeadFieldBlob(), leadFieldBlob));
                            }
                        });
                    }

                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                    if (CollectionUtils.isNotEmpty(insertField)) {
                        leadFieldMapper.batchInsert(insertField);
                    }
                    if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                        leadFieldBlobMapper.batchInsert(insertFieldBlob);
                    }

                    SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                    currentSession.clearCache();

                    Map<String, Lead> modifiedLeadMaps = leadMapper.selectByIds(ids).stream()
                            .collect(Collectors.toMap(Lead::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = leadFieldService
                            .getResourceFieldMap(ids, true);

                    //日志
                    ids.forEach(id -> {
                        Lead originDate = originLeadMaps.get(id);
                        Lead modifiedDate = modifiedLeadMaps.get(id);
                        baseService.handleUpdateLog(originDate, modifiedDate, originFieldValueMap.get(id),
                                modifiedFieldValueMap.get(id), id, modifiedDate.getName());
                        LogContextInfo contextInfo = OperationLogContext.getContext();
                        if (contextInfo != null) {
                            LogDTO logDTO = new LogDTO(orgId, id, userId, LogType.UPDATE, LogModule.LEAD_POOL_INDEX,
                                    modifiedDate.getName());
                            logDTO.setOriginalValue(contextInfo.getOriginalValue());
                            logDTO.setModifiedValue(contextInfo.getModifiedValue());
                            logs.add(logDTO);
                            OperationLogContext.clear();
                        }
                    });
                    logService.batchAdd(logs);
                }
                }
            };
            // 流水号与新建共用历史表单键，不能由实体类名推导。
            CustomFieldImportEventListener<Lead> eventListener = new CustomFieldImportEventListener<>(fields,
                    Lead.class, orgId, userId,
                    "clue_field", "clue_field_blob", afterDo, 2000, null, null, request.getImportType(),
                    FormKey.CLUE.getKey());
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(1).ignoreEmptyRow(true).sheet()
                    .doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("lead import error: ", e);
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }

}
