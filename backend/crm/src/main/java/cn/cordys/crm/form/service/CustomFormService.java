package cn.cordys.crm.form.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.form.domain.CustomFormAdmin;
import cn.cordys.crm.form.domain.CustomFormRole;
import cn.cordys.crm.form.domain.CustomFormRoleKey;
import cn.cordys.crm.form.domain.CustomFormRoleUser;
import cn.cordys.crm.form.dto.request.CustomFormAddRequest;
import cn.cordys.crm.form.dto.request.CustomFormAdminBatchRequest;
import cn.cordys.crm.form.dto.request.CustomFormUpdateRequest;
import cn.cordys.crm.form.dto.response.CustomFormGetResponse;
import cn.cordys.crm.form.dto.response.CustomFormListResponse;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.form.mapper.ExtCustomFormMapper;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.domain.ModuleFormBlob;
import cn.cordys.crm.system.dto.form.FormProp;
import cn.cordys.crm.system.dto.request.ModuleFormSaveRequest;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.dto.response.ModuleFormConfigLogDTO;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.service.MessageNotificationService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class CustomFormService {

    @Resource
    private BaseMapper<CustomForm> customFormMapper;
    @Resource
    private ExtCustomFormMapper extCustomFormMapper;
    @Resource
    private BaseMapper<CustomFormAdmin> customFormAdminMapper;
    @Resource
    private BaseMapper<CustomFormRole> customFormRoleMapper;
    @Resource
    private BaseMapper<CustomFormRoleUser> customFormRoleUserMapper;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;
    @Resource
    private BaseMapper<ModuleFormBlob> moduleFormBlobMapper;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ExtCustomFormDataMapper extCustomFormDataMapper;
    @Resource
    private ExtUserMapper extUserMapper;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private MessageNotificationService messageNotificationService;

    @Value("classpath:form/form.json")
    private org.springframework.core.io.Resource formResource;

    public List<OptionDTO> getOptions(String userId, String orgId) {
        return list(userId, orgId).stream()
                .filter(form -> BooleanUtils.isTrue(form.getEnable()))
                .map(form -> new OptionDTO(form.getId(), form.getName()))
                .toList();
    }

    public List<OptionDTO> getAllOptions(String orgId) {
        CustomForm criteria = new CustomForm();
        criteria.setOrganizationId(orgId);
        List<CustomForm> customForms = customFormMapper.select(criteria);
        return customForms.stream()
                .map(form -> new OptionDTO(form.getId(), form.getName()))
                .toList();
    }

    public List<CustomFormListResponse> list(String userId, String orgId) {
        if (StringUtils.isBlank(userId) || StringUtils.isBlank(orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        LambdaQueryWrapper<CustomForm> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomForm::getOrganizationId, orgId);
        List<CustomForm> customForms;
        Set<String> adminFormIds;
        Set<String> hasCreatePermissionFormIds;
        if (Strings.CS.equals(InternalUser.ADMIN.getValue(), userId)) {
            customForms = customFormMapper.selectListByLambda(wrapper);
            adminFormIds = customForms.stream().map(CustomForm::getId).collect(Collectors.toSet());
            hasCreatePermissionFormIds = adminFormIds;
        } else {
            adminFormIds = getAdminFormIds(userId);
            List<CustomFormRole> formRoles = getFormRoles(userId);
            // formRoles 按 customFormId 分组，后续可以展示角色信息
            Map<String, List<CustomFormRole>> roleMap = formRoles.stream()
                    .collect(Collectors.groupingBy(CustomFormRole::getCustomFormId));
            Set<String> memberFormIds = roleMap.keySet();

            if (adminFormIds.isEmpty() && memberFormIds.isEmpty()) {
                return Collections.emptyList();
            }

            Set<String> accessibleFormIds = new HashSet<>();
            accessibleFormIds.addAll(adminFormIds);
            accessibleFormIds.addAll(memberFormIds);

            wrapper.in(CustomForm::getId, accessibleFormIds.stream().toList());
            customForms = customFormMapper.selectListByLambda(wrapper);

            hasCreatePermissionFormIds = getCreatePermissionFormIds(customForms, roleMap);
            hasCreatePermissionFormIds.addAll(adminFormIds);

            // 非管理员只能看到启用的表单
            customForms = customForms.stream()
                    .filter(form -> adminFormIds.contains(form.getId()) || BooleanUtils.isTrue(form.getEnable()))
                    .toList();
        }
        Set<String> finalHasCreatePermissionFormIds = hasCreatePermissionFormIds;
        return customForms.stream()
                .map(form -> {
                    CustomFormListResponse resp = new CustomFormListResponse();
                    resp.setId(form.getId());
                    resp.setName(form.getName());
                    resp.setEnable(form.getEnable());
                    resp.setOrganizationId(form.getOrganizationId());
                    // 标记是否是管理员
                    resp.setIsAdmin(adminFormIds.contains(form.getId()));
                    resp.setHasCreateDataPermission(finalHasCreatePermissionFormIds.contains(form.getId()));
                    return resp;
                }).toList();
    }

    private Set<String> getCreatePermissionFormIds(List<CustomForm> customForms,
            Map<String, List<CustomFormRole>> roleMap) {
        Set<String> hasCreatePermissionFormIds = new HashSet<>();
        for (CustomForm form : customForms) {
            // 如果角色中有 CustomFormRoleKey 中的 MANAGE_ALL 或者 MANAGE_OWN，则有创建权限
            List<CustomFormRole> roles = roleMap.get(form.getId());
            boolean hasCreatePermission = roles != null && roles.stream()
                    .anyMatch(role -> CustomFormRoleKey.MANAGE_ALL.getKey().equals(role.getInternalKey())
                            || CustomFormRoleKey.MANAGE_OWN.getKey().equals(role.getInternalKey()));
            if (hasCreatePermission) {
                hasCreatePermissionFormIds.add(form.getId());
            }
        }
        return hasCreatePermissionFormIds;
    }

    public CustomFormGetResponse get(String id, String userId, String orgId) {
        return get(id, userId, orgId, null);
    }

    public CustomFormGetResponse get(String id, String userId, String orgId, String resourceId) {
        boolean relatedView = false;
        if (!resourcePermissionService.hasApprovalCommentMentionFormPermission(id, userId, orgId)) {
            try {
                resourcePermissionService.checkPermission(PermissionConstants.CUSTOM_FORM_READ);
                checkFormAccess(id, userId, orgId);
            } catch (GenericException e) {
                if (e.getErrorCode() != CrmHttpResultCode.FORBIDDEN || StringUtils.isBlank(resourceId)
                        || !relatedResourcePermissionService.hasRelatedReadPermission(id, resourceId, userId, orgId)) {
                    throw e;
                }
                checkRelatedReadForm(id, orgId);
                relatedView = true;
            }
        }

        CustomForm form = customFormMapper.selectByPrimaryKey(id);
        ModuleForm moduleForm = moduleFormMapper.selectByPrimaryKey(id);
        if (form == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }

        CustomFormGetResponse resp = BeanUtils.copyBean(new CustomFormGetResponse(), form);
        resp.setCreator(getUserOption(form.getCreateUser()));

        if (moduleForm != null) {
            ModuleFormConfigDTO businessFormConfig = moduleFormService.getBusinessFormConfig(moduleForm.getFormKey(),
                    orgId);
            resp.setFields(businessFormConfig.getFields());
            resp.setFormProp(businessFormConfig.getFormProp());
        }

        resp.setIsAdmin(!relatedView && isFormAdminUser(form.getId(), userId, orgId));
        return resp;
    }

    public void checkRelatedReadForm(String formId, String orgId) {
        CustomForm form = customFormMapper.selectByPrimaryKey(formId);
        if (form == null || !Strings.CS.equals(form.getOrganizationId(), orgId)) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        if (BooleanUtils.isFalse(form.getEnable())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    private OptionDTO getUserOption(String userId) {
        if (StringUtils.isBlank(userId)) {
            return null;
        }
        return extUserMapper.selectUserOptionByIds(List.of(userId)).stream()
                .findFirst()
                .orElseGet(() -> new OptionDTO(userId, null));
    }

    public List<OptionDTO> getAdmins(String formId, String userId, String orgId) {
        checkFormAccess(formId, userId, orgId);
        return getAdminOptions(formId);
    }

    private List<OptionDTO> getAdminOptions(String formId) {
        LambdaQueryWrapper<CustomFormAdmin> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomFormAdmin::getCustomFormId, formId);
        List<CustomFormAdmin> admins = customFormAdminMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isEmpty(admins)) {
            return Collections.emptyList();
        }

        List<String> userIds = admins.stream()
                .map(CustomFormAdmin::getUserId)
                .distinct()
                .toList();
        Map<String, String> userNameMap = new HashMap<>(userIds.size());
        extUserMapper.selectUserOptionByIds(userIds)
                .forEach(option -> userNameMap.putIfAbsent(option.getIdAsString(), option.getName()));
        return userIds.stream()
                .map(uid -> new OptionDTO(uid, userNameMap.get(uid)))
                .toList();
    }

    @OperationLog(module = LogModule.CUSTOM_FORM, type = LogType.ADD, resourceName = "{#request.name}")
    public CustomForm create(CustomFormAddRequest request, String userId, String orgId) {
        String formId = IDGenerator.nextStr();

        // 保存 custom_form
        CustomForm form = new CustomForm();
        form.setId(formId);
        form.setName(request.getName());
        form.setEnable(!BooleanUtils.isFalse(request.getEnable()));
        form.setOrganizationId(orgId);
        form.setCreateTime(System.currentTimeMillis());
        form.setUpdateTime(System.currentTimeMillis());
        form.setCreateUser(userId);
        form.setUpdateUser(userId);

        checkAddExist(form);
        customFormMapper.insert(form);

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(formId)
                        .modifiedValue(form)
                        .build());

        // 保存 sys_module_form 使用相同的 ID, formKey 也使用 formId
        ModuleForm moduleForm = new ModuleForm();
        moduleForm.setId(formId);
        moduleForm.setFormKey(formId);
        moduleForm.setOrganizationId(orgId);
        moduleForm.setCreateTime(System.currentTimeMillis());
        moduleForm.setUpdateTime(System.currentTimeMillis());
        moduleForm.setCreateUser(userId);
        moduleForm.setUpdateUser(userId);
        moduleFormMapper.insert(moduleForm);

        // 保存表单配置
        ModuleFormBlob formBlob = new ModuleFormBlob();
        formBlob.setId(formId);
        FormProp formProp = getFormPropForCreate(request.getFormProp());
        // 自定义表单创建也走统一校验，确保其配置结构与标准表单保存接口保持一致。
        moduleFormService.validateAndResolveDetailTabs(formId, orgId, formProp);
        formBlob.setProp(JSON.toJSONString(formProp));
        moduleFormBlobMapper.insert(formBlob);

        // 校验字段
        moduleFormService.preCheckForFieldSave(formId, request.getFields(), orgId);

        // 保存字段
        moduleFormService.saveFields(request.getFields(), form.getId(), userId);

        // 创建内置角色
        createBuiltinRoles(formId, userId);

        // 将当前用户设置为管理员
        createFormAdmin(userId, formId);

        // 初始化消息通知: 新建/编辑/删除/审批(直接 new Service 的历史单测不会注入该依赖, 保留空值分支)
        if (messageNotificationService != null) {
            messageNotificationService.initCustomFormMessage(form, userId, orgId);
        }

        return form;
    }

    private void createFormAdmin(String userId, String formId) {
        CustomFormAdmin admin = new CustomFormAdmin();
        admin.setId(IDGenerator.nextStr());
        admin.setCustomFormId(formId);
        admin.setUserId(userId);
        customFormAdminMapper.insert(admin);
    }

    private FormProp getFormPropForCreate(FormProp createFormProp) {
        if (createFormProp == null) {
            try {
                return JSON.parseObject(formResource.getInputStream(), FormProp.class);
            } catch (IOException e) {
                log.error(e.getMessage(), e);
                return new FormProp();
            }
        }
        return createFormProp;
    }

    @OperationLog(module = LogModule.CUSTOM_FORM, type = LogType.UPDATE, resourceId = "{#request.id}")
    public void update(CustomFormUpdateRequest request, String userId, String orgId) {
        checkFormAdmin(request.getId(), userId, orgId);
        CustomForm originForm = customFormMapper.selectByPrimaryKey(request.getId());
        ModuleForm originModuleForm = moduleFormMapper.selectByPrimaryKey(request.getId());
        if (originForm == null || originModuleForm == null) {
            throw new GenericException(Translator.get("custom.form.not.exist"));
        }

        CustomForm updateForm = new CustomForm();
        updateForm.setId(request.getId());
        updateForm.setName(request.getName());
        updateForm.setEnable(request.getEnable());

        checkUpdateExist(updateForm);
        customFormMapper.update(updateForm);

        ModuleFormSaveRequest moduleFormRequest = new ModuleFormSaveRequest();
        moduleFormRequest.setFormKey(originModuleForm.getFormKey());
        moduleFormRequest.setFormProp(request.getFormProp());
        moduleFormRequest.setFields(request.getFields());

        // 获取表单日志信息
        LogContextInfo formChangeLogContext = moduleFormService
                .getModuleFormChangeLogContext(originModuleForm.getFormKey(), orgId, moduleFormRequest);
        formChangeLogContext.setResourceName(request.getName());
        // 追加自定义表单名称
        if (formChangeLogContext.getOriginalValue() instanceof ModuleFormConfigLogDTO originalLog) {
            originalLog.setName(originForm.getName());
        }
        if (formChangeLogContext.getModifiedValue() instanceof ModuleFormConfigLogDTO modifiedLog) {
            modifiedLog.setName(request.getName());
        }

        // 保存表单配置
        moduleFormCacheService.saveWithoutLog(moduleFormRequest, userId, orgId);

        // 设置日志上下文
        OperationLogContext.setContext(formChangeLogContext);
    }

    @OperationLog(module = LogModule.CUSTOM_FORM, type = LogType.UPDATE, resourceId = "{#id}")
    public void updateEnable(String id, String userId, String orgId, boolean enable) {
        checkFormAdmin(id, userId, orgId);

        CustomForm form = customFormMapper.selectByPrimaryKey(id);
        if (form == null) {
            throw new GenericException(Translator.get("custom.form.not.exist"));
        }

        CustomForm updateForm = new CustomForm();
        updateForm.setId(id);
        updateForm.setEnable(enable);
        customFormMapper.update(updateForm);
        updateForm.setName(form.getName());

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(form.getName())
                        .originalValue(form)
                        .modifiedValue(updateForm)
                        .build());
    }

    @OperationLog(module = LogModule.CUSTOM_FORM, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        checkFormAdmin(id, userId, orgId);
        CustomForm form = customFormMapper.selectByPrimaryKey(id);
        if (form == null) {
            throw new GenericException(Translator.get("custom.form.not.exist"));
        }

        // 设置操作对象
        OperationLogContext.setResourceName(form.getName());

        // 删除表单管理员
        deleteCustomFormAdminByFormId(id);

        // 删除表单角色和成员
        deleteCustomFormRoleAndUser(id);

        // 级联删除该表单类型下的审批流（含审批中实例与待办的清理）。
        // 需在删除表单数据之前执行，否则清理审批状态时会查不到对应的表单数据。
        approvalFlowService.deleteByFormType(id, orgId);

        // 删除表单数据（多表联删，一次扫描）
        extCustomFormDataMapper.deleteFormDataByCustomFormId(id);

        // 业务表单与 Schema 同事务清理，同时驱逐组织内两层表单缓存。
        moduleFormCacheService.delete(id, orgId);

        // 删除表单
        customFormMapper.deleteByIds(List.of(id));

        // 删除该表单对应的全部消息通知(任务及配置)
        if (messageNotificationService != null) {
            messageNotificationService.deleteCustomFormMessage(id);
        }
    }

    private void deleteCustomFormRoleAndUser(String formId) {
        LambdaQueryWrapper<CustomFormRole> roleWrapper = new LambdaQueryWrapper<>();
        roleWrapper.eq(CustomFormRole::getCustomFormId, formId);
        List<CustomFormRole> roles = customFormRoleMapper.selectListByLambda(roleWrapper);
        if (CollectionUtils.isNotEmpty(roles)) {
            List<String> roleIds = roles.stream().map(CustomFormRole::getId).toList();
            LambdaQueryWrapper<CustomFormRoleUser> roleUserWrapper = new LambdaQueryWrapper<>();
            roleUserWrapper.in(CustomFormRoleUser::getRoleId, roleIds);
            customFormRoleUserMapper.deleteByLambda(roleUserWrapper);
            customFormRoleMapper.deleteByLambda(roleWrapper);
        }
    }

    private void deleteCustomFormAdminByFormId(String formId) {
        LambdaQueryWrapper<CustomFormAdmin> adminWrapper = new LambdaQueryWrapper<>();
        adminWrapper.eq(CustomFormAdmin::getCustomFormId, formId);
        customFormAdminMapper.deleteByLambda(adminWrapper);
    }

    @OperationLog(module = LogModule.CUSTOM_FORM, type = LogType.UPDATE, resourceId = "{#request.customFormId}")
    public void setAdmins(CustomFormAdminBatchRequest request, String userId, String orgId) {
        checkFormAdmin(request.getCustomFormId(), userId, orgId);

        List<String> originUserIds = getAdminOptions(request.getCustomFormId()).stream().map(OptionDTO::getIdAsString)
                .toList();

        String formId = request.getCustomFormId();
        deleteCustomFormAdminByFormId(formId);
        insertAdmins(formId, request.getUserIds());

        CustomForm customForm = customFormMapper.selectByPrimaryKey(formId);
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(customForm.getName())
                        .originalValue(Map.of("adminUserIds", originUserIds))
                        .modifiedValue(Map.of("adminUserIds", request.getUserIds()))
                        .build());
    }

    private void insertAdmins(String formId, List<String> userIds) {
        List<CustomFormAdmin> toInsert = userIds.stream()
                .distinct()
                .map(uid -> {
                    CustomFormAdmin admin = new CustomFormAdmin();
                    admin.setId(IDGenerator.nextStr());
                    admin.setCustomFormId(formId);
                    admin.setUserId(uid);
                    return admin;
                }).toList();

        if (CollectionUtils.isNotEmpty(toInsert)) {
            customFormAdminMapper.batchInsert(toInsert);
        }
    }

    private void checkFormAccess(String formId, String userId, String orgId) {
        checkCurrentOrganization(formId, orgId);
        if (InternalUser.ADMIN.getValue().equals(userId)) {
            return;
        }

        CustomFormAdmin example = new CustomFormAdmin();
        example.setCustomFormId(formId);
        example.setUserId(userId);
        Long adminCount = customFormAdminMapper.countByExample(example);
        if (adminCount > 0) {
            return;
        }

        LambdaQueryWrapper<CustomFormRoleUser> ruWrapper = new LambdaQueryWrapper<>();
        ruWrapper.eq(CustomFormRoleUser::getUserId, userId);
        List<CustomFormRoleUser> roleUsers = customFormRoleUserMapper.selectListByLambda(ruWrapper);
        if (CollectionUtils.isNotEmpty(roleUsers)) {
            List<String> roleIds = roleUsers.stream().map(CustomFormRoleUser::getRoleId).distinct().toList();
            LambdaQueryWrapper<CustomFormRole> roleWrapper = new LambdaQueryWrapper<>();
            roleWrapper.eq(CustomFormRole::getCustomFormId, formId)
                    .in(CustomFormRole::getId, roleIds);
            List<CustomFormRole> roles = customFormRoleMapper.selectListByLambda(roleWrapper);
            if (CollectionUtils.isNotEmpty(roles)) {
                return;
            }
        }

        throw new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    void checkFormAdmin(String formId, String userId, String orgId) {
        if (!isFormAdminUser(formId, userId, orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    public Boolean isFormAdminUser(String formId, String userId, String orgId) {
        checkCurrentOrganization(formId, orgId);
        if (InternalUser.ADMIN.getValue().equals(userId)) {
            return true;
        }
        CustomFormAdmin example = new CustomFormAdmin();
        example.setCustomFormId(formId);
        example.setUserId(userId);
        return customFormAdminMapper.countByExample(example) > 0;
    }

    private void checkCurrentOrganization(String formId, String orgId) {
        CustomForm form = customFormMapper.selectByPrimaryKey(formId);
        if (form == null || !Strings.CS.equals(form.getOrganizationId(), orgId)) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
    }

    Set<String> getAdminFormIds(String userId) {
        LambdaQueryWrapper<CustomFormAdmin> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CustomFormAdmin::getUserId, userId);
        List<CustomFormAdmin> admins = customFormAdminMapper.selectListByLambda(wrapper);
        return admins.stream().map(CustomFormAdmin::getCustomFormId).collect(Collectors.toSet());
    }

    private List<CustomFormRole> getFormRoles(String userId) {
        LambdaQueryWrapper<CustomFormRoleUser> ruWrapper = new LambdaQueryWrapper<>();
        ruWrapper.eq(CustomFormRoleUser::getUserId, userId);
        List<CustomFormRoleUser> roleUsers = customFormRoleUserMapper.selectListByLambda(ruWrapper);
        if (CollectionUtils.isNotEmpty(roleUsers)) {
            List<String> roleIds = roleUsers.stream().map(CustomFormRoleUser::getRoleId).distinct().toList();
            LambdaQueryWrapper<CustomFormRole> roleWrapper = new LambdaQueryWrapper<>();
            roleWrapper.in(CustomFormRole::getId, roleIds);
            List<CustomFormRole> roles = customFormRoleMapper.selectListByLambda(roleWrapper);
            return roles;
        }
        return List.of();
    }

    private void checkAddExist(CustomForm customForm) {
        if (extCustomFormMapper.checkAddExist(customForm)) {
            throw new GenericException(Translator.get("custom.form.name.duplicate"));
        }
    }

    private void checkUpdateExist(CustomForm customForm) {
        if (StringUtils.isNotBlank(customForm.getName()) && extCustomFormMapper.checkUpdateExist(customForm)) {
            throw new GenericException(Translator.get("custom.form.name.duplicate"));
        }
    }

    private void createBuiltinRoles(String formId, String userId) {
        long now = System.currentTimeMillis();
        List<CustomFormRole> roles = Arrays.stream(CustomFormRoleKey.values())
                .map(key -> {
                    CustomFormRole role = new CustomFormRole();
                    role.setId(IDGenerator.nextStr());
                    role.setName(key.getName());
                    role.setCustomFormId(formId);
                    role.setInternalKey(key.getKey());
                    role.setCreateTime(now);
                    role.setUpdateTime(now);
                    role.setCreateUser(userId);
                    role.setUpdateUser(userId);
                    return role;
                }).toList();
        customFormRoleMapper.batchInsert(roles);
    }
}
