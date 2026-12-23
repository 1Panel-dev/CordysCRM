package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.service.PoolCustomerService;
import cn.cordys.crm.follow.constants.FollowUpPlanStatusType;
import cn.cordys.crm.follow.constants.FollowUpPlanType;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpPlanAddRequest;
import cn.cordys.crm.follow.dto.request.FollowUpPlanPageRequest;
import cn.cordys.crm.follow.dto.request.FollowUpPlanStatusRequest;
import cn.cordys.crm.follow.dto.request.FollowUpPlanUpdateRequest;
import cn.cordys.crm.follow.dto.request.PlanHomePageRequest;
import cn.cordys.crm.follow.dto.request.PlanHomeStatisticRequest;
import cn.cordys.crm.follow.dto.response.FollowUpPlanDetailResponse;
import cn.cordys.crm.follow.dto.response.FollowUpPlanListResponse;
import cn.cordys.crm.follow.mapper.ExtFollowUpPlanMapper;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.service.PoolLeadService;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.dto.response.UserResponse;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.cordys.security.SessionUtils;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

@Service
@Transactional(rollbackFor = Exception.class)
public class FollowUpPlanService extends BaseFollowUpService {

    @Resource
    private BaseMapper<FollowUpPlan> followUpPlanMapper;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private FollowUpPlanFieldService followUpPlanFieldService;
    @Resource
    private ExtFollowUpPlanMapper extFollowUpPlanMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Opportunity> opportunityMapper;
    @Resource
    private PoolCustomerService poolCustomerService;
    @Resource
    private PoolLeadService poolLeadService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;

    /**
     * 新建跟进计划
     */
    public FollowUpPlan add(FollowUpPlanAddRequest request, String userId, String orgId) {
        checkAddCustomerPermission(request, userId, orgId);
        FollowUpPlan followUpPlan = BeanUtils.copyBean(new FollowUpPlan(), request);
        followUpPlan.setCreateTime(System.currentTimeMillis());
        followUpPlan.setUpdateTime(System.currentTimeMillis());
        followUpPlan.setUpdateUser(userId);
        followUpPlan.setCreateUser(userId);
        followUpPlan.setId(IDGenerator.nextStr());
        followUpPlan.setOrganizationId(orgId);
        followUpPlan.setStatus(FollowUpPlanStatusType.PREPARED.name());
        followUpPlan.setConverted(false);
        followUpPlan.setCommentCount(0L);
        if (StringUtils.isBlank(request.getOwner())) {
            followUpPlan.setOwner(userId);
        }
        //保存自定义字段
        followUpPlanFieldService.saveModuleField(followUpPlan, orgId, userId, request.getModuleFields(), false);
        followUpPlanMapper.insert(followUpPlan);
        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.FOLLOW_PLAN.getKey(), followUpPlan.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.FOLLOW_PLAN.getKey(), followUpPlan.getId(), orgId);

        // 消息通知: 模板中的 ${name} 取关联的客户/商机/线索名称
        sendPlanNotice(NotificationConstants.Event.FOLLOW_UP_PLAN_ADD, userId, orgId, true,
                null, null, followUpPlan,
                withResourceName(request.getModuleFields(), getRelatedResourceName(followUpPlan)));
        return followUpPlan;
    }

    private void checkAddCustomerPermission(FollowUpPlanAddRequest request, String userId, String orgId) {
        if (StringUtils.isAnyBlank(userId, orgId)) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        String customerId = request.getCustomerId();
        boolean allowJointFollow = !Strings.CI.equals("CUSTOMER", request.getType())
                || StringUtils.isBlank(request.getOwner()) || userId.equals(request.getOwner());
        String opportunityId = request.getOpportunityId();
        if (StringUtils.isBlank(opportunityId)) {
            checkCustomerFollowWritePermission(customerId, userId, orgId, allowJointFollow);
            return;
        }
        Opportunity opportunity = opportunityMapper.selectByPrimaryKey(opportunityId);
        if (opportunity == null || !orgId.equals(opportunity.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        String relatedCustomerId = opportunity.getCustomerId();
        // 商机在角色范围内时，关联客户的协作身份不参与授权。
        if ((StringUtils.isBlank(customerId) || Strings.CS.equals(customerId, relatedCustomerId))
                && hasFollowDataPermission(orgId, userId, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                        opportunity.getOwner())) {
            if (StringUtils.isNotBlank(relatedCustomerId)) {
                getFollowCustomer(relatedCustomerId, orgId);
            }
            return;
        }
        checkCustomerFollowWritePermission(customerId, userId, orgId, allowJointFollow);
        if (!Strings.CS.equals(customerId, relatedCustomerId)) {
            checkCustomerFollowWritePermission(relatedCustomerId, userId, orgId, true);
        }
    }

    /**
     * 更新跟进计划
     */
    @OperationLog(module = LogModule.FOLLOW_UP_PLAN, type = LogType.UPDATE, resourceId = "{#request.id}")
    public FollowUpPlan update(FollowUpPlanUpdateRequest request, String userId, String orgId) {
        FollowUpPlan followUpPlan = followUpPlanMapper.selectByPrimaryKey(request.getId());
        Optional.ofNullable(followUpPlan).ifPresentOrElse(plan -> {
            if (StringUtils.isBlank(orgId) || !orgId.equals(plan.getOrganizationId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            //更新跟进计划
            FollowUpPlan newPlan = BeanUtils.copyBean(new FollowUpPlan(), plan);
            FollowUpPlan updateFollowUpPlan = newPlan(newPlan, request, userId);
            // 获取模块字段
            List<BaseModuleFieldValue> originCustomerFields = followUpPlanFieldService
                    .getModuleFieldValuesByResourceId(request.getId());
            // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
            // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.FOLLOW_PLAN.getKey(), List.of(request.getId()), orgId);
            //更新模块字段
            updateModuleField(updateFollowUpPlan, request.getModuleFields(), orgId, userId);
            updateFollowUpPlan.setUpdateTime(System.currentTimeMillis());
            // 普通编辑不写回状态快照，避免覆盖并发的状态变更。
            updateFollowUpPlan.setStatus(null);
            followUpPlanMapper.update(updateFollowUpPlan);
            if (request.shouldClearEstimatedTime()) {
                extFollowUpPlanMapper.clearEstimatedTime(request.getId());
            } else if (request.getEstimatedTime() == null) {
                updateFollowUpPlan.setEstimatedTime(followUpPlan.getEstimatedTime());
            }
            updateFollowUpPlan.setStatus(followUpPlan.getStatus());
            if (updateFollowUpPlan.getConverted() == null) {
                updateFollowUpPlan.setConverted(followUpPlan.getConverted());
            }
            // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
            statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
            baseService.handleUpdateLog(followUpPlan, updateFollowUpPlan, originCustomerFields,
                    request.getModuleFields(), followUpPlan.getId(), Translator.get("update_follow_up_plan"));

            // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
            sendPlanNotice(NotificationConstants.Event.FOLLOW_UP_PLAN_UPDATE, userId, orgId, false,
                    followUpPlan, originCustomerFields, updateFollowUpPlan,
                    withResourceName(request.getModuleFields(), getRelatedResourceName(updateFollowUpPlan)));
        }, () -> {
            throw new GenericException(Translator.get("plan_not_found"));
        });
        return followUpPlanMapper.selectByPrimaryKey(request.getId());
    }

    @OperationLog(module = LogModule.FOLLOW_UP_PLAN, type = LogType.UPDATE, resourceId = "{#planId}")
    public void markConverted(String planId, String userId, String orgId) {
        resourcePermissionService.checkResourcePermission(PermissionConstants.FOLLOW_PLAN_UPDATE, planId,
                FormKeyConstants.FOLLOW_PLAN, userId, orgId);
        FollowUpPlan plan = followUpPlanMapper.selectByPrimaryKey(planId);
        if (plan == null || !Strings.CS.equals(orgId, plan.getOrganizationId())
                || !FollowUpPlanStatusType.COMPLETED.name().equals(plan.getStatus())
                || Boolean.TRUE.equals(plan.getConverted())) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        Opportunity opportunity = StringUtils.isBlank(plan.getOpportunityId()) ? null
                : opportunityMapper.selectByPrimaryKey(plan.getOpportunityId());
        if (opportunity == null || !Strings.CS.equals(orgId, opportunity.getOrganizationId())
                || !Strings.CS.equals(plan.getCustomerId(), opportunity.getCustomerId())
                || !hasFollowDataPermission(orgId, userId, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                        opportunity.getOwner())) {
            checkCustomerRecordWritePermission(plan.getCustomerId(), userId, orgId);
        }
        if (extFollowUpPlanMapper.markConverted(planId, orgId, userId, plan.getUpdateTime(),
                System.currentTimeMillis()) != 1) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        OperationLogContext.setResourceName(Translator.get("update_follow_up_plan"));
    }

    private void updateModuleField(FollowUpPlan followUpPlan, List<BaseModuleFieldValue> moduleFields, String orgId,
            String userId) {
        if (moduleFields == null) {
            // 如果为 null，则不更新
            return;
        }
        // 先删除
        followUpPlanFieldService.deleteByResourceId(followUpPlan.getId());
        // 再保存
        followUpPlanFieldService.saveModuleField(followUpPlan, orgId, userId, moduleFields, true);
    }

    private FollowUpPlan newPlan(FollowUpPlan plan, FollowUpPlanUpdateRequest request, String userId) {
        plan.setCustomerId(request.getCustomerId());
        plan.setOpportunityId(request.getOpportunityId());
        plan.setType(request.getType());
        plan.setClueId(request.getClueId());
        plan.setOwner(request.getOwner());
        plan.setContactId(request.getContactId());
        plan.setContent(request.getContent());
        plan.setMethod(request.getMethod());
        plan.setEstimatedTime(request.getEstimatedTime());
        plan.setUpdateTime(System.currentTimeMillis());
        plan.setUpdateUser(userId);
        // 普通编辑只保留旧客户端设置已转记录的行为，避免覆盖并发转换的结果。
        plan.setConverted(Boolean.TRUE.equals(request.getConverted()) ? Boolean.TRUE : null);
        return plan;
    }

    /**
     * 跟进计划列表查询
     */
    public PagerWithOption<List<FollowUpPlanListResponse>> list(FollowUpPlanPageRequest request, String userId,
            String orgId, String resourceType, String type) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<FollowUpPlanListResponse> list = extFollowUpPlanMapper.selectList(request, userId, orgId, resourceType,
                type, null);
        List<FollowUpPlanListResponse> buildList = buildListData(list, orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, list, buildList);
        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    /**
     * 跟进计划汇总查询
     *
     * @param request                请求参数
     * @param userId                 用户ID
     * @param orgId                  组织ID
     * @param dataPermission 跟进计划数据权限
     * @return 跟进计划汇总列表
     */
    public PagerWithOption<List<FollowUpPlanListResponse>> totalList(PlanHomePageRequest request, String userId,
            String orgId, DeptDataPermissionDTO dataPermission) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<FollowUpPlanListResponse> list = extFollowUpPlanMapper.selectTotalList(request, userId, orgId,
                dataPermission);
        List<FollowUpPlanListResponse> buildList = buildListData(list, orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, list, buildList);
        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    public ListStatisticResponse searchStatistic(PlanHomeStatisticRequest request, String userId, String orgId,
            DeptDataPermissionDTO dataPermission) {
        return listStatisticService.aggregate(FormKey.FOLLOW_PLAN, request, userId, orgId, dataPermission,
                extFollowUpPlanMapper, new ListStatisticResponse());
    }

    public Map<String, List<OptionDTO>> buildOptionMap(String orgId, List<FollowUpPlanListResponse> list,
            List<FollowUpPlanListResponse> buildList) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.FOLLOW_PLAN.getKey(), orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                FollowUpPlanListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getOwner, FollowUpPlanListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_OWNER.getBusinessKey(), ownerFieldOption);

        // 联系人
        List<OptionDTO> contactFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getContactId, FollowUpPlanListResponse::getContactName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_CONTACT.getBusinessKey(), contactFieldOption);
        return optionMap;
    }

    public List<FollowUpPlanListResponse> buildListData(List<FollowUpPlanListResponse> list, String orgId) {
        List<String> ids = list.stream().map(FollowUpPlanListResponse::getId).toList();
        Map<String, List<BaseModuleFieldValue>> resourceFieldMap = followUpPlanFieldService.getResourceFieldMap(ids,
                true);
        Map<String, List<BaseModuleFieldValue>> resolveFvMap = followUpPlanFieldService.setBusinessRefFieldValue(list,
                moduleFormService.getFlattenFormFields(FormKey.FOLLOW_PLAN.getKey(), orgId), resourceFieldMap);

        List<String> createUserIds = list.stream().map(FollowUpPlanListResponse::getCreateUser).toList();
        List<String> updateUserIds = list.stream().map(FollowUpPlanListResponse::getUpdateUser).toList();
        List<String> ownerIds = list.stream().map(FollowUpPlanListResponse::getOwner).toList();
        List<String> userIds = Stream.of(createUserIds, updateUserIds, ownerIds)
                .flatMap(Collection::stream)
                .distinct()
                .toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        List<String> contactIds = list.stream().map(FollowUpPlanListResponse::getContactId).toList();
        Map<String, String> contactMap = baseService.getContactMap(contactIds);

        Map<String, UserResponse> userDeptMap = baseService.getUserDepAndPhoneByUserIds(ownerIds, orgId);

        List<String> customerIds = list.stream().map(FollowUpPlanListResponse::getCustomerId).toList();
        Map<String, String> customerMap = baseService.getCustomerMap(customerIds);

        List<String> opportunityIds = list.stream().map(FollowUpPlanListResponse::getOpportunityId).toList();
        Map<String, String> opportunityMap = baseService.getOpportunityMap(opportunityIds);

        List<String> leadIds = list.stream().map(FollowUpPlanListResponse::getClueId).toList();
        Map<String, String> leadMap = baseService.getLeadMap(leadIds);

        list.forEach(planResponse -> {
            // 获取自定义字段
            List<BaseModuleFieldValue> planCustomerFields = resolveFvMap.get(planResponse.getId());
            planResponse.setModuleFields(planCustomerFields);
            planResponse.setCreateUserName(userNameMap.get(planResponse.getCreateUser()));
            planResponse.setUpdateUserName(userNameMap.get(planResponse.getUpdateUser()));
            planResponse.setOwnerName(userNameMap.get(planResponse.getOwner()));
            planResponse.setContactName(contactMap.get(planResponse.getContactId()));
            planResponse.setCustomerName(customerMap.get(planResponse.getCustomerId()));
            planResponse.setOpportunityName(opportunityMap.get(planResponse.getOpportunityId()));
            planResponse.setClueName(leadMap.get(planResponse.getClueId()));
            planResponse.setResourceType(planResponse.getType());

            UserResponse userResponse = userDeptMap.get(planResponse.getOwner());
            if (userResponse != null) {
                planResponse.setDepartmentId(userResponse.getDepartmentId());
                planResponse.setDepartmentName(userResponse.getDepartmentName());
            }
        });
        return list;
    }

    /**
     * 跟进计划详情
     */
    public FollowUpPlanDetailResponse get(String id, String orgId) {
        FollowUpPlan followUpPlan = followUpPlanMapper.selectByPrimaryKey(id);
        FollowUpPlanDetailResponse response = BeanUtils.copyBean(new FollowUpPlanDetailResponse(), followUpPlan);
        List<FollowUpPlanListResponse> buildList = buildListData(List.of(response), orgId);

        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.FOLLOW_PLAN.getKey(), orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(List.of(response),
                FollowUpPlanDetailResponse::getModuleFields);
        moduleFieldValues = followUpPlanFieldService.setBusinessRefFieldValue(List.of(response),
                moduleFormService.getFlattenFormFields(FormKey.FOLLOW_PLAN.getKey(), followUpPlan.getOrganizationId()),
                new HashMap<>(Map.of(id, moduleFieldValues))).get(id);
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getOwner, FollowUpPlanListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.FOLLOW_PLAN_OWNER.getBusinessKey(), ownerFieldOption);

        // 联系人
        List<OptionDTO> contactFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getContactId, FollowUpPlanListResponse::getContactName);
        optionMap.put(BusinessModuleField.FOLLOW_PLAN_CONTACT.getBusinessKey(), contactFieldOption);

        //客户
        List<OptionDTO> customerOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getCustomerId, FollowUpPlanListResponse::getCustomerName);
        optionMap.put(BusinessModuleField.FOLLOW_PLAN_CUSTOMER.getBusinessKey(), customerOption);

        //商机
        List<OptionDTO> opportunityOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getOpportunityId, FollowUpPlanListResponse::getOpportunityName);
        optionMap.put(BusinessModuleField.FOLLOW_PLAN_OPPORTUNITY.getBusinessKey(), opportunityOption);

        //线索
        List<OptionDTO> leadOption = moduleFormService.getBusinessFieldOption(buildList,
                FollowUpPlanListResponse::getClueId, FollowUpPlanListResponse::getClueName);
        optionMap.put(BusinessModuleField.FOLLOW_PLAN_CLUE.getBusinessKey(), leadOption);

        response.setOptionMap(optionMap);

        // 附件信息
        response.setAttachmentMap(moduleFormService.getAttachmentMap(customerFormConfig, moduleFieldValues));
        return response;
    }

    /**
     * 取消跟进计划
     */
    @OperationLog(module = LogModule.FOLLOW_UP_PLAN, type = LogType.CANCEL, resourceId = "{#id}")
    public void cancelPlan(String id, String operator) {
        FollowUpPlan followUpPlan = followUpPlanMapper.selectByPrimaryKey(id);
        if (followUpPlan == null) {
            throw new GenericException(Translator.get("plan_not_found"));
        }
        if (extFollowUpPlanMapper.updateStatusIfNotConverted(id, followUpPlan.getOrganizationId(), operator,
                FollowUpPlanStatusType.CANCELLED.name(), System.currentTimeMillis()) == 1) {
            OperationLogContext.setResourceName(Translator.get("cancel_follow_up_plan"));
        }
    }

    /**
     * 删除跟进计划
     */
    @OperationLog(module = LogModule.FOLLOW_UP_PLAN, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        FollowUpPlan followUpPlan = followUpPlanMapper.selectByPrimaryKey(id);
        if (followUpPlan == null) {
            throw new GenericException(Translator.get("plan_not_found"));
        }
        deleteByIds(List.of(id));

        // 设置操作对象
        OperationLogContext.setResourceName(Translator.get("delete_follow_up_plan"));

        // 消息通知: 删除传旧实体, 接收人按旧负责人解析
        sendPlanNotice(NotificationConstants.Event.FOLLOW_UP_PLAN_DELETE, SessionUtils.getUserId(),
                followUpPlan.getOrganizationId(), true,
                followUpPlan, withResourceName(null, getRelatedResourceName(followUpPlan)), null, null);
    }

    /*
     * 保留空值分支: 直接 new Service 的历史单测不会注入该依赖。
     */
    private void sendPlanNotice(String action, String userId, String orgId, boolean eventOnly,
            FollowUpPlan oldPlan, List<BaseModuleFieldValue> oldFields,
            FollowUpPlan newPlan, List<BaseModuleFieldValue> newFields) {
        if (commonNoticeSendService == null) {
            return;
        }
        Map<String, Object> oldValues = buildNoticeValues(oldPlan, oldFields);
        Map<String, Object> newValues = buildNoticeValues(newPlan, newFields);
        Map<String, Object> resourceValues = newPlan != null ? newValues : oldValues;
        if (resourceValues.isEmpty()) {
            return;
        }
        // ${type} 区分跟进计划关联对象类型(客户/线索/商机)，取改后优先、删除回退改前
        FollowUpPlan typePlan = newPlan != null ? newPlan : oldPlan;
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.FOLLOW_UP)
                .action(action)
                .operatorId(userId)
                .organizationId(orgId)
                .resourceId(objToStr(resourceValues.get("id")))
                .resourceName(objToStr(resourceValues.get("name")))
                .oldValues(oldValues)
                .newValues(newValues)
                .paramMap(relatedTypeParam(typePlan.getCustomerId(), typePlan.getOpportunityId(), typePlan.getClueId()))
                .excludeSelf(true)
                .eventOnly(eventOnly)
                .build());
    }

    /**
     * 跟进计划关联的客户/商机/线索名称，用于消息模板中的 ${name}
     */
    private String getRelatedResourceName(FollowUpPlan plan) {
        if (plan == null) {
            return null;
        }
        if (StringUtils.isNotBlank(plan.getCustomerId()) && !StringUtils.isNotBlank(plan.getOpportunityId())) {
            return baseService.getCustomerMap(List.of(plan.getCustomerId())).get(plan.getCustomerId());
        }
        if (StringUtils.isNotBlank(plan.getOpportunityId())) {
            return baseService.getOpportunityMap(List.of(plan.getOpportunityId())).get(plan.getOpportunityId());
        }
        if (StringUtils.isNotBlank(plan.getClueId())) {
            return baseService.getLeadMap(List.of(plan.getClueId())).get(plan.getClueId());
        }
        return null;
    }

    private List<BaseModuleFieldValue> withResourceName(List<BaseModuleFieldValue> moduleFields, String resourceName) {
        if (StringUtils.isBlank(resourceName)) {
            return moduleFields;
        }
        List<BaseModuleFieldValue> fields = moduleFields == null ? new ArrayList<>() : new ArrayList<>(moduleFields);
        fields.add(new BaseModuleFieldValue("name", resourceName));
        return fields;
    }

    /**
     * 更新状态
     */
    @OperationLog(module = LogModule.FOLLOW_UP_PLAN, type = LogType.UPDATE, resourceId = "{#request.id}")
    public void updateStatus(FollowUpPlanStatusRequest request, String userId, String orgId) {
        FollowUpPlan oldPlan = followUpPlanMapper.selectByPrimaryKey(request.getId());
        if (oldPlan == null) {
            throw new GenericException(Translator.get("plan_not_found"));
        }
        if (StringUtils.isBlank(orgId) || !orgId.equals(oldPlan.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        if (extFollowUpPlanMapper.updateStatusIfNotConverted(request.getId(), orgId, userId, request.getStatus(),
                System.currentTimeMillis()) != 1) {
            return;
        }

        // 状态变更按编辑跟进计划发送, old 取改前实体, new 用改后状态覆盖
        FollowUpPlan newPlan = BeanUtils.copyBean(new FollowUpPlan(), oldPlan);
        newPlan.setStatus(request.getStatus());
        newPlan.setUpdateUser(userId);
        String relatedName = getRelatedResourceName(newPlan);
        // 操作日志: 只有状态真正变化才写日志上下文; 状态没变时上下文为空, 切面按资源名为空丢弃这条日志
        setStatusUpdateLog(oldPlan, newPlan, relatedName);
        List<BaseModuleFieldValue> moduleFields = followUpPlanFieldService
                .getModuleFieldValuesByResourceId(request.getId());
        sendPlanNotice(NotificationConstants.Event.FOLLOW_UP_PLAN_UPDATE, userId, oldPlan.getOrganizationId(), false,
                oldPlan, moduleFields, newPlan, withResourceName(moduleFields, relatedName));
    }

    /**
     * 写入状态变更的日志快照: 改前改后都取完整实体, 差异计算后只会剩下 status 一列
     */
    private void setStatusUpdateLog(FollowUpPlan oldPlan, FollowUpPlan newPlan, String relatedName) {
        if (StringUtils.isBlank(newPlan.getStatus()) || Strings.CS.equals(oldPlan.getStatus(), newPlan.getStatus())) {
            return;
        }
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(StringUtils.defaultIfBlank(relatedName,
                                Translator.get("update_follow_up_plan")))
                        .originalValue(oldPlan)
                        .modifiedValue(newPlan)
                        .build());
    }

    public void deleteByCustomerIds(List<String> customerIds) {
        if (CollectionUtils.isEmpty(customerIds)) {
            return;
        }
        List<String> ids = getByCustomerIds(customerIds)
                .stream()
                .map(FollowUpPlan::getId)
                .toList();
        deleteByIds(ids);
    }

    private void deleteByIds(List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        // 删除会同时带走关联字段的值, 所以「这些记录关联了谁」只能删前先捕; 重算又要等删完才准。
        // 放在这里而不是三个公开入口上: 删除、按客户级联、按线索级联最后都汇到这一处。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.FOLLOW_PLAN.getKey(), ids, OrganizationContext.getOrganizationId());
        followUpPlanFieldService.deleteByResourceIds(ids);
        followUpPlanMapper.deleteByIds(ids);
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);
    }

    private List<FollowUpPlan> getByCustomerIds(List<String> customerIds) {
        LambdaQueryWrapper<FollowUpPlan> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(FollowUpPlan::getCustomerId, customerIds);
        return followUpPlanMapper.selectListByLambda(queryWrapper);
    }

    private List<FollowUpPlan> getByLeadIds(List<String> leadIds) {
        LambdaQueryWrapper<FollowUpPlan> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(FollowUpPlan::getClueId, leadIds);
        queryWrapper.eq(FollowUpPlan::getType, FollowUpPlanType.CLUE.name());
        return followUpPlanMapper.selectListByLambda(queryWrapper);
    }

    public void deleteByLeadIds(List<String> leadIds) {
        if (CollectionUtils.isEmpty(leadIds)) {
            return;
        }
        List<String> ids = getByLeadIds(leadIds)
                .stream()
                .map(FollowUpPlan::getId)
                .toList();
        deleteByIds(ids);
    }

    /**
     * 获取跟进计划对应数据权限配置
     *
     * @param currentUser    当前用户ID
     * @param organizationId 组织ID
     * @return 数据权限配置
     */
    public ResourceTabEnableDTO getTabEnableConfig(String currentUser, String organizationId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(currentUser, organizationId);
        return PermissionUtils.getTabEnableConfig(currentUser, PermissionConstants.FOLLOW_PLAN_READ, rolePermissions);
    }

    public void checkReadPermission(String id, String orgId, String userId) {
        FollowUpPlan plan = followUpPlanMapper.selectByPrimaryKey(id);
        checkRelatedReadPermission(plan == null ? null : BeanUtils.copyBean(new FollowUpRecord(), plan), orgId, userId,
                PermissionConstants.FOLLOW_PLAN_READ, FormKeyConstants.FOLLOW_PLAN);
    }
}
