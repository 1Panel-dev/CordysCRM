package cn.cordys.crm.form.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.BaseTreeNode;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.formula.FormulaEngine;
import cn.cordys.common.formula.SerialNumberFormulaService;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseResourceFieldService;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.annotation.HitApproval;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.dto.ResourceApprovalFieldUpdateParam;
import cn.cordys.crm.approval.dto.ResourceApprovalPostUpdateParam;
import cn.cordys.crm.approval.dto.ResourceSnapshotApprovalParam;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.domain.CustomFormDataField;
import cn.cordys.crm.form.domain.CustomFormDataFieldBlob;
import cn.cordys.crm.form.domain.CustomFormRole;
import cn.cordys.crm.form.domain.CustomFormRoleKey;
import cn.cordys.crm.form.domain.CustomFormRoleUser;
import cn.cordys.crm.form.dto.request.CustomFormDataAddRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataBatchUpdateRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataPageRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataStatisticRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataUpdateRequest;
import cn.cordys.crm.form.dto.request.CustomerFormImportRequest;
import cn.cordys.crm.form.dto.response.CustomFormDataGetResponse;
import cn.cordys.crm.form.dto.response.CustomFormDataListResponse;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.DepartmentService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.crm.system.service.UserViewService;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
import cn.idev.excel.enums.CellExtraTypeEnum;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class CustomFormDataService implements ApprovalResourceHandler {

    /**
     * 自定义表单数据的批量编辑/删除审批权限标识（与 ApprovalFlowService.getCustomFormDataApprovalPermission 保持一致）
     */
    private static final String CUSTOM_FORM_DATA_UPDATE_PERMISSION = "CUSTOM_FORM_DATA:UPDATE";
    private static final String CUSTOM_FORM_DATA_DELETE_PERMISSION = "CUSTOM_FORM_DATA:DELETE";

    @Resource
    private SerialNumberFormulaService serialNumberFormulaService;
    @Resource
    private BaseMapper<CustomFormData> customFormDataMapper;
    @Resource
    private ExtCustomFormDataMapper extCustomFormDataMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseMapper<CustomFormRole> customFormRoleMapper;
    @Resource
    private BaseMapper<CustomFormRoleUser> customFormRoleUserMapper;
    @Resource
    private CustomFormDataFieldService customFormDataFieldService;
    @Resource
    private CustomFormService customFormService;
    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private FormulaEngine formulaEngine;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;
    @Resource
    private LogService logService;
    @Resource
    private BaseMapper<CustomForm> customFormMapper;
    @Resource
    private BaseMapper<CustomFormDataField> customFormDataFieldMapper;
    @Resource
    private BaseMapper<CustomFormDataFieldBlob> customFormDataFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;
    @Resource
    private DepartmentService departmentService;
    @Resource
    private BaseMapper<OrganizationUser> organizationUserMapper;
    @Resource
    private UserViewService userViewService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;

    /*
     * 统计服务由 Spring 容器强制装配；保留空值分支是为了兼容直接 new Service 的历史单测，
     * 不让派生数据协作掩盖被测的主业务异常。
     */
    private void refreshDataStatisticFields(String formId, String dataId, String orgId) {
        if (statisticFieldService != null) {
            statisticFieldService.refreshDataStatisticFields(formId, dataId, orgId);
        }
    }

    private void refreshByRelatedDataChange(String formId, String dataId, String orgId) {
        if (statisticFieldService != null) {
            statisticFieldService.refreshByRelatedDataChange(formId, dataId, orgId);
        }
    }

    private StatisticHostScope captureRelatedHosts(String formId, List<String> dataIds, String orgId) {
        return statisticFieldService == null ? null
                : statisticFieldService.captureRelatedHosts(formId, dataIds, orgId);
    }

    private StatisticHostScope captureRelatedHostsForFieldChange(String formId, String fieldId,
            List<String> dataIds, String orgId) {
        return statisticFieldService == null ? null
                : statisticFieldService.captureRelatedHostsForFieldChange(formId, fieldId, dataIds, orgId);
    }

    private void refreshAfterRelatedChange(StatisticHostScope scope, List<String> dataIds) {
        if (statisticFieldService != null) {
            statisticFieldService.refreshAfterRelatedChange(scope, dataIds);
        }
    }

    private void refreshAfterRelatedDelete(StatisticHostScope scope) {
        if (statisticFieldService != null) {
            statisticFieldService.refreshAfterRelatedDelete(scope);
        }
    }

    /*
     * 消息通知同样保留空值分支: 直接 new Service 的历史单测不会注入该依赖。
     * 自定义表单以表单ID作为任务类型, eventOnly=false 才能按 CUSTOM_FORM_* 动作配置匹配。
     */
    private void sendCustomFormNotice(String formId, String action, String userId, String orgId,
            Object oldRecord, List<BaseModuleFieldValue> oldFields,
            Object newRecord, List<BaseModuleFieldValue> newFields) {
        if (commonNoticeSendService == null) {
            return;
        }
        commonNoticeSendService.sendNoticeByConfig(formId, action, userId, orgId, true, false,
                oldRecord, oldFields, newRecord, newFields);
    }

    public PagerWithOption<List<CustomFormDataListResponse>> page(CustomFormDataPageRequest request, String userId,
            String orgId, boolean catchPermissionException) {
        return page(request, userId, orgId, catchPermissionException, false);
    }

    /**
     * 已固定关联条件的详情标签允许宿主负责人只读访问。
     */
    public PagerWithOption<List<CustomFormDataListResponse>> page(CustomFormDataPageRequest request, String userId,
            String orgId, boolean catchPermissionException, boolean relatedOwner) {
        String formId = request.getCustomFormId();
        checkViewResource(request.getViewId(), formId, userId, orgId);
        CustomFormRoleKey dataScope = null;
        if (relatedOwner) {
            customFormService.checkRelatedReadForm(formId, orgId);
        } else if (catchPermissionException) {
            try {
                dataScope = getDataScope(formId, userId, orgId);
            } catch (Exception e) {
                // 数据源分页，没有权限返回空列表
                log.error(e.getMessage(), e);
                Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
                return PageUtils.setPageInfoWithOption(page, List.of(), Map.of());
            }
        } else {
            dataScope = getDataScope(formId, userId, orgId);
        }
        CustomFormViewScope viewScope = resolveViewScope(request.getViewId(), dataScope, userId, orgId, relatedOwner);

        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<CustomFormDataListResponse> list = extCustomFormDataMapper.list(request, orgId, userId,
                viewScope.ownerOnly(), viewScope.departmentIds());
        CustomFormDataFieldService.setFormKey(formId);
        List<String> approvingResourceIds = list.stream()
                .filter(item -> Strings.CI.contains(item.getApprovalStatus(), ApprovalStatus.APPROVING.name()))
                .map(CustomFormDataListResponse::getId).toList();
        Map<String, Boolean> firstNodeApprovedMap = baseService
                .getApprovingResourceFirstNodeApproved(approvingResourceIds, orgId);
        // 提审人仅存在于审批中的表单数据, 非审批中状态无需查询审批实例, 统一返回空
        Map<String, String> submitterIdMap = baseService.getApprovingResourceSubmitterIds(approvingResourceIds);
        try {

            CustomFormRoleKey manageDataScope = getPageManageDataScope(formId, userId, orgId, relatedOwner);
            list = buildList(list, formId, orgId);
            Map<String, List<OptionDTO>> optionMap = buildOptionMap(formId, orgId, list);
            list.forEach(item -> {
                item.setIsAdmin(isAdminUser(manageDataScope, userId, item.getOwner()));
                item.setFirstApproved(firstNodeApprovedMap.get(item.getId()));
                item.setSubmitterId(submitterIdMap.get(item.getId()));
            });
            return PageUtils.setPageInfoWithOption(page, list, optionMap);
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
    }

    /**
     * 视图校验和筛选解析完成后，只按表单角色和主列表视图汇总，不使用关联详情的读取权限。
     */
    public ListStatisticResponse searchStatistic(CustomFormDataStatisticRequest request, String userId, String orgId) {
        String formId = request.getCustomFormId();
        CustomFormRoleKey dataScope = getDataScope(formId, userId, orgId);
        CustomFormViewScope scope = resolveViewScope(request.getViewId(), dataScope, userId, orgId);
        var response = new ListStatisticResponse();
        if (CollectionUtils.isNotEmpty(request.getAggregateFields())) {
            var result = listStatisticService.query(formId, request, orgId, columns ->
                    extCustomFormDataMapper.aggregateList(request, orgId, userId, scope.ownerOnly(),
                            scope.departmentIds(), columns));
            response.setAggregateValues(result.aggregateValues());
        }
        return response;
    }

    private CustomFormRoleKey getPageManageDataScope(String formId, String userId, String orgId, boolean relatedOwner) {
        try {
            if (relatedOwner) {
                resourcePermissionService.checkPermission(PermissionConstants.CUSTOM_FORM_READ);
            }
            return getManageDataScope(formId, userId, orgId);
        } catch (GenericException e) {
            if (relatedOwner && e.getErrorCode() == CrmHttpResultCode.FORBIDDEN) {
                return null;
            }
            throw e;
        }
    }

    private boolean isAdminUser(CustomFormRoleKey dataScope, String userId, String owner) {
        if (dataScope == null) {
            return false;
        }
        return dataScope == CustomFormRoleKey.MANAGE_ALL ||
                (dataScope == CustomFormRoleKey.MANAGE_OWN && Strings.CS.equals(owner, userId));
    }

    /**
     * 自定义表单没有通用的数据权限位，系统视图只能在表单角色的可见范围内切换。
     */
    public void checkViewPermission(String formId, String userId, String orgId) {
        getDataScope(formId, userId, orgId);
    }

    /**
     * 自定义表单的系统视图仅由表单成员角色决定，不使用通用权限位的数据范围。
     */
    public ResourceTabEnableDTO getTabEnableConfig(String formId, String userId, String orgId) {
        CustomFormRoleKey dataScope = getDataScope(formId, userId, orgId);
        ResourceTabEnableDTO result = new ResourceTabEnableDTO();
        if (dataScope != CustomFormRoleKey.MANAGE_OWN) {
            result.setAll(true);
            result.setDept(true);
        }
        return result;
    }

    public void checkViewResource(String viewId, String formId, String userId, String orgId) {
        if (StringUtils.isNotBlank(viewId) && !InternalUserView.isInternalUserView(viewId)) {
            userViewService.checkViewResource(viewId, userId, orgId, formId);
        }
    }

    CustomFormViewScope resolveViewScope(String viewId, CustomFormRoleKey dataScope, String userId, String orgId) {
        return resolveViewScope(viewId, dataScope, userId, orgId, false);
    }

    private CustomFormViewScope resolveViewScope(String viewId, CustomFormRoleKey dataScope, String userId,
            String orgId, boolean relatedOwner) {
        if (relatedOwner || StringUtils.isBlank(viewId) || !InternalUserView.isInternalUserView(viewId)) {
            return new CustomFormViewScope(dataScope == CustomFormRoleKey.MANAGE_OWN && !relatedOwner, null);
        }
        if (!InternalUserView.isAll(viewId) && !InternalUserView.isSelf(viewId)
                && !InternalUserView.isDepartment(viewId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        if (InternalUserView.isSelf(viewId) || dataScope == CustomFormRoleKey.MANAGE_OWN) {
            return new CustomFormViewScope(true, null);
        }

        if (InternalUserView.isDepartment(viewId)) {
            OrganizationUser organizationUser = new OrganizationUser();
            organizationUser.setUserId(userId);
            organizationUser.setOrganizationId(orgId);
            OrganizationUser currentUser = organizationUserMapper.selectOne(organizationUser);
            if (currentUser == null || StringUtils.isBlank(currentUser.getDepartmentId())) {
                return new CustomFormViewScope(false, List.of());
            }
            List<String> departmentIds = getDepartmentIdsWithChildren(orgId, currentUser.getDepartmentId());
            return new CustomFormViewScope(false, departmentIds);
        }
        return new CustomFormViewScope(false, null);
    }

    private List<String> getDepartmentIdsWithChildren(String orgId, String departmentId) {
        List<String> result = new ArrayList<>();
        collectDepartmentIds(departmentService.getTree(orgId), departmentId, result);
        return result;
    }

    private boolean collectDepartmentIds(List<BaseTreeNode> nodes, String departmentId, List<String> result) {
        for (BaseTreeNode node : nodes) {
            if (Strings.CS.equals(node.getId(), departmentId)) {
                collectAllDepartmentIds(node, result);
                return true;
            }
            if (collectDepartmentIds(node.getChildren(), departmentId, result)) {
                return true;
            }
        }
        return false;
    }

    private void collectAllDepartmentIds(BaseTreeNode node, List<String> result) {
        result.add(node.getId());
        node.getChildren().forEach(child -> collectAllDepartmentIds(child, result));
    }

    public List<CustomFormDataListResponse> buildList(List<CustomFormDataListResponse> list, String formId,
            String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }

        List<String> dataIds = list.stream().map(CustomFormDataListResponse::getId).toList();

        Map<String, List<BaseModuleFieldValue>> fieldMap = customFormDataFieldService.getResourceFieldMap(dataIds,
                true);
        Map<String, List<BaseModuleFieldValue>> resolvefieldValueMap = customFormDataFieldService
                .setBusinessRefFieldValue(list, moduleFormService.getFlattenFormFields(formId, orgId), fieldMap);

        // 归属部门取自负责人所在部门, 与客户/线索/商机保持一致
        List<String> ownerIds = list.stream().map(CustomFormDataListResponse::getOwner)
                .filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        list.forEach(resp -> {
            resp.setModuleFields(resolvefieldValueMap.get(resp.getId()));

            UserDeptDTO userDeptDTO = userDeptMap.get(resp.getOwner());
            if (userDeptDTO != null) {
                resp.setDepartmentId(userDeptDTO.getDeptId());
                resp.setDepartmentName(userDeptDTO.getDeptName());
            }
        });

        return baseService.setCreateUpdateOwnerUserName(list);
    }

    private Map<String, List<OptionDTO>> buildOptionMap(String formId, String orgId,
            List<CustomFormDataListResponse> list) {
        ModuleForm moduleForm = moduleFormMapper.selectByPrimaryKey(formId);
        if (moduleForm == null || CollectionUtils.isEmpty(list)) {
            return Collections.emptyMap();
        }

        ModuleFormConfigDTO formConfig = moduleFormService.getBusinessFormConfig(moduleForm.getFormKey(), orgId);
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                CustomFormDataListResponse::getModuleFields);
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig, moduleFieldValues);

        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(list,
                CustomFormDataListResponse::getOwner, CustomFormDataListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CUSTOM_FORM_DATA_OWNER.getBusinessKey(), ownerFieldOption);

        return optionMap;
    }

    /**
     * 校验表单角色与数据范围，不使用审批待办授权；模块查看权限由调用方校验。
     */
    public boolean hasViewPermission(String id, String userId, String orgId) {
        if (StringUtils.isAnyBlank(id, userId, orgId)) {
            return false;
        }
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(id);
        if (data == null || !orgId.equals(data.getOrganizationId())) {
            return false;
        }
        try {
            CustomFormRoleKey dataScope = getDataScope(data.getCustomFormId(), userId, orgId);
            if (dataScope != CustomFormRoleKey.MANAGE_OWN || userId.equals(data.getOwner())) {
                return true;
            }
        } catch (GenericException e) {
            if (e.getErrorCode() == CrmHttpResultCode.NOT_FOUND) {
                return false;
            }
            if (e.getErrorCode() != CrmHttpResultCode.FORBIDDEN) {
                throw e;
            }
        }
        if (!relatedResourcePermissionService.hasRelatedReadPermission(data.getCustomFormId(), id, userId, orgId)) {
            return false;
        }
        try {
            customFormService.checkRelatedReadForm(data.getCustomFormId(), orgId);
            return true;
        } catch (GenericException e) {
            if (e.getErrorCode() == CrmHttpResultCode.FORBIDDEN || e.getErrorCode() == CrmHttpResultCode.NOT_FOUND) {
                return false;
            }
            throw e;
        }
    }

    public CustomFormDataGetResponse get(String id, String userId, String orgId) {
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(id);
        if (data == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        // 先校验是否是审批资源
        boolean approvalView = resourcePermissionService.hasApprovalViewPermission(id, userId, orgId,
                data.getCustomFormId())
                && !relatedResourcePermissionService.isIsolatedData(data.getCustomFormId(), id, userId, orgId);
        boolean relatedView = false;
        if (!approvalView) {
            checkCurrentOrganization(data, orgId);
            try {
                resourcePermissionService.checkPermission(PermissionConstants.CUSTOM_FORM_READ);
                CustomFormRoleKey dataScope = getDataScope(data.getCustomFormId(), userId, orgId);
                if (dataScope == CustomFormRoleKey.MANAGE_OWN && !Strings.CS.equals(data.getOwner(), userId)) {
                    throw new GenericException(CrmHttpResultCode.FORBIDDEN);
                }
            } catch (GenericException e) {
                if (e.getErrorCode() != CrmHttpResultCode.FORBIDDEN
                        || !relatedResourcePermissionService.hasRelatedReadPermission(
                        data.getCustomFormId(), id, userId, orgId)) {
                    throw e;
                }
                customFormService.checkRelatedReadForm(data.getCustomFormId(), orgId);
                relatedView = true;
            }
        }

        CustomFormRoleKey manageDataScope = null;
        try {
            if (!relatedView) {
                manageDataScope = getManageDataScope(data.getCustomFormId(), userId, orgId);
            }
        } catch (GenericException e) {
            // 审批临时查看不要求普通表单管理权限，权限不足时仅关闭管理操作。
            if (!approvalView || e.getErrorCode() != CrmHttpResultCode.FORBIDDEN) {
                throw e;
            }
        }
        CustomFormDataGetResponse resp = BeanUtils.copyBean(new CustomFormDataGetResponse(), data);
        resp.setIsAdmin(isAdminUser(manageDataScope, userId, data.getOwner()));

        Map<String, String> userNameMap = baseService.getUserNameMap(
                List.of(data.getOwner(), data.getCreateUser(), data.getUpdateUser()));
        resp.setOwnerName(userNameMap.get(data.getOwner()));
        resp.setCreateUserName(userNameMap.get(data.getCreateUser()));
        resp.setUpdateUserName(userNameMap.get(data.getUpdateUser()));

        // 归属部门取自负责人所在部门, 与客户/线索/商机保持一致
        UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(data.getOwner(), orgId);
        if (userDeptDTO != null) {
            resp.setDepartmentId(userDeptDTO.getDeptId());
            resp.setDepartmentName(userDeptDTO.getDeptName());
        }

        CustomFormDataFieldService.setFormKey(data.getCustomFormId());
        try {
            ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(data.getCustomFormId(),
                    orgId);
            List<BaseModuleFieldValue> moduleFields = customFormDataFieldService.getModuleFieldValuesByResourceId(id);
            Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig, moduleFields);
            optionMap.put(BusinessModuleField.CUSTOM_FORM_DATA_OWNER.getBusinessKey(),
                    moduleFormService.getBusinessFieldOption(List.of(resp),
                            CustomFormDataGetResponse::getOwner, CustomFormDataGetResponse::getOwnerName));
            moduleFormService.processBusinessFieldValues(resp, moduleFields, formConfig);
            resp.setAttachmentMap(moduleFormService.getAttachmentMap(formConfig, moduleFields));
            resp.setOptionMap(optionMap);
            resp.setModuleFields(moduleFields);
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }

        if (Strings.CI.equals(resp.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
            Map<String, Boolean> firstNodeApproved = baseService
                    .getApprovingResourceFirstNodeApproved(List.of(resp.getId()), orgId);
            resp.setFirstApproved(firstNodeApproved.get(resp.getId()));
            resp.setSubmitterId(baseService.getApprovingResourceSubmitterId(resp.getId()));
        }

        return resp;
    }

    /**
     * 获取详情（⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 订单ID
     * @return 详情
     */
    public CustomFormDataGetResponse getSimple(String id) {
        CustomFormData customFormData = customFormDataMapper.selectByPrimaryKey(id);
        if (customFormData == null) {
            return null;
        }
        CustomFormDataGetResponse customFormDataGetResponse = BeanUtils.copyBean(new CustomFormDataGetResponse(),
                customFormData);
        // 获取模块字段
        List<BaseModuleFieldValue> customFormDataFields = CustomFormDataFieldService.withFormKey(
                customFormData.getCustomFormId(),
                () -> customFormDataFieldService.getModuleFieldValuesByResourceId(id));
        customFormDataGetResponse.setModuleFields(customFormDataFields);
        // 部门信息
        if (customFormDataGetResponse.getOwner() != null) {
            customFormDataGetResponse.setDepartmentId(
                    baseService.getDeptIdByUserId(customFormData.getOwner(), customFormData.getOrganizationId()));
        }
        return customFormDataGetResponse;
    }

    /**
     * 批量获取自定义数据详情 (用于数据源批量查询优化)
     *
     * @param ids ID集合
     * @return 详情列表
     */
    public List<CustomFormDataGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        // 批量查询资源基本信息
        List<CustomFormData> customFormData = customFormDataMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(customFormData)) {
            return Collections.emptyList();
        }
        // 批量查询自定义字段值
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = customFormDataFieldService.getResourceFieldMap(ids,
                true);

        // 组装结果
        return customFormData.stream().map(lead -> {
            CustomFormDataGetResponse response = BeanUtils.copyBean(new CustomFormDataGetResponse(), lead);
            response.setModuleFields(fieldValueMap.get(lead.getId()));
            return response;
        }).toList();
    }

    @OperationLog(module = LogModule.CUSTOM_FORM_DATA, type = LogType.ADD)
    @HitApproval(formKeyExpr = "{#request.customFormId}", executeType = ExecuteTimingEnum.CREATE, resourceId = "#{request.id}", operatorId = "{#userId}")
    public CustomFormData add(CustomFormDataAddRequest request, String userId, String orgId) {
        checkCreatePermission(getManageDataScope(request.getCustomFormId(), userId, orgId));

        CustomFormData data = new CustomFormData();
        data.setId(IDGenerator.nextStr());
        data.setCustomFormId(request.getCustomFormId());
        data.setName(request.getName());
        data.setOwner(StringUtils.isNotBlank(request.getOwner()) ? request.getOwner() : userId);
        data.setOrganizationId(orgId);
        data.setCreateTime(System.currentTimeMillis());
        data.setUpdateTime(System.currentTimeMillis());
        data.setCreateUser(userId);
        data.setUpdateUser(userId);
        data.setApprovalStatus(ApprovalStatus.NONE.name());
        data.setApproved(false);

        CustomFormDataFieldService.setFormKey(request.getCustomFormId());
        try {
            customFormDataFieldService.saveModuleField(data, orgId, userId, request.getModuleFields(), false);
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
        customFormDataMapper.insert(data);
        refreshDataStatisticFields(request.getCustomFormId(), data.getId(), orgId);
        refreshByRelatedDataChange(request.getCustomFormId(), data.getId(), orgId);

        ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(request.getCustomFormId(), orgId);
        baseService.handleAddLogWithSubTable(data, request.getModuleFields(), Translator.get("products_info"),
                formConfig);

        // 消息通知: 动作标识与初始化任务的 CUSTOM_FORM_ADD 配置一致
        sendCustomFormNotice(request.getCustomFormId(), "create_" + request.getCustomFormId(), userId, orgId,
                null, null, data, request.getModuleFields());

        return data;
    }

    public boolean hasCreatePermission(String formId, String userId, String orgId) {
        try {
            checkCreatePermission(getManageDataScope(formId, userId, orgId));
            return true;
        } catch (GenericException e) {
            return false;
        }
    }

    public CustomFormData updateFromRequest(CustomFormDataUpdateRequest request, String userId, String orgId) {
        if (StringUtils.isBlank(request.getCustomFormId())) {
            CustomFormData data = customFormDataMapper.selectByPrimaryKey(request.getId());
            if (data == null) {
                throw new GenericException(CrmHttpResultCode.NOT_FOUND);
            }
            checkCurrentOrganization(data, orgId);
            request.setCustomFormId(data.getCustomFormId());
        }
        return CommonBeanFactory.getBean(CustomFormDataService.class).update(request, userId, orgId, true);
    }

    @OperationLog(module = LogModule.CUSTOM_FORM_DATA, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKeyExpr = "{#request.customFormId}", executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public CustomFormData update(CustomFormDataUpdateRequest request, String userId, String orgId,
            boolean checkPermission) {
        CustomFormData originData = customFormDataMapper.selectByPrimaryKey(request.getId());
        if (originData == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }

        if (checkPermission) {
            checkUpdatePermission(request, userId, orgId, originData);
        }

        if (request.getName() == null) {
            request.setName(originData.getName());
        }
        if (request.getOwner() == null) {
            request.setOwner(originData.getOwner());
        }

        StatisticHostScope statisticScope = request.getModuleFields() == null ? null
                : captureRelatedHosts(originData.getCustomFormId(), List.of(request.getId()), orgId);
        CustomFormData updateData = new CustomFormData();
        updateData.setId(request.getId());
        updateData.setName(request.getName());
        updateData.setOwner(request.getOwner());
        updateData.setUpdateTime(System.currentTimeMillis());
        updateData.setUpdateUser(userId);
        // 保留不可更改的字段
        updateData.setCreateUser(originData.getCreateUser());
        updateData.setCreateTime(originData.getCreateTime());
        updateData.setApprovalStatus(originData.getApprovalStatus());
        customFormDataMapper.update(updateData);

        List<BaseModuleFieldValue> originFields = null;
        CustomFormDataFieldService.setFormKey(originData.getCustomFormId());
        try {
            ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(originData.getCustomFormId(),
                    orgId);
            if (request.getModuleFields() != null) {
                originFields = customFormDataFieldService
                        .getModuleFieldValuesByResourceId(request.getId());
                // 过滤掉引用字段（显示字段），这些字段不需要参与日志对比
                List<BaseModuleFieldValue> logOriginFields = filterRefFields(originFields);
                List<BaseModuleFieldValue> logModifiedFields = filterRefFields(request.getModuleFields());
                baseService.handleUpdateLogWithSubTable(originData, updateData, logOriginFields, logModifiedFields,
                        originData.getId(), originData.getName(), Translator.get("products_info"), formConfig);
                customFormDataFieldService.deleteByResourceId(request.getId());
                customFormDataFieldService.saveModuleField(updateData, orgId, userId, request.getModuleFields(), true);
            } else {
                baseService.handleUpdateLogWithSubTable(originData, updateData, null, null,
                        originData.getId(), originData.getName(), Translator.get("products_info"), formConfig);
            }
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
        if (statisticScope != null) {
            refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
        }

        // 消息通知: 审批回退还原快照(checkPermission=false)不算用户编辑, 不发送
        if (checkPermission) {
            CustomFormData newData = BeanUtils.copyBean(new CustomFormData(), originData);
            newData.setName(request.getName());
            newData.setOwner(request.getOwner());
            newData.setUpdateTime(updateData.getUpdateTime());
            newData.setUpdateUser(userId);
            sendCustomFormNotice(originData.getCustomFormId(), "update_" + request.getCustomFormId(), userId, orgId,
                    originData, originFields, newData,
                    request.getModuleFields() != null ? request.getModuleFields() : originFields);
        }

        return customFormDataMapper.selectByPrimaryKey(request.getId());
    }

    private void checkUpdatePermission(CustomFormDataUpdateRequest request, String userId, String orgId,
            CustomFormData originData) {
        checkWritePermission(userId, orgId, originData);

        if (StringUtils.isNotBlank(request.getCustomFormId())
                && !Strings.CS.equals(request.getCustomFormId(), originData.getCustomFormId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    public void checkRichTextUploadPermission(String formId, String resourceId, String userId, String orgId) {
        if (resourceId == null) {
            checkCreatePermission(getManageDataScope(formId, userId, orgId));
            return;
        }
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(resourceId);
        if (data == null || !Objects.equals(formId, data.getCustomFormId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        checkWritePermission(userId, orgId, data);
    }

    private void checkWritePermission(String userId, String orgId, CustomFormData originData) {
        checkCurrentOrganization(originData, orgId);

        CustomFormRoleKey dataScope = getManageDataScope(originData.getCustomFormId(), userId, orgId);
        checkWritePermission(dataScope, originData.getOwner(), userId);
    }

    @OperationLog(module = LogModule.CUSTOM_FORM_DATA, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId) {
        delete(id, userId, OrganizationContext.getOrganizationId());
    }

    @Override
    @OperationLog(module = LogModule.CUSTOM_FORM_DATA, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(id);
        if (data == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }

        // 字段值随删除一起消失, 发通知前先取旧的
        List<BaseModuleFieldValue> oldFields = CustomFormDataFieldService.withFormKey(data.getCustomFormId(),
                () -> customFormDataFieldService.getModuleFieldValuesByResourceId(id));

        StatisticHostScope statisticScope = captureRelatedHosts(data.getCustomFormId(), List.of(id), orgId);
        customFormDataFieldService.deleteByResourceId(id);
        customFormDataMapper.deleteByPrimaryKey(id);
        refreshAfterRelatedDelete(statisticScope);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));

        // 设置操作对象
        OperationLogContext.setResourceName(data.getName());

        // 消息通知: 删除传旧实体, 接收人按旧负责人解析
        sendCustomFormNotice(data.getCustomFormId(), "delete_" + data.getCustomFormId(), userId, orgId,
                data, oldFields, null, null);
    }

    @HitApproval(executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(id);
        if (data == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        checkWritePermission(userId, orgId, data);
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        CommonBeanFactory.getBean(CustomFormDataService.class).delete(id, userId, orgId);
    }

    @Override
    public FormKey getFormKey() {
        // 自定义表单不在 FormKey 枚举中，返回 null 表示自定义表单处理器（由引擎单独持有）
        return null;
    }

    /**
     * ⚠️反射调用: 由审批执行操作统一调用, 勿修改。
     * 自定义表单无独立快照表，仅需同步主表审批状态，此处为 no-op。
     */
    @Override
    public void updateSnapshotApprovalStatus(ResourceSnapshotApprovalParam param) {
        // no-op: 自定义表单审批状态持久化在 custom_form_data 主表，由 updateResourceApprovalStatus 统一维护
    }

    /**
     * ⚠️反射调用: 由审批执行后置操作统一调用, 勿修改。
     * 将审批通过的字段值回写到业务主表及自定义字段表。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public void updateApprovalPostField(ResourceApprovalPostUpdateParam postFieldParam) {
        String orgId = OrganizationContext.getOrganizationId();
        CustomFormData customFormData = customFormDataMapper.selectByPrimaryKey(postFieldParam.getResourceId());
        if (customFormData == null) {
            return;
        }
        String customFormId = customFormData.getCustomFormId();
        StatisticHostScope statisticScope = captureRelatedHosts(customFormId,
                List.of(postFieldParam.getResourceId()), orgId);
        ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(customFormId, orgId);
        List<BaseField> fields = formConfig.getFields();
        Map<String, BaseField> fieldConfigMap = fields.stream().collect(Collectors.toMap(BaseField::getId, f -> f));
        // 保存原始数据用于日志记录
        CustomFormData originData = BeanUtils.copyBean(new CustomFormData(), customFormData);
        CustomFormDataFieldService.setFormKey(customFormData.getCustomFormId());
        List<BaseModuleFieldValue> originFields = customFormDataFieldService
                .getModuleFieldValuesByResourceId(postFieldParam.getResourceId());
        List<CustomFormDataField> customFormDataFields = new ArrayList<>();
        List<CustomFormDataFieldBlob> customFormDataFieldBlobs = new ArrayList<>();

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
                customFormDataFieldService.setResourceFieldValue(customFormData, fieldConfig.getBusinessKey(),
                        fieldUpdateParam.getFieldValue());
            } else {
                // 自定义字段
                if (fieldConfig.isBlob()) {
                    customFormDataFieldBlobMapper.deleteByLambda(new LambdaQueryWrapper<CustomFormDataFieldBlob>()
                            .eq(CustomFormDataFieldBlob::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(CustomFormDataFieldBlob::getResourceId, postFieldParam.getResourceId()));
                    CustomFormDataFieldBlob field = new CustomFormDataFieldBlob();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    customFormDataFieldBlobs.add(field);
                } else {
                    customFormDataFieldMapper.deleteByLambda(new LambdaQueryWrapper<CustomFormDataField>()
                            .eq(CustomFormDataField::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(CustomFormDataField::getResourceId, postFieldParam.getResourceId()));
                    CustomFormDataField field = new CustomFormDataField();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    customFormDataFields.add(field);
                }
            }
        }
        customFormDataMapper.updateById(customFormData);
        if (CollectionUtils.isNotEmpty(customFormDataFields)) {
            customFormDataFieldMapper.batchInsert(customFormDataFields);
        }
        if (CollectionUtils.isNotEmpty(customFormDataFieldBlobs)) {
            customFormDataFieldBlobMapper.batchInsert(customFormDataFieldBlobs);
        }
        refreshAfterRelatedChange(statisticScope, List.of(postFieldParam.getResourceId()));
        // 记录审批后置字段更新日志
        CustomFormDataFieldService.setFormKey(customFormId);
        try {
            baseService.handleUpdateLogWithSubTable(originData, customFormData, originFields,
                    customFormDataFieldService.getModuleFieldValuesByResourceId(postFieldParam.getResourceId()),
                    postFieldParam.getResourceId(), customFormData.getName(), Translator.get("products_info"),
                    formConfig);
            // 从 OperationLogContext 中获取日志信息并手动记录
            LogContextInfo contextInfo = OperationLogContext.getContext();
            if (contextInfo != null) {
                LogDTO logDTO = new LogDTO(orgId, postFieldParam.getResourceId(), postFieldParam.getOperator(),
                        LogType.UPDATE, LogModule.CUSTOM_FORM_DATA, customFormData.getName());
                logDTO.setOriginalValue(contextInfo.getOriginalValue());
                logDTO.setModifiedValue(contextInfo.getModifiedValue());
                logService.add(logDTO);
                OperationLogContext.clear();
            }
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
    }

    /**
     * 获取编辑前的资源数据快照 (用于审批驳回/撤回时回退)。
     * 从数据库查询当前完整数据, 组装成更新请求参数格式并返回 JSON。
     */
    @Override
    public String getPreUpdateSnapshotData(String resourceId, String userId, String orgId) {
        CustomFormData customFormData = customFormDataMapper.selectByPrimaryKey(resourceId);
        if (customFormData == null) {
            return null;
        }
        List<BaseModuleFieldValue> customFormDataFields = CustomFormDataFieldService.withFormKey(
                customFormData.getCustomFormId(),
                () -> customFormDataFieldService.getModuleFieldValuesByResourceId(resourceId));
        CustomFormDataUpdateRequest snapshotReq = BeanUtils.copyBean(new CustomFormDataUpdateRequest(), customFormData);
        snapshotReq.setCustomFormId(customFormData.getCustomFormId());
        snapshotReq.setModuleFields(customFormDataFields);
        return JSON.toJSONString(snapshotReq);
    }

    /**
     * 使用快照数据回退资源 (回退时会记录编辑日志, 但跳过审批)。
     */
    @Override
    public void revertToSnapshot(String resourceId, String userId, String orgId, String snapshotData) {
        try {
            CustomFormDataUpdateRequest request = JSON.parseObject(snapshotData, CustomFormDataUpdateRequest.class);
            if (request == null) {
                return;
            }
            HitApprovalAspect.executeSnapshotRevert(() ->
                    CommonBeanFactory.getBean(CustomFormDataService.class).update(request, userId, orgId, false));
        } catch (Exception e) {
            log.error("审批回退还原业务数据失败, resourceId:{}", resourceId, e);
            throw e;
        }
    }

    /**
     * 获取字段详情 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 自定义表单数据ID
     * @return 详情
     */
    public CustomFormDataGetResponse getFieldValues(String id) {
        return getSimple(id);
    }

    public BatchAffectReasonResponse batchUpdate(CustomFormDataBatchUpdateRequest request, String userId,
            String orgId) {
        List<CustomFormData> dataList = customFormDataMapper.selectByIds(request.getIds());
        checkBatchPermission(userId, dataList, request.getCustomFormId(), orgId);

        // 校验状态权限，过滤出有权限操作的资源（参考 ContractService.batchUpdate）
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                request.getCustomFormId(),
                dataList,
                CUSTOM_FORM_DATA_UPDATE_PERMISSION,
                orgId,
                CustomFormData::getId,
                CustomFormData::getApprovalStatus,
                PermissionConstants.CUSTOM_FORM_READ);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder()
                    .success(0).fail(dataList.size()).skip(0)
                    .errorMessages(Translator.get("no.operation.permission"))
                    .build();
        }

        CustomFormDataFieldService.setFormKey(request.getCustomFormId());
        try {
            BaseField field = customFormDataFieldService.getAndCheckField(request.getFieldId(), orgId);
            // 批量编辑触发审批流：历史上审批通过过的资源进入审批（UPDATE），未通过过的设为待提审（CREATE）
            ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
            approvalResourceService.batchEditTriggerApprovalForCustomForm(
                    permittedIds, request.getFieldId(), request.getCustomFormId(), orgId, userId, field.getName(),
                    request.getFieldValue());

            List<CustomFormData> permittedDataList = dataList.stream()
                    .filter(data -> permittedIds.contains(data.getId()))
                    .toList();
            CustomFormDataBatchUpdateRequest filteredRequest = new CustomFormDataBatchUpdateRequest();
            filteredRequest.setCustomFormId(request.getCustomFormId());
            filteredRequest.setIds(permittedIds);
            filteredRequest.setFieldId(request.getFieldId());
            filteredRequest.setFieldValue(request.getFieldValue());
            StatisticHostScope statisticScope = captureRelatedHostsForFieldChange(
                    request.getCustomFormId(), request.getFieldId(), permittedIds, orgId);
            customFormDataFieldService.batchUpdate(filteredRequest, field, permittedDataList, CustomFormData.class,
                    LogModule.CUSTOM_FORM_DATA, extCustomFormDataMapper::batchUpdate, userId, orgId, true);
            refreshAfterRelatedChange(statisticScope, permittedIds);
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }

        return BatchAffectReasonResponse.builder()
                .success(permittedIds.size())
                .fail(dataList.size() - permittedIds.size())
                .skip(0)
                .errorMessages(Translator.get("batch.update.reason"))
                .build();
    }

    private void checkBatchPermission(String userId, List<CustomFormData> dataList, String formId, String orgId) {
        dataList.forEach(data -> checkCurrentOrganization(data, orgId));
        CustomFormRoleKey dataScope = getManageDataScope(formId, userId, orgId);
        if (dataScope == CustomFormRoleKey.VIEW_ALL) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        for (CustomFormData customFormData : dataList) {
            if (!Strings.CI.equals(customFormData.getCustomFormId(), formId)) {
                // 数据所属表单不一致，禁止批量操作
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            if (dataScope == CustomFormRoleKey.MANAGE_OWN && !Strings.CS.equals(customFormData.getOwner(), userId)) {
                // 仅能操作自己负责的数据，且数据负责人不为当前用户，禁止操作
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
        }
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        List<CustomFormData> dataList = customFormDataMapper.selectByIds(ids);

        String formId = dataList.getFirst().getCustomFormId();
        checkBatchPermission(userId, dataList, formId, orgId);

        // 校验状态权限，过滤出有权限操作的资源（参考 ContractService.batchDelete）
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                formId,
                dataList,
                CUSTOM_FORM_DATA_DELETE_PERMISSION,
                orgId,
                CustomFormData::getId,
                CustomFormData::getApprovalStatus,
                PermissionConstants.CUSTOM_FORM_READ);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return;
        }

        List<CustomFormData> permittedDataList = dataList.stream()
                .filter(data -> permittedIds.contains(data.getId()))
                .toList();
        Map<String, String> nameMap = permittedDataList.stream()
                .collect(Collectors.toMap(CustomFormData::getId, CustomFormData::getName));

        // 批量删除触发审批流：命中删除审批流的资源进入审批，不执行物理删除
        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        List<String> approvalIds = approvalResourceService.batchDeleteTriggerApprovalForCustomForm(
                permittedIds, formId, orgId, userId, nameMap);
        List<String> deleteIds = approvalIds.isEmpty()
                ? permittedIds
                : permittedIds.stream().filter(id -> !approvalIds.contains(id)).toList();
        if (CollectionUtils.isEmpty(deleteIds)) {
            return;
        }

        StatisticHostScope statisticScope = captureRelatedHosts(formId, deleteIds, orgId);
        customFormDataFieldService.deleteByResourceIds(deleteIds);
        customFormDataMapper.deleteByIds(deleteIds);
        refreshAfterRelatedDelete(statisticScope);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(deleteIds);

        List<LogDTO> logs = permittedDataList.stream()
                .filter(data -> deleteIds.contains(data.getId()))
                .map(data -> new LogDTO(orgId, data.getId(), userId, LogType.DELETE, LogModule.CUSTOM_FORM_DATA,
                        data.getName()))
                .toList();
        logService.batchAdd(logs);
    }

    private boolean hasWritePermission(CustomFormRoleKey dataScope, String owner, String currentUserId) {
        if (dataScope == CustomFormRoleKey.VIEW_ALL) {
            return false;
        }
        return dataScope != CustomFormRoleKey.MANAGE_OWN || Strings.CS.equals(owner, currentUserId);
    }

    private void checkWritePermission(CustomFormRoleKey dataScope, String owner, String currentUserId) {
        if (!hasWritePermission(dataScope, owner, currentUserId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    private void checkCreatePermission(CustomFormRoleKey dataScope) {
        if (dataScope == CustomFormRoleKey.VIEW_ALL) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    private void checkCurrentOrganization(CustomFormData data, String orgId) {
        if (!Strings.CS.equals(data.getOrganizationId(), orgId)) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
    }

    CustomFormRoleKey getDataScope(String formId, String userId, String orgId) {
        return getDataScope(formId, userId, orgId, true, false);
    }

    /** 关联查询仍保留用户在表单角色中已有的全部查看权限。 */
    public boolean hasFullTabReadPermission(String formId, String userId, String orgId) {
        try {
            return getDataScope(formId, userId, orgId) != CustomFormRoleKey.MANAGE_OWN;
        } catch (GenericException e) {
            if (e.getErrorCode() == CrmHttpResultCode.FORBIDDEN) {
                return false;
            }
            throw e;
        }
    }

    CustomFormRoleKey getManageDataScope(String formId, String userId, String orgId) {
        return getDataScope(formId, userId, orgId, true, true);
    }

    CustomFormRoleKey getDataScope(String formId, String userId, String orgId, boolean checkEnable,
            boolean checkManage) {
        CustomForm customForm = customFormMapper.selectByPrimaryKey(formId);
        if (customForm == null || !Strings.CS.equals(customForm.getOrganizationId(), orgId)) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        if (customFormService.isFormAdminUser(formId, userId, orgId)) {
            // 管理员管理所有数据
            return CustomFormRoleKey.MANAGE_ALL;
        }

        if (checkEnable && BooleanUtils.isFalse(customForm.getEnable())) {
            // 表单未启用，非管理员没有权限查看
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        // check role membership
        LambdaQueryWrapper<CustomFormRole> roleWrapper = new LambdaQueryWrapper<>();
        roleWrapper.eq(CustomFormRole::getCustomFormId, formId);
        List<CustomFormRole> roles = customFormRoleMapper.selectListByLambda(roleWrapper);
        if (CollectionUtils.isEmpty(roles)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        Map<String, CustomFormRoleKey> roleKeyMap = roles.stream()
                .collect(Collectors.toMap(CustomFormRole::getId, r -> {
                    for (CustomFormRoleKey key : CustomFormRoleKey.values()) {
                        if (key.getKey().equals(r.getInternalKey())) {
                            return key;
                        }
                    }
                    return null;
                }));
        List<String> roleIds = roles.stream().map(CustomFormRole::getId).toList();

        LambdaQueryWrapper<CustomFormRoleUser> ruWrapper = new LambdaQueryWrapper<>();
        ruWrapper.in(CustomFormRoleUser::getRoleId, roleIds).eq(CustomFormRoleUser::getUserId, userId);
        List<CustomFormRoleUser> roleUsers = customFormRoleUserMapper.selectListByLambda(ruWrapper);

        if (CollectionUtils.isEmpty(roleUsers)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        Set<CustomFormRoleKey> userRoleKeys = roleUsers.stream()
                .map(ru -> roleKeyMap.get(ru.getRoleId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (userRoleKeys.contains(CustomFormRoleKey.MANAGE_ALL)) {
            return CustomFormRoleKey.MANAGE_ALL;
        }

        if (checkManage) {
            if (userRoleKeys.contains(CustomFormRoleKey.MANAGE_OWN)) {
                return CustomFormRoleKey.MANAGE_OWN;
            }
            if (userRoleKeys.contains(CustomFormRoleKey.VIEW_ALL)) {
                return CustomFormRoleKey.VIEW_ALL;
            }
        } else {
            if (userRoleKeys.contains(CustomFormRoleKey.VIEW_ALL)) {
                return CustomFormRoleKey.VIEW_ALL;
            }
            if (userRoleKeys.contains(CustomFormRoleKey.MANAGE_OWN)) {
                return CustomFormRoleKey.MANAGE_OWN;
            }
        }

        throw new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    public String getNameStrByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return StringUtils.EMPTY;
        }
        List<CustomFormData> customFormDataList = customFormDataMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(customFormDataList)) {
            List<String> names = customFormDataList.stream().map(CustomFormData::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    public List<CustomFormData> selectByNames(List<String> names) {
        LambdaQueryWrapper<CustomFormData> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(CustomFormData::getName, names);
        return customFormDataMapper.selectListByLambda(lambdaQueryWrapper);
    }

    public String getNameById(String id) {
        CustomFormData customFormData = customFormDataMapper.selectByPrimaryKey(id);
        return Optional.ofNullable(customFormData).map(CustomFormData::getName).orElse(null);
    }

    /**
     * 下载导入模板
     *
     * @param response     响应
     * @param customFormId 自定义表单ID
     * @param orgId        组织ID
     */
    public void downloadImportTpl(HttpServletResponse response, String customFormId, String orgId) {
        CustomForm customForm = customFormMapper.selectByPrimaryKey(customFormId);
        String formName = customForm != null ? customForm.getName() : StringUtils.EMPTY;
        new EasyExcelExporter()
                .exportMultiSheetTplWithSharedHandler(response,
                        moduleFormService.getCustomImportHeadsNoRef(customFormId, orgId),
                        Translator.getWithArgs("custom_form_data.import_tpl.name", formName),
                        Translator.get("sheet.data"), Translator.get("sheet.comment"),
                        new CustomTemplateWriteHandler(moduleFormService.getAllCustomImportFields(customFormId, orgId)),
                        new CustomHeadColWidthStyleStrategy());
    }

    /**
     * 导入预检查
     *
     * @param file   导入文件
     * @param orgId  组织ID
     * @param userId 用户ID
     * @return 导入检查信息
     */
    public ImportResponse importPreCheck(MultipartFile file, CustomerFormImportRequest request, String orgId,
            String userId) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        checkImportPermission(request, userId, orgId);
        return checkImportExcel(file, request, orgId);
    }

    /**
     * 导入权限校验: 仅表单成员可导入, 新建导入需要创建权限
     */
    private void checkImportPermission(CustomerFormImportRequest request, String userId, String orgId) {
        CustomFormRoleKey dataScope = getManageDataScope(request.getCustomFormId(), userId, orgId);
        if (Strings.CI.equals(request.getImportType(), ImportType.ADD.name())) {
            checkCreatePermission(dataScope);
        }
    }

    /**
     * 自定义表单数据导入
     *
     * @param file   导入文件
     * @param orgId  组织ID
     * @param userId 用户ID
     * @return 导入结果
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, CustomerFormImportRequest request, String orgId,
            String userId) {
        // 导入权限: 仅表单成员可导入, 新建导入需要创建权限
        CustomFormRoleKey importDataScope = getManageDataScope(request.getCustomFormId(), userId, orgId);
        if (Strings.CI.equals(request.getImportType(), ImportType.ADD.name())) {
            checkCreatePermission(importDataScope);
        }
        try {
            CustomFormDataFieldService.setFormKey(request.getCustomFormId());
            List<BaseField> fields = moduleFormService.getAllFields(request.getCustomFormId(), orgId);
            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();
            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();
            CustomImportAfterDoConsumer<CustomFormData, BaseResourceSubField> afterDo = (dataList, fieldList,
                    fieldBlobList) -> {
                var logs = new ArrayList<LogDTO>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                    case ADD -> {
                        String initialApprovalStatus = approvalFlowService.getInitialApprovalStatus(
                                request.getCustomFormId(), orgId);
                        // 自定义表单的流水号是用户自己加的字段(不是系统字段)
                        Optional<BaseField> serialOptional = fields.stream().filter(BaseField::isSerialNumber)
                                .findAny();
                        List<BaseField> formulaFields = serialOptional
                                .map(serial -> serialNumberFormulaService.serialNumberFormulaFields(fields, serial))
                                .orElseGet(List::of);
                        dataList.forEach(data -> {
                            data.setCustomFormId(request.getCustomFormId());
                            data.setOrganizationId(orgId);
                            data.setApprovalStatus(initialApprovalStatus);
                            if (StringUtils.isBlank(data.getOwner())) {
                                data.setOwner(userId);
                            }
                            serialOptional.ifPresent(serialField -> {
                                String serialNo = serialNumberValue(fieldList, data.getId(), serialField);
                                if (serialNo != null) {
                                    serialNumberFormulaService.fillSerialNumberFormulas(data, serialField,
                                            formulaFields,
                                            fieldList, serialNo);
                                }
                            });
                            logs.add(new LogDTO(orgId, data.getId(), userId, LogType.ADD, LogModule.CUSTOM_FORM_DATA,
                                    data.getName()));
                        });
                        customFormDataMapper.batchInsert(dataList);
                        customFormDataFieldMapper.batchInsert(fieldList.stream()
                                .map(field -> BeanUtils.copyBean(new CustomFormDataField(), field)).toList());
                        customFormDataFieldBlobMapper.batchInsert(fieldBlobList.stream()
                                .map(field -> BeanUtils.copyBean(new CustomFormDataFieldBlob(), field)).toList());
                        logService.batchAdd(logs);
                    }
                    case UPDATE -> {
                        List<String> ids = dataList.stream().map(CustomFormData::getId).toList();
                        if (CollectionUtils.isEmpty(ids)) {
                            break;
                        }
                        //原数据
                        List<CustomFormData> originList = customFormDataMapper.selectByIds(ids);
                        if (CollectionUtils.isEmpty(originList)) {
                            break;
                        }
                        // 只更新有写权限的记录, 无权限的直接跳过
                        Set<String> permittedIds = originList.stream()
                                .filter(origin -> hasWritePermission(importDataScope, origin.getOwner(), userId))
                                .map(CustomFormData::getId)
                                .collect(Collectors.toSet());
                        if (CollectionUtils.isEmpty(permittedIds)) {
                            break;
                        }
                        List<String> permittedIdList = new ArrayList<>(permittedIds);
                        List<CustomFormData> updateDataList = dataList.stream()
                                .filter(data -> permittedIds.contains(data.getId())).toList();
                        List<BaseResourceSubField> updateFieldList = fieldList.stream()
                                .filter(field -> permittedIds.contains(field.getResourceId())).toList();
                        List<BaseResourceSubField> updateFieldBlobList = fieldBlobList.stream()
                                .filter(field -> permittedIds.contains(field.getResourceId())).toList();
                        Map<String, CustomFormData> originMaps = originList.stream()
                                .filter(origin -> permittedIds.contains(origin.getId()))
                                .collect(Collectors.toMap(CustomFormData::getId, Function.identity()));
                        Map<String, List<BaseModuleFieldValue>> originFieldValueMap = customFormDataFieldService
                                .getResourceFieldMap(permittedIdList, true);

                        List<CustomFormDataField> insertField = new ArrayList<>();
                        List<CustomFormDataFieldBlob> insertFieldBlob = new ArrayList<>();
                        SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                        ExtCustomFormDataMapper batchMapper = sqlSession.getMapper(ExtCustomFormDataMapper.class);
                        CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);
                        //更新
                        if (CollectionUtils.isNotEmpty(updateDataList)) {
                            updateDataList.forEach(data -> {
                                data.setCustomFormId(request.getCustomFormId());
                                data.setOrganizationId(orgId);
                                if (StringUtils.isBlank(data.getOwner())) {
                                    data.setOwner(userId);
                                }
                                batchMapper.updateData(data);
                            });
                        }

                        if (CollectionUtils.isNotEmpty(updateFieldList)) {
                            List<CustomFormDataField> formFieldList = customFormDataFieldMapper
                                    .selectByIds(updateFieldList.stream().map(BaseResourceSubField::getId).toList());
                            Map<String, CustomFormDataField> fieldMap = formFieldList.stream()
                                    .collect(Collectors.toMap(CustomFormDataField::getId, Function.identity()));
                            updateFieldList.forEach(field -> {
                                if (fieldMap.containsKey(field.getId())) {
                                    commonMapper.updateCustomerField("custom_form_data_field", field);
                                } else {
                                    insertField.add(BeanUtils.copyBean(new CustomFormDataField(), field));
                                }
                            });
                        }

                        if (CollectionUtils.isNotEmpty(updateFieldBlobList)) {
                            List<CustomFormDataFieldBlob> blobList = customFormDataFieldBlobMapper
                                    .selectByIds(
                                            updateFieldBlobList.stream().map(BaseResourceSubField::getId).toList());
                            Map<String, CustomFormDataFieldBlob> blobMap = blobList.stream()
                                    .collect(Collectors.toMap(CustomFormDataFieldBlob::getId, Function.identity()));
                            updateFieldBlobList.forEach(fieldBlob -> {
                                if (blobMap.containsKey(fieldBlob.getId())) {
                                    commonMapper.updateCustomerField("custom_form_data_field_blob", fieldBlob);
                                } else {
                                    insertFieldBlob.add(BeanUtils.copyBean(new CustomFormDataFieldBlob(), fieldBlob));
                                }
                            });
                        }

                        sqlSession.flushStatements();
                        SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                        if (CollectionUtils.isNotEmpty(insertField)) {
                            customFormDataFieldMapper.batchInsert(insertField);
                        }
                        if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                            customFormDataFieldBlobMapper.batchInsert(insertFieldBlob);
                        }

                        SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                        currentSession.clearCache();

                        Map<String, CustomFormData> modifiedMaps = customFormDataMapper.selectByIds(permittedIdList)
                                .stream()
                                .collect(Collectors.toMap(CustomFormData::getId, Function.identity()));
                        Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = customFormDataFieldService
                                .getResourceFieldMap(permittedIdList, true);

                        //日志
                        permittedIdList.forEach(id -> {
                            CustomFormData originDate = originMaps.get(id);
                            CustomFormData modifiedDate = modifiedMaps.get(id);
                            baseService.handleUpdateLog(originDate, modifiedDate, originFieldValueMap.get(id),
                                    modifiedFieldValueMap.get(id), id, modifiedDate.getName());
                            LogContextInfo contextInfo = OperationLogContext.getContext();
                            if (contextInfo != null) {
                                LogDTO logDTO = new LogDTO(orgId, id, userId, LogType.UPDATE,
                                        LogModule.CUSTOM_FORM_DATA,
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
            CustomFieldImportEventListener<CustomFormData> eventListener = new CustomFieldImportEventListener<>(fields,
                    CustomFormData.class, orgId, userId,
                    "custom_form_data_field", "custom_form_data_field_blob", afterDo, 2000,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(),
                    request.getImportType(), request.getCustomFormId());
            FastExcelFactory.read(file.getInputStream(), eventListener)
                    .headRowNumber(headRowNumber).ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("custom form data import error: {}", e.getMessage());
            throw new GenericException("导入异常，请检查文件数据！" + e);
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
    }

    /**
     * 检查导入文件
     *
     * @param file  文件
     * @param orgId 组织ID
     * @return 检查结果
     */
    private ImportResponse checkImportExcel(MultipartFile file, CustomerFormImportRequest request, String orgId) {
        try {
            CustomFormDataFieldService.setFormKey(request.getCustomFormId());
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(request.getCustomFormId(), orgId);
            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();
            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();

            CustomFieldCheckEventListener eventListener = new CustomFieldCheckEventListener(fields, "custom_form_data",
                    "custom_form_data_field", orgId,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(),
                    request.getImportType());
            FastExcelFactory.read(file.getInputStream(), eventListener)
                    .headRowNumber(headRowNumber).ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("custom form data import pre-check error: {}", e.getMessage());
            throw new GenericException(e.getMessage());
        } finally {
            CustomFormDataFieldService.clearFormKey();
        }
    }

    /**
     * 过滤掉引用字段（显示字段），这些字段不需要参与日志对比
     */
    private List<BaseModuleFieldValue> filterRefFields(List<BaseModuleFieldValue> fields) {
        if (CollectionUtils.isEmpty(fields)) {
            return fields;
        }
        return fields.stream()
                .filter(f -> !f.getFieldId().contains(BaseResourceFieldService.REF_UNDERLINE))
                .toList();
    }

    /**
     * 获取已经生成的流水号值
     */
    private String serialNumberValue(List<BaseResourceSubField> dataFields, String dataId, BaseField serialField) {
        return dataFields.stream()
                .filter(field -> Strings.CS.equals(dataId, field.getResourceId())
                        && Strings.CS.equals(serialField.idOrBusinessKey(), field.getFieldId()))
                .map(BaseResourceSubField::getFieldValue)
                .filter(Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse(null);
    }
}
