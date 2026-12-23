package cn.cordys.crm.lead.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.LinkScenarioKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.ChartAnalysisDbRequest;
import cn.cordys.common.dto.ChartAnalysisRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseChartService;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.annotation.HitApproval;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.dto.ResourceApprovalFieldUpdateParam;
import cn.cordys.crm.approval.dto.ResourceApprovalPostUpdateParam;
import cn.cordys.crm.approval.dto.ResourceSnapshotApprovalParam;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.dto.request.BatchReTransitionCustomerRequest;
import cn.cordys.crm.customer.dto.request.CustomerAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerCollaborationAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactAddRequest;
import cn.cordys.crm.customer.dto.request.LeadChartAnalysisDbRequest;
import cn.cordys.crm.customer.dto.request.LeadTransformRequest;
import cn.cordys.crm.customer.dto.request.PoolCustomerPickRequest;
import cn.cordys.crm.customer.dto.response.CustomerListResponse;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.customer.service.CustomerContactService;
import cn.cordys.crm.customer.service.CustomerService;
import cn.cordys.crm.customer.service.PoolCustomerService;
import cn.cordys.crm.follow.constants.FollowUpPlanType;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.domain.FollowUpPlanField;
import cn.cordys.crm.follow.domain.FollowUpPlanFieldBlob;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.domain.FollowUpRecordField;
import cn.cordys.crm.follow.domain.FollowUpRecordFieldBlob;
import cn.cordys.crm.follow.service.FollowUpPlanService;
import cn.cordys.crm.follow.service.FollowUpRecordService;
import cn.cordys.crm.lead.constants.LeadStatus;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadField;
import cn.cordys.crm.lead.domain.LeadFieldBlob;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.LeadFollowDTO;
import cn.cordys.crm.lead.dto.TransformCsAssociateDTO;
import cn.cordys.crm.lead.dto.request.LeadAddRequest;
import cn.cordys.crm.lead.dto.request.LeadApprovalSnapshotRequest;
import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.request.LeadStatusUpdateRequest;
import cn.cordys.crm.lead.dto.request.LeadTransferRequest;
import cn.cordys.crm.lead.dto.request.LeadTransitionCustomerRequest;
import cn.cordys.crm.lead.dto.request.LeadUpdateRequest;
import cn.cordys.crm.lead.dto.response.LeadGetResponse;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.dto.response.LeadTransitionCustomerListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.dto.request.OpportunityAddRequest;
import cn.cordys.crm.opportunity.service.OpportunityService;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.product.service.ProductService;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.message.TemplateEnum;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.dto.DictConfigDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.form.FormLinkFill;
import cn.cordys.crm.system.dto.request.BatchPoolReasonRequest;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.PoolReasonRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.BatchAffectResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.DictService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * @author jianxing
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class LeadService implements ApprovalResourceHandler {

    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseService baseService;
    @Resource
    private DictService dictService;
    @Resource
    private CustomerService customerService;
    @Resource
    private OpportunityService opportunityService;
    @Resource
    private LeadFieldService leadFieldService;
    @Resource
    private BaseChartService baseChartService;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> recycleRuleMapper;
    @Resource
    private BaseMapper<LeadPool> leadPoolMapper;
    @Resource
    private LeadOwnerHistoryService leadOwnerHistoryService;
    @Resource
    private FollowUpRecordService followUpRecordService;
    @Resource
    private FollowUpPlanService followUpPlanService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private PoolLeadService poolLeadService;
    @Resource
    private LogService logService;
    @Resource
    private BaseMapper<CustomerContact> customerContactMapper;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private ExtProductMapper extProductMapper;
    @Resource
    private ProductService productService;
    @Resource
    private PoolCustomerService poolCustomerService;
    @Resource
    private CustomerCollaborationService customerCollaborationService;
    @Resource
    private CustomerContactService customerContactService;
    @Resource
    private ExtUserMapper extUserMapper;
    @Resource
    private BaseMapper<LeadField> leadFieldMapper;
    @Resource
    private BaseMapper<LeadFieldBlob> leadFieldBlobMapper;
    @Resource
    private BaseMapper<FollowUpRecord> followUpRecordMapper;
    @Resource
    private BaseMapper<FollowUpRecordField> followUpRecordFieldMapper;
    @Resource
    private BaseMapper<FollowUpRecordFieldBlob> followUpRecordFieldBlobMapper;
    @Resource
    private BaseMapper<FollowUpPlan> followUpPlanMapper;
    @Resource
    private BaseMapper<FollowUpPlanField> followUpPlanFieldMapper;
    @Resource
    private BaseMapper<FollowUpPlanFieldBlob> followUpPlanFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;

    public PagerWithOption<List<LeadListResponse>> list(LeadPageRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission, Boolean source) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<LeadListResponse> list = extLeadMapper.list(request, orgId, userId, deptDataPermission, source);
        List<LeadListResponse> buildList = buildListData(list, orgId);

        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, list, buildList);

        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    public ListStatisticResponse searchStatistic(ListStatisticRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        return listStatisticService.aggregate(FormKey.CLUE, request, userId, orgId, deptDataPermission,
                extLeadMapper, new ListStatisticResponse());
    }

    public Map<String, List<OptionDTO>> buildOptionMap(String orgId, List<LeadListResponse> list,
            List<LeadListResponse> buildList) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = getFormConfig(orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                LeadListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                LeadListResponse::getOwner, LeadListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<OptionDTO> productOption = extProductMapper.getOptions(orgId);
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);
        return optionMap;
    }

    public ModuleFormConfigDTO getFormConfig(String orgId) {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(), orgId);
    }

    public List<LeadListResponse> buildListData(List<LeadListResponse> list, String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }
        List<String> leadIds = list.stream().map(LeadListResponse::getId)
                .collect(Collectors.toList());

        Map<String, List<BaseModuleFieldValue>> caseCustomFiledMap = leadFieldService.getResourceFieldMap(leadIds,
                true);

        List<String> ownerIds = list.stream()
                .map(LeadListResponse::getOwner)
                .distinct()
                .toList();

        List<String> followerIds = list.stream()
                .map(LeadListResponse::getFollower)
                .distinct()
                .toList();
        List<String> createUserIds = list.stream()
                .map(LeadListResponse::getCreateUser)
                .distinct()
                .toList();
        List<String> updateUserIds = list.stream()
                .map(LeadListResponse::getUpdateUser)
                .distinct()
                .toList();
        List<String> userIds = Stream.of(ownerIds, followerIds, createUserIds, updateUserIds)
                .flatMap(Collection::stream)
                .distinct()
                .toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        // 获取负责人线索池信息
        Map<String, LeadPool> ownersDefaultPoolMap = leadPoolService.getOwnersDefaultPoolMap(ownerIds, orgId);
        List<String> poolIds = ownersDefaultPoolMap.values().stream().map(LeadPool::getId).distinct().toList();
        Map<String, LeadPoolRecycleRule> recycleRuleMap;
        if (CollectionUtils.isEmpty(poolIds)) {
            recycleRuleMap = Map.of();
        } else {
            LambdaQueryWrapper<LeadPoolRecycleRule> recycleRuleWrapper = new LambdaQueryWrapper<>();
            recycleRuleWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);
            List<LeadPoolRecycleRule> recycleRules = recycleRuleMapper.selectListByLambda(recycleRuleWrapper);
            recycleRuleMap = recycleRules.stream()
                    .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, rule -> rule));
        }

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        // 线索池原因
        DictConfigDTO dictConf = dictService.getDictConf(DictModule.CLUE_POOL_RS.name(), orgId);
        List<Dict> dictList = dictConf.getDictList();
        Map<String, String> dictMap = dictList.stream().collect(Collectors.toMap(Dict::getId, Dict::getName));

        // 审批中才需要提审人与首节点是否已通过, 其余状态不查审批实例, 统一留空
        List<String> approvingResourceIds = list.stream()
                .filter(item -> Strings.CI.equals(item.getApprovalStatus(), ApprovalStatus.APPROVING.name()))
                .map(LeadListResponse::getId).toList();
        Map<String, Boolean> firstNodeApprovedMap = baseService
                .getApprovingResourceFirstNodeApproved(approvingResourceIds, orgId);
        Map<String, String> submitterIdMap = baseService.getApprovingResourceSubmitterIds(approvingResourceIds);

        list.forEach(leadListResponse -> {
            // 获取自定义字段
            List<BaseModuleFieldValue> leadFields = caseCustomFiledMap.get(leadListResponse.getId());
            leadListResponse.setModuleFields(leadFields);

            // 设置回收公海
            LeadPool reservePool = ownersDefaultPoolMap.get(leadListResponse.getOwner());
            leadListResponse.setRecyclePoolName(reservePool != null ? reservePool.getName() : null);
            // 计算剩余归属天数
            leadListResponse.setReservedDays(leadPoolService.calcReservedDay(reservePool,
                    reservePool != null ? recycleRuleMap.get(reservePool.getId()) : null,
                    leadListResponse.getCollectionTime(), leadListResponse.getCreateTime()));

            UserDeptDTO userDeptDTO = userDeptMap.get(leadListResponse.getOwner());
            if (userDeptDTO != null) {
                leadListResponse.setDepartmentId(userDeptDTO.getDeptId());
                leadListResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
            leadListResponse.setFollowerName(userNameMap.get(leadListResponse.getFollower()));
            leadListResponse.setCreateUserName(userNameMap.get(leadListResponse.getCreateUser()));
            leadListResponse.setUpdateUserName(userNameMap.get(leadListResponse.getUpdateUser()));
            leadListResponse.setOwnerName(userNameMap.get(leadListResponse.getOwner()));
            leadListResponse.setFirstApproved(firstNodeApprovedMap.get(leadListResponse.getId()));
            leadListResponse.setSubmitterId(submitterIdMap.get(leadListResponse.getId()));
            if (StringUtils.isNotBlank(leadListResponse.getReasonId())) {
                leadListResponse.setReasonName(dictMap.get(leadListResponse.getReasonId()));
            }
        });

        return list;
    }

    /**
     * @param id 线索ID
     * @return 线索详情
     */
    public LeadGetResponse get(String id) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        if (lead == null) {
            return null;
        }
        LeadGetResponse leadGetResponse = BeanUtils.copyBean(new LeadGetResponse(), lead);
        leadGetResponse = baseService.setCreateUpdateOwnerUserName(leadGetResponse);

        // 获取模块字段
        List<BaseModuleFieldValue> leadFields = leadFieldService.getModuleFieldValuesByResourceId(id);
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = getFormConfig(lead.getOrganizationId());
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, leadFields);
        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(leadGetResponse,
                LeadGetResponse::getOwner, LeadGetResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<OptionDTO> productOption = extProductMapper.getOptions(lead.getOrganizationId());
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);

        leadGetResponse.setOptionMap(optionMap);
        leadGetResponse.setModuleFields(leadFields);

        // 线索池原因
        DictConfigDTO dictConf = dictService.getDictConf(DictModule.CLUE_POOL_RS.name(), lead.getOrganizationId());
        List<Dict> dictList = dictConf.getDictList();
        Map<String, String> dictMap = dictList.stream().collect(Collectors.toMap(Dict::getId, Dict::getName));

        if (leadGetResponse.getOwner() != null) {
            // 获取负责人线索池信息
            Map<String, LeadPool> ownersDefaultPoolMap = leadPoolService
                    .getOwnersDefaultPoolMap(List.of(leadGetResponse.getOwner()), lead.getOrganizationId());
            List<String> poolIds = ownersDefaultPoolMap.values().stream().map(LeadPool::getId).distinct().toList();
            Map<String, LeadPoolRecycleRule> recycleRuleMap;
            if (CollectionUtils.isEmpty(poolIds)) {
                recycleRuleMap = Map.of();
            } else {
                LambdaQueryWrapper<LeadPoolRecycleRule> recycleRuleWrapper = new LambdaQueryWrapper<>();
                recycleRuleWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);
                List<LeadPoolRecycleRule> recycleRules = recycleRuleMapper.selectListByLambda(recycleRuleWrapper);
                recycleRuleMap = recycleRules.stream()
                        .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, rule -> rule));
            }
            // 设置回收公海
            LeadPool reservePool = ownersDefaultPoolMap.get(leadGetResponse.getOwner());
            leadGetResponse.setRecyclePoolName(reservePool != null ? reservePool.getName() : null);
            // 计算剩余归属天数
            leadGetResponse.setReservedDays(leadPoolService.calcReservedDay(reservePool,
                    reservePool != null ? recycleRuleMap.get(reservePool.getId()) : null,
                    leadGetResponse.getCollectionTime(), leadGetResponse.getCreateTime()));

            UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(leadGetResponse.getOwner(),
                    lead.getOrganizationId());
            if (userDeptDTO != null) {
                leadGetResponse.setDepartmentId(userDeptDTO.getDeptId());
                leadGetResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
        }

        if (leadGetResponse.getFollower() != null) {
            Map<String, String> userNameMap = baseService.getUserNameMap(List.of(leadGetResponse.getFollower()));
            leadGetResponse.setFollowerName(userNameMap.get(leadGetResponse.getFollower()));
        }

        if (StringUtils.isNotBlank(leadGetResponse.getReasonId())) {
            leadGetResponse.setReasonName(dictMap.get(leadGetResponse.getReasonId()));
        }

        // 审批中才需要提审人与首节点是否已通过, 其余状态不查审批实例
        if (Strings.CI.equals(leadGetResponse.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
            Map<String, Boolean> firstNodeApprovedMap = baseService.getApprovingResourceFirstNodeApproved(List.of(id),
                    lead.getOrganizationId());
            leadGetResponse.setFirstApproved(firstNodeApprovedMap.get(id));
            leadGetResponse.setSubmitterId(baseService.getApprovingResourceSubmitterId(id));
        }

        // 附件信息
        leadGetResponse.setAttachmentMap(moduleFormService.getAttachmentMap(customerFormConfig, leadFields));

        return leadGetResponse;
    }

    /**
     * 获取线索详情 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 线索ID
     * @return 详情
     */
    public LeadGetResponse getSimple(String id) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        if (lead == null) {
            return null;
        }
        LeadGetResponse leadGetResponse = BeanUtils.copyBean(new LeadGetResponse(), lead);
        // 获取模块字段
        List<BaseModuleFieldValue> leadFields = leadFieldService.getModuleFieldValuesByResourceId(id);
        leadGetResponse.setModuleFields(leadFields);
        // 部门信息
        if (leadGetResponse.getOwner() != null) {
            leadGetResponse.setDepartmentId(
                    baseService.getDeptIdByUserId(leadGetResponse.getOwner(), lead.getOrganizationId()));
        }
        return leadGetResponse;
    }

    /**
     * 批量获取线索详情 (用于数据源批量查询优化)
     *
     * @param ids 线索ID集合
     * @return 线索详情列表
     */
    public List<LeadGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        // 批量查询资源基本信息
        List<Lead> leads = leadMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(leads)) {
            return Collections.emptyList();
        }
        // 批量查询自定义字段值
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = leadFieldService.getResourceFieldMap(ids, true);

        // 组装结果
        return leads.stream().map(lead -> {
            LeadGetResponse response = BeanUtils.copyBean(new LeadGetResponse(), lead);
            response.setModuleFields(fieldValueMap.get(lead.getId()));
            return response;
        }).toList();
    }

    @OperationLog(module = LogModule.LEAD_INDEX, type = LogType.ADD)
    @HitApproval(formKey = FormKey.CLUE, executeType = ExecuteTimingEnum.CREATE, operatorId = "{#userId}")
    public Lead add(LeadAddRequest request, String userId, String orgId) {
        productService.checkProductList(request.getProducts());
        Lead lead = BeanUtils.copyBean(new Lead(), request);
        if (StringUtils.isBlank(request.getOwner())) {
            lead.setOwner(userId);
        }
        poolLeadService.validateCapacity(1, lead.getOwner(), orgId);
        lead.setCreateTime(System.currentTimeMillis());
        lead.setUpdateTime(System.currentTimeMillis());
        lead.setCollectionTime(lead.getCreateTime());
        lead.setUpdateUser(userId);
        lead.setCreateUser(userId);
        lead.setOrganizationId(orgId);
        lead.setId(IDGenerator.nextStr());
        lead.setStage(LeadStatus.NEW.name());
        lead.setInSharedPool(false);
        lead.setFrozen(false);
        lead.setApprovalStatus(ApprovalStatus.NONE.name());
        lead.setApproved(false);

        //保存自定义字段
        leadFieldService.saveModuleField(lead, orgId, userId, request.getModuleFields(), false);

        leadMapper.insert(lead);
        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.CLUE.getKey(), lead.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.CLUE.getKey(), lead.getId(), orgId);
        baseService.handleAddLogWithResourceName(lead, request.getModuleFields());

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                NotificationConstants.Event.CLUE_ADD, userId, orgId, true, true,
                null, null, lead, request.getModuleFields());
        return lead;
    }

    @OperationLog(module = LogModule.LEAD_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.CLUE, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public Lead update(LeadUpdateRequest request, String userId, String orgId) {
        productService.checkProductList(request.getProducts());
        Lead originLead = leadMapper.selectByPrimaryKey(request.getId());
        // 审批回退是把线索还给原负责人, 不是一次新的分配, 不该受负责人容量限制;
        // 若在这里抛异常, 会被 revertToSnapshot 的 catch 吞掉, 业务数据会原地不动
        if (!Strings.CS.equals(originLead.getOwner(), request.getOwner())
                && !(request instanceof LeadApprovalSnapshotRequest)) {
            poolLeadService.validateCapacity(1, request.getOwner(), orgId);
        }

        Lead lead = BeanUtils.copyBean(new Lead(), request);
        lead.setUpdateTime(System.currentTimeMillis());
        lead.setUpdateUser(userId);
        // 保留审批状态, 编辑不改变审批状态
        lead.setApprovalStatus(originLead.getApprovalStatus());
        lead.setApproved(originLead.getApproved());

        if (StringUtils.isNotBlank(request.getOwner())) {
            if (!Strings.CS.equals(request.getOwner(), originLead.getOwner())) {
                // 如果责任人有修改，则添加责任人历史
                // 审批回退的负责人变更是回退动作本身, 不再记一条, 否则历史里会残留一次并未真正发生的负责人变更
                if (!(request instanceof LeadApprovalSnapshotRequest)) {
                    leadOwnerHistoryService.add(originLead, userId, false);
                }
                // 负责人变更单独发送转移通知：原负责人取 originCustomer、新负责人取 customer
                commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                        NotificationConstants.Event.TRANSFER_CLUE, userId, orgId, true, true,
                        originLead, null, lead, null);
            }
        }

        // 获取模块字段
        List<BaseModuleFieldValue> originCustomerFields = leadFieldService
                .getModuleFieldValuesByResourceId(request.getId());

        // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
        // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CLUE.getKey(), List.of(request.getId()), orgId);

        if (BooleanUtils.isTrue(request.getAgentInvoke())) {
            leadFieldService.updateModuleFieldByAgent(lead, originCustomerFields, request.getModuleFields(), orgId,
                    userId);
        } else {
            // 更新模块字段
            updateModuleField(lead, request.getModuleFields(), orgId, userId);
        }

        leadMapper.update(lead);
        lead = leadMapper.selectByPrimaryKey(request.getId());
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
        List<BaseModuleFieldValue> newFields = request.getModuleFields() == null ? originCustomerFields
                : request.getModuleFields();
        baseService.handleUpdateLog(originLead, lead, originCustomerFields, newFields,
                originLead.getId(), originLead.getName());

        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                NotificationConstants.Event.CLUE_UPDATE, userId, orgId, true, false,
                originLead, originCustomerFields, lead, newFields);
        return leadMapper.selectByPrimaryKey(lead.getId());
    }

    @OperationLog(module = LogModule.LEAD_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    public void updateStatus(LeadStatusUpdateRequest request, String userId, String orgId) {
        Lead originLead = leadMapper.selectByPrimaryKey(request.getId());
        Lead lead = BeanUtils.copyBean(new Lead(), request);
        lead.setUpdateTime(System.currentTimeMillis());
        lead.setUpdateUser(userId);
        if (!Strings.CI.equals(originLead.getStage(), request.getStage())) {
            // 记录修改前的状态,有修改才记录
            lead.setLastStage(originLead.getStage());
        }
        leadMapper.update(lead);
        // 日志
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(originLead.getName())
                        .originalValue(originLead)
                        .modifiedValue(leadMapper.selectByPrimaryKey(request.getId()))
                        .build());
    }

    private void updateModuleField(Lead lead, List<BaseModuleFieldValue> moduleFields, String orgId, String userId) {
        if (moduleFields == null) {
            // 如果为 null，则不更新
            return;
        }
        // 先删除
        leadFieldService.deleteByResourceId(lead.getId());
        // 再保存
        leadFieldService.saveModuleField(lead, orgId, userId, moduleFields, true);
    }

    /**
     * 按线索保存的转换关系查询客户，无客户权限时仅返回基础展示字段。
     */
    public LeadTransitionCustomerListResponse getTransitionCustomerList(String id, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        if (lead == null || StringUtils.isBlank(orgId) || !orgId.equals(lead.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        LeadTransitionCustomerListResponse response = new LeadTransitionCustomerListResponse();
        if (!FormKey.CUSTOMER.name().equals(lead.getTransitionType()) || StringUtils.isBlank(lead.getTransitionId())) {
            return response;
        }

        Customer customer = customerMapper.selectByPrimaryKey(lead.getTransitionId());
        if (customer == null || !orgId.equals(customer.getOrganizationId())) {
            return response;
        }
        CustomerListResponse item = new CustomerListResponse();
        boolean hasPermission = hasTransitionCustomerPermission(customer, item, userId, orgId)
                || (!BooleanUtils.isTrue(lead.getInSharedPool()) && Strings.CS.equals(lead.getOwner(), userId)
                && !BooleanUtils.isTrue(customer.getInSharedPool())
                && PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_READ));
        List<CustomerListResponse> list = List.of(item);
        if (hasPermission) {
            BeanUtils.copyBean(item, customer);
            // 与客户列表保持一致，自动解冻时间已到时不再按冻结客户展示。
            item.setFrozen(BooleanUtils.isTrue(customer.getFrozen())
                    && (customer.getUnfreezeTime() == null || customer.getUnfreezeTime() > System.currentTimeMillis()));
            list = customerService.buildListData(list, orgId);
            response.setOptionMap(customerService.buildOptionMap(orgId, list, list));
        } else {
            // 使用字段白名单，避免自定义字段、审批及冻结信息随基础记录泄露。
            item.setId(customer.getId());
            item.setName(customer.getName());
            item.setOwner(customer.getOwner());
            item.setFollowTime(customer.getFollowTime());
            item.setCreateTime(customer.getCreateTime());
            if (StringUtils.isNotBlank(customer.getOwner())) {
                item.setOwnerName(baseService.getUserName(customer.getOwner()));
                UserDeptDTO userDept = baseService.getUserDeptMapByUserId(customer.getOwner(), orgId);
                if (userDept != null) {
                    item.setDepartmentId(userDept.getDeptId());
                    item.setDepartmentName(userDept.getDeptName());
                }
            }
        }
        response.setList(list);
        response.setHasPermission(hasPermission);
        return response;
    }

    /**
     * 非公海关联客户仅负责人或协作人可完整查看，协作访问时保留协作类型供操作权限使用。
     */
    private boolean hasTransitionCustomerPermission(Customer customer, CustomerListResponse item, String userId,
            String orgId) {
        if (BooleanUtils.isTrue(customer.getInSharedPool())) {
            return PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_POOL_READ)
                    && poolCustomerService.hasPoolMember(customer.getPoolId(), userId, orgId);
        }
        if (!PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)) {
            return false;
        }
        if (StringUtils.isNotBlank(customer.getOwner()) && Strings.CS.equals(customer.getOwner(), userId)) {
            return true;
        }
        List<CustomerCollaboration> collaborations = customerCollaborationService
                .selectByCustomerIdAndUserId(customer.getId(), userId);
        if (CollectionUtils.isEmpty(collaborations)) {
            return false;
        }
        item.setCollaborationType(collaborations.getFirst().getCollaborationType());
        return true;
    }

    /**
     * 转移客户
     *
     * @param request 请求参数
     * @param userId  用户ID
     * @param orgId   组织ID
     */
    public void transitionCustomer(LeadTransitionCustomerRequest request, String userId, String orgId) {
        // 转换会复制线索数据，所有授权校验必须先于客户和联系人创建。
        resourcePermissionService.checkPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD);
        Lead lead = leadMapper.selectByPrimaryKey(request.getClueId());
        if (lead == null || orgId == null || !orgId.equals(lead.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        resourcePermissionService.checkResourcePermissionWithoutApprovalTask(PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                request.getClueId(), FormKey.CLUE.getKey(), userId, orgId);
        // 已转化的线索再次转化会重复创建客户, 并覆盖线索上原有的转化关系, 先于创建客户拦截
        checkNotTransitioned(lead);

        Customer customer = customerService.add(request, userId, orgId);
        // 条件更新兜底并发重复提交: 未抢到转化关系时说明已有请求完成转化, 抛异常回滚本次新建的客户
        markTransitioned(lead.getId(), customer.getId(), userId, orgId);

        // 同步添加联系人
        LambdaQueryWrapper<CustomerContact> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomerContact::getPhone, lead.getPhone())
                .eq(CustomerContact::getOrganizationId, orgId);
        List<CustomerContact> contacts = customerContactMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isEmpty(contacts)) {
            CustomerContact contact = new CustomerContact();
            contact.setId(IDGenerator.nextStr());
            contact.setCustomerId(customer.getId());
            contact.setOwner(customer.getOwner());
            contact.setName(lead.getContact());
            contact.setPhone(lead.getPhone());
            contact.setEnable(true);
            contact.setOrganizationId(orgId);
            contact.setCreateUser(userId);
            contact.setCreateTime(System.currentTimeMillis());
            contact.setUpdateUser(userId);
            contact.setUpdateTime(System.currentTimeMillis());
            customerContactMapper.insert(contact);
        }
    }

    /**
     * 校验线索尚未转化, 避免重复转化产生重复客户并覆盖原有转化关系
     * 兼容线索表的默认转化类型 {@code NONE}。
     */
    private void checkNotTransitioned(Lead lead) {
        String transitionType = lead.getTransitionType();
        if (StringUtils.isNotBlank(lead.getTransitionId())
                || (StringUtils.isNotBlank(transitionType) && !"NONE".equals(transitionType))) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED, Translator.get("clue_already_transitioned"));
        }
    }

    /**
     * 记录线索的转化关系; 仅在线索尚未转化时写入, 并发场景下只有一个请求能成功
     */
    private void markTransitioned(String leadId, String transitionId, String userId, String orgId) {
        int updated = extLeadMapper.updateTransitionIfAbsent(leadId, orgId, FormKey.CUSTOMER.name(),
                transitionId, userId, System.currentTimeMillis());
        if (updated == 0) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED, Translator.get("clue_already_transitioned"));
        }
    }

    /**
     * 删除线索（带审批校验）
     *
     * @param id     线索ID
     * @param userId 用户ID
     * @param orgId  组织ID
     */
    @HitApproval(formKey = FormKey.CLUE, executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        CommonBeanFactory.getBean(LeadService.class).delete(id, userId, orgId);
    }

    @OperationLog(module = LogModule.LEAD_INDEX, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        // 统计字段: 删除会一并带走关联字段的值, 宿主关系只能删前先捕; 重算要等下面全部删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CLUE.getKey(), List.of(id), orgId);
        // 删除客户
        leadMapper.deleteByPrimaryKey(id);
        // 删除客户模块字段
        leadFieldService.deleteByResourceId(id);
        // 删除责任人历史
        leadOwnerHistoryService.deleteByLeadIds(List.of(id));
        // 删除跟进记录
        followUpRecordService.deleteByLeadIds(List.of(id));
        // 删除跟进计划
        followUpPlanService.deleteByLeadIds(List.of(id));
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        // 设置操作对象
        OperationLogContext.setResourceName(lead.getName());

        // 消息通知
        // 线索池的线索没有负责人, List.of(null) 会直接抛 NPE; 审批通过后执行的删除也会走到这里
        List<String> receivers = StringUtils.isBlank(lead.getOwner()) ? List.of() : List.of(lead.getOwner());
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                NotificationConstants.Event.CLUE_DELETED, userId, orgId, true, true,
                lead, null, null, null);
    }

    /**
     * 批量转移线索（批量入口不接收提交说明）
     */
    public BatchAffectReasonResponse batchTransfer(LeadBatchTransferRequest request, String userId, String orgId) {
        return batchTransfer(request, userId, orgId, request.getComment());
    }

    /**
     * 单独转移线索
     * <p>
     * 单独转移与批量转移是同一段逻辑, 差别只有入参形态（单条 id 包成 List）和提交人填写的审批说明;
     * 复用批量入口而不是另写一份, 转移 SQL、负责人历史和提审顺序才不会两边走偏。
     *
     * @param request 转移请求
     * @param userId  操作人ID
     * @param orgId   组织ID
     * @return 成功/跳过/失败计数
     */
    public BatchAffectReasonResponse transfer(LeadTransferRequest request, String userId, String orgId) {
        LeadBatchTransferRequest batchRequest = new LeadBatchTransferRequest();
        batchRequest.setIds(List.of(request.getId()));
        batchRequest.setOwner(request.getOwner());
        return batchTransfer(batchRequest, userId, orgId, request.getComment());
    }

    /**
     * @param comment 提交人填写的审批说明, 追加在系统生成的变更说明之后; 批量入口不接收, 传 null
     */
    public BatchAffectReasonResponse batchTransfer(LeadBatchTransferRequest request, String userId, String orgId,
            String comment) {
        int requestCount = CollectionUtils.size(request.getIds());
        List<Lead> leads = leadMapper.selectByIds(request.getIds());
        if (CollectionUtils.isEmpty(leads)) {
            return BatchAffectReasonResponse.builder().success(0).fail(0).skip(0)
                    .errorMessages(Translator.get("clue.not.exist")).build();
        }
        // 状态权限校验: 过滤出当前用户有权转移的线索。放在提审与转移 SQL 之前 —— 否则处在无权转移
        // 状态(如审批中)的线索照样会被改掉负责人, 审批也照样会给他们建一条
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                leads,
                PermissionConstants.LEAD_MANAGEMENT_TRANSFER,
                orgId,
                Lead::getId,
                Lead::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(leads.size()).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }
        List<Lead> transferableLeads = leads.stream()
                .filter(lead -> permittedIds.contains(lead.getId()))
                .toList();
        // 转移 SQL 与负责人历史都按 request.ids 整批写, 得把无权的那批从入参里摘掉, 否则它们会跟着一起被改
        request.setIds(permittedIds);

        long processCount = transferableLeads.stream()
                .filter(lead -> !Strings.CS.equals(lead.getOwner(), request.getOwner())).count();
        poolLeadService.validateCapacity((int) processCount, request.getOwner(), orgId);

        // 转移 SQL 只写负责人真正发生变化的线索, 审批同样只对这些线索触发, 避免给原本就是这个负责人的线索凭空建一条审批
        List<String> changedIds = transferableLeads.stream()
                .filter(lead -> !Strings.CS.equals(lead.getOwner(), request.getOwner()))
                .map(Lead::getId)
                .toList();
        // 快照须在转移前落库, 否则审批驳回/撤回时回退到的是转移后的负责人
        CommonBeanFactory.getBean(ApprovalResourceService.class).batchTransferTriggerApproval(
                changedIds, BusinessModuleField.CLUE_OWNER, FormKey.CLUE, orgId, userId, request.getOwner(), comment);

        // 添加责任人历史
        leadOwnerHistoryService.batchAdd(request, userId);
        extLeadMapper.batchTransfer(request);

        // 记录日志
        List<LogDTO> logs = transferableLeads.stream()
                .map(lead -> {
                    Customer originCustomer = new Customer();
                    originCustomer.setOwner(lead.getOwner());
                    Customer modifieCustomer = new Customer();
                    modifieCustomer.setOwner(request.getOwner());
                    LogDTO logDTO = new LogDTO(orgId, lead.getId(), userId, LogType.UPDATE, LogModule.LEAD_INDEX,
                            lead.getName());
                    logDTO.setOriginalValue(originCustomer);
                    logDTO.setModifiedValue(modifieCustomer);
                    return logDTO;
                }).toList();

        logService.batchAdd(logs);
        transferableLeads.stream()
                .filter(lead -> !Strings.CS.equals(lead.getOwner(), request.getOwner()))
                .forEach(lead -> {
                    Customer transferredLead = BeanUtils.copyBean(new Customer(), lead);
                    transferredLead.setOwner(request.getOwner());
                    commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                            NotificationConstants.Event.TRANSFER_CLUE, userId, orgId, true, true,
                            lead, null, transferredLead, null);
                });

        // success: 真的换了负责人; skip: 负责人本来就是目标负责人; fail: 入参里查不到或无权转移的线索
        return BatchAffectReasonResponse.builder()
                .success((int) processCount)
                .fail(requestCount - transferableLeads.size())
                .skip(transferableLeads.size() - (int) processCount)
                .errorMessages(Translator.get("batch.operate.reason"))
                .build();
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        List<Lead> leads = leadMapper.selectByIds(ids);
        // 状态权限校验: 过滤出当前用户有权删除的线索
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                leads,
                PermissionConstants.LEAD_MANAGEMENT_DELETE,
                orgId,
                Lead::getId,
                Lead::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return;
        }

        List<Lead> permittedLeads = leads.stream().filter(lead -> permittedIds.contains(lead.getId())).toList();
        List<String> toDoIds = permittedLeads.stream().map(Lead::getId).toList();
        if (CollectionUtils.isEmpty(toDoIds)) {
            return;
        }

        // 命中删除审批流的线索不直接删除, 走审批
        Map<String, String> nameMap = permittedLeads.stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getName, (a, b) -> a));
        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        List<String> approvalIds = approvalResourceService.batchDeleteTriggerApproval(
                toDoIds, FormKey.CLUE, orgId, userId, nameMap);
        List<String> deleteIds = toDoIds.stream().filter(id -> !approvalIds.contains(id)).toList();
        if (CollectionUtils.isEmpty(deleteIds)) {
            return;
        }

        // 统计字段: 删除会一并带走关联字段的值, 宿主关系只能删前先捕; 重算要等下面全部删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CLUE.getKey(), deleteIds, orgId);
        // 删除客户
        leadMapper.deleteByIds(deleteIds);
        // 删除客户模块字段
        leadFieldService.deleteByResourceIds(deleteIds);
        // 删除责任人历史
        leadOwnerHistoryService.deleteByLeadIds(deleteIds);
        // 删除跟进记录
        followUpRecordService.deleteByLeadIds(deleteIds);
        // 删除跟进计划
        followUpPlanService.deleteByLeadIds(deleteIds);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(deleteIds);
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        // 消息通知
        permittedLeads.stream()
                .filter(lead -> deleteIds.contains(lead.getId()))
                .forEach(lead -> commonNoticeSendService.sendNoticeByConfig(
                        NotificationConstants.Module.CLUE,
                        NotificationConstants.Event.CLUE_DELETED, userId, orgId, true, true,
                        lead, null, null, null));
    }

    private List<String> getOwners(List<Lead> leads) {
        return leads.stream()
                .map(Lead::getOwner)
                .distinct()
                .toList();
    }

    /**
     * 批量移入线索池
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param orgId       组织ID
     */
    public BatchAffectResponse batchToPool(BatchPoolReasonRequest request, String currentUser, String orgId) {
        LambdaQueryWrapper<Lead> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(Lead::getId, request.getIds());
        List<Lead> leads = leadMapper.selectListByLambda(wrapper);
        // 状态权限校验: 过滤出当前用户有权移入线索池的线索。放在回收 SQL 之前 —— 否则处在无权回收
        // 状态(如审批中)的线索照样会被移入线索池, 负责人也会被清空
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                leads,
                PermissionConstants.LEAD_MANAGEMENT_RECYCLE,
                orgId,
                Lead::getId,
                Lead::getApprovalStatus);
        if (CollectionUtils.isNotEmpty(leads) && CollectionUtils.isEmpty(permittedIds)) {
            throw new GenericException(Translator.get("clue.to.pool.approval.permission.denied"));
        }
        // 已在线索池中的线索本来就不需要移入, 与无权移入的一并计入 fail
        leads = leads.stream()
                .filter(lead -> permittedIds.contains(lead.getId()) && !BooleanUtils.isTrue(lead.getInSharedPool()))
                .toList();
        if (CollectionUtils.isEmpty(leads)) {
            return BatchAffectResponse.builder().success(0).fail(request.getIds().size()).build();
        }

        LeadPool targetPool = null;
        Map<String, LeadPool> ownersDefaultPoolMap = new HashMap<>(4);
        if (StringUtils.isNotBlank(request.getPoolId())) {
            targetPool = getTargetLeadPool(request.getPoolId(), orgId);
        } else {
            List<String> ownerIds = getOwners(leads);
            ownersDefaultPoolMap = leadPoolService.getOwnersDefaultPoolMap(ownerIds, orgId);
        }
        int success = 0;
        List<LogDTO> logs = new ArrayList<>();
        for (Lead lead : leads) {
            LeadPool leadPool = targetPool != null ? targetPool : ownersDefaultPoolMap.get(lead.getOwner());
            if (leadPool == null) {
                // 未找到默认线索池，不移入
                continue;
            }
            // 日志
            LogDTO logDTO = new LogDTO(orgId, lead.getId(), currentUser, LogType.MOVE_TO_CUSTOMER_POOL,
                    LogModule.LEAD_INDEX, lead.getName());
            String detail = Translator.getWithArgs("clue.to.pool", lead.getName(), leadPool.getName());
            logDTO.setDetail(detail);
            logs.add(logDTO);
            // 消息通知
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                    NotificationConstants.Event.CLUE_MOVED_POOL, currentUser, orgId, true, true,
                    lead, null, lead, null);

            // 插入责任人历史
            lead.setReasonId(request.getReasonId());
            leadOwnerHistoryService.add(lead, currentUser, true);
            lead.setPoolId(leadPool.getId());
            lead.setInSharedPool(true);
            lead.setOwner(null);
            lead.setCollectionTime(null);
            lead.setUpdateUser(currentUser);
            lead.setUpdateTime(System.currentTimeMillis());
            extLeadMapper.moveToPool(lead);
            success++;
        }
        logService.batchAdd(logs);
        return BatchAffectResponse.builder().success(success).fail(request.getIds().size() - success).build();
    }

    /**
     * 移入线索池
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param orgId       组织ID
     */
    public BatchAffectResponse toPool(PoolReasonRequest request, String currentUser, String orgId) {
        BatchPoolReasonRequest batchRequest = new BatchPoolReasonRequest();
        batchRequest.setReasonId(request.getReasonId());
        batchRequest.setPoolId(request.getPoolId());
        batchRequest.setIds(List.of(request.getId()));
        return batchToPool(batchRequest, currentUser, orgId);
    }

    private LeadPool getTargetLeadPool(String poolId, String orgId) {
        LeadPool leadPool = leadPoolMapper.selectByPrimaryKey(poolId);
        if (leadPool == null || !Strings.CS.equals(leadPool.getOrganizationId(), orgId)
                || !BooleanUtils.isTrue(leadPool.getEnable())) {
            throw new GenericException(Translator.get("clue_pool_not_exist"));
        }
        return leadPool;
    }

    public ResourceTabEnableDTO getTabEnableConfig(String userId, String organizationId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(userId, organizationId);
        return PermissionUtils.getTabEnableConfig(userId, PermissionConstants.LEAD_MANAGEMENT_READ, rolePermissions);
    }

    public String getLeadName(String id) {
        Lead lead = leadMapper.selectByPrimaryKey(id);
        return Optional.ofNullable(lead).map(Lead::getName).orElse(null);
    }

    public List<Lead> getLeadListByNames(List<String> names) {
        LambdaQueryWrapper<Lead> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(Lead::getName, names);
        return leadMapper.selectListByLambda(lambdaQueryWrapper);
    }

    @SuppressWarnings("unchecked")
    public String getLeadNameByIds(List<String> ids) {
        List<Lead> leadList = leadMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(leadList)) {
            List<String> names = leadList.stream().map(Lead::getName).toList();
            return String.join(",", JSON.parseArray(JSON.toJSONString(names)));
        }
        return StringUtils.EMPTY;
    }

    /**
     * 批量关联线索和客户
     *
     * @param request     关联参数
     * @param currentUser 当前用户
     * @param orgId       组织ID
     * @return 成功/失败条数
     */
    public BatchAffectReasonResponse batchTransition(BatchReTransitionCustomerRequest request, String currentUser,
            String orgId) {
        if (CollectionUtils.isEmpty(request.getClueIds())) {
            throw new GenericException(Translator.get("clue_ids_not_empty"));
        }
        int requestCount = request.getClueIds().size();
        // 状态权限校验: 过滤出当前用户有权编辑的线索。放在领取公海客户之前 —— 否则处在无权编辑
        // 状态(如审批中)的线索照样会被改掉关联信息, 且一条都关联不上时还会白白把客户从公海领走
        List<Lead> leads = leadMapper.selectByIds(request.getClueIds());
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                leads,
                PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                orgId,
                Lead::getId,
                Lead::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return allFailedResponse(requestCount);
        }
        Customer customer = customerMapper.selectByPrimaryKey(request.getCustomerId());
        // 客户已不存在时, 有权关联的线索也一条都关联不上
        if (customer == null) {
            return allFailedResponse(requestCount);
        }
        // 操作人尝试领取公海客户, 领取失败则不继续
        if (customer.getInSharedPool()) {
            PoolCustomerPickRequest pickRequest = new PoolCustomerPickRequest();
            pickRequest.setCustomerId(customer.getId());
            pickRequest.setPoolId(customer.getPoolId());
            poolCustomerService.pick(pickRequest, currentUser, orgId);
        }
        // 负责人不存在等情况下 transitionCs 会返回 false, 这部分只计入 fail, 不改数据
        int success = 0;
        for (String leadId : permittedIds) {
            if (transitionCs(leadId, customer, currentUser, orgId)) {
                success++;
            }
        }
        // success: 真的关联上了; fail: 查不到、无权关联或负责人不存在的线索
        return BatchAffectReasonResponse.builder()
                .success(success)
                .fail(requestCount - success)
                .skip(0)
                .errorMessages(Translator.get("batch.link.account.reason"))
                .build();
    }

    /**
     * 整批都关联不上时的返回
     *
     * @param requestCount 请求关联的线索总数
     */
    private BatchAffectReasonResponse allFailedResponse(int requestCount) {
        return BatchAffectReasonResponse.builder().success(0).fail(requestCount).skip(0)
                .errorMessages(Translator.get("batch.link.account.reason")).build();
    }

    /**
     * 线索关联已有客户
     *
     * @param leadId      线索ID
     * @param currentUser 当前用户ID
     * @param orgId       组织ID
     * @return true 表示关联成功
     */
    public boolean transitionCs(String leadId, Customer transitionCs, String currentUser, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        // 负责人不存在, 跳过关联
        List<String> owners = extUserMapper.selectUserNameByIds(List.of(lead.getOwner()));
        if (CollectionUtils.isEmpty(owners)) {
            return false;
        }

        // 关联
        TransformCsAssociateDTO transformCsAssociateDTO = transformCsAssociate(lead, transitionCs, currentUser, orgId);
        lead.setTransitionId(transitionCs.getId());
        lead.setTransitionType("CUSTOMER");
        leadMapper.update(lead);

        // 转移线索的计划&记录
        batchCopyLeadPlanAndRecord(lead.getId(), transitionCs.getId(), null, transformCsAssociateDTO.getContactId());
        // 刷新转换过程中同名客户的最新跟进时间
        refreshCsFollowTime(lead, transitionCs);

        // 关联已有客户通知: 由消息任务配置发送, 使用"关联已有客户"模板, 接收人取任务配置的负责人范围
        // 线索 owner 前后不变, old/new 都放同一份值, 保证 OLD_OWNER 接收人能解析到线索负责人
        Map<String, Object> leadValues = new HashMap<>(3);
        leadValues.put("id", lead.getId());
        leadValues.put("name", lead.getName());
        leadValues.put("owner", lead.getOwner());
        Map<String, Object> customerParamMap = new HashMap<>(2);
        customerParamMap.put("name", lead.getName());
        customerParamMap.put("customerName", transitionCs.getName());
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.CLUE)
                .action(NotificationConstants.Event.CLUE_CONVERT_CUSTOMER)
                .operatorId(currentUser)
                .organizationId(orgId)
                .resourceId(lead.getId())
                .resourceName(lead.getName())
                .paramMap(customerParamMap)
                .oldValues(leadValues)
                .newValues(leadValues)
                .templateNames(List.of(TemplateEnum.CLUE_CONVERT_CUSTOMER_RELATE_TEXT.name()))
                .excludeSelf(true)
                .eventOnly(true)
                .build());
        return true;
    }

    /**
     * 线索转换
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param orgId       组织ID
     */
    public String transform(LeadTransformRequest request, String currentUser, String orgId) {
        checkTransformPermission(request.getOppCreated());
        Lead lead = leadMapper.selectByPrimaryKey(request.getClueId());
        if (lead == null) {
            throw new GenericException(Translator.get("clue_not_exist"));
        }
        List<String> owners = extUserMapper.selectUserNameByIds(List.of(lead.getOwner()));
        if (CollectionUtils.isEmpty(owners)) {
            throw new GenericException(Translator.get("clue_owner_not_exist"));
        }
        // 已转化的线索再次转换会重复创建客户, 并覆盖线索上原有的转化关系
        checkNotTransitioned(lead);

        LambdaQueryWrapper<Customer> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Customer::getName, lead.getName());
        List<Customer> customers = customerMapper.selectListByLambda(wrapper);
        boolean uniqueCheck = moduleFormService.hasFieldUniqueCheck(FormKey.CUSTOMER.getKey(), orgId,
                BusinessModuleField.CUSTOMER_NAME.getKey());
        boolean createNewCustomer;
        Customer transformCustomer;
        if (uniqueCheck && CollectionUtils.isNotEmpty(customers)) {
            // 表单存在唯一性校验, 且同名客户存在, 根据规则选取(关联已有客户)
            transformCustomer = selectorCs(customers, lead.getOwner());
            createNewCustomer = false;
        } else {
            // 根据表单联动来创建客户
            transformCustomer = generateCustomerByLinkForm(lead, currentUser, orgId);
            createNewCustomer = true;
        }
        // 刷新转换过程中同名客户的最新跟进时间
        refreshCsFollowTime(lead, transformCustomer);

        TransformCsAssociateDTO transformCsAssociateDTO = transformCsAssociate(lead, transformCustomer, currentUser,
                orgId);
        markTransitioned(lead.getId(), transformCustomer.getId(), currentUser, orgId);

        // 客户转换通知: 由 sendNoticeByConfig 读取消息任务配置发送, 新建客户与关联已有客户使用不同模板, 接收人取任务配置的负责人范围
        Map<String, Object> leadValues = new HashMap<>(3);
        leadValues.put("id", lead.getId());
        leadValues.put("name", lead.getName());
        leadValues.put("owner", lead.getOwner());
        Map<String, Object> customerParamMap = new HashMap<>(2);
        customerParamMap.put("name", lead.getName());
        customerParamMap.put("customerName", transformCustomer.getName());
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.CLUE)
                .action(NotificationConstants.Event.CLUE_CONVERT_CUSTOMER)
                .operatorId(currentUser)
                .organizationId(orgId)
                .resourceId(lead.getId())
                .resourceName(lead.getName())
                .paramMap(customerParamMap)
                .oldValues(leadValues)
                .newValues(leadValues)
                .templateNames(List.of(createNewCustomer
                        ? TemplateEnum.CLUE_CONVERT_CUSTOMER_ADD_TEXT.name()
                        : TemplateEnum.CLUE_CONVERT_CUSTOMER_RELATE_TEXT.name()))
                .excludeSelf(true)
                .eventOnly(true)
                .build());

        // 是否转换商机
        if (request.getOppCreated()) {
            transformCustomer.setName(request.getOppName());
            Opportunity transformOpportunity = generateOpportunityByLinkForm(lead,
                    transformCsAssociateDTO.getContactId(), transformCustomer, currentUser, orgId);
            // 转移线索的计划&记录
            batchCopyLeadPlanAndRecord(lead.getId(), transformCustomer.getId(), transformOpportunity.getId(),
                    transformCsAssociateDTO.getContactId());
            Map<String, Object> businessParamMap = new HashMap<>(1);
            businessParamMap.put("name", lead.getName());
            commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                    .taskType(NotificationConstants.Module.CLUE)
                    .action(NotificationConstants.Event.CLUE_CONVERT_BUSINESS)
                    .operatorId(currentUser)
                    .organizationId(orgId)
                    .resourceId(lead.getId())
                    .resourceName(lead.getName())
                    .paramMap(businessParamMap)
                    .oldValues(leadValues)
                    .newValues(leadValues)
                    .templateNames(List.of(TemplateEnum.CLUE_CONVERT_BUSINESS_TEXT.name()))
                    .excludeSelf(true)
                    .eventOnly(true)
                    .build());
            return transformOpportunity.getId();
        } else {
            // 转移线索的计划&记录
            batchCopyLeadPlanAndRecord(lead.getId(), transformCustomer.getId(), null,
                    transformCsAssociateDTO.getContactId());
            return transformCustomer.getId();
        }
    }

    /**
     * 批量复制线索跟进计划和记录
     *
     * @param leadId        线索ID
     * @param customerId    客户ID
     * @param opportunityId 商机ID
     */
    public void batchCopyLeadPlanAndRecord(String leadId, String customerId, String opportunityId, String contactId) {
        String orgId = OrganizationContext.getOrganizationId();
        String userId = SessionUtils.getUserId();
        // 记录
        LambdaQueryWrapper<FollowUpRecord> recordLambdaQueryWrapper = new LambdaQueryWrapper<>();
        recordLambdaQueryWrapper.eq(FollowUpRecord::getClueId, leadId).eq(FollowUpRecord::getType,
                FollowUpPlanType.CLUE.name());
        List<FollowUpRecord> followUpRecords = followUpRecordMapper.selectListByLambda(recordLambdaQueryWrapper);
        if (CollectionUtils.isNotEmpty(followUpRecords)) {
            List<String> ids = followUpRecords.stream().map(FollowUpRecord::getId).toList();
            LambdaQueryWrapper<FollowUpRecordField> fieldLambdaQueryWrapper = new LambdaQueryWrapper<>();
            fieldLambdaQueryWrapper.in(FollowUpRecordField::getResourceId, ids);
            List<FollowUpRecordField> followUpRecordFields = followUpRecordFieldMapper
                    .selectListByLambda(fieldLambdaQueryWrapper);
            LambdaQueryWrapper<FollowUpRecordFieldBlob> fieldBlobLambdaQueryWrapper = new LambdaQueryWrapper<>();
            fieldBlobLambdaQueryWrapper.in(FollowUpRecordFieldBlob::getResourceId, ids);
            List<FollowUpRecordFieldBlob> followUpRecordFieldBlobs = followUpRecordFieldBlobMapper
                    .selectListByLambda(fieldBlobLambdaQueryWrapper);
            Set<String> richTextFields = moduleFormService.getAllFields(FormKey.FOLLOW_RECORD.getKey(), orgId)
                    .stream().filter(field -> FieldType.RICH_TEXT.name().equals(field.getType()))
                    .map(BaseField::getId).collect(Collectors.toSet());
            followUpRecords.forEach(record -> {
                String recordId = IDGenerator.nextStr();
                followUpRecordFields.stream()
                        .filter(recordField -> Strings.CS.equals(recordField.getResourceId(), record.getId()))
                        .forEach(field -> {
                            field.setId(IDGenerator.nextStr());
                            field.setResourceId(recordId);
                        });
                followUpRecordFieldBlobs.stream()
                        .filter(recordFieldBlob -> Strings.CS.equals(recordFieldBlob.getResourceId(), record.getId()))
                        .forEach(fieldBlob -> {
                            if (richTextFields.contains(fieldBlob.getFieldId())
                                    && fieldBlob.getFieldValue() != null) {
                                String copy = richTextImageService.copyField(orgId, userId, record.getId(),
                                        FormKey.FOLLOW_RECORD.getKey(), fieldBlob.getFieldId(), fieldBlob.getFieldValue());
                                fieldBlob.setFieldValue(richTextImageService.saveField(FormKey.FOLLOW_RECORD.getKey(),
                                        orgId, recordId, userId, fieldBlob.getFieldId(), copy));
                            }
                            fieldBlob.setId(IDGenerator.nextStr());
                            fieldBlob.setResourceId(recordId);
                        });
                record.setId(recordId);
                record.setClueId(null);
                record.setType(FollowUpPlanType.CUSTOMER.name());
                record.setCustomerId(customerId);
                record.setOpportunityId(opportunityId);
                record.setContactId(contactId);
                record.setCommentCount(0L);
            });
            followUpRecordMapper.batchInsert(followUpRecords);
            followUpRecordFieldMapper.batchInsert(followUpRecordFields);
            followUpRecordFieldBlobMapper.batchInsert(followUpRecordFieldBlobs);
        }
        // 计划
        LambdaQueryWrapper<FollowUpPlan> planLambdaQueryWrapper = new LambdaQueryWrapper<>();
        planLambdaQueryWrapper.eq(FollowUpPlan::getClueId, leadId).eq(FollowUpPlan::getType,
                FollowUpPlanType.CLUE.name());
        List<FollowUpPlan> followUpPlans = followUpPlanMapper.selectListByLambda(planLambdaQueryWrapper);
        if (CollectionUtils.isNotEmpty(followUpPlans)) {
            List<String> ids = followUpPlans.stream().map(FollowUpPlan::getId).toList();
            LambdaQueryWrapper<FollowUpPlanField> fieldLambdaQueryWrapper = new LambdaQueryWrapper<>();
            fieldLambdaQueryWrapper.in(FollowUpPlanField::getResourceId, ids);
            List<FollowUpPlanField> followUpPlanFields = followUpPlanFieldMapper
                    .selectListByLambda(fieldLambdaQueryWrapper);
            LambdaQueryWrapper<FollowUpPlanFieldBlob> fieldBlobLambdaQueryWrapper = new LambdaQueryWrapper<>();
            fieldBlobLambdaQueryWrapper.in(FollowUpPlanFieldBlob::getResourceId, ids);
            List<FollowUpPlanFieldBlob> followUpPlanFieldBlobs = followUpPlanFieldBlobMapper
                    .selectListByLambda(fieldBlobLambdaQueryWrapper);
            Set<String> richTextFields = moduleFormService.getAllFields(FormKey.FOLLOW_PLAN.getKey(), orgId)
                    .stream().filter(field -> FieldType.RICH_TEXT.name().equals(field.getType()))
                    .map(BaseField::getId).collect(Collectors.toSet());
            followUpPlans.forEach(plan -> {
                String planId = IDGenerator.nextStr();
                followUpPlanFields.stream()
                        .filter(planField -> Strings.CS.equals(planField.getResourceId(), plan.getId()))
                        .forEach(field -> {
                            field.setId(IDGenerator.nextStr());
                            field.setResourceId(planId);
                        });
                followUpPlanFieldBlobs.stream()
                        .filter(planFieldBlob -> Strings.CS.equals(planFieldBlob.getResourceId(), plan.getId()))
                        .forEach(fieldBlob -> {
                            if (richTextFields.contains(fieldBlob.getFieldId())
                                    && fieldBlob.getFieldValue() != null) {
                                String copy = richTextImageService.copyField(orgId, userId, plan.getId(),
                                        FormKey.FOLLOW_PLAN.getKey(), fieldBlob.getFieldId(), fieldBlob.getFieldValue());
                                fieldBlob.setFieldValue(richTextImageService.saveField(FormKey.FOLLOW_PLAN.getKey(),
                                        orgId, planId, userId, fieldBlob.getFieldId(), copy));
                            }
                            fieldBlob.setId(IDGenerator.nextStr());
                            fieldBlob.setResourceId(planId);
                        });
                plan.setId(planId);
                plan.setClueId(null);
                plan.setType(FollowUpPlanType.CUSTOMER.name());
                plan.setCustomerId(customerId);
                plan.setOpportunityId(opportunityId);
                plan.setContactId(contactId);
                plan.setCommentCount(0L);
            });
            followUpPlanMapper.batchInsert(followUpPlans);
            followUpPlanFieldMapper.batchInsert(followUpPlanFields);
            followUpPlanFieldBlobMapper.batchInsert(followUpPlanFieldBlobs);
        }
    }

    /**
     * 检查转换权限
     *
     * @param checkOpportunityPermission 是否检查商机权限
     */
    public void checkTransformPermission(boolean checkOpportunityPermission) {
        if (!PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD)) {
            throw new GenericException(Translator.get("transform.miss.customer.permission"));
        }
        if (checkOpportunityPermission
                && !PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_ADD)) {
            throw new GenericException(Translator.get("transform.miss.opportunity.permission"));
        }
    }

    /**
     * 同名客户选择器
     *
     * @param customers 客户列表
     * @return 客户
     */
    public Customer selectorCs(List<Customer> customers, String leadOwner) {
        if (customers.size() == 1) {
            return customers.getFirst();
        }
        // 优先选择不在公海的且负责人一致的客户
        Optional<Customer> find = customers.stream()
                .filter(customer -> !customer.getInSharedPool() && Strings.CS.equals(customer.getOwner(), leadOwner))
                .findFirst();
        return find.orElseGet(customers::getFirst);
    }

    /**
     * 通过表单联动来创建客户
     *
     * @param lead        线索
     * @param currentUser 当前用户
     * @param orgId       组织ID
     * @return 客户
     */
    public Customer generateCustomerByLinkForm(Lead lead, String currentUser, String orgId) {
        CustomerAddRequest addRequest = new CustomerAddRequest();
        ModuleFormConfigDTO customerFormConfig = moduleFormService.getBusinessFormConfig(FormKey.CUSTOMER.getKey(),
                orgId);
        FormLinkFill<Customer> customerLinkFillDTO;
        try {
            customerLinkFillDTO = moduleFormService.fillFormLinkValue(new Customer(), get(lead.getId()),
                    customerFormConfig, orgId, FormKey.CLUE.getKey(), LinkScenarioKey.CLUE_TO_CUSTOMER.name());
        } catch (Exception e) {
            log.error("Attempt to fill customer form error: {}", e.getMessage());
            throw new GenericException(Translator.get("transform.customer.error"));
        }
        // 部分内置字段未配置联动, 取线索值即可
        addRequest.setName(customerLinkFillDTO.getEntity() == null
                || StringUtils.isEmpty(customerLinkFillDTO.getEntity().getName()) ? lead.getName()
                : customerLinkFillDTO.getEntity().getName());
        addRequest.setOwner(customerLinkFillDTO.getEntity() == null
                || StringUtils.isEmpty(customerLinkFillDTO.getEntity().getOwner()) ? lead.getOwner()
                : customerLinkFillDTO.getEntity().getOwner());
        richTextImageService.copyFieldValues(orgId, currentUser, lead.getId(), FormKey.CUSTOMER.getKey(),
                customerFormConfig.getFields(), customerLinkFillDTO.getFields());
        addRequest.setModuleFields(customerLinkFillDTO.getFields());
        addRequest.setFollower(lead.getFollower());
        addRequest.setFollowTime(lead.getFollowTime());
        // 转换场景不发送"新建客户"通知, 由 transform 发送"转为客户"通知
        addRequest.setSendNotice(false);
        return customerService.add(addRequest, currentUser, orgId);
    }

    /**
     * 通过表单联动来创建商机
     *
     * @param lead        线索
     * @param contactId   联系人ID
     * @param currentUser 当前用户
     * @param orgId       组织ID
     * @return 商机
     */
    public Opportunity generateOpportunityByLinkForm(Lead lead, String contactId, Customer transformCustomer,
            String currentUser, String orgId) {
        ModuleFormConfigDTO opportunityFormConfig = moduleFormService
                .getBusinessFormConfig(FormKey.OPPORTUNITY.getKey(), orgId);
        FormLinkFill<Opportunity> opportunityLinkFillDTO;
        try {
            opportunityLinkFillDTO = moduleFormService.fillFormLinkValue(new Opportunity(), get(lead.getId()),
                    opportunityFormConfig, orgId, FormKey.CLUE.getKey(), LinkScenarioKey.CLUE_TO_OPPORTUNITY.name());
        } catch (Exception e) {
            log.error("Attempt to fill opportunity form error: {}", e.getMessage());
            throw new GenericException(Translator.get("transform.opportunity.error"));
        }
        OpportunityAddRequest addRequest = new OpportunityAddRequest();
        if (opportunityLinkFillDTO.getEntity() != null) {
            BeanUtils.copyBean(addRequest, opportunityLinkFillDTO.getEntity());
        }
        // 部分内置字段需手动设置值
        addRequest.setName(transformCustomer.getName());
        addRequest.setCustomerId(transformCustomer.getId());
        if (CollectionUtils.isEmpty(addRequest.getProducts())) {
            addRequest.setProducts(new ArrayList<>());
        }
        if (StringUtils.isEmpty(addRequest.getOwner())) {
            addRequest.setOwner(lead.getOwner());
        }
        if (StringUtils.isEmpty(addRequest.getContactId())) {
            addRequest.setContactId(contactId);
        }
        richTextImageService.copyFieldValues(orgId, currentUser, lead.getId(), FormKey.OPPORTUNITY.getKey(),
                opportunityFormConfig.getFields(), opportunityLinkFillDTO.getFields());
        addRequest.setModuleFields(opportunityLinkFillDTO.getFields());
        addRequest.setFollower(lead.getFollower());
        addRequest.setFollowTime(lead.getFollowTime());
        // 转换场景不发送"新建商机"通知, 由 transform 发送"转为商机"通知
        addRequest.setSendNotice(false);
        return opportunityService.add(addRequest, currentUser, orgId);
    }

    /**
     * 通过表单联动来构建客户联系人创建对象
     *
     * @param lead  线索
     * @param orgId 组织ID
     * @return 客户联系人创建对象
     */
    public CustomerContactAddRequest buildContactRequestByLinkForm(Lead lead, String orgId) {
        ModuleFormConfigDTO contactFormConfig = moduleFormService.getBusinessFormConfig(FormKey.CONTACT.getKey(),
                orgId);
        FormLinkFill<CustomerContactAddRequest> fillDTO = null;
        try {
            fillDTO = moduleFormService.fillFormLinkValue(new CustomerContactAddRequest(), get(lead.getId()),
                    contactFormConfig, orgId, FormKey.CLUE.getKey(), LinkScenarioKey.CLUE_TO_CONTACT.name());
        } catch (Exception e) {
            log.error("Attempt to fill contact form error: {}", e.getMessage());
        }
        if (fillDTO == null || fillDTO.getEntity() == null) {
            return new CustomerContactAddRequest();
        }
        CustomerContactAddRequest request = fillDTO.getEntity();
        request.setModuleFields(fillDTO.getFields());
        return request;
    }

    /**
     * 转换客户处理
     *
     * @param lead        线索
     * @param transformCs 转换客户
     * @param currentUser 当前用户
     * @param orgId       组织ID
     */
    public TransformCsAssociateDTO transformCsAssociate(Lead lead, Customer transformCs, String currentUser,
            String orgId) {
        TransformCsAssociateDTO transformDTO = new TransformCsAssociateDTO();
        // 如果当前线索负责人不是关联客户的负责人，且不是客户协作人, 则添加协作关系
        if (!Strings.CS.equals(transformCs.getOwner(), lead.getOwner())
                && !customerCollaborationService.hasCollaboration(lead.getOwner(), transformCs.getId())) {
            CustomerCollaborationAddRequest collaborationAddRequest = new CustomerCollaborationAddRequest();
            collaborationAddRequest.setCustomerId(transformCs.getId());
            collaborationAddRequest.setCollaborationType("COLLABORATION");
            collaborationAddRequest.setUserId(lead.getOwner());
            customerCollaborationService.add(collaborationAddRequest, currentUser, orgId);
        }

        // 线索联系人 => 客户联系人
        CustomerContactAddRequest request = buildContactRequestByLinkForm(lead, orgId);
        if (StringUtils.isEmpty(request.getName())) {
            return transformDTO;
        }
        boolean unique = customerContactService.checkCustomerContactUnique(request.getName(), request.getPhone(),
                transformCs.getId(), orgId);
        if (unique) {
            request.setCustomerId(transformCs.getId());
            if (StringUtils.isEmpty(request.getOwner())) {
                request.setOwner(lead.getOwner());
            }
            CustomerContact contact = customerContactService.add(request, currentUser, orgId);
            transformDTO.setContactId(contact.getId());
        }

        return transformDTO;
    }

    /**
     * 下载导入的模板
     *
     * @param response 响应
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response,
                moduleFormService.getCustomImportHeadsNoRef(FormKey.CLUE.getKey(), currentOrg),
                Translator.get("clue.import_tpl.name"), Translator.get(SheetKey.DATA), Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(
                        moduleFormService.getAllCustomImportFields(FormKey.CLUE.getKey(), currentOrg)),
                new CustomHeadColWidthStyleStrategy());
    }

    /**
     * 导入检查
     *
     * @param file       导入文件
     * @param currentOrg 当前组织
     * @return 导入检查信息
     */
    public ImportResponse importPreCheck(MultipartFile file, String importType, String currentOrg) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        return checkImportExcel(file, importType, currentOrg);
    }

    /**
     * 线索导入
     *
     * @param file        导入文件
     * @param currentOrg  当前组织
     * @param currentUser 当前用户
     * @return 导入返回信息
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentOrg, String currentUser) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(FormKey.CLUE.getKey(), currentOrg);
            CustomImportAfterDoConsumer<Lead, BaseResourceSubField> afterDo = (leads, leadFields, leadFieldBlobs) -> {
                List<LogDTO> logs = new ArrayList<>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                    case ADD -> {
                        String initialApprovalStatus = approvalFlowService.getInitialApprovalStatus(
                                FormKey.CLUE.getKey(),
                                currentOrg);
                        leads.forEach(lead -> {
                            lead.setCollectionTime(lead.getCreateTime());
                            lead.setStage(LeadStatus.NEW.name());
                            lead.setInSharedPool(false);
                            lead.setFrozen(false);
                            lead.setApprovalStatus(initialApprovalStatus);
                            logs.add(
                                    new LogDTO(currentOrg, lead.getId(), currentUser, LogType.ADD, LogModule.LEAD_INDEX,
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
                                lead.setInSharedPool(false);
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
                                LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                        LogModule.LEAD_INDEX, modifiedDate.getName());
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
                    Lead.class, currentOrg, currentUser,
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

    /**
     * 检查导入的文件
     *
     * @param file       文件
     * @param currentOrg 当前组织
     * @return 检查信息
     */
    private ImportResponse checkImportExcel(MultipartFile file, String importType, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(FormKey.CLUE.getKey(), currentOrg);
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

    @SuppressWarnings("unchecked")
    public BatchAffectReasonResponse batchUpdate(ResourceBatchEditRequest request, String userId,
            String organizationId) {
        BaseField field = leadFieldService.getAndCheckField(request.getFieldId(), organizationId);
        List<Lead> originLeads = leadMapper.selectByIds(request.getIds());
        if (CollectionUtils.isEmpty(originLeads)) {
            return BatchAffectReasonResponse.builder().success(0).fail(0).skip(0)
                    .errorMessages(Translator.get("clue.not.exist")).build();
        }
        // 状态权限校验: 过滤出当前用户有权编辑的线索。放在各分支之前, 是因为下面还有一条走批量转移
        // 的路径, 它同样是一次编辑 —— 否则处在无权编辑状态(如审批中)的线索会从这条路径绕过去
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CLUE.getValue(),
                originLeads,
                PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                organizationId,
                Lead::getId,
                Lead::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(originLeads.size()).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }

        if (Strings.CS.equals(field.getBusinessKey(), BusinessModuleField.CLUE_OWNER.getBusinessKey())) {
            // 修改负责人，走批量转移接口
            LeadBatchTransferRequest batchTransferRequest = new LeadBatchTransferRequest();
            batchTransferRequest.setIds(permittedIds);
            batchTransferRequest.setOwner(request.getFieldValue().toString());
            return batchTransfer(batchTransferRequest, userId, organizationId);
        }

        if (Strings.CS.equals(field.getBusinessKey(), BusinessModuleField.CLUE_PRODUCTS.getBusinessKey())) {
            productService.checkProductList((List<String>) request.getFieldValue());
        }

        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        approvalResourceService.batchEditTriggerApproval(permittedIds, request.getFieldId(), FormKey.CLUE,
                organizationId, userId, field.getName(), request.getFieldValue());
        List<Lead> permittedLeads = originLeads.stream()
                .filter(lead -> permittedIds.contains(lead.getId()))
                .toList();

        ResourceBatchEditRequest filteredRequest = new ResourceBatchEditRequest();
        filteredRequest.setIds(permittedIds);
        filteredRequest.setFieldId(request.getFieldId());
        filteredRequest.setFieldValue(request.getFieldValue());

        // 统计字段: 批量编辑只改一个字段, 改的若是关联字段, 下面这批线索的关联关系会整批换人 ——
        // 换之前它们指向的宿主得先捕下来, 否则那些宿主的统计值会一直偏大; 改的不是关联字段时
        // 这一步在服务内部直接短路, 只多一次反查。用 permittedIds: 没权限的那些根本没被写
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHostsForFieldChange(
                FormKey.CLUE.getKey(), request.getFieldId(), permittedIds, organizationId);
        // 通知需要改前改后的字段值: 自定义字段在下面会被整批覆盖, 先把改前的值取出来
        Map<String, List<BaseModuleFieldValue>> originFieldMap = leadFieldService
                .getResourceFieldMap(permittedIds, true);
        leadFieldService.batchUpdate(filteredRequest, field, permittedLeads, Lead.class, LogModule.LEAD_INDEX,
                extLeadMapper::batchUpdate, userId, organizationId, true);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, permittedIds);

        // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值, 供动作/字段两类触发判断
        Map<String, Lead> latestLeadMap = leadMapper.selectByIds(permittedIds).stream()
                .collect(Collectors.toMap(Lead::getId, item -> item));
        Map<String, List<BaseModuleFieldValue>> fieldMap = leadFieldService
                .getResourceFieldMap(permittedIds, true);
        Map<String, Lead> originLeadMap = originLeads.stream()
                .collect(Collectors.toMap(Lead::getId, item -> item));
        permittedIds.forEach(id -> {
            Lead oldLead = originLeadMap.get(id);
            Lead newLead = latestLeadMap.get(id);
            if (oldLead == null || newLead == null) {
                return;
            }
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CLUE,
                    NotificationConstants.Event.CLUE_UPDATE, userId, organizationId, true, false,
                    oldLead, originFieldMap.get(id), newLead, fieldMap.get(id));
        });

        return BatchAffectReasonResponse.builder()
                .success(permittedIds.size())
                .fail(originLeads.size() - permittedIds.size())
                .skip(0)
                .errorMessages(Translator.get("batch.update.reason"))
                .build();
    }

    public List<ChartResult> chart(ChartAnalysisRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        ModuleFormConfigDTO formConfig = getFormConfig(orgId);
        formConfig.getFields().addAll(BaseChartService.getChartBaseFields());
        ChartAnalysisDbRequest chartAnalysisDbRequest = ConditionFilterUtils.parseChartAnalysisRequest(request,
                formConfig);
        LeadChartAnalysisDbRequest leadChartAnalysisDbRequest = BeanUtils.copyBean(new LeadChartAnalysisDbRequest(),
                chartAnalysisDbRequest);
        List<ChartResult> chartResults = extLeadMapper.chart(leadChartAnalysisDbRequest, userId, orgId,
                deptDataPermission);
        return baseChartService.translateAxisName(formConfig, chartAnalysisDbRequest, chartResults);
    }

    /**
     * 处理已转移线索的跟进计划和记录
     */
    public void processTransferredLeadPlanAndRecord() {
        List<FollowUpRecord> records = new ArrayList<>();
        List<FollowUpPlan> plans = new ArrayList<>();
        LambdaQueryWrapper<Lead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Lead::getTransitionType, "CUSTOMER");
        List<Lead> leads = leadMapper.selectListByLambda(wrapper);
        List<Lead> transferredLeads = leads.stream().filter(lead -> StringUtils.isNotBlank(lead.getTransitionId()))
                .toList();
        Map<String, String> leadTransferMap = transferredLeads.stream()
                .collect(Collectors.toMap(Lead::getId, Lead::getTransitionId));
        List<String> leadIds = transferredLeads.stream().map(Lead::getId).toList();
        // 记录
        LambdaQueryWrapper<FollowUpRecord> recordLambdaQueryWrapper = new LambdaQueryWrapper<>();
        recordLambdaQueryWrapper.in(FollowUpRecord::getClueId, leadIds).eq(FollowUpRecord::getType,
                FollowUpPlanType.CLUE.name());
        List<FollowUpRecord> leadRecords = followUpRecordMapper.selectListByLambda(recordLambdaQueryWrapper);
        Map<String, LeadFollowDTO> leadFollowMap = new HashMap<>(8);
        leadRecords.forEach(leadRecord -> {
            String customerId = leadTransferMap.get(leadRecord.getClueId());
            leadRecord.setId(IDGenerator.nextStr());
            leadRecord.setCustomerId(customerId);
            leadRecord.setClueId(null);
            leadRecord.setType(FollowUpPlanType.CUSTOMER.name());
            leadRecord.setCommentCount(0L);
            if (StringUtils.isNotBlank(leadRecord.getCustomerId())) {
                records.add(leadRecord);
                LeadFollowDTO leadFollowDTO = leadFollowMap.get(customerId);
                if (leadFollowDTO == null) {
                    leadFollowMap.put(customerId, LeadFollowDTO.builder().follower(leadRecord.getOwner())
                            .followerTime(leadRecord.getFollowTime()).build());
                } else {
                    Long recordTime = leadRecord.getFollowTime();
                    if (recordTime == null) {
                        return;
                    }
                    Long followerTime = leadFollowDTO.getFollowerTime();
                    if (followerTime == null || recordTime > followerTime) {
                        leadFollowDTO.setFollower(leadRecord.getOwner());
                        leadFollowDTO.setFollowerTime(recordTime);
                        leadFollowMap.put(customerId, leadFollowDTO);
                    }
                }
            }
        });
        // 计划
        LambdaQueryWrapper<FollowUpPlan> planLambdaQueryWrapper = new LambdaQueryWrapper<>();
        planLambdaQueryWrapper.in(FollowUpPlan::getClueId, leadIds).eq(FollowUpPlan::getType,
                FollowUpPlanType.CLUE.name());
        List<FollowUpPlan> leadPlans = followUpPlanMapper.selectListByLambda(planLambdaQueryWrapper);
        leadPlans.forEach(leadPlan -> {
            leadPlan.setId(IDGenerator.nextStr());
            leadPlan.setCustomerId(leadTransferMap.get(leadPlan.getClueId()));
            leadPlan.setClueId(null);
            leadPlan.setType(FollowUpPlanType.CUSTOMER.name());
            leadPlan.setCommentCount(0L);
            if (StringUtils.isNotBlank(leadPlan.getCustomerId())) {
                plans.add(leadPlan);
            }
        });
        // 批量插入
        if (CollectionUtils.isNotEmpty(records)) {
            followUpRecordMapper.batchInsert(records);
        }
        if (CollectionUtils.isNotEmpty(plans)) {
            followUpPlanMapper.batchInsert(plans);
        }
        // 更新客户最新跟进人和时间
        List<String> customerIds = leadFollowMap.keySet().stream().toList();
        List<Customer> customers = customerMapper.selectByIds(customerIds);
        customers.forEach(customer -> {
            if (customer.getFollowTime() == null
                    || customer.getFollowTime() < leadFollowMap.get(customer.getId()).getFollowerTime()) {
                customer.setFollower(leadFollowMap.get(customer.getId()).getFollower());
                customer.setFollowTime(leadFollowMap.get(customer.getId()).getFollowerTime());
            }
            customerMapper.updateById(customer);
        });
    }

    /**
     * 刷新客户的最新跟进时间
     *
     * @param lead         线索信息
     * @param transitionCs 转移的客户信息
     */
    private void refreshCsFollowTime(Lead lead, Customer transitionCs) {
        Long leadFollowTime = lead.getFollowTime();
        Long customerFollowTime = transitionCs.getFollowTime();
        if (leadFollowTime == null) {
            return;
        }
        if (customerFollowTime == null || customerFollowTime < leadFollowTime) {
            Customer updateCustomer = new Customer();
            updateCustomer.setId(transitionCs.getId());
            updateCustomer.setFollower(lead.getFollower());
            updateCustomer.setFollowTime(leadFollowTime);
            customerMapper.updateById(updateCustomer);
        }
    }

    @Override
    public FormKey getFormKey() {
        return FormKey.CLUE;
    }

    /**
     * 更新业务快照审批状态
     * <p>
     * 线索没有业务快照表，编辑回退统一走框架的 {@code approval_resource_snapshot}，此处无需处理。
     *
     * @param param 参数
     */
    @Override
    public void updateSnapshotApprovalStatus(ResourceSnapshotApprovalParam param) {
        // 线索无业务快照
    }

    @Override
    public String getPreUpdateSnapshotData(String resourceId, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(resourceId);
        if (lead == null) {
            return null;
        }
        List<BaseModuleFieldValue> leadFields = leadFieldService.getModuleFieldValuesByResourceId(resourceId);
        LeadApprovalSnapshotRequest snapshotReq = BeanUtils.copyBean(new LeadApprovalSnapshotRequest(), lead);
        ModuleFormConfigDTO leadFormConfig = getFormConfig(lead.getOrganizationId());
        // 获取模块字段
        moduleFormService.processBusinessFieldValues(snapshotReq, leadFields, leadFormConfig);
        return JSON.toJSONString(snapshotReq);
    }

    @Override
    public void revertToSnapshot(String resourceId, String userId, String orgId, String snapshotData) {
        try {
            LeadApprovalSnapshotRequest request = JSON.parseObject(snapshotData, LeadApprovalSnapshotRequest.class);
            if (request == null) {
                return;
            }
            HitApprovalAspect.executeSnapshotRevert(() ->
                    CommonBeanFactory.getBean(LeadService.class).update(request, userId, orgId));
            // 阶段与领取时间不需要单独回退: 快照子类多出的这两个字段会被 update() 的 BeanUtils 拷贝带进实体,
            // 随 leadMapper.update() 一起写回。改动 update() 的字段拷贝方式时须留意这里。
            // 转移时 batchAdd 按转移前的负责人+领取时间写了一条变更记录, 回退要把它删掉,
            // 否则历史里会残留一次并未真正生效的负责人变更
            leadOwnerHistoryService.deleteTransferHistory(request.getId(), request.getOwner(),
                    request.getCollectionTime());
        } catch (Exception e) {
            log.error("审批回退还原业务数据失败, resourceId:{}", resourceId, e);
        }
    }

    /**
     * ⚠️反射调用: 由审批执行后置操作统一调用, 勿修改
     *
     * @param postFieldParam 参数
     */
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void updateApprovalPostField(ResourceApprovalPostUpdateParam postFieldParam) {
        ModuleFormConfigDTO formConfig = getFormConfig(OrganizationContext.getOrganizationId());
        Map<String, BaseField> fieldConfigMap = formConfig.getFields().stream()
                .collect(Collectors.toMap(BaseField::getId, Function.identity(), (a, b) -> a));
        Lead lead = leadMapper.selectByPrimaryKey(postFieldParam.getResourceId());
        if (lead == null) {
            return;
        }
        // 保存原始数据用于日志记录
        Lead originLead = BeanUtils.copyBean(new Lead(), lead);
        List<BaseModuleFieldValue> originFields = leadFieldService
                .getModuleFieldValuesByResourceId(postFieldParam.getResourceId());
        List<LeadField> leadFields = new ArrayList<>();
        List<LeadFieldBlob> leadFieldBlobs = new ArrayList<>();

        for (ResourceApprovalFieldUpdateParam fieldUpdateParam : postFieldParam.getFields()) {
            if (!fieldConfigMap.containsKey(fieldUpdateParam.getFieldId())
                    || fieldUpdateParam.getFieldValue() == null) {
                continue;
            }
            BaseField fieldConfig = fieldConfigMap.get(fieldUpdateParam.getFieldId());
            AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                    .getResolver(fieldConfig.getType());
            if (fieldConfig.hasBusinessKey()) {
                // 业务主表字段
                leadFieldService.setResourceFieldValue(lead, fieldConfig.getBusinessKey(),
                        fieldUpdateParam.getFieldValue());
            } else {
                // 自定义字段
                if (fieldConfig.isBlob()) {
                    leadFieldService.getResourceFieldBlobMapper().deleteByLambda(new LambdaQueryWrapper<LeadFieldBlob>()
                            .eq(LeadFieldBlob::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(LeadFieldBlob::getResourceId, postFieldParam.getResourceId()));
                    LeadFieldBlob field = new LeadFieldBlob();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    leadFieldBlobs.add(field);
                } else {
                    leadFieldService.getResourceFieldMapper().deleteByLambda(new LambdaQueryWrapper<LeadField>()
                            .eq(LeadField::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(LeadField::getResourceId, postFieldParam.getResourceId()));
                    LeadField field = new LeadField();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    leadFields.add(field);
                }
            }
        }
        leadMapper.updateById(lead);
        if (CollectionUtils.isNotEmpty(leadFields)) {
            leadFieldService.getResourceFieldMapper().batchInsert(leadFields);
        }
        if (CollectionUtils.isNotEmpty(leadFieldBlobs)) {
            leadFieldService.getResourceFieldBlobMapper().batchInsert(leadFieldBlobs);
        }
        // 记录审批后置字段更新日志
        baseService.handleUpdateLog(originLead, lead, originFields,
                leadFieldService.getModuleFieldValuesByResourceId(postFieldParam.getResourceId()),
                postFieldParam.getResourceId(), lead.getName());
        // 从 OperationLogContext 中获取日志信息并手动记录
        LogContextInfo contextInfo = OperationLogContext.getContext();
        if (contextInfo != null) {
            String orgId = OrganizationContext.getOrganizationId();
            LogDTO logDTO = new LogDTO(orgId, postFieldParam.getResourceId(), postFieldParam.getOperator(),
                    LogType.UPDATE, LogModule.LEAD_INDEX, lead.getName());
            logDTO.setOriginalValue(contextInfo.getOriginalValue());
            logDTO.setModifiedValue(contextInfo.getModifiedValue());
            logService.add(logDTO);
            OperationLogContext.clear();
        }
    }
}
