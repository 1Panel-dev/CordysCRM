package cn.cordys.crm.contract.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticRequest;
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
import cn.cordys.crm.contract.constants.BusinessTitleConstants;
import cn.cordys.crm.contract.domain.BusinessTitle;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.domain.ContractInvoice;
import cn.cordys.crm.contract.domain.ContractInvoiceField;
import cn.cordys.crm.contract.domain.ContractInvoiceFieldBlob;
import cn.cordys.crm.contract.domain.ContractInvoiceSnapshot;
import cn.cordys.crm.contract.dto.request.ContractInvoiceAddRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoicePageRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoiceUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractInvoiceGetResponse;
import cn.cordys.crm.contract.dto.response.ContractInvoiceListResponse;
import cn.cordys.crm.contract.mapper.ExtContractInvoiceMapper;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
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
import cn.idev.excel.enums.CellExtraTypeEnum;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class ContractInvoiceService implements ApprovalResourceHandler {

    @Resource
    private ContractInvoiceFieldService invoiceFieldService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private BaseMapper<ContractInvoice> invoiceMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private BaseMapper<ContractInvoiceSnapshot> snapshotBaseMapper;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Resource
    private ExtContractInvoiceMapper extContractInvoiceMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseMapper<ContractInvoice> contractInvoiceMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private BaseMapper<Contract> contractMapper;
    @Resource
    private LogService logService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private BusinessTitleService businessTitleService;
    @Resource
    private DictService dictService;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;
    @Resource
    private BaseMapper<ContractInvoiceField> invoiceFieldMapper;
    @Resource
    private BaseMapper<ContractInvoiceFieldBlob> invoiceFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;

    /**
     * 合同列表
     */
    public PagerWithOption<List<ContractInvoiceListResponse>> list(ContractInvoicePageRequest request, String userId,
            String orgId, DeptDataPermissionDTO deptDataPermission) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ContractInvoiceListResponse> list = extContractInvoiceMapper.list(request, orgId, userId,
                deptDataPermission);
        List<ContractInvoiceListResponse> results = buildList(list, orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(list, results, orgId);

        return PageUtils.setPageInfoWithOption(page, results, optionMap);
    }

    public ListStatisticResponse searchStatistic(ListStatisticRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        return listStatisticService.aggregate(FormKey.INVOICE, request, userId, orgId,
                deptDataPermission, extContractInvoiceMapper, new ListStatisticResponse());
    }

    private Map<String, List<OptionDTO>> buildOptionMap(List<ContractInvoiceListResponse> list,
            List<ContractInvoiceListResponse> buildList, String orgId) {
        ModuleFormConfigDTO formConfig = getFormConfig(orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                ContractInvoiceListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig, moduleFieldValues);
        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                ContractInvoiceListResponse::getOwner, ContractInvoiceListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.INVOICE_OWNER.getBusinessKey(), ownerFieldOption);
        // 补充工商抬头选项
        List<OptionDTO> businessTitleFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                ContractInvoiceListResponse::getBusinessTitleId, ContractInvoiceListResponse::getBusinessTitleName);
        optionMap.put(BusinessModuleField.INVOICE_BUSINESS_TITLE_ID.getBusinessKey(), businessTitleFieldOption);
        return optionMap;
    }

    /**
     * 新建合同
     */
    @OperationLog(module = LogModule.CONTRACT_INVOICE, type = LogType.ADD)
    @HitApproval(formKey = FormKey.INVOICE, executeType = ExecuteTimingEnum.CREATE, resourceId = "#{request.id}", operatorId = "{#operatorId}")
    public ContractInvoice add(ContractInvoiceAddRequest request, String operatorId, String orgId) {
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields();
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("invoice.form.config.required"));
        }

        Contract contract = contractMapper.selectByPrimaryKey(request.getContractId());
        BigDecimal contractInvoiceValidAmount = extContractInvoiceMapper
                .calculateContractInvoiceValidAmount(request.getContractId(), operatorId, orgId, null);
        if (request.getAmount() != null && contract != null
                && request.getAmount().compareTo(contract.getAmount().subtract(contractInvoiceValidAmount)) > 0) {
            // 校验发票金额
            throw new GenericException(Translator.get("invoice.amount.exceed"));
        }

        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        ContractInvoice invoice = BeanUtils.copyBean(new ContractInvoice(), request);
        String id = IDGenerator.nextStr();
        invoice.setId(id);
        invoice.setOrganizationId(orgId);
        invoice.setCreateTime(System.currentTimeMillis());
        invoice.setCreateUser(operatorId);
        invoice.setUpdateTime(System.currentTimeMillis());
        invoice.setUpdateUser(operatorId);
        invoice.setApprovalStatus(ApprovalStatus.NONE.name());
        invoice.setApproved(false);

        if (StringUtils.isBlank(request.getOwner())) {
            invoice.setOwner(operatorId);
        }

        //自定义字段
        invoiceFieldService.saveModuleField(invoice, orgId, operatorId, moduleFields, false);
        invoiceMapper.insert(invoice);

        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.INVOICE.getKey(), invoice.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.INVOICE.getKey(), invoice.getId(), orgId);
        baseService.handleAddLogWithSubTable(invoice, moduleFields, Translator.get("products_info"),
                moduleFormConfigDTO);
        OperationLogContext.getContext().setResourceName(invoice.getName());
        OperationLogContext.getContext().setResourceId(invoice.getId());

        // 保存表单配置快照
        List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                moduleFormConfigDTO, invoiceFieldService, invoice.getId());
        ContractInvoiceGetResponse response = get(invoice, resolveFieldValues, moduleFormConfigDTO);
        saveSnapshot(invoice, saveModuleFormConfigDTO, response);

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.INVOICE_ADD, operatorId, orgId, true, true,
                null, null, invoice, moduleFields);

        return invoice;
    }

    /**
     * 保存合同快照
     */
    private void syncBusinessSnapshot(String orgId, ContractInvoiceSnapshot snapshot) {
        richTextImageService.syncBusinessSnapshot(orgId, snapshot.getInvoiceId(), snapshot.getId(),
                snapshot.getInvoiceValue(), snapshot.getInvoiceProp());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<ContractInvoiceSnapshot> query) {
        deleteBusinessSnapshots(query, OrganizationContext.getOrganizationId());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<ContractInvoiceSnapshot> query, String orgId) {
        List<ContractInvoiceSnapshot> snapshots = snapshotBaseMapper.selectListByLambda(query);
        snapshotBaseMapper.deleteByLambda(query);
        snapshots.forEach(snapshot -> richTextImageService.removeBusinessSnapshot(orgId, snapshot.getId()));
    }


    private void saveSnapshot(ContractInvoice invoice, ModuleFormConfigDTO moduleFormConfigDTO,
            ContractInvoiceGetResponse response) {
        ContractInvoiceSnapshot snapshot = new ContractInvoiceSnapshot();
        snapshot.setId(IDGenerator.nextStr());
        snapshot.setInvoiceId(invoice.getId());
        snapshot.setInvoiceProp(JSON.toJSONString(moduleFormConfigDTO));
        snapshot.setInvoiceValue(JSON.toJSONString(response));
        snapshotBaseMapper.insert(snapshot);
        syncBusinessSnapshot(invoice.getOrganizationId(), snapshot);
    }

    /**
     * 编辑合同
     */
    @OperationLog(module = LogModule.CONTRACT_INVOICE, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.INVOICE, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public ContractInvoice update(ContractInvoiceUpdateRequest request, String userId, String orgId) {
        ContractInvoice originContractInvoice = invoiceMapper.selectByPrimaryKey(request.getId());
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields();
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("invoice.form.config.required"));
        }

        String contractId = request.getContractId() == null ? originContractInvoice.getContractId()
                : request.getContractId();
        Contract contract = contractMapper.selectByPrimaryKey(contractId);
        BigDecimal contractInvoiceValidAmount = extContractInvoiceMapper
                .calculateContractInvoiceValidAmount(request.getContractId(), userId, orgId, request.getId());
        if (request.getAmount() != null && contract != null
                && request.getAmount().compareTo(contract.getAmount().subtract(contractInvoiceValidAmount)) > 0) {
            // 校验发票金额
            throw new GenericException(Translator.get("invoice.amount.exceed"));
        }

        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        Optional.of(originContractInvoice).ifPresentOrElse(item -> {
            List<BaseModuleFieldValue> originFields = invoiceFieldService
                    .getModuleFieldValuesByResourceId(request.getId());
            ContractInvoice invoice = BeanUtils.copyBean(new ContractInvoice(), request);
            invoice.setUpdateTime(System.currentTimeMillis());
            invoice.setUpdateUser(userId);
            // 保留不可更改的字段
            invoice.setCreateUser(originContractInvoice.getCreateUser());
            invoice.setCreateTime(originContractInvoice.getCreateTime());
            invoice.setApprovalStatus(originContractInvoice.getApprovalStatus());

            // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
            // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.INVOICE.getKey(), List.of(request.getId()), orgId);
            updateFields(moduleFields, invoice, orgId, userId);
            invoiceMapper.update(invoice);
            // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
            statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
            //删除快照
            LambdaQueryWrapper<ContractInvoiceSnapshot> delWrapper = new LambdaQueryWrapper<>();
            delWrapper.eq(ContractInvoiceSnapshot::getInvoiceId, request.getId());
            List<ContractInvoiceSnapshot> invoiceSnapshots = snapshotBaseMapper.selectListByLambda(delWrapper);
            if (CollectionUtils.isNotEmpty(invoiceSnapshots)) {
                ContractInvoiceSnapshot first = invoiceSnapshots.getFirst();
                if (first != null) {
                    ContractInvoiceGetResponse response = JSON.parseObject(first.getInvoiceValue(),
                            ContractInvoiceGetResponse.class);
                    List<BaseModuleFieldValue> originModuleFields = response.getModuleFields();
                    if (CollectionUtils.isNotEmpty(originModuleFields)) {
                        originFields.addAll(originModuleFields);
                    }
                }
            }
            deleteBusinessSnapshots(delWrapper);
            //保存快照
            List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                    moduleFormConfigDTO, invoiceFieldService, invoice.getId());
            // get 方法需要使用orgId
            invoice.setOrganizationId(orgId);
            ContractInvoiceGetResponse response = get(invoice, resolveFieldValues, moduleFormConfigDTO);
            saveSnapshot(invoice, saveModuleFormConfigDTO, response);

            // 处理日志上下文
            baseService.handleUpdateLogWithSubTable(originContractInvoice, invoice, originFields, moduleFields,
                    request.getId(), invoice.getName(), Translator.get("products_info"), moduleFormConfigDTO);

            // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                    NotificationConstants.Event.INVOICE_UPDATE, userId, orgId, true, false,
                    originContractInvoice, originFields, invoice, moduleFields);
        }, () -> {
            throw new GenericException(Translator.get("invoice.not.exist"));
        });
        return invoiceMapper.selectByPrimaryKey(request.getId());
    }

    /**
     * 更新自定义字段
     */
    private void updateFields(List<BaseModuleFieldValue> moduleFields, ContractInvoice invoice, String orgId,
            String userId) {
        if (moduleFields == null) {
            return;
        }
        invoiceFieldService.deleteByResourceId(invoice.getId());
        invoiceFieldService.saveModuleField(invoice, orgId, userId, moduleFields, true);
    }

    /**
     * 删除合同
     */
    @Override
    @OperationLog(module = LogModule.CONTRACT_INVOICE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        ContractInvoice invoice = invoiceMapper.selectByPrimaryKey(id);
        if (invoice == null) {
            throw new GenericException(Translator.get("invoice.not.exist"));
        }

        // 删除会同时毁掉关联字段的值, 所以「这张发票关联了谁」只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.INVOICE.getKey(), List.of(id), orgId);
        invoiceFieldService.deleteByResourceId(id);
        invoiceMapper.deleteByPrimaryKey(id);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));

        //删除快照
        LambdaQueryWrapper<ContractInvoiceSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractInvoiceSnapshot::getInvoiceId, id);
        deleteBusinessSnapshots(wrapper);
        // 删完再重算, 此时被删的那条已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        // 添加日志上下文
        OperationLogContext.setResourceName(invoice.getName());

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.INVOICE_DELETE, userId, orgId, true, true,
                invoice, null, null, null);
    }

    @HitApproval(formKey = FormKey.INVOICE, executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        CommonBeanFactory.getBean(ContractInvoiceService.class).delete(id, userId, orgId);
    }

    @Override
    public FormKey getFormKey() {
        return FormKey.INVOICE;
    }

    private ContractInvoiceGetResponse get(ContractInvoice contractInvoice,
            List<BaseModuleFieldValue> contractInvoiceFields, ModuleFormConfigDTO contractInvoiceFormConfig) {
        ContractInvoiceGetResponse contractInvoiceGetResponse = BeanUtils.copyBean(new ContractInvoiceGetResponse(),
                contractInvoice);
        contractInvoiceGetResponse = baseService.setCreateUpdateOwnerUserName(contractInvoiceGetResponse);

        // 获取模块字段
        moduleFormService.processBusinessFieldValues(contractInvoiceGetResponse, contractInvoiceFields,
                contractInvoiceFormConfig);
        contractInvoiceFields = invoiceFieldService.setBusinessRefFieldValue(List.of(contractInvoiceGetResponse),
                moduleFormService.getFlattenFormFields(FormKey.INVOICE.getKey(), contractInvoice.getOrganizationId()),
                new HashMap<>(Map.of(contractInvoice.getId(), contractInvoiceFields))).get(contractInvoice.getId());

        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(contractInvoiceFormConfig,
                contractInvoiceFields);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(contractInvoiceGetResponse,
                ContractInvoiceGetResponse::getOwner, ContractInvoiceGetResponse::getOwnerName);
        optionMap.put(BusinessModuleField.INVOICE_OWNER.getBusinessKey(), ownerFieldOption);

        Contract contract = contractMapper.selectByPrimaryKey(contractInvoice.getContractId());
        if (contract != null) {
            contractInvoiceGetResponse.setContractName(contract.getName());
            optionMap.put(BusinessModuleField.INVOICE_CONTRACT_ID.getBusinessKey(),
                    Collections.singletonList(new OptionDTO(contract.getId(), contract.getName())));
        }

        BusinessTitle businessTitle = businessTitleService.selectById(contractInvoiceGetResponse.getBusinessTitleId());
        if (businessTitle != null) {
            contractInvoiceGetResponse.setBusinessTitleName(businessTitle.getName());
            optionMap.put(BusinessModuleField.INVOICE_BUSINESS_TITLE_ID.getBusinessKey(),
                    Collections.singletonList(new OptionDTO(businessTitle.getId(), businessTitle.getName())));
        }

        contractInvoiceGetResponse.setOptionMap(optionMap);
        contractInvoiceGetResponse.setModuleFields(contractInvoiceFields);

        if (contractInvoiceGetResponse.getOwner() != null) {
            UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(contractInvoiceGetResponse.getOwner(),
                    contractInvoice.getOrganizationId());
            if (userDeptDTO != null) {
                contractInvoiceGetResponse.setDepartmentId(userDeptDTO.getDeptId());
                contractInvoiceGetResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
        }

        // 附件信息
        contractInvoiceGetResponse
                .setAttachmentMap(moduleFormService.getAttachmentMap(contractInvoiceFormConfig, contractInvoiceFields));

        return contractInvoiceGetResponse;
    }

    /**
     * 获取合同详情
     */
    public ContractInvoiceGetResponse get(String id, String orgId) {
        ContractInvoice contractInvoice = contractInvoiceMapper.selectByPrimaryKey(id);
        // 获取模块字段
        ModuleFormConfigDTO contractInvoiceFormConfig = getFormConfig(contractInvoice.getOrganizationId());
        List<BaseModuleFieldValue> contractInvoiceFields = invoiceFieldService.getModuleFieldValuesByResourceId(id);
        ContractInvoiceGetResponse getResponse = get(contractInvoice, contractInvoiceFields, contractInvoiceFormConfig);

        if (Strings.CI.equals(getResponse.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
            Map<String, Boolean> firstNodeApproved = baseService
                    .getApprovingResourceFirstNodeApproved(List.of(getResponse.getId()), orgId);
            getResponse.setFirstApproved(firstNodeApproved.get(getResponse.getId()));
            getResponse.setSubmitterId(baseService.getApprovingResourceSubmitterId(getResponse.getId()));
        }
        getResponse.setApproved(contractInvoice.getApproved());
        return getResponse;
    }

    /**
     * 从快照中获取合同详情
     *
     * @param id 合同ID
     * @return 合同详情
     */
    public ContractInvoiceGetResponse getSnapshot(String id, String orgId) {
        ContractInvoice contractInvoice = contractInvoiceMapper.selectByPrimaryKey(id);
        if (contractInvoice == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        LambdaQueryWrapper<ContractInvoiceSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractInvoiceSnapshot::getInvoiceId, id);
        ContractInvoiceSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst()
                .orElse(null);
        if (snapshot != null) {
            ContractInvoiceGetResponse getResponse = JSON.parseObject(snapshot.getInvoiceValue(),
                    ContractInvoiceGetResponse.class);
            if (Strings.CI.equals(getResponse.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
                Map<String, Boolean> firstNodeApproved = baseService
                        .getApprovingResourceFirstNodeApproved(List.of(getResponse.getId()), orgId);
                getResponse.setFirstApproved(firstNodeApproved.get(getResponse.getId()));
                getResponse.setSubmitterId(baseService.getApprovingResourceSubmitterId(getResponse.getId()));
            }
            getResponse.setApproved(contractInvoice.getApproved());
            return getResponse;
        }
        return null;
    }

    private ModuleFormConfigDTO getFormConfig(String orgId) {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.INVOICE.getKey(), orgId);
    }

    public List<ContractInvoiceListResponse> buildList(List<ContractInvoiceListResponse> list, String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }

        List<String> invoiceIds = list.stream().map(ContractInvoiceListResponse::getId)
                .collect(Collectors.toList());

        List<String> businessTitleIds = list.stream().map(ContractInvoiceListResponse::getBusinessTitleId)
                .collect(Collectors.toList());

        Map<String, List<BaseModuleFieldValue>> invoiceFiledMap = invoiceFieldService.getResourceFieldMap(invoiceIds,
                true);
        Map<String, List<BaseModuleFieldValue>> resolvefieldValueMap = invoiceFieldService.setBusinessRefFieldValue(
                list, moduleFormService.getFlattenFormFields(FormKey.INVOICE.getKey(), orgId), invoiceFiledMap);
        Map<String, String> businessTitleNameMap = businessTitleService.selectByIds(businessTitleIds).stream()
                .collect(Collectors.toMap(BusinessTitle::getId, BusinessTitle::getName));

        List<String> ownerIds = list.stream()
                .map(ContractInvoiceListResponse::getOwner)
                .distinct()
                .toList();

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        List<String> approvingResourceIds = list.stream()
                .filter(item -> Strings.CI.contains(item.getApprovalStatus(), ApprovalStatus.APPROVING.name()))
                .map(ContractInvoiceListResponse::getId).toList();
        Map<String, Boolean> firstNodeApprovedMap = baseService
                .getApprovingResourceFirstNodeApproved(approvingResourceIds, orgId);
        // 提审人仅存在于审批中的发票, 非审批中状态无需查询审批实例, 统一返回空
        Map<String, String> submitterIdMap = baseService.getApprovingResourceSubmitterIds(approvingResourceIds);

        list.forEach(item -> {
            UserDeptDTO userDeptDTO = userDeptMap.get(item.getOwner());
            if (userDeptDTO != null) {
                item.setDepartmentId(userDeptDTO.getDeptId());
                item.setDepartmentName(userDeptDTO.getDeptName());
            }
            String businessTitleName = businessTitleNameMap.get(item.getBusinessTitleId());
            if (StringUtils.isNotBlank(businessTitleName)) {
                item.setBusinessTitleName(businessTitleName);
            }
            // 获取自定义字段
            List<BaseModuleFieldValue> invoiceFields = resolvefieldValueMap.get(item.getId());
            item.setModuleFields(invoiceFields);
            item.setFirstApproved(firstNodeApprovedMap.get(item.getId()));
            item.setSubmitterId(submitterIdMap.get(item.getId()));
        });
        return baseService.setCreateUpdateOwnerUserName(list);
    }

    /**
     * 获取表单快照
     */
    public ModuleFormConfigDTO getFormSnapshot(String id, String orgId) {
        ContractInvoice invoice = invoiceMapper.selectByPrimaryKey(id);
        if (invoice == null) {
            throw new GenericException(Translator.get("resource.not.exist"));
        }
        LambdaQueryWrapper<ContractInvoiceSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractInvoiceSnapshot::getInvoiceId, id);
        ContractInvoiceSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst()
                .orElse(null);
        if (snapshot != null) {
            return JSON.parseObject(snapshot.getInvoiceProp(), ModuleFormConfigDTO.class);
        } else {
            return moduleFormCacheService.getBusinessFormConfig(FormKey.INVOICE.getKey(), orgId);
        }
    }

    /**
     * 获取发票详情（⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 发票ID
     * @return 发票详情
     */
    public ContractInvoiceGetResponse getSimple(String id) {
        ContractInvoice contractInvoice = contractInvoiceMapper.selectByPrimaryKey(id);
        if (contractInvoice == null) {
            return null;
        }
        ContractInvoiceGetResponse response = BeanUtils.copyBean(new ContractInvoiceGetResponse(), contractInvoice);
        List<BaseModuleFieldValue> fvs = invoiceFieldService.getModuleFieldValuesByResourceId(id);
        ModuleFormConfigDTO formConfig = getFormConfig(contractInvoice.getOrganizationId());
        moduleFormService.processBusinessFieldValues(response, fvs, formConfig);
        // 部门信息
        if (response.getOwner() != null) {
            response.setDepartmentId(
                    baseService.getDeptIdByUserId(response.getOwner(), contractInvoice.getOrganizationId()));
        }
        return response;
    }

    /**
     * 批量获取发票详情 (⚠️反射调用, 用于数据源批量查询优化)
     *
     * @param ids 发票ID集合
     * @return 发票详情列表
     */
    public List<ContractInvoiceGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        // 批量查询资源基本信息
        List<ContractInvoice> invoices = contractInvoiceMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(invoices)) {
            return Collections.emptyList();
        }
        // 批量查询自定义字段值
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = invoiceFieldService.getResourceFieldMap(ids, true);

        // 组装结果
        return invoices.stream().map(invoice -> {
            ContractInvoiceGetResponse response = BeanUtils.copyBean(new ContractInvoiceGetResponse(), invoice);
            response.setModuleFields(fieldValueMap.get(invoice.getId()));
            return response;
        }).toList();
    }

    /**
     * 获取字段详情 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 发票ID
     * @return 发票详情
     */
    public ContractInvoiceGetResponse getFieldValues(String id) {
        LambdaQueryWrapper<ContractInvoiceSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractInvoiceSnapshot::getInvoiceId, id);
        ContractInvoiceSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst()
                .orElse(null);
        if (snapshot != null) {
            return JSON.parseObject(snapshot.getInvoiceValue(), ContractInvoiceGetResponse.class);
        }
        return null;
    }

    public ResourceTabEnableDTO getTabEnableConfig(String userId, String orgId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(userId, orgId);
        return PermissionUtils.getTabEnableConfig(userId, PermissionConstants.CONTRACT_INVOICE_READ, rolePermissions);
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        List<ContractInvoice> invoices = contractInvoiceMapper.selectByIds(ids);

        // 校验状态权限，过滤出有权限操作的发票
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.INVOICE.getValue(),
                invoices,
                PermissionConstants.CONTRACT_INVOICE_DELETE,
                orgId,
                ContractInvoice::getId,
                ContractInvoice::getApprovalStatus);

        if (CollectionUtils.isEmpty(permittedIds)) {
            return;
        }

        List<ContractInvoice> permittedInvoices = invoices.stream()
                .filter(i -> permittedIds.contains(i.getId()))
                .collect(Collectors.toList());

        Map<String, String> nameMap = invoices.stream()
                .collect(Collectors.toMap(ContractInvoice::getId, ContractInvoice::getName));

        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        // 触发批量删除审批流，命中审批流的资源不执行删除，进入审批
        List<String> approvalIds = approvalResourceService.batchDeleteTriggerApproval(permittedIds, FormKey.INVOICE,
                orgId, userId, nameMap);

        // 过滤出未命中审批流的资源，直接删除
        List<String> deleteIds = approvalIds.isEmpty()
                ? permittedIds
                : permittedIds.stream().filter(id -> !approvalIds.contains(id)).toList();
        if (CollectionUtils.isEmpty(deleteIds)) {
            return;
        }

        List<ContractInvoice> deleteInvoices = permittedInvoices.stream()
                .filter(i -> deleteIds.contains(i.getId()))
                .toList();
        // 捕的是审批分流之后真正要删的 deleteIds, 不是 permittedIds —— 走审批的那批此刻并没删掉,
        // 捕了就是白捕, 而且审批通过后还会由审批侧再删一次, 那次自会重算。
        // 删除会同时毁掉关联字段的值, 所以只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.INVOICE.getKey(), deleteIds, orgId);
        contractInvoiceMapper.deleteByIds(deleteIds);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(deleteIds);
        // 删完再重算, 此时被删的那批已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        List<LogDTO> logs = deleteInvoices.stream()
                .map(invoice -> new LogDTO(orgId, invoice.getId(), userId, LogType.DELETE, LogModule.CONTRACT_INVOICE,
                        invoice.getName()))
                .toList();
        logService.batchAdd(logs);

        // 消息通知: 只对真正删除的这批发送(走审批的那批此刻并未删除)
        deleteInvoices.forEach(invoice -> commonNoticeSendService.sendNoticeByConfig(
                NotificationConstants.Module.CONTRACT, NotificationConstants.Event.INVOICE_DELETE,
                userId, orgId, true, true, invoice, null, null, null));
    }

    public BigDecimal calculateCustomerInvoiceAmount(String customerId, String userId, String orgId,
            DeptDataPermissionDTO dataPermission) {
        if (dictService.isDictConfigEnable(DictModule.INVOICE_APPROVAL.name(), orgId)) {
            return extContractInvoiceMapper.calculateCustomerInvoiceAmount(customerId, userId, orgId, true,
                    dataPermission);
        } else {
            return extContractInvoiceMapper.calculateCustomerInvoiceAmount(customerId, userId, orgId, false,
                    dataPermission);
        }
    }

    public BigDecimal calculateContractInvoiceAmount(String contractId, String userId, String orgId) {
        if (dictService.isDictConfigEnable(DictModule.INVOICE_APPROVAL.name(), orgId)) {
            return extContractInvoiceMapper.calculateContractInvoiceAmount(contractId, userId, orgId, true);
        } else {
            return extContractInvoiceMapper.calculateContractInvoiceAmount(contractId, userId, orgId, false);
        }
    }

    public ModuleFormConfigDTO getBusinessFormConfig(String organizationId) {
        ModuleFormConfigDTO businessFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.INVOICE.getKey(),
                organizationId);
        Set<String> businessTitleKeySet = Arrays.stream(BusinessTitleConstants.values())
                .map(BusinessTitleConstants::getKey)
                .collect(Collectors.toSet());

        for (BaseField field : businessFormConfig.getFields()) {
            if (businessTitleKeySet.contains(field.getId())
                    || Strings.CS.equals(field.getId(), BusinessModuleField.CONTRACT_TOTAL_AMOUNT.getKey())) {
                // 特殊表单，设置可见
                field.setReadable(true);
            }
        }
        return businessFormConfig;
    }

    /**
     * ⚠️反射调用: 由审批执行操作统一调用, 勿修改
     *
     * @param param 参数
     */
    public void updateSnapshotApprovalStatus(ResourceSnapshotApprovalParam param) {
        ContractInvoiceSnapshot snapshotCriteria = new ContractInvoiceSnapshot();
        snapshotCriteria.setInvoiceId(param.getResourceId());
        ContractInvoiceSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        if (snapshot != null) {
            ContractInvoiceGetResponse response = JSON.parseObject(snapshot.getInvoiceValue(),
                    ContractInvoiceGetResponse.class);
            response.setApprovalStatus(param.getApprovalStatus());
            snapshot.setInvoiceValue(JSON.toJSONString(response));
            snapshotBaseMapper.update(snapshot);
        }
    }

    /**
     * ⚠️反射调用: 由审批执行后置操作统一调用, 勿修改
     *
     * @param postFieldParam 参数
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void updateApprovalPostField(ResourceApprovalPostUpdateParam postFieldParam) {
        ModuleFormConfigDTO formConfig = getFormConfig(OrganizationContext.getOrganizationId());
        List<BaseField> fields = formConfig.getFields();
        Map<String, BaseField> fieldConfigMap = fields.stream().collect(Collectors.toMap(BaseField::getId, f -> f));
        ContractInvoice contractInvoice = contractInvoiceMapper.selectByPrimaryKey(postFieldParam.getResourceId());
        // 保存原始数据用于日志记录
        ContractInvoice originInvoice = BeanUtils.copyBean(new ContractInvoice(), contractInvoice);
        List<BaseModuleFieldValue> originFields = invoiceFieldService
                .getModuleFieldValuesByResourceId(postFieldParam.getResourceId());
        List<ContractInvoiceField> contractInvoiceFields = new ArrayList<>();
        List<ContractInvoiceFieldBlob> contractInvoiceFieldBlobs = new ArrayList<>();
        ContractInvoiceSnapshot snapshotCriteria = new ContractInvoiceSnapshot();
        snapshotCriteria.setInvoiceId(postFieldParam.getResourceId());
        ContractInvoiceSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        ContractInvoiceGetResponse response = new ContractInvoiceGetResponse();
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getInvoiceValue(), ContractInvoiceGetResponse.class);
        }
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
                invoiceFieldService.setResourceFieldValue(contractInvoice, fieldConfig.getBusinessKey(),
                        fieldUpdateParam.getFieldValue());
            } else {
                // 快照自定义字段
                Optional<BaseModuleFieldValue> findField = response.getModuleFields().stream()
                        .filter(fieldValue -> Strings.CI.equals(fieldValue.getFieldId(), fieldUpdateParam.getFieldId()))
                        .findAny();
                if (findField.isPresent()) {
                    findField.get().setFieldValue(fieldUpdateParam.getFieldValue());
                } else {
                    BaseModuleFieldValue fv = new BaseModuleFieldValue();
                    fv.setFieldId(fieldUpdateParam.getFieldId());
                    fv.setFieldValue(fieldUpdateParam.getFieldValue());
                    response.getModuleFields().add(fv);
                }
                if (fieldConfig.isBlob()) {
                    // 自定义大表
                    invoiceFieldService.getResourceFieldBlobMapper()
                            .deleteByLambda(new LambdaQueryWrapper<ContractInvoiceFieldBlob>()
                                    .eq(ContractInvoiceFieldBlob::getFieldId, fieldUpdateParam.getFieldId())
                                    .eq(ContractInvoiceFieldBlob::getResourceId, postFieldParam.getResourceId()));
                    ContractInvoiceFieldBlob field = new ContractInvoiceFieldBlob();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    contractInvoiceFieldBlobs.add(field);
                } else {
                    // 自定义表
                    invoiceFieldService.getResourceFieldMapper()
                            .deleteByLambda(new LambdaQueryWrapper<ContractInvoiceField>()
                                    .eq(ContractInvoiceField::getFieldId, fieldUpdateParam.getFieldId())
                                    .eq(ContractInvoiceField::getResourceId, postFieldParam.getResourceId()));
                    ContractInvoiceField field = new ContractInvoiceField();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    contractInvoiceFields.add(field);
                }
            }
        }
        contractInvoiceMapper.updateById(contractInvoice);
        if (CollectionUtils.isNotEmpty(contractInvoiceFields)) {
            invoiceFieldService.getResourceFieldMapper().batchInsert(contractInvoiceFields);
        }
        if (CollectionUtils.isNotEmpty(contractInvoiceFieldBlobs)) {
            invoiceFieldService.getResourceFieldBlobMapper().batchInsert(contractInvoiceFieldBlobs);
        }
        // 更新快照
        if (snapshot != null) {
            ContractInvoiceGetResponse snapshotRes = get(contractInvoice, response.getModuleFields(), formConfig);
            snapshot.setInvoiceValue(JSON.toJSONString(snapshotRes));
            snapshotBaseMapper.update(snapshot);
            syncBusinessSnapshot(OrganizationContext.getOrganizationId(), snapshot);
        }
        // 记录审批后置字段更新日志
        baseService.handleUpdateLogWithSubTable(originInvoice, contractInvoice, originFields,
                invoiceFieldService.getModuleFieldValuesByResourceId(postFieldParam.getResourceId()),
                postFieldParam.getResourceId(), contractInvoice.getName(), Translator.get("products_info"), formConfig);
        // 从 OperationLogContext 中获取日志信息并手动记录
        LogContextInfo contextInfo = OperationLogContext.getContext();
        if (contextInfo != null) {
            String orgId = OrganizationContext.getOrganizationId();
            LogDTO logDTO = new LogDTO(orgId, postFieldParam.getResourceId(), postFieldParam.getOperator(),
                    LogType.UPDATE, LogModule.CONTRACT_INVOICE, contractInvoice.getName());
            logDTO.setOriginalValue(contextInfo.getOriginalValue());
            logDTO.setModifiedValue(contextInfo.getModifiedValue());
            logService.add(logDTO);
            OperationLogContext.clear();
        }
    }

    /**
     * 处理旧版本审批状态 (APPROVING => NONE)
     */
    public void handleOldApprovalData() {
        List<ContractInvoice> invoices = contractInvoiceMapper
                .selectListByLambda(new LambdaQueryWrapper<ContractInvoice>().eq(ContractInvoice::getApprovalStatus,
                        ApprovalStatus.APPROVING.name()));
        invoices.forEach(invoice -> {
            ResourceSnapshotApprovalParam param = ResourceSnapshotApprovalParam.builder().resourceId(invoice.getId())
                    .approvalStatus(ApprovalStatus.NONE.name()).build();
            updateSnapshotApprovalStatus(param);
        });
        extContractInvoiceMapper.updateOldApprovalStatusNone();
    }

    /**
     * 获取发票名
     *
     * @param id 发票ID
     * @return 发票名
     */
    public String getInvoiceName(String id) {
        ContractInvoice invoice = contractInvoiceMapper.selectByPrimaryKey(id);
        return Optional.ofNullable(invoice).map(ContractInvoice::getName).orElse(null);
    }

    /**
     * 通过名称获取发票集合
     *
     * @param names 名称集合
     * @return 发票集合
     */
    public List<ContractInvoice> getContractInvoiceListByNames(List<String> names) {
        LambdaQueryWrapper<ContractInvoice> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(ContractInvoice::getName, names);
        return contractInvoiceMapper.selectListByLambda(lambdaQueryWrapper);
    }

    /**
     * 通过ID集合获取发票名称
     *
     * @param ids id集合
     * @return 发票名称
     */
    public Object getInvoiceNameByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return StringUtils.EMPTY;
        }
        List<ContractInvoice> invoices = contractInvoiceMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(invoices)) {
            List<String> names = invoices.stream().map(ContractInvoice::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    @Override
    public String getPreUpdateSnapshotData(String resourceId, String userId, String orgId) {
        ContractInvoice contractInvoice = contractInvoiceMapper.selectByPrimaryKey(resourceId);
        if (contractInvoice == null) {
            return null;
        }
        List<BaseModuleFieldValue> contractInvoiceFields = invoiceFieldService
                .getModuleFieldValuesByResourceId(resourceId);
        ContractInvoiceUpdateRequest snapshotReq = BeanUtils.copyBean(new ContractInvoiceUpdateRequest(),
                contractInvoice);
        ModuleFormConfigDTO contractInvoiceFormConfig = getFormConfig(contractInvoice.getOrganizationId());
        snapshotReq.setModuleFormConfigDTO(contractInvoiceFormConfig);
        // 获取模块字段
        moduleFormService.processBusinessFieldValues(snapshotReq, contractInvoiceFields, contractInvoiceFormConfig);
        return JSON.toJSONString(snapshotReq);
    }

    @Override
    public void revertToSnapshot(String resourceId, String userId, String orgId, String snapshotData) {
        try {
            ContractInvoiceUpdateRequest request = JSON.parseObject(snapshotData, ContractInvoiceUpdateRequest.class);
            if (request == null) {
                return;
            }
            HitApprovalAspect.executeSnapshotRevert(() ->
                    CommonBeanFactory.getBean(ContractInvoiceService.class).update(request, userId, orgId));
        } catch (Exception e) {
            log.error("审批回退还原业务数据失败, resourceId:{}", resourceId, e);
        }
    }

    /**
     * 下载导入模板
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter()
                .exportMultiSheetTplWithSharedHandler(response,
                        EasyExcelExporter.processDuplicateLastLevelHeads(
                                moduleFormService.getCustomImportHeadsNoRef(FormKey.INVOICE.getKey(), currentOrg)),
                        Translator.get("invoice.import_tpl.name"), Translator.get(SheetKey.DATA),
                        Translator.get(SheetKey.COMMENT),
                        new CustomTemplateWriteHandler(
                                moduleFormService.getAllCustomImportFields(FormKey.INVOICE.getKey(), currentOrg)),
                        new CustomHeadColWidthStyleStrategy());
    }

    /**
     * 导入检查
     */
    public ImportResponse importPreCheck(MultipartFile file, String importType, String currentOrg) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        return checkImportExcel(file, importType, currentOrg);
    }

    /**
     * 检查导入文件
     */
    private ImportResponse checkImportExcel(MultipartFile file, String importType, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(FormKey.INVOICE.getKey(), currentOrg);

            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;
            // 1 先读取合并单元格信息
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();
            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();
            // 2 校验数据
            CustomFieldCheckEventListener eventListener = new CustomFieldCheckEventListener(fields, "contract_invoice",
                    "contract_invoice_field", currentOrg,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(), importType);
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("customer import pre-check error: {}", e.getMessage());
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 发票导入
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentOrg, String currentUser) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(FormKey.INVOICE.getKey(), currentOrg);
            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;

            // 1 读取合并单元格信息
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();

            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();

            ModuleFormConfigDTO moduleFormConfigDTO = getBusinessFormConfig(currentOrg);
            ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                    ModuleFormConfigDTO.class);
            CustomImportAfterDoConsumer<ContractInvoice, BaseResourceSubField> afterDo = (invoices, invoiceFields,
                    invoiceFieldBlobs) -> {
                var logs = new ArrayList<LogDTO>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                case ADD -> {
                    String initialApprovalStatus = approvalFlowService.getInitialApprovalStatus(
                            FormKey.INVOICE.getKey(), currentOrg);
                    invoices.forEach(invoice -> {
                        invoice.setApprovalStatus(initialApprovalStatus);
                        logs.add(new LogDTO(currentOrg, invoice.getId(), currentUser, LogType.ADD,
                                LogModule.CONTRACT_INVOICE, invoice.getName()));
                    });
                    contractInvoiceMapper.batchInsert(invoices);
                    invoiceFieldMapper.batchInsert(invoiceFields.stream()
                            .map(field -> BeanUtils.copyBean(new ContractInvoiceField(), field)).toList());
                    invoiceFieldBlobMapper.batchInsert(invoiceFieldBlobs.stream()
                            .map(field -> BeanUtils.copyBean(new ContractInvoiceFieldBlob(), field)).toList());
                    // record logs
                    logService.batchAdd(logs);
                }
                case UPDATE -> {
                    List<String> ids = invoices.stream().map(ContractInvoice::getId).toList();
                    if (CollectionUtils.isEmpty(ids)) {
                        break;
                    }
                    //原数据
                    List<ContractInvoice> originInvoiceList = contractInvoiceMapper.selectByIds(ids);
                    if (CollectionUtils.isEmpty(originInvoiceList)) {
                        break;
                    }
                    Map<String, ContractInvoice> originInvoiceMaps = originInvoiceList.stream()
                            .collect(Collectors.toMap(ContractInvoice::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> originFieldValueMap = invoiceFieldService
                            .getResourceFieldMap(ids, true);

                    List<ContractInvoiceField> insertField = new ArrayList<>();
                    List<ContractInvoiceFieldBlob> insertFieldBlob = new ArrayList<>();
                    SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                    ExtContractInvoiceMapper batchMapper = sqlSession.getMapper(ExtContractInvoiceMapper.class);
                    CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);

                    if (CollectionUtils.isNotEmpty(invoices)) {
                        invoices.forEach(batchMapper::updateInvoice);
                    }

                    if (CollectionUtils.isNotEmpty(invoiceFields)) {
                        List<ContractInvoiceField> fieldList = invoiceFieldMapper
                                .selectByIds(invoiceFields.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractInvoiceField> fieldMap = fieldList.stream()
                                .collect(Collectors.toMap(ContractInvoiceField::getId, Function.identity()));
                        invoiceFields.forEach(invoiceField -> {
                            if (fieldMap.containsKey(invoiceField.getId())) {
                                commonMapper.updateCustomerField("contract_invoice_field", invoiceField);
                            } else {
                                insertField.add(BeanUtils.copyBean(new ContractInvoiceField(), invoiceField));
                            }
                        });
                    }

                    if (CollectionUtils.isNotEmpty(invoiceFieldBlobs)) {
                        List<ContractInvoiceFieldBlob> blobList = invoiceFieldBlobMapper
                                .selectByIds(invoiceFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractInvoiceFieldBlob> blobMap = blobList.stream()
                                .collect(Collectors.toMap(ContractInvoiceFieldBlob::getId, Function.identity()));
                        invoiceFieldBlobs.forEach(invoiceFieldBlob -> {
                            if (blobMap.containsKey(invoiceFieldBlob.getId())) {
                                commonMapper.updateCustomerField("contract_invoice_field_blob", invoiceFieldBlob);
                            } else {
                                insertFieldBlob
                                        .add(BeanUtils.copyBean(new ContractInvoiceFieldBlob(), invoiceFieldBlob));
                            }
                        });
                    }

                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                    if (CollectionUtils.isNotEmpty(insertField)) {
                        invoiceFieldMapper.batchInsert(insertField);
                    }
                    if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                        invoiceFieldBlobMapper.batchInsert(insertFieldBlob);
                    }

                    SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                    currentSession.clearCache();

                    Map<String, ContractInvoice> modifiedInvoiceMaps = contractInvoiceMapper.selectByIds(ids).stream()
                            .collect(Collectors.toMap(ContractInvoice::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = invoiceFieldService
                            .getResourceFieldMap(ids, true);

                    ids.forEach(id -> {
                        ContractInvoice originDate = originInvoiceMaps.get(id);
                        ContractInvoice modifiedDate = modifiedInvoiceMaps.get(id);
                        baseService.handleUpdateLogWithSubTable(originDate, modifiedDate, originFieldValueMap.get(id),
                                modifiedFieldValueMap.get(id), id, modifiedDate.getName(),
                                Translator.get("products_info"), moduleFormConfigDTO);
                        LogContextInfo contextInfo = OperationLogContext.getContext();
                        if (contextInfo != null) {
                            LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                    LogModule.CONTRACT_INVOICE, modifiedDate.getName());
                            logDTO.setOriginalValue(contextInfo.getOriginalValue());
                            logDTO.setModifiedValue(contextInfo.getModifiedValue());
                            logs.add(logDTO);
                            OperationLogContext.clear();
                        }
                    });
                    logService.batchAdd(logs);
                }
                }
                // 导入入口不持有事务，快照替换和图片引用更新应作为同一批次提交。
                transactionTemplate.executeWithoutResult(status -> {
                    if (importType == ImportType.UPDATE) {
                        LambdaQueryWrapper<ContractInvoiceSnapshot> snapshotQuery = new LambdaQueryWrapper<>();
                        snapshotQuery.in(ContractInvoiceSnapshot::getInvoiceId,
                                invoices.stream().map(ContractInvoice::getId).toList());
                        deleteBusinessSnapshots(snapshotQuery, currentOrg);
                    }
                    List<ContractInvoiceGetResponse> contractInvoiceGetResponses = batchGetSimpleByIds(
                            invoices.stream().map(ContractInvoice::getId).toList());
                    contractInvoiceGetResponses.forEach(response -> {
                        // 保存表单配置快照
                        List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(
                                response.getModuleFields(), moduleFormConfigDTO, invoiceFieldService, response.getId());
                        ContractInvoiceGetResponse contractInvoiceGetResponse = get(response, resolveFieldValues,
                                moduleFormConfigDTO);
                        saveSnapshot(response, saveModuleFormConfigDTO, contractInvoiceGetResponse);
                    });
                });
            };
            CustomFieldImportEventListener<ContractInvoice> eventListener = new CustomFieldImportEventListener<>(fields,
                    ContractInvoice.class, currentOrg, currentUser,
                    "contract_invoice_field", "contract_invoice_field_blob", afterDo, 2000,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(),
                    request.getImportType(), FormKey.INVOICE.getKey());
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("customer import error: {}", e.getMessage());
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }
}
