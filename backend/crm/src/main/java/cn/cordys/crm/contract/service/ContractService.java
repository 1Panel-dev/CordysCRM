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
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.dto.stage.CirculationFieldValue;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.dto.stage.StageSortRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.formula.SerialNumberFormulaService;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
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
import cn.cordys.crm.contract.constants.ContractApprovalStatus;
import cn.cordys.crm.contract.constants.ContractStage;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.domain.ContractField;
import cn.cordys.crm.contract.domain.ContractFieldBlob;
import cn.cordys.crm.contract.domain.ContractPaymentRecord;
import cn.cordys.crm.contract.domain.ContractSnapshot;
import cn.cordys.crm.contract.dto.request.ContractAddRequest;
import cn.cordys.crm.contract.dto.request.ContractApprovalSnapshotRequest;
import cn.cordys.crm.contract.dto.request.ContractPageRequest;
import cn.cordys.crm.contract.dto.request.ContractStageRequest;
import cn.cordys.crm.contract.dto.request.ContractUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractGetResponse;
import cn.cordys.crm.contract.dto.response.ContractListResponse;
import cn.cordys.crm.contract.dto.response.ContractStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerContractStatisticResponse;
import cn.cordys.crm.contract.mapper.ExtContractInvoiceMapper;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.crm.contract.mapper.ExtContractStageConfigMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.system.constants.CirculationFieldValueTypeEnum;
import cn.cordys.crm.system.constants.CirculationTypeEnum;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.domain.MessageTaskConfig;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.crm.system.mapper.ExtStageAdvancedConfigMapper;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.DictService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.StageAdvancedConfigService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
import cn.idev.excel.enums.CellExtraTypeEnum;
import cn.idev.excel.metadata.CellExtra;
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
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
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
public class ContractService implements ApprovalResourceHandler {

    @Resource
    private SerialNumberFormulaService serialNumberFormulaService;
    @Resource
    private ContractFieldService contractFieldService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private BaseMapper<Contract> contractMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private BaseMapper<ContractSnapshot> snapshotBaseMapper;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Resource
    private ExtContractMapper extContractMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private BaseMapper<Customer> customerBaseMapper;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private BaseMapper<MessageTaskConfig> messageTaskConfigMapper;
    @Resource
    private BaseMapper<ContractPaymentRecord> contractPaymentRecordMapper;
    @Resource
    private ExtContractInvoiceMapper extContractInvoiceMapper;
    @Resource
    private DictService dictService;
    @Resource
    private ExtContractStageConfigMapper extContractStageConfigMapper;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;
    @Resource
    private LogService logService;
    @Resource
    private StageAdvancedConfigService stageAdvancedConfigService;
    @Resource
    private ExtStageAdvancedConfigMapper extStageAdvancedConfigMapper;
    @Resource
    private BaseMapper<ContractField> contractFieldMapper;
    @Resource
    private BaseMapper<ContractFieldBlob> contractFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private SerialNumGenerator serialNumGenerator;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999");
    public static final Long DEFAULT_POS = 1L;

    /**
     * 新建合同
     */
    @OperationLog(module = LogModule.CONTRACT_INDEX, type = LogType.ADD, resourceName = "{#request.name}")
    @HitApproval(formKey = FormKey.CONTRACT, executeType = ExecuteTimingEnum.CREATE, operatorId = "{#operatorId}")
    public Contract add(ContractAddRequest request, String operatorId, String orgId) {
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields() == null ? new ArrayList<>()
                : request.getModuleFields();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("contract.form.config.required"));
        }
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        List<StageConfigResponse> stageConfigList = extContractStageConfigMapper.getStageConfigList(orgId);
        Long nextPos = getNextPos(orgId, stageConfigList.getFirst().getId());
        Contract contract = new Contract();
        String id = IDGenerator.nextStr();
        contract.setId(id);
        contract.setName(request.getName());
        contract.setCustomerId(request.getCustomerId());
        contract.setOwner(StringUtils.isBlank(request.getOwner()) ? operatorId : request.getOwner());
        contract.setNumber(request.getNumber());
        contract.setStage(stageConfigList.getFirst().getId());
        contract.setPos(nextPos);
        contract.setOrganizationId(orgId);
        contract.setApprovalStatus(ApprovalStatus.NONE.name());
        contract.setStartTime(request.getStartTime());
        contract.setEndTime(request.getEndTime());
        contract.setCreateTime(System.currentTimeMillis());
        contract.setCreateUser(operatorId);
        contract.setUpdateTime(System.currentTimeMillis());
        contract.setUpdateUser(operatorId);
        contract.setApproved(false);

        if (!dictService.isDictConfigEnable(DictModule.CONTRACT_APPROVAL.name(), orgId)) {
            contract.setApprovalStatus(ContractApprovalStatus.NONE.name());
        }

        //判断总金额
        setAmount(request.getAmount(), contract);

        // 设置子表格字段值
        moduleFields.add(new BaseModuleFieldValue("products", request.getProducts()));
        //自定义字段
        contractFieldService.saveModuleField(contract, orgId, operatorId, moduleFields, false);
        contractMapper.insert(contract);

        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.CONTRACT.getKey(), contract.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.CONTRACT.getKey(), contract.getId(), orgId);
        baseService.handleAddLogWithSubTable(contract, moduleFields, Translator.get("products_info"),
                moduleFormConfigDTO);

        // 保存表单配置快照
        List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                moduleFormConfigDTO, contractFieldService, contract.getId());
        ContractGetResponse response = get(contract, resolveFieldValues, moduleFormConfigDTO);
        saveSnapshot(contract, saveModuleFormConfigDTO, response);

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.CONTRACT_ADD, operatorId, orgId, true, true,
                null, null, contract, moduleFields);

        return contract;
    }

    private Long getNextPos(String orgId, String stage) {
        Long pos = extContractMapper.selectNextPos(orgId, stage);
        return pos == null ? 1 : pos + 1;
    }

    /**
     * 保存合同快照
     */
    private void syncBusinessSnapshot(String orgId, ContractSnapshot snapshot) {
        richTextImageService.syncBusinessSnapshot(orgId, snapshot.getContractId(), snapshot.getId(),
                snapshot.getContractValue(), snapshot.getContractProp());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<ContractSnapshot> query) {
        deleteBusinessSnapshots(query, OrganizationContext.getOrganizationId());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<ContractSnapshot> query, String orgId) {
        List<ContractSnapshot> snapshots = snapshotBaseMapper.selectListByLambda(query);
        snapshotBaseMapper.deleteByLambda(query);
        snapshots.forEach(snapshot -> richTextImageService.removeBusinessSnapshot(orgId, snapshot.getId()));
    }


    private void saveSnapshot(Contract contract, ModuleFormConfigDTO moduleFormConfigDTO,
            ContractGetResponse response) {
        //移除response中moduleFields 集合里 的 BaseModuleFieldValue 的 fieldId="products"的数据，避免快照数据过大
        if (CollectionUtils.isNotEmpty(response.getModuleFields())) {
            response.setModuleFields(response.getModuleFields().stream()
                    .filter(field -> (field.getFieldValue() != null
                            && StringUtils.isNotBlank(field.getFieldValue().toString())
                            && !"[]".equals(field.getFieldValue().toString())))
                    .toList());
        }
        ContractSnapshot snapshot = new ContractSnapshot();
        snapshot.setId(IDGenerator.nextStr());
        snapshot.setContractId(contract.getId());
        snapshot.setContractProp(JSON.toJSONString(moduleFormConfigDTO));
        snapshot.setContractValue(JSON.toJSONString(response));
        snapshotBaseMapper.insert(snapshot);
        syncBusinessSnapshot(contract.getOrganizationId(), snapshot);
    }

    private ContractGetResponse get(Contract contract, List<BaseModuleFieldValue> contractFields,
            ModuleFormConfigDTO contractFormConfig) {
        ContractGetResponse contractGetResponse = BeanUtils.copyBean(new ContractGetResponse(), contract);
        contractGetResponse = baseService.setCreateUpdateOwnerUserName(contractGetResponse);

        String id = contract.getId();
        // 获取模块字段
        moduleFormService.processBusinessFieldValues(contractGetResponse, contractFields, contractFormConfig);
        contractFields = contractFieldService.setBusinessRefFieldValue(List.of(contractGetResponse),
                moduleFormService.getFlattenFormFields(FormKey.CONTRACT.getKey(), contract.getOrganizationId()),
                new HashMap<>(Map.of(id, contractFields))).get(id);

        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(contractFormConfig, contractFields);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(contractGetResponse,
                ContractGetResponse::getOwner, ContractGetResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CONTRACT_OWNER.getBusinessKey(), ownerFieldOption);

        Customer customer = customerBaseMapper.selectByPrimaryKey(contract.getCustomerId());
        if (customer != null) {
            contractGetResponse.setCustomerName(customer.getName());
            optionMap.put(BusinessModuleField.CONTRACT_CUSTOMER_NAME.getBusinessKey(),
                    Collections.singletonList(new OptionDTO(customer.getId(), customer.getName())));
        }

        contractGetResponse.setOptionMap(optionMap);
        contractGetResponse.setModuleFields(contractFields);

        if (contractGetResponse.getOwner() != null) {
            UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(contractGetResponse.getOwner(),
                    contract.getOrganizationId());
            if (userDeptDTO != null) {
                contractGetResponse.setDepartmentId(userDeptDTO.getDeptId());
                contractGetResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
        }

        // 附件信息
        contractGetResponse.setAttachmentMap(moduleFormService.getAttachmentMap(contractFormConfig, contractFields));
        contractGetResponse.setAlreadyPayAmount(sumContractRecordAmount(id));

        return contractGetResponse;
    }

    /**
     * 获取合同详情
     */
    public ContractGetResponse get(String id, String orgId) {
        Contract contract = contractMapper.selectByPrimaryKey(id);
        // 获取模块字段
        ModuleFormConfigDTO contractFormConfig = getFormConfig(contract.getOrganizationId());
        List<BaseModuleFieldValue> contractFields = contractFieldService.getModuleFieldValuesByResourceId(id);
        ContractGetResponse getResponse = get(contract, contractFields, contractFormConfig);

        if (Strings.CI.equals(getResponse.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
            Map<String, Boolean> firstNodeApproved = baseService
                    .getApprovingResourceFirstNodeApproved(List.of(getResponse.getId()), orgId);
            getResponse.setFirstApproved(firstNodeApproved.get(getResponse.getId()));
            getResponse.setSubmitterId(baseService.getApprovingResourceSubmitterId(getResponse.getId()));
        }
        return getResponse;
    }

    /**
     * 获取合同详情（⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 合同ID
     * @return 合同详情
     */
    public ContractGetResponse getSimple(String id) {
        Contract contract = contractMapper.selectByPrimaryKey(id);
        if (contract == null) {
            return null;
        }
        ContractGetResponse response = BeanUtils.copyBean(new ContractGetResponse(), contract);
        List<BaseModuleFieldValue> fvs = contractFieldService.getModuleFieldValuesByResourceId(id);
        ModuleFormConfigDTO contractFormConfig = getFormConfig(contract.getOrganizationId());
        moduleFormService.processBusinessFieldValues(response, fvs, contractFormConfig);
        // 部门信息
        if (response.getOwner() != null) {
            response.setDepartmentId(baseService.getDeptIdByUserId(response.getOwner(), contract.getOrganizationId()));
        }
        return response;
    }

    /**
     * 获取字段详情 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 合同ID
     * @return 合同详情
     */
    public ContractGetResponse getFieldValues(String id) {
        ContractGetResponse response = new ContractGetResponse();
        Contract contract = contractMapper.selectByPrimaryKey(id);
        if (contract == null) {
            return null;
        }
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractSnapshot::getContractId, id);
        ContractSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getContractValue(), ContractGetResponse.class);
            Customer customer = customerBaseMapper.selectByPrimaryKey(contract.getCustomerId());
            if (customer != null) {
                response.setInCustomerPool(customer.getInSharedPool());
                response.setPoolId(customer.getPoolId());
            }
            response.setAlreadyPayAmount(sumContractRecordAmount(id));
        }
        return response;
    }

    /**
     * 批量获取合同详情 (用于数据源批量查询优化)
     *
     * @param ids 合同ID集合
     * @return 合同详情列表
     */
    public List<ContractGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<Contract> contracts = contractMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(contracts)) {
            return Collections.emptyList();
        }
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = contractFieldService.getResourceFieldMap(ids, true);

        return contracts.stream().map(contract -> {
            ContractGetResponse response = BeanUtils.copyBean(new ContractGetResponse(), contract);
            response.setModuleFields(fieldValueMap.get(contract.getId()));
            return response;
        }).toList();
    }

    /**
     * 编辑合同
     */
    @OperationLog(module = LogModule.CONTRACT_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.CONTRACT, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public Contract update(ContractUpdateRequest request, String userId, String orgId) {
        Contract oldContract = contractMapper.selectByPrimaryKey(request.getId());
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields() == null ? new ArrayList<>()
                : request.getModuleFields();
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("contract.form.config.required"));
        }
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        Optional.ofNullable(oldContract).ifPresentOrElse(item -> {
            List<BaseModuleFieldValue> originFields = getAttachmentOriginFields(request.getId(), contractFieldService
                    .getModuleFieldValuesByResourceIdStrict(request.getId()));
            Contract contract = BeanUtils.copyBean(new Contract(), request);
            contract.setStartTime(request.getStartTime());
            contract.setEndTime(request.getEndTime());
            contract.setUpdateTime(System.currentTimeMillis());
            contract.setUpdateUser(userId);
            // 保留不可更改的字段
            contract.setNumber(oldContract.getNumber());
            contract.setCreateUser(oldContract.getCreateUser());
            contract.setCreateTime(oldContract.getCreateTime());
            contract.setStage(oldContract.getStage());
            contract.setApprovalStatus(oldContract.getApprovalStatus());

            //判断总金额
            setAmount(request.getAmount(), contract);
            moduleFields.add(new BaseModuleFieldValue("products", request.getProducts()));
            // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
            // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.CONTRACT.getKey(), List.of(request.getId()), orgId);
            updateFields(moduleFields, contract, orgId, userId, originFields);
            contractMapper.update(contract);
            if (request.shouldClearStartTime()) {
                extContractMapper.clearStartTime(request.getId());
            } else if (request.getStartTime() == null) {
                contract.setStartTime(oldContract.getStartTime());
            }
            if (request.shouldClearEndTime()) {
                extContractMapper.clearEndTime(request.getId());
            } else if (request.getEndTime() == null) {
                contract.setEndTime(oldContract.getEndTime());
            }
            // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
            statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
            //删除快照
            LambdaQueryWrapper<ContractSnapshot> delWrapper = new LambdaQueryWrapper<>();
            delWrapper.eq(ContractSnapshot::getContractId, request.getId());
            deleteBusinessSnapshots(delWrapper);
            //保存快照
            List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                    moduleFormConfigDTO, contractFieldService, contract.getId());
            // get 方法需要使用orgId
            contract.setOrganizationId(orgId);
            ContractGetResponse response = get(contract, resolveFieldValues, moduleFormConfigDTO);
            saveSnapshot(contract, saveModuleFormConfigDTO, response);
            // 处理日志上下文
            baseService.handleUpdateLogWithSubTable(oldContract, contract, originFields, moduleFields, request.getId(),
                    contract.getName(), Translator.get("products_info"), moduleFormConfigDTO);

            // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                    NotificationConstants.Event.CONTRACT_UPDATE, userId, orgId, true, false,
                    oldContract, originFields, contract, moduleFields);
        }, () -> {
            throw new GenericException(Translator.get("contract.not.exist"));
        });
        return contractMapper.selectByPrimaryKey(request.getId());
    }

    private void setAmount(String amount, Contract contract) {
        if (StringUtils.isNotBlank(amount)) {
            contract.setAmount(new BigDecimal(amount));
            if (contract.getAmount().compareTo(MAX_AMOUNT) > 0) {
                throw new GenericException(Translator.get("contract.amount.exceed.max"));
            }
        } else {
            contract.setAmount(BigDecimal.ZERO);
        }
    }

    /**
     * 更新自定义字段
     */
    private void updateFields(List<BaseModuleFieldValue> moduleFields, Contract contract, String orgId, String userId,
            List<BaseModuleFieldValue> originFields) {
        if (moduleFields == null) {
            return;
        }
        contractFieldService.normalizeAttachmentReferences(orgId, contract.getId(), moduleFields, originFields);
        contractFieldService.deleteByResourceId(contract.getId());
        contractFieldService.saveModuleField(contract, orgId, userId, moduleFields, true);
    }

    /**
     * 兼容仅残留在合同快照中的旧附件引用，可信来源必须由服务端读取。
     */
    private List<BaseModuleFieldValue> getAttachmentOriginFields(String resourceId,
            List<BaseModuleFieldValue> storedFields) {
        List<BaseModuleFieldValue> origins = new ArrayList<>(storedFields);
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractSnapshot::getContractId, resourceId);
        List<ContractSnapshot> snapshots = snapshotBaseMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isNotEmpty(snapshots)) {
            ContractGetResponse response = JSON.parseObject(snapshots.getFirst().getContractValue(),
                    ContractGetResponse.class);
            if (CollectionUtils.isNotEmpty(response.getModuleFields())) {
                origins.addAll(response.getModuleFields());
            }
            origins.add(new BaseModuleFieldValue("products", response.getProducts()));
        }
        return origins;
    }

    @HitApproval(formKey = FormKey.CONTRACT, executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        CommonBeanFactory.getBean(ContractService.class).delete(id, userId, orgId);
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        List<Contract> contracts = contractMapper.selectByIds(ids);

        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CONTRACT.getValue(),
                contracts,
                PermissionConstants.CONTRACT_DELETE,
                orgId,
                Contract::getId,
                Contract::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return;
        }

        permittedIds.forEach(this::checkContractRelated);
        List<Contract> permittedContracts = contracts.stream()
                .filter(contract -> permittedIds.contains(contract.getId()))
                .toList();
        Map<String, String> nameMap = permittedContracts.stream()
                .collect(Collectors.toMap(Contract::getId, Contract::getName));

        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        List<String> approvalIds = approvalResourceService.batchDeleteTriggerApproval(
                permittedIds, FormKey.CONTRACT, orgId, userId, nameMap);
        List<String> deleteIds = approvalIds.isEmpty()
                ? permittedIds
                : permittedIds.stream().filter(id -> !approvalIds.contains(id)).toList();
        if (CollectionUtils.isEmpty(deleteIds)) {
            return;
        }

        // 捕的是审批分流之后真正要删的 deleteIds, 不是 permittedIds —— 走审批的那批此刻并没删掉,
        // 捕了就是白捕, 而且审批通过后还会由审批侧再删一次, 那次自会重算。
        // 删除会同时毁掉关联字段的值, 所以只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CONTRACT.getKey(), deleteIds, orgId);
        contractFieldService.deleteByResourceIds(deleteIds);
        contractMapper.deleteByIds(deleteIds);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(deleteIds);
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(ContractSnapshot::getContractId, deleteIds);
        deleteBusinessSnapshots(wrapper);
        // 删完再重算, 此时被删的那批已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        List<LogDTO> logs = permittedContracts.stream()
                .filter(contract -> deleteIds.contains(contract.getId()))
                .map(contract -> new LogDTO(orgId, contract.getId(), userId, LogType.DELETE,
                        LogModule.CONTRACT_INDEX, contract.getName()))
                .toList();
        logService.batchAdd(logs);

        // 消息通知: 只对真正删除的这批发送(走审批的那批此刻并未删除)
        permittedContracts.stream()
                .filter(contract -> deleteIds.contains(contract.getId()))
                .forEach(contract -> commonNoticeSendService.sendNoticeByConfig(
                        NotificationConstants.Module.CONTRACT, NotificationConstants.Event.CONTRACT_DELETE,
                        userId, orgId, true, true, contract, null, null, null));
    }

    /**
     * 删除合同
     *
     * @param id 合同ID
     */
    @Override
    @OperationLog(module = LogModule.CONTRACT_INDEX, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        Contract contract = contractMapper.selectByPrimaryKey(id);
        if (contract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }
        checkContractRelated(id);

        // 删除会同时毁掉关联字段的值, 所以「这份合同关联了谁」只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CONTRACT.getKey(), List.of(id), orgId);
        contractFieldService.deleteByResourceId(id);
        contractMapper.deleteByPrimaryKey(id);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));

        //删除快照
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractSnapshot::getContractId, id);
        deleteBusinessSnapshots(wrapper);
        // 删完再重算, 此时被删的那条已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);
        // 添加日志上下文
        OperationLogContext.setResourceName(contract.getName());

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.CONTRACT_DELETE, userId, orgId, true, true,
                contract, null, null, null);
    }

    @Override
    public FormKey getFormKey() {
        return FormKey.CONTRACT;
    }

    /**
     * ⚠️反射调用; 勿修改入参, 返回, 方法名!
     *
     * @param id 合同ID
     * @return 合同详情
     */
    public ContractGetResponse getSnapshot(String id, String orgId) {
        ContractGetResponse response = new ContractGetResponse();
        Contract contract = contractMapper.selectByPrimaryKey(id);
        if (contract == null) {
            return null;
        }
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractSnapshot::getContractId, id);
        ContractSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getContractValue(), ContractGetResponse.class);
            Customer customer = customerBaseMapper.selectByPrimaryKey(contract.getCustomerId());
            if (customer != null) {
                response.setInCustomerPool(customer.getInSharedPool());
                response.setPoolId(customer.getPoolId());
            }
            response.setAlreadyPayAmount(sumContractRecordAmount(id));
            if (Strings.CI.equals(response.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
                Map<String, Boolean> firstNodeApproved = baseService
                        .getApprovingResourceFirstNodeApproved(List.of(response.getId()), orgId);
                response.setFirstApproved(firstNodeApproved.get(response.getId()));
                response.setSubmitterId(baseService.getApprovingResourceSubmitterId(response.getId()));
            }
        }
        response.setApproved(contract.getApproved());
        return response;
    }

    /**
     * 合同列表
     */
    public PagerWithOption<List<ContractListResponse>> list(ContractPageRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission, Boolean source) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ContractListResponse> list = extContractMapper.list(request, orgId, userId, deptDataPermission, source);
        List<ContractListResponse> results = buildList(list, orgId);
        ModuleFormConfigDTO customerFormConfig = getFormConfig(orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(list, results, customerFormConfig);

        return PageUtils.setPageInfoWithOption(page, results, optionMap);
    }

    private Map<String, List<OptionDTO>> buildOptionMap(List<ContractListResponse> list,
            List<ContractListResponse> buildList,
            ModuleFormConfigDTO formConfig) {
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                ContractListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig, moduleFieldValues);
        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                ContractListResponse::getOwner, ContractListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CONTRACT_OWNER.getBusinessKey(), ownerFieldOption);
        return optionMap;
    }

    private ModuleFormConfigDTO getFormConfig(String orgId) {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CONTRACT.getKey(), orgId);
    }

    public List<ContractListResponse> buildList(List<ContractListResponse> list, String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }

        List<String> contractIds = list.stream().map(ContractListResponse::getId)
                .collect(Collectors.toList());
        Map<String, List<BaseModuleFieldValue>> contractFiledMap = contractFieldService.getResourceFieldMap(contractIds,
                true);
        Map<String, List<BaseModuleFieldValue>> resolvefieldValueMap = contractFieldService.setBusinessRefFieldValue(
                list, moduleFormService.getFlattenFormFields(FormKey.CONTRACT.getKey(), orgId), contractFiledMap);

        List<String> ownerIds = list.stream()
                .map(ContractListResponse::getOwner)
                .distinct()
                .toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(ownerIds);
        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        Map<String, String> stageNameMap = extContractStageConfigMapper.getStageConfigList(orgId).stream()
                .collect(Collectors.toMap(StageConfigResponse::getId,
                        StageConfigResponse::getName));

        List<String> approvingResourceIds = list.stream()
                .filter(item -> Strings.CI.contains(item.getApprovalStatus(), ApprovalStatus.APPROVING.name()))
                .map(ContractListResponse::getId).toList();
        Map<String, Boolean> firstNodeApprovedMap = baseService
                .getApprovingResourceFirstNodeApproved(approvingResourceIds, orgId);
        // 提审人仅存在于审批中的合同, 非审批中状态无需查询审批实例, 统一返回空
        Map<String, String> submitterIdMap = baseService.getApprovingResourceSubmitterIds(approvingResourceIds);

        list.forEach(item -> {
            item.setOwnerName(userNameMap.get(item.getOwner()));
            UserDeptDTO userDeptDTO = userDeptMap.get(item.getOwner());
            if (userDeptDTO != null) {
                item.setDepartmentId(userDeptDTO.getDeptId());
                item.setDepartmentName(userDeptDTO.getDeptName());
            }
            item.setStageName(stageNameMap.get(item.getStage()));
            // 获取自定义字段
            List<BaseModuleFieldValue> contractFields = resolvefieldValueMap.get(item.getId());
            item.setModuleFields(contractFields);
            item.setFirstApproved(firstNodeApprovedMap.get(item.getId()));
            item.setSubmitterId(submitterIdMap.get(item.getId()));
        });
        return baseService.setCreateAndUpdateUserName(list);
    }

    /**
     * 获取表单快照
     */
    public ModuleFormConfigDTO getFormSnapshot(String id, String orgId) {
        ModuleFormConfigDTO moduleFormConfigDTO = new ModuleFormConfigDTO();
        Contract contract = contractMapper.selectByPrimaryKey(id);
        if (contract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }
        LambdaQueryWrapper<ContractSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractSnapshot::getContractId, id);
        ContractSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            moduleFormConfigDTO = JSON.parseObject(snapshot.getContractProp(), ModuleFormConfigDTO.class);
        } else {
            moduleFormConfigDTO = moduleFormCacheService.getBusinessFormConfig(FormKey.CONTRACT.getKey(), orgId);
        }
        return moduleFormConfigDTO;
    }

    public ResourceTabEnableDTO getTabEnableConfig(String userId, String orgId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(userId, orgId);
        return PermissionUtils.getTabEnableConfig(userId, PermissionConstants.CONTRACT_READ, rolePermissions);
    }

    /**
     * 更新合同状态
     */
    @OperationLog(module = LogModule.CONTRACT_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.CONTRACT, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public void updateStage(ContractStageRequest request, String userId, String orgId) {
        Contract oldContract = contractMapper.selectByPrimaryKey(request.getId());
        if (oldContract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }

        if (!stageAdvancedConfigService.checkStage(oldContract.getStage(), request.getStage(),
                FormKey.CONTRACT.getKey())) {
            return;
        }
        List<BaseModuleFieldValue> originCustomerFields = contractFieldService
                .getModuleFieldValuesByResourceId(request.getId());

        Contract newContract = BeanUtils.copyBean(new Contract(), oldContract);
        newContract.setStage(request.getStage());
        if (StringUtils.isNotBlank(request.getVoidReason())) {
            newContract.setVoidReason(request.getVoidReason());
        }
        newContract.setUpdateUser(userId);
        newContract.setUpdateTime(System.currentTimeMillis());
        contractMapper.update(newContract);

        updateFieldAndSnapshot(newContract, request.getFields(), userId);

        Contract contract = contractMapper.selectByPrimaryKey(request.getId());
        List<BaseModuleFieldValue> newFields = contractFieldService
                .getModuleFieldValuesByResourceId(request.getId());
        // 合同阶段非表单字段, 无法由字段值解析, 单独注入模板占位符: stage=合同阶段, stageName=阶段显示名
        Map<String, Object> stageNameMap = extContractStageConfigMapper.getStageConfigList(orgId).stream()
                .collect(Collectors.toMap(StageConfigResponse::getId, StageConfigResponse::getName));
        Map<String, Object> oldValues = new HashMap<>(3);
        oldValues.put("stage", oldContract.getStage());
        oldValues.put("name", contract.getName());
        oldValues.put("owner", contract.getOwner());

        Map<String, Object> newValue = new HashMap<>(3);
        newValue.put("stage", contract.getStage());
        newValue.put("name", contract.getName());
        newValue.put("owner", contract.getOwner());

        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.CONTRACT)
                .action(NotificationConstants.Event.CONTRACT_UPDATE)
                .operatorId(userId)
                .organizationId(orgId)
                .resourceId(contract.getId())
                .resourceName(contract.getName())
                .paramMap(Map.of("fieldId", Translator.get("log.contractStage"), "fieldValue",
                        stageNameMap.getOrDefault(request.getStage(), request.getStage())))
                .oldValues(oldValues)
                .newValues(newValue)
                .excludeSelf(true)
                .eventOnly(false)
                .build());

        baseService.handleUpdateLogWithSubTable(oldContract, contract, originCustomerFields, newFields,
                request.getId(), contract.getName(), Translator.get("products_info"), getFormConfig(orgId));
    }

    private void updateFieldAndSnapshot(Contract contract, List<BaseModuleFieldValue> requestFields, String userId) {
        if (CollectionUtils.isNotEmpty(requestFields)) {
            ModuleFormConfigDTO businessFormConfig = moduleFormCacheService
                    .getBusinessFormConfig(FormKey.CONTRACT.getKey(), contract.getOrganizationId());
            List<BaseField> fields = businessFormConfig.getFields();
            List<BaseModuleFieldValue> storedFields = contractFieldService
                    .getModuleFieldValuesByResourceIdStrict(contract.getId());
            List<BaseModuleFieldValue> origins = getAttachmentOriginFields(contract.getId(), storedFields);
            List<BaseModuleFieldValue> normalizedFields = storedFields.stream()
                    .map(field -> new BaseModuleFieldValue(field.getFieldId(), field.getFieldValue()))
                    .collect(Collectors.toCollection(ArrayList::new));
            contractFieldService.normalizeAttachmentReferences(contract.getOrganizationId(), contract.getId(),
                    normalizedFields, origins);
            List<BaseModuleFieldValue> updatedFields = new ArrayList<>(requestFields);
            Set<String> requestedIds = requestFields.stream().map(BaseModuleFieldValue::getFieldId)
                    .collect(Collectors.toSet());
            for (int i = 0; i < storedFields.size(); i++) {
                BaseModuleFieldValue normalized = normalizedFields.get(i);
                if (!requestedIds.contains(normalized.getFieldId())
                        && !Objects.equals(storedFields.get(i).getFieldValue(), normalized.getFieldValue())) {
                    updatedFields.add(normalized);
                }
            }
            contractFieldService.normalizeAttachmentReferences(contract.getOrganizationId(), contract.getId(),
                    updatedFields, origins);
            updatedFields.forEach(field -> {
                BaseField baseField = fields.stream()
                        .filter(customField -> customField.getId().equals(field.getFieldId())).findFirst().orElse(null);
                ResourceBatchEditRequest updateRequest = new ResourceBatchEditRequest();
                updateRequest.setIds(List.of(contract.getId()));
                updateRequest.setFieldId(field.getFieldId());
                updateRequest.setFieldValue(field.getFieldValue());
                contractFieldService.batchUpdate(updateRequest, baseField, List.of(contract), Contract.class,
                        LogModule.CONTRACT_INDEX, extContractMapper::batchUpdate, userId, contract.getOrganizationId(),
                        false);
            });
            // 所有字段写入后统一同步附件，保留本次未修改的其他附件字段。
            Map<String, BaseModuleFieldValue> fieldValueMap = updatedFields.stream()
                    .collect(Collectors.toMap(BaseModuleFieldValue::getFieldId, Function.identity(), (v1, v2) -> v2));
            contractFieldService.processAttachmentFields(contract.getOrganizationId(), contract.getId(), userId,
                    fields, fieldValueMap);
        }
        ContractSnapshot snapshotCriteria = new ContractSnapshot();
        snapshotCriteria.setContractId(contract.getId());
        ContractSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        if (snapshot != null) {
            ModuleFormConfigDTO orderFormConfig = getFormConfig(contract.getOrganizationId());
            List<BaseModuleFieldValue> orderFields = contractFieldService
                    .getModuleFieldValuesByResourceId(contract.getId());
            Contract newContract = contractMapper.selectByPrimaryKey(contract.getId());
            ContractGetResponse snapshotRes = get(newContract, orderFields, orderFormConfig);
            snapshot.setContractValue(JSON.toJSONString(snapshotRes));
            snapshotBaseMapper.update(snapshot);
            syncBusinessSnapshot(OrganizationContext.getOrganizationId(), snapshot);
        }
    }

    private void updateStatusSnapshot(String id, String stage, String approvalStatus) {
        LambdaQueryWrapper<ContractSnapshot> delWrapper = new LambdaQueryWrapper<>();
        delWrapper.eq(ContractSnapshot::getContractId, id);
        List<ContractSnapshot> contractSnapshots = snapshotBaseMapper.selectListByLambda(delWrapper);
        ContractSnapshot first = contractSnapshots.getFirst();
        if (first != null) {
            ContractGetResponse response = JSON.parseObject(first.getContractValue(), ContractGetResponse.class);
            if (StringUtils.isNotBlank(stage)) {
                response.setStage(stage);
            }
            if (StringUtils.isNotBlank(approvalStatus)) {
                response.setApprovalStatus(approvalStatus);
            }
            first.setContractValue(JSON.toJSONString(response));
            snapshotBaseMapper.update(first);
        }
    }

    /**
     * ⚠️反射调用: 由审批执行操作统一调用, 勿修改
     *
     * @param param 参数
     */
    public void updateSnapshotApprovalStatus(ResourceSnapshotApprovalParam param) {
        ContractSnapshot snapshotCriteria = new ContractSnapshot();
        snapshotCriteria.setContractId(param.getResourceId());
        ContractSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        if (snapshot != null) {
            ContractGetResponse response = JSON.parseObject(snapshot.getContractValue(), ContractGetResponse.class);
            response.setApprovalStatus(param.getApprovalStatus());
            snapshot.setContractValue(JSON.toJSONString(response));
            snapshotBaseMapper.update(snapshot);
        }
    }

    @Override
    public String getPreUpdateSnapshotData(String resourceId, String userId, String orgId) {
        Contract contract = contractMapper.selectByPrimaryKey(resourceId);
        if (contract == null) {
            return null;
        }
        List<BaseModuleFieldValue> contractFields = contractFieldService.getModuleFieldValuesByResourceIdStrict(
                resourceId);
        contractFieldService.normalizeAttachmentReferences(orgId, resourceId, contractFields,
                getAttachmentOriginFields(resourceId, contractFields));
        ContractApprovalSnapshotRequest snapshotReq = BeanUtils.copyBean(new ContractApprovalSnapshotRequest(),
                contract);
        snapshotReq.setAmount(contract.getAmount() != null ? contract.getAmount().toString() : null);
        ModuleFormConfigDTO contractFormConfig = getFormConfig(contract.getOrganizationId());
        snapshotReq.setModuleFormConfigDTO(contractFormConfig);
        // 获取模块字段
        moduleFormService.processBusinessFieldValues(snapshotReq, contractFields, contractFormConfig);
        return JSON.toJSONString(snapshotReq);
    }

    @Override
    public void revertToSnapshot(String resourceId, String userId, String orgId, String snapshotData) {
        ContractApprovalSnapshotRequest request = JSON.parseObject(snapshotData,
                ContractApprovalSnapshotRequest.class);
        if (request == null) {
            return;
        }
        // 兼容修复前已保存的审批快照，仅清理该快照原有且已经失效的附件引用。
        List<BaseModuleFieldValue> snapshotFields = request.getModuleFields() == null ? List.of()
                : request.getModuleFields();
        contractFieldService.normalizeAttachmentReferences(orgId, resourceId, snapshotFields,
                snapshotFields.stream()
                        .map(field -> new BaseModuleFieldValue(field.getFieldId(), field.getFieldValue()))
                        .toList());
        HitApprovalAspect.executeSnapshotRevert(() ->
                CommonBeanFactory.getBean(ContractService.class).update(request, userId, orgId));
        // 阶段变更不走编辑接口, 需按快照单独回退
        revertStage(request, userId);
    }

    /**
     * 回退阶段变更
     * <p>
     * 阶段不在编辑请求的可变更字段内, 编辑回退不会带上阶段, 故按编辑前快照单独还原;
     * 回到非作废阶段时同时清空作废原因。
     *
     * @param request 编辑前快照
     * @param userId  用户ID
     */
    private void revertStage(ContractApprovalSnapshotRequest request, String userId) {
        if (request == null || StringUtils.isBlank(request.getStage())) {
            return;
        }
        Contract current = contractMapper.selectByPrimaryKey(request.getId());
        if (current == null || Strings.CI.equals(current.getStage(), request.getStage())) {
            return;
        }
        boolean voidStage = Strings.CI.equals(request.getStage(), ContractStage.VOID.name());
        extContractMapper.revertStageByApproval(request.getId(), request.getStage(),
                voidStage ? current.getVoidReason() : null, userId, System.currentTimeMillis());
        // 编辑回退时刷新的业务快照里还带着变更后的阶段, 按回退后的数据再刷一次
        updateFieldAndSnapshot(current, List.of(), userId);
    }

    /**
     * ⚠️反射调用: 由审批执行后置操作统一调用, 勿修改
     *
     * @param postFieldParam 参数
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void updateApprovalPostField(ResourceApprovalPostUpdateParam postFieldParam) {
        ModuleFormConfigDTO formConfig = getFormConfig(OrganizationContext.getOrganizationId());
        List<BaseField> fields = formConfig.getFields();
        Map<String, BaseField> fieldConfigMap = fields.stream().collect(Collectors.toMap(BaseField::getId, f -> f));
        Contract contract = contractMapper.selectByPrimaryKey(postFieldParam.getResourceId());
        // 保存原始数据用于日志记录
        Contract originContract = BeanUtils.copyBean(new Contract(), contract);
        List<BaseModuleFieldValue> originFields = contractFieldService
                .getModuleFieldValuesByResourceId(postFieldParam.getResourceId());
        List<ContractField> contractFields = new ArrayList<>();
        List<ContractFieldBlob> contractFieldBlobs = new ArrayList<>();
        ContractSnapshot snapshotCriteria = new ContractSnapshot();
        snapshotCriteria.setContractId(postFieldParam.getResourceId());
        ContractSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        ContractGetResponse response = new ContractGetResponse();
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getContractValue(), ContractGetResponse.class);
        }

        List<ResourceApprovalFieldUpdateParam> postParams = postFieldParam.getFields();
        ResourceApprovalFieldUpdateParam stageField = postParams.stream()
                .filter(param -> Strings.CS.equals(param.getFieldId(), "stage") && param.getFieldValue() != null)
                .findFirst().orElse(null);
        boolean stageFlag = handleStageSetting(stageField, contract, postFieldParam);

        for (ResourceApprovalFieldUpdateParam fieldUpdateParam : postParams) {
            if (Strings.CS.equals(fieldUpdateParam.getFieldId(), "stage") && fieldUpdateParam.getFieldValue() != null
                    && stageFlag) {
                contractFieldService.setResourceFieldValue(contract, "stage", fieldUpdateParam.getFieldValue());
                continue;
            }
            if (!fieldConfigMap.containsKey(fieldUpdateParam.getFieldId())
                    || fieldUpdateParam.getFieldValue() == null) {
                continue;
            }
            BaseField fieldConfig = fieldConfigMap.get(fieldUpdateParam.getFieldId());
            AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                    .getResolver(fieldConfig.getType());
            if (fieldConfig.hasBusinessKey()) {
                // 业务主表字段
                contractFieldService.setResourceFieldValue(contract, fieldConfig.getBusinessKey(),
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
                    contractFieldService.getResourceFieldBlobMapper()
                            .deleteByLambda(new LambdaQueryWrapper<ContractFieldBlob>()
                                    .eq(ContractFieldBlob::getFieldId, fieldUpdateParam.getFieldId())
                                    .eq(ContractFieldBlob::getResourceId, postFieldParam.getResourceId()));
                    ContractFieldBlob field = new ContractFieldBlob();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    contractFieldBlobs.add(field);
                } else {
                    // 自定义表
                    contractFieldService.getResourceFieldMapper().deleteByLambda(new LambdaQueryWrapper<ContractField>()
                            .eq(ContractField::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(ContractField::getResourceId, postFieldParam.getResourceId()));
                    ContractField field = new ContractField();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    contractFields.add(field);
                }
            }
        }
        contractMapper.updateById(contract);
        if (CollectionUtils.isNotEmpty(contractFields)) {
            contractFieldService.getResourceFieldMapper().batchInsert(contractFields);
        }
        if (CollectionUtils.isNotEmpty(contractFieldBlobs)) {
            contractFieldService.getResourceFieldBlobMapper().batchInsert(contractFieldBlobs);
        }
        // 更新快照
        if (snapshot != null) {
            ContractGetResponse snapshotRes = get(contract, response.getModuleFields(), formConfig);
            snapshot.setContractValue(JSON.toJSONString(snapshotRes));
            snapshotBaseMapper.update(snapshot);
            syncBusinessSnapshot(OrganizationContext.getOrganizationId(), snapshot);
        }
        // 记录审批后置字段更新日志
        baseService.handleUpdateLogWithSubTable(originContract, contract, originFields,
                contractFieldService.getModuleFieldValuesByResourceId(postFieldParam.getResourceId()),
                postFieldParam.getResourceId(), contract.getName(), Translator.get("products_info"), formConfig);
        // 从 OperationLogContext 中获取日志信息并手动记录
        LogContextInfo contextInfo = OperationLogContext.getContext();
        if (contextInfo != null) {
            String orgId = OrganizationContext.getOrganizationId();
            LogDTO logDTO = new LogDTO(orgId, postFieldParam.getResourceId(), postFieldParam.getOperator(),
                    LogType.UPDATE, LogModule.CONTRACT_INDEX, contract.getName());
            logDTO.setOriginalValue(contextInfo.getOriginalValue());
            logDTO.setModifiedValue(contextInfo.getModifiedValue());
            logService.add(logDTO);
            OperationLogContext.clear();
        }
    }

    /**
     * 审批后置操作更新阶段配置
     */
    private boolean handleStageSetting(ResourceApprovalFieldUpdateParam stageField, Contract originContract,
            ResourceApprovalPostUpdateParam postFieldParam) {
        if (stageField == null) {
            return true;
        }
        try {
            if (!stageAdvancedConfigService.checkStage(originContract.getStage(), stageField.getFieldValue().toString(),
                    FormKey.CONTRACT.getKey())) {
                return true;
            }
        } catch (Exception e) {
            return false;
        }
        StageConfigResponse first = extContractStageConfigMapper.getStageConfigList(originContract.getOrganizationId())
                .getFirst();
        if (Strings.CI.equals(first.getCirculationType(), CirculationTypeEnum.ADVANCED.name())) {
            StageAdvancedConfig config = extStageAdvancedConfigMapper.getConfigByOriginAndTarget(
                    originContract.getStage(), stageField.getFieldValue().toString(), FormKey.CONTRACT.name());
            if (config == null || config.getFieldConfig() == null) {
                return true;
            }
            List<CirculationFieldValue> circulationFieldValues = JSON.parseObject(config.getFieldConfig(),
                    new TypeReference<>() {
                    });
            List<ResourceApprovalFieldUpdateParam> fields = new ArrayList<>();
            circulationFieldValues.forEach(field -> {
                if (Strings.CI.equals(field.getValueType(), CirculationFieldValueTypeEnum.FIXED_VALUE.name())) {
                    if (field.getFieldValue() != null) {
                        ResourceApprovalFieldUpdateParam param = new ResourceApprovalFieldUpdateParam();
                        param.setEnable(true);
                        param.setFieldId(field.getFieldId());
                        param.setFieldValue(field.getFieldValue());
                        fields.add(param);
                    }
                }
            });
            List<ResourceApprovalFieldUpdateParam> newFields = Optional.ofNullable(postFieldParam.getFields())
                    .map(ArrayList::new)
                    .orElseGet(ArrayList::new);
            newFields.addAll(fields);
            postFieldParam.setFields(newFields);
        }
        return true;
    }

    public CustomerContractStatisticResponse calculateContractStatisticByCustomerId(String customerId, String userId,
            String orgId, DeptDataPermissionDTO deptDataPermission) {
        return extContractMapper.calculateContractStatisticByCustomerId(customerId, userId, orgId, deptDataPermission);
    }

    /**
     * 客户详情 POST 已加入路径中的客户条件，合同总额和自定义汇总使用同一批筛选结果。
     */
    public CustomerContractStatisticResponse customerListStatistic(ListStatisticRequest request, String userId,
            String orgId, DeptDataPermissionDTO permission) {
        var result = listStatisticService.query(FormKey.CONTRACT, request, userId, orgId, permission, extContractMapper);
        CustomerContractStatisticResponse response = new CustomerContractStatisticResponse();
        response.setTotalAmount(result.amount());
        response.setAggregateValues(result.aggregateValues());
        return response;
    }

    public String getContractName(String id) {
        Contract contract = contractMapper.selectByPrimaryKey(id);
        return Optional.ofNullable(contract).map(Contract::getName).orElse(null);
    }

    public Contract selectByPrimaryKey(String id) {
        return contractMapper.selectByPrimaryKey(id);
    }

    /**
     * 通过名称获取合同集合
     *
     * @param names 名称集合
     * @return 合同集合
     */
    public List<Contract> getContractListByNames(List<String> names) {
        LambdaQueryWrapper<Contract> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(Contract::getName, names);
        return contractMapper.selectListByLambda(lambdaQueryWrapper);
    }

    /**
     * 计算合同已回款金额
     *
     * @param contractId 合同ID
     * @return 已回款金额
     */
    private BigDecimal sumContractRecordAmount(String contractId) {
        LambdaQueryWrapper<ContractPaymentRecord> paymentRecordWrapper = new LambdaQueryWrapper<>();
        paymentRecordWrapper.eq(ContractPaymentRecord::getContractId, contractId);
        List<ContractPaymentRecord> contractPaymentRecords = contractPaymentRecordMapper
                .selectListByLambda(paymentRecordWrapper);
        if (CollectionUtils.isNotEmpty(contractPaymentRecords)) {
            return contractPaymentRecords.stream()
                    .map(ContractPaymentRecord::getRecordAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        } else {
            return BigDecimal.ZERO;
        }
    }

    /**
     * 批量更新合同
     *
     * @param request        批量编辑参数
     * @param userId         当前用户ID
     * @param organizationId 当前组织ID
     */
    public BatchAffectReasonResponse batchUpdate(ResourceBatchEditRequest request, String userId,
            String organizationId) {
        BaseField field = contractFieldService.getAndCheckBatchUpdateField(request, organizationId);
        List<Contract> originContracts = contractMapper.selectByIds(request.getIds());
        if (CollectionUtils.isEmpty(originContracts)) {
            return BatchAffectReasonResponse.builder().success(0).fail(0).skip(0)
                    .errorMessages(Translator.get("contract.not.exist")).build();
        }

        // 校验状态权限，过滤出有权限操作的合同
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.CONTRACT.getValue(),
                originContracts,
                PermissionConstants.CONTRACT_UPDATE,
                organizationId,
                Contract::getId,
                Contract::getApprovalStatus);

        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(originContracts.size()).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }
        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        approvalResourceService.batchEditTriggerApproval(permittedIds, request.getFieldId(), FormKey.CONTRACT,
                organizationId, userId, field.getName(), request.getFieldValue());
        List<Contract> permittedContracts = originContracts.stream()
                .filter(c -> permittedIds.contains(c.getId()))
                .collect(Collectors.toList());

        ResourceBatchEditRequest filteredRequest = new ResourceBatchEditRequest();
        filteredRequest.setIds(permittedIds);
        filteredRequest.setFieldId(request.getFieldId());
        filteredRequest.setFieldValue(request.getFieldValue());

        // 统计字段: 批量编辑只改一个字段, 改的若是关联字段, 下面这批合同的关联关系会整批换人 ——
        // 换之前它们指向的宿主得先捕下来, 否则那些宿主的统计值会一直偏大; 改的不是关联字段时
        // 这一步在服务内部直接短路, 只多一次反查。用 permittedIds: 没权限的那些根本没被写
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHostsForFieldChange(
                FormKey.CONTRACT.getKey(), request.getFieldId(), permittedIds, organizationId);
        // 通知需要改前改后的字段值: 自定义字段在下面会被整批覆盖, 先把改前的值取出来
        Map<String, List<BaseModuleFieldValue>> originFieldMap = contractFieldService
                .getResourceFieldMap(permittedIds, true);
        contractFieldService.batchUpdate(filteredRequest, field, permittedContracts, Contract.class,
                LogModule.CONTRACT_INDEX, extContractMapper::batchUpdate, userId, organizationId, true);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, permittedIds);

        // 批量更新后重建每条合同的快照
        ModuleFormConfigDTO moduleFormConfigDTO = getFormConfig(organizationId);
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);

        // 批量删除旧快照（1次）
        LambdaQueryWrapper<ContractSnapshot> delWrapper = new LambdaQueryWrapper<>();
        delWrapper.in(ContractSnapshot::getContractId, permittedIds);
        deleteBusinessSnapshots(delWrapper);

        // 批量重新获取最新合同数据，因为业务字段已更新（1次替代N次）
        List<Contract> latestContracts = contractMapper.selectByIds(permittedIds);
        Map<String, Contract> latestContractMap = latestContracts.stream()
                .collect(Collectors.toMap(Contract::getId, c -> c));

        // 批量获取所有合同的自定义字段值（1次替代N次）
        Map<String, List<BaseModuleFieldValue>> fieldMap = contractFieldService.getResourceFieldMap(permittedIds, true);

        // 逐条构建快照，批量写入
        List<ContractSnapshot> snapshots = new ArrayList<>();
        for (String id : permittedIds) {
            Contract contract = latestContractMap.get(id);
            if (contract == null) {
                continue;
            }
            List<BaseModuleFieldValue> contractFields = fieldMap.getOrDefault(id, Collections.emptyList());
            List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(contractFields,
                    moduleFormConfigDTO, contractFieldService, id);
            ContractGetResponse response = get(contract, resolveFieldValues, moduleFormConfigDTO);
            // 过滤空值（与 saveSnapshot 保持一致）
            if (CollectionUtils.isNotEmpty(response.getModuleFields())) {
                response.setModuleFields(response.getModuleFields().stream()
                        .filter(f -> f.getFieldValue() != null && StringUtils.isNotBlank(f.getFieldValue().toString())
                                && !"[]".equals(f.getFieldValue().toString()))
                        .toList());
            }
            ContractSnapshot snapshot = new ContractSnapshot();
            snapshot.setId(IDGenerator.nextStr());
            snapshot.setContractId(id);
            snapshot.setContractProp(JSON.toJSONString(saveModuleFormConfigDTO));
            snapshot.setContractValue(JSON.toJSONString(response));
            snapshots.add(snapshot);
        }
        if (CollectionUtils.isNotEmpty(snapshots)) {
            snapshotBaseMapper.batchInsert(snapshots);
            snapshots.forEach(snapshot -> syncBusinessSnapshot(organizationId, snapshot));
        }

        // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
        Map<String, Contract> originContractMap = originContracts.stream()
                .collect(Collectors.toMap(Contract::getId, c -> c));
        permittedIds.forEach(id -> {
            Contract oldContract = originContractMap.get(id);
            Contract newContract = latestContractMap.get(id);
            if (oldContract == null || newContract == null) {
                return;
            }
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                    NotificationConstants.Event.CONTRACT_UPDATE, userId, organizationId, true, false,
                    oldContract, originFieldMap.get(id), newContract, fieldMap.get(id));
        });

        return BatchAffectReasonResponse.builder().success(permittedIds.size())
                .fail(originContracts.size() - permittedIds.size()).skip(0)
                .errorMessages(Translator.get("batch.update.reason")).build();
    }

    /**
     * 校验合同是否存在关联数据
     *
     * @param contractId 合同ID
     */
    private void checkContractRelated(String contractId) {
        LambdaQueryWrapper<ContractPaymentRecord> recordWrapper = new LambdaQueryWrapper<>();
        recordWrapper.eq(ContractPaymentRecord::getContractId, contractId);
        List<ContractPaymentRecord> contractPaymentRecords = contractPaymentRecordMapper
                .selectListByLambda(recordWrapper);
        if (CollectionUtils.isNotEmpty(contractPaymentRecords)) {
            throw new GenericException(Translator.get("contract.has.payment.record"));
        }
        if (extContractInvoiceMapper.hasContractInvoice(contractId)) {
            throw new GenericException(Translator.get("contract.has.invoice.cannot.delete"));
        }
    }

    /**
     * 统计
     */
    public ContractStatisticResponse searchStatistic(BaseCondition request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        if (request instanceof ListStatisticRequest statistic
                && CollectionUtils.isNotEmpty(statistic.getAggregateFields())) {
            return listStatisticService.aggregate(FormKey.CONTRACT, statistic, userId, orgId,
                    deptDataPermission, extContractMapper, new ContractStatisticResponse());
        }
        ContractStatisticResponse response = extContractMapper.searchStatistic(request, orgId, userId,
                deptDataPermission);
        return Optional.ofNullable(response).orElse(new ContractStatisticResponse());
    }

    /**
     * 通过ID集合获取合同名称
     *
     * @param ids id集合
     * @return 合同名称
     */
    public Object getContractNameByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return StringUtils.EMPTY;
        }
        List<Contract> contracts = contractMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(contracts)) {
            List<String> names = contracts.stream().map(Contract::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    /**
     * 阶段看板排序
     * <p>
     * 阶段未变化时只是同列排序, 不触发审批; 跨列换阶段属于业务阶段变更, 走编辑审批流。
     */
    public void sort(StageSortRequest request, String userId) {
        //拖拽节点
        Contract contract = contractMapper.selectByPrimaryKey(request.getDragNodeId());
        if (contract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }
        if (Strings.CI.equals(contract.getStage(), request.getStage())) {
            doSort(request, contract, userId);
            return;
        }
        // 自调用不走代理, 需从容器取代理对象才能命中审批切面
        CommonBeanFactory.getBean(ContractService.class).sortWithApproval(request, userId);
    }

    /**
     * 跨列换阶段的看板排序: 阶段变更需命中编辑审批流, 排序本身照常写入
     */
    @OperationLog(module = LogModule.CONTRACT_INDEX, type = LogType.UPDATE, resourceId = "{#request.dragNodeId}")
    @HitApproval(formKey = FormKey.CONTRACT, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.dragNodeId}", operatorId = "{#userId}")
    public void sortWithApproval(StageSortRequest request, String userId) {
        Contract contract = contractMapper.selectByPrimaryKey(request.getDragNodeId());
        if (contract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }
        final Map<String, String> stageMap = extContractStageConfigMapper
                .getStageConfigList(contract.getOrganizationId()).stream()
                .collect(Collectors.toMap(StageConfigResponse::getId, StageConfigResponse::getName));

        final Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("contractStage", stageMap.get(contract.getStage()));

        // 消息通知: doSort 会就地修改 contract, 先把改前实体与改前字段值记录下来
        String orgId = contract.getOrganizationId();
        Contract oldContract = BeanUtils.copyBean(new Contract(), contract);
        List<BaseModuleFieldValue> originFields = contractFieldService
                .getModuleFieldValuesByResourceId(contract.getId());

        doSort(request, contract, userId);

        // 消息通知: 跨列换阶段按编辑发送, 阶段未实际变更(如被阶段配置拦截)则不发送
        Contract newContract = contractMapper.selectByPrimaryKey(contract.getId());
        if (newContract != null && !Strings.CI.equals(oldContract.getStage(), newContract.getStage())) {
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                    NotificationConstants.Event.CONTRACT_UPDATE, userId, orgId, true, false,
                    oldContract, originFields, newContract,
                    contractFieldService.getModuleFieldValuesByResourceId(contract.getId()));
        }

        // 阶段变更记录: 审批实例按变更字段匹配节点条件时依赖此处写入的日志上下文
        final Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("contractStage", stageMap.get(request.getStage()));

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(contract.getName())
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }

    private void doSort(StageSortRequest request, Contract contract, String userId) {
        Long pos = DEFAULT_POS;
        if (StringUtils.isNotBlank(request.getDropNodeId())) {
            //放入节点
            Contract dropNode = contractMapper.selectByPrimaryKey(request.getDropNodeId());
            pos = dropNode.getPos();
            if (request.getDropPosition() == -1) {
                extContractMapper.moveUpStageContract(pos, request.getStage(), DEFAULT_POS);
                pos = pos + 1;
            } else {
                extContractMapper.moveDownStageContract(pos, request.getStage(), DEFAULT_POS);
            }
        }

        if (!stageAdvancedConfigService.checkStage(contract.getStage(), request.getStage(),
                FormKey.CONTRACT.getKey())) {
            return;
        }

        contract.setPos(pos);
        contract.setStage(request.getStage());
        contractMapper.updateById(contract);
        updateFieldAndSnapshot(contract, request.getFields(), userId);
    }

    /**
     * 处理旧版本审批状态 (APPROVING => NONE)
     */
    public void handleOldApprovalData() {
        List<Contract> contracts = contractMapper.selectListByLambda(
                new LambdaQueryWrapper<Contract>().eq(Contract::getApprovalStatus, ApprovalStatus.APPROVING.name()));
        contracts.forEach(contract -> {
            ResourceSnapshotApprovalParam param = ResourceSnapshotApprovalParam.builder().resourceId(contract.getId())
                    .approvalStatus(ApprovalStatus.NONE.name()).build();
            updateSnapshotApprovalStatus(param);
        });
        extContractMapper.updateOldApprovalStatusNone();
    }

    /**
     * 下载导入模板
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response,
                EasyExcelExporter.processDuplicateLastLevelHeads(
                        moduleFormService.getCustomImportHeadsNoRef(FormKey.CONTRACT.getKey(), currentOrg)),
                Translator.get("contract.import_tpl.name"),
                Translator.get(SheetKey.DATA), Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(
                        moduleFormService.getAllCustomImportFields(FormKey.CONTRACT.getKey(), currentOrg)),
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
     * 检查导入的文件
     *
     * @param file       文件
     * @param currentOrg 当前组织
     * @return 检查信息
     */
    private ImportResponse checkImportExcel(MultipartFile file, String importType, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(
                    FormKey.CONTRACT.getKey(),
                    currentOrg);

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
            CustomFieldCheckEventListener eventListener = new CustomFieldCheckEventListener(
                    fields,
                    "contract",
                    "contract_field",
                    currentOrg,
                    mergeCellEventListener.getMergeCellMap(),
                    mergeCellEventListener.getMergeRowDataMap(),
                    importType);

            FastExcelFactory.read(file.getInputStream(), eventListener)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();

            return ImportResponse.builder()
                    .errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess())
                    .failCount(eventListener.getErrList().size())
                    .build();
        } catch (Exception e) {
            log.error("contract import pre-check error: {}", e.getMessage(), e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 价格表导入
     *
     * @param file        导入文件
     * @param currentUser 当前用户
     * @param currentOrg  当前组织
     * @return 导入返回信息
     */
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentUser, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(
                    FormKey.CONTRACT.getKey(),
                    currentOrg);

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

            // 2 实际导入
            CustomFieldImportEventListener<Contract> eventListener = getContractEventListener(
                    currentOrg,
                    currentUser,
                    fields,
                    mergeCellEventListener.getMergeCellMap(),
                    mergeCellEventListener.getMergeRowDataMap(),
                    request);

            FastExcelFactory.read(file.getInputStream(), eventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();

            return ImportResponse.builder()
                    .errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount())
                    .failCount(eventListener.getErrList().size())
                    .build();
        } catch (Exception e) {
            log.error("contract import error: {}", e.getMessage(), e);
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CustomFieldImportEventListener<Contract> getContractEventListener(String currentOrg, String currentUser,
            List<BaseField> fields, Map<Integer, List<CellExtra>> mergeCellMap,
            Map<Integer, Map<Integer, String>> mergeRowDataMap, ImportRequest request) {
        List<StageConfigResponse> stageConfigList = extContractStageConfigMapper.getStageConfigList(currentOrg);
        ModuleFormConfigDTO moduleFormConfigDTO = moduleFormCacheService
                .getBusinessFormConfig(FormKey.CONTRACT.getKey(), currentOrg);
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        long nextPos = getNextPos(currentOrg, stageConfigList.getFirst().getId());
        CustomImportAfterDoConsumer<Contract, BaseResourceSubField> afterDo = (contracts, contractFields,
                contractFieldBlobs) -> {
            List<LogDTO> logs = new ArrayList<>();
            ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
            switch (importType) {
                case ADD -> {
                    String initialApprovalStatus = approvalFlowService.getInitialApprovalStatus(
                            FormKey.CONTRACT.getKey(),
                            currentOrg);
                    Optional<BaseField> serialOptional = fields.stream().filter(
                                    field -> Strings.CI.equals(field.getInternalKey(),
                                            BusinessModuleField.CONTRACT_NO.getKey()))
                            .findAny();
                    //获取当前表单中公式类型输入字段公式包含合同编号的所有字段（排除显示字段中的字段）
                    List<BaseField> formulaFields = serialOptional
                            .map(serial -> serialNumberFormulaService.serialNumberFormulaFields(fields, serial))
                            .orElseGet(List::of);
                    for (int i = 0; i < contracts.size(); i++) {
                        Contract contract = contracts.get(i);
                        if (serialOptional.isPresent()) {
                            String serialNo = serialNumGenerator.generateByRules(
                                    serialNumberRules(contract, (SerialNumberField) serialOptional.get()),
                                    currentOrg, FormKey.CONTRACT.getKey());
                            contract.setNumber(serialNo);
                            fillSerialNumberFormulas(contract, serialOptional.get(), formulaFields, contractFields,
                                    serialNo);
                        }
                        contract.setApprovalStatus(initialApprovalStatus);
                        contract.setStage(stageConfigList.getFirst().getId());
                        contract.setPos(nextPos + i);
                        logs.add(new LogDTO(currentOrg, contract.getId(), currentUser, LogType.ADD,
                                LogModule.CONTRACT_INDEX, contract.getName()));
                    }
                    contractMapper.batchInsert(contracts);
                    contractFieldMapper.batchInsert(
                            contractFields.stream().map(field -> BeanUtils.copyBean(new ContractField(), field))
                                    .toList());
                    contractFieldBlobMapper.batchInsert(contractFieldBlobs.stream()
                            .map(field -> BeanUtils.copyBean(new ContractFieldBlob(), field)).toList());
                    // record logs
                    logService.batchAdd(logs);
                }
                case UPDATE -> {
                    List<String> ids = contracts.stream().map(Contract::getId).toList();
                    if (CollectionUtils.isEmpty(ids)) {
                        break;
                    }
                    //原数据
                    List<Contract> originList = contractMapper.selectByIds(ids);
                    if (CollectionUtils.isEmpty(originList)) {
                        break;
                    }
                    Map<String, Contract> originMaps = originList.stream()
                            .collect(Collectors.toMap(Contract::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> originFieldValueMap = contractFieldService
                            .getResourceFieldMap(ids, true);

                    List<ContractField> insertField = new ArrayList<>();
                    List<ContractFieldBlob> insertFieldBlob = new ArrayList<>();
                    SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                    ExtContractMapper batchMapper = sqlSession.getMapper(ExtContractMapper.class);
                    CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);

                    if (CollectionUtils.isNotEmpty(contracts)) {
                        contracts.forEach(batchMapper::updateContract);
                    }

                    if (CollectionUtils.isNotEmpty(contractFields)) {
                        List<ContractField> fieldList = contractFieldMapper
                                .selectByIds(contractFields.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractField> fieldMap = fieldList.stream()
                                .collect(Collectors.toMap(ContractField::getId, Function.identity()));
                        contractFields.forEach(contractField -> {
                            if (fieldMap.containsKey(contractField.getId())) {
                                commonMapper.updateCustomerField("contract_field", contractField);
                            } else {
                                insertField.add(BeanUtils.copyBean(new ContractField(), contractField));
                            }
                        });
                    }

                    if (CollectionUtils.isNotEmpty(contractFieldBlobs)) {
                        List<ContractFieldBlob> blobList = contractFieldBlobMapper
                                .selectByIds(contractFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractFieldBlob> blobMap = blobList.stream()
                                .collect(Collectors.toMap(ContractFieldBlob::getId, Function.identity()));
                        contractFieldBlobs.forEach(contractFieldBlob -> {
                            if (blobMap.containsKey(contractFieldBlob.getId())) {
                                commonMapper.updateCustomerField("contract_field_blob", contractFieldBlob);
                            } else {
                                insertFieldBlob.add(BeanUtils.copyBean(new ContractFieldBlob(), contractFieldBlob));
                            }
                        });
                    }

                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                    if (CollectionUtils.isNotEmpty(insertField)) {
                        contractFieldMapper.batchInsert(insertField);
                    }
                    if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                        contractFieldBlobMapper.batchInsert(insertFieldBlob);
                    }

                    SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                    currentSession.clearCache();

                    Map<String, Contract> modifiedMaps = contractMapper.selectByIds(ids).stream()
                            .collect(Collectors.toMap(Contract::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = contractFieldService
                            .getResourceFieldMap(ids, true);

                    ids.forEach(id -> {
                        Contract originDate = originMaps.get(id);
                        Contract modifiedDate = modifiedMaps.get(id);
                        baseService.handleUpdateLogWithSubTable(originDate, modifiedDate, originFieldValueMap.get(id),
                                modifiedFieldValueMap.get(id), id, modifiedDate.getName(),
                                Translator.get("products_info"),
                                moduleFormConfigDTO);
                        LogContextInfo contextInfo = OperationLogContext.getContext();
                        if (contextInfo != null) {
                            LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                    LogModule.CONTRACT_INDEX, modifiedDate.getName());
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
                    LambdaQueryWrapper<ContractSnapshot> snapshotQuery = new LambdaQueryWrapper<>();
                    snapshotQuery.in(ContractSnapshot::getContractId,
                            contracts.stream().map(Contract::getId).toList());
                    deleteBusinessSnapshots(snapshotQuery, currentOrg);
                }
                List<ContractGetResponse> contractGetResponses = batchGetSimpleByIds(
                        contracts.stream().map(Contract::getId).toList());
                contractGetResponses.forEach(response -> {
                    // 保存表单配置快照
                    List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(
                            response.getModuleFields(), moduleFormConfigDTO, contractFieldService, response.getId());
                    ContractGetResponse contractGetResponse = get(response, resolveFieldValues, moduleFormConfigDTO);
                    saveSnapshot(response, saveModuleFormConfigDTO, contractGetResponse);
                });
            });
        };

        return new CustomFieldImportEventListener<>(
                fields,
                Contract.class,
                currentOrg,
                currentUser,
                "contract_field",
                "contract_field_blob",
                afterDo,
                2000,
                mergeCellMap,
                mergeRowDataMap,
                request.getImportType());
    }

    /**
     * 生成流水号的规则: 前缀从合同名称里截取。
     * 名称里没有占位符时不替换前缀, 沿用字段自身配置的规则
     */
    private List<String> serialNumberRules(Contract contract, SerialNumberField serialField) {
        String placeholder = "${" + serialField.getName() + "}";
        if (!Strings.CS.contains(contract.getName(), placeholder)) {
            return serialField.getSerialNumberRules();
        }
        return serialField.getSerialNumberRules(serialNumberPrefix(contract.getName(), placeholder));
    }

    /**
     * 截出占位符前面的前缀: 取占位符之前、最后一个 "-" 之后的部分。
     * 名称里没有占位符时返回空串。
     */
    private String serialNumberPrefix(String name, String placeholder) {
        if (StringUtils.isBlank(name) || !name.contains(placeholder)) {
            return StringUtils.EMPTY;
        }
        String before = name.substring(0, name.indexOf(placeholder));
        return before.substring(before.lastIndexOf('-') + 1);
    }

    /**
     * 占位符替换成真实流水号
     */
    private void fillSerialNumberFormulas(Contract contract, BaseField serialField, List<BaseField> formulaFields,
            List<BaseResourceSubField> contractFields, String serialNo) {
        String placeholder = "${" + serialField.getName() + "}";
        String prefixedPlaceholder = serialNumberPrefix(contract.getName(), placeholder) + placeholder;
        BeanWrapper contractWrapper = new BeanWrapperImpl(contract);
        for (BaseField field : formulaFields) {
            if (field.hasBusinessKey()) {
                Object value = contractWrapper.getPropertyValue(field.getBusinessKey());
                if (value != null) {
                    contractWrapper.setPropertyValue(field.getBusinessKey(),
                            replaceSerialPlaceholder(value.toString(), prefixedPlaceholder, placeholder, serialNo));
                }
                continue;
            }
            BaseResourceSubField contractField = contractFields.stream()
                    .filter(item -> Strings.CS.equals(contract.getId(), item.getResourceId())
                            && Strings.CS.equals(field.getId(), item.getFieldId()))
                    .findFirst()
                    .orElse(null);
            if (contractField != null && contractField.getFieldValue() != null) {
                contractField.setFieldValue(replaceSerialPlaceholder(
                        contractField.getFieldValue().toString(), prefixedPlaceholder, placeholder, serialNo));
            }
        }
    }

    private String replaceSerialPlaceholder(String value, String prefixedPlaceholder, String placeholder,
            String serialNo) {
        return value.replace(prefixedPlaceholder, serialNo).replace(placeholder, serialNo);
    }
}
