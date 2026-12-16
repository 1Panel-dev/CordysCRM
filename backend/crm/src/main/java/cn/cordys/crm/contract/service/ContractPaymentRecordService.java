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
import cn.cordys.common.formula.SerialNumberFormulaService;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.domain.ContractPaymentPlan;
import cn.cordys.crm.contract.domain.ContractPaymentRecord;
import cn.cordys.crm.contract.domain.ContractPaymentRecordField;
import cn.cordys.crm.contract.domain.ContractPaymentRecordFieldBlob;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordAddRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordPageRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordStatisticRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordGetResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerPaymentRecordStatisticResponse;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentRecordStatisticRequest;
import cn.cordys.crm.contract.mapper.ExtContractPaymentRecordMapper;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFieldExtService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.cordys.security.SessionUtils;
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
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * @author song-cc-rock
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class ContractPaymentRecordService {

    @Resource
    private SerialNumberFormulaService serialNumberFormulaService;
    @Resource
    private BaseService baseService;
    @Resource
    private LogService logService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ModuleFieldExtService moduleFieldExtService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseMapper<Contract> contractMapper;
    @Resource
    private SerialNumGenerator serialNumGenerator;
    @Resource
    private BaseMapper<ContractPaymentPlan> contractPaymentPlanMapper;
    @Resource
    private BaseMapper<ContractPaymentRecord> contractPaymentRecordMapper;
    @Resource
    private BaseMapper<ContractPaymentRecordField> contractPaymentRecordFieldMapper;
    @Resource
    private BaseMapper<ContractPaymentRecordFieldBlob> contractPaymentRecordFieldBlobMapper;
    @Resource
    private ExtContractPaymentRecordMapper extContractPaymentRecordMapper;
    @Resource
    private ContractPaymentRecordFieldService contractPaymentRecordFieldService;
    @Resource
    private SqlSessionFactory sqlSessionFactory;

    /**
     * 获取回款记录列表
     *
     * @param request            请求参数
     * @param currentUser        当前用户
     * @param currentOrg         当前组织
     * @param deptDataPermission 数据权限
     * @return 回款记录列表
     */
    public PagerWithOption<List<ContractPaymentRecordResponse>> list(ContractPaymentRecordPageRequest request,
            String currentUser, String currentOrg,
            DeptDataPermissionDTO deptDataPermission) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ContractPaymentRecordResponse> list = extContractPaymentRecordMapper.list(request, currentUser, currentOrg,
                deptDataPermission);
        List<ContractPaymentRecordResponse> buildList = buildListExtra(list, currentOrg);
        // 处理自定义字段选项
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(buildList, currentOrg);
        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    @OperationLog(module = LogModule.CONTRACT_PAYMENT_RECORD, type = LogType.ADD, operator = "{#currentUser}")
    public ContractPaymentRecord add(ContractPaymentRecordAddRequest request, String currentUser, String currentOrg) {
        checkContractPaymentAmount(request.getContractId(), request.getRecordAmount(), null);
        ContractPaymentRecord paymentRecord = BeanUtils.copyBean(new ContractPaymentRecord(), request);
        paymentRecord.setId(IDGenerator.nextStr());
        if (StringUtils.isEmpty(paymentRecord.getOwner())) {
            paymentRecord.setOwner(currentUser);
        }
        paymentRecord.setCreateUser(currentUser);
        paymentRecord.setCreateTime(System.currentTimeMillis());
        paymentRecord.setUpdateUser(currentUser);
        paymentRecord.setUpdateTime(System.currentTimeMillis());
        paymentRecord.setOrganizationId(currentOrg);
        // 保存自定义字段值&回款记录
        contractPaymentRecordFieldService.saveModuleField(paymentRecord, currentOrg, currentUser,
                request.getModuleFields(), false);
        contractPaymentRecordMapper.insert(paymentRecord);
        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
                paymentRecord.getId(), currentOrg);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
                paymentRecord.getId(), currentOrg);
        // 日志
        baseService.handleAddLogWithSubTable(paymentRecord, request.getModuleFields(), Translator.get("products_info"),
                moduleFormCacheService.getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg));

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.CONTRACT_RECORD_ADD, currentUser, currentOrg, true, true,
                null, null, paymentRecord, request.getModuleFields());

        return paymentRecord;
    }

    @OperationLog(module = LogModule.CONTRACT_PAYMENT_RECORD, type = LogType.UPDATE, operator = "{#currentUser}")
    public ContractPaymentRecord update(ContractPaymentRecordUpdateRequest request, String currentUser,
            String currentOrg) {
        ContractPaymentRecord oldRecord = contractPaymentRecordMapper.selectByPrimaryKey(request.getId());
        if (oldRecord == null) {
            throw new GenericException(Translator.get("record.not.exist"));
        }
        checkContractPaymentAmount(request.getContractId(), request.getRecordAmount(), oldRecord.getId());
        // 统计字段: 关联字段在下面会被覆盖(主表列与字段值表都是), 改之前先把它当前指向的宿主捕下来 ——
        // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CONTRACT_PAYMENT_RECORD.getKey(), List.of(request.getId()), currentOrg);
        ContractPaymentRecord contractPaymentRecord = BeanUtils.copyBean(new ContractPaymentRecord(), request);
        contractPaymentRecord.setNo(oldRecord.getNo());
        contractPaymentRecord.setUpdateTime(System.currentTimeMillis());
        contractPaymentRecord.setUpdateUser(currentUser);
        contractPaymentRecordMapper.update(contractPaymentRecord);
        if (request.shouldClearRecordEndTime()) {
            extContractPaymentRecordMapper.clearRecordEndTime(request.getId());
        } else if (request.getRecordEndTime() == null) {
            contractPaymentRecord.setRecordEndTime(oldRecord.getRecordEndTime());
        }
        List<BaseModuleFieldValue> oldFvs = contractPaymentRecordFieldService
                .getModuleFieldValuesByResourceId(request.getId());
        updateModuleField(contractPaymentRecord, request.getModuleFields(), currentOrg, currentUser);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
        baseService.handleUpdateLogWithSubTable(oldRecord, contractPaymentRecord, oldFvs, request.getModuleFields(),
                oldRecord.getId(), oldRecord.getName(), Translator.get("products_info"),
                moduleFormCacheService.getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg));

        // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.CONTRACT_RECORD_UPDATE, currentUser, currentOrg, true, false,
                oldRecord, oldFvs, contractPaymentRecord, request.getModuleFields());

        return contractPaymentRecord;
    }

    /**
     * 批量修改一个表单字段，沿用回款金额校验及字段、日志和关联统计的事务处理。
     */
    public void batchUpdate(ResourceBatchEditRequest request, String userId, String orgId) {
        request.setIds(request.getIds().stream().distinct().toList());
        List<ContractPaymentRecord> records = contractPaymentRecordMapper.selectByIds(request.getIds());
        if (records.size() != request.getIds().size()
                || records.stream().anyMatch(record -> !orgId.equals(record.getOrganizationId()))) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        BaseField field = contractPaymentRecordFieldService.getAndCheckBatchUpdateField(request, orgId);
        if (BusinessModuleField.CONTRACT_PAYMENT_RECORD_AMOUNT.getBusinessKey().equals(field.getBusinessKey())) {
            BigDecimal amount = request.getFieldValue() == null ? null
                    : new BigDecimal(request.getFieldValue().toString());
            records.forEach(record -> checkContractPaymentAmount(record.getContractId(), amount, record.getId()));
        } else if (BusinessModuleField.CONTRACT_PAYMENT_RECORD_CONTRACT.getBusinessKey()
                .equals(field.getBusinessKey())) {
            Contract contract = contractMapper.selectByPrimaryKey((String) request.getFieldValue());
            if (contract == null || !orgId.equals(contract.getOrganizationId())) {
                throw new GenericException(Translator.get("contract.not.exist"));
            }
        } else if (BusinessModuleField.CONTRACT_PAYMENT_RECORD_PLAN.getBusinessKey().equals(field.getBusinessKey())
                && StringUtils.isNotBlank((String) request.getFieldValue())) {
            ContractPaymentPlan plan = contractPaymentPlanMapper.selectByPrimaryKey((String) request.getFieldValue());
            if (plan == null || !orgId.equals(plan.getOrganizationId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
        }

        // 关联字段覆盖前保留原宿主，写入后同时刷新新旧宿主的统计值。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHostsForFieldChange(
                FormKey.CONTRACT_PAYMENT_RECORD.getKey(), request.getFieldId(), request.getIds(), orgId);
        // 通知需要改前改后的字段值: 自定义字段在下面会被整批覆盖, 先把改前的值取出来
        Map<String, List<BaseModuleFieldValue>> originFieldMap = contractPaymentRecordFieldService
                .getResourceFieldMap(request.getIds(), true);
        contractPaymentRecordFieldService.batchUpdate(request, field, records, ContractPaymentRecord.class,
                LogModule.CONTRACT_PAYMENT_RECORD, extContractPaymentRecordMapper::batchUpdate, userId, orgId, true);
        statisticFieldService.refreshAfterRelatedChange(statisticScope, request.getIds());

        // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
        Map<String, ContractPaymentRecord> recordMap = records.stream()
                .collect(Collectors.toMap(ContractPaymentRecord::getId, record -> record));
        Map<String, List<BaseModuleFieldValue>> fieldMap = contractPaymentRecordFieldService
                .getResourceFieldMap(request.getIds(), true);
        Map<String, ContractPaymentRecord> latestRecordMap = contractPaymentRecordMapper.selectByIds(request.getIds())
                .stream().collect(Collectors.toMap(ContractPaymentRecord::getId, record -> record));
        request.getIds().forEach(id -> {
            ContractPaymentRecord oldRecord = recordMap.get(id);
            ContractPaymentRecord newRecord = latestRecordMap.get(id);
            if (oldRecord == null || newRecord == null) {
                return;
            }
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                    NotificationConstants.Event.CONTRACT_RECORD_UPDATE, userId, orgId, true, false,
                    oldRecord, originFieldMap.get(id), newRecord, fieldMap.get(id));
        });
    }

    @OperationLog(module = LogModule.CONTRACT_PAYMENT_RECORD, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        ContractPaymentRecord oldRecord = contractPaymentRecordMapper.selectByPrimaryKey(id);
        if (oldRecord == null) {
            throw new GenericException(Translator.get("record.not.exist"));
        }
        // 删除会同时毁掉关联字段的值, 所以「这条回款记录关联了谁」只能删前先捕; 重算又要等删完才准。
        // 本方法拿不到 orgId 入参, 只能取上下文, 与其它没有 orgId 入参的删除方法一致。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CONTRACT_PAYMENT_RECORD.getKey(), List.of(id), OrganizationContext.getOrganizationId());
        contractPaymentRecordMapper.deleteByPrimaryKey(id);
        contractPaymentRecordFieldService.deleteByResourceId(id);
        // 删完再重算, 此时被删的那条已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);
        OperationLogContext.setResourceName(oldRecord.getName());

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.CONTRACT,
                NotificationConstants.Event.CONTRACT_RECORD_DELETE, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), true, true, oldRecord, null, null, null);
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        if (CollectionUtils.isEmpty(ids)) {
            return;
        }
        List<ContractPaymentRecord> records = contractPaymentRecordMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(records)) {
            return;
        }

        List<String> recordIds = records.stream().map(ContractPaymentRecord::getId).toList();
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.CONTRACT_PAYMENT_RECORD.getKey(), recordIds, orgId);
        contractPaymentRecordMapper.deleteByIds(recordIds);
        contractPaymentRecordFieldService.deleteByResourceIds(recordIds);
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        List<LogDTO> logs = records.stream()
                .map(record -> {
                    LogDTO logDTO = new LogDTO(orgId, record.getId(), userId, LogType.DELETE,
                            LogModule.CONTRACT_PAYMENT_RECORD, record.getName());
                    logDTO.setOriginalValue(record);
                    return logDTO;
                })
                .toList();
        logService.batchAdd(logs);

        // 消息通知
        records.forEach(record -> commonNoticeSendService.sendNoticeByConfig(
                NotificationConstants.Module.CONTRACT, NotificationConstants.Event.CONTRACT_RECORD_DELETE,
                userId, orgId, true, true, record, null, null, null));
    }

    public ContractPaymentRecordGetResponse get(String id) {
        ContractPaymentRecord paymentRecord = contractPaymentRecordMapper.selectByPrimaryKey(id);
        if (paymentRecord == null) {
            throw new GenericException(Translator.get("record.not.exist"));
        }
        ContractPaymentRecordGetResponse recordDetail = BeanUtils.copyBean(new ContractPaymentRecordGetResponse(),
                paymentRecord);
        recordDetail = baseService.setCreateUpdateOwnerUserName(recordDetail);
        Contract contract = contractMapper.selectByPrimaryKey(recordDetail.getContractId());
        ContractPaymentPlan contractPaymentPlan = contractPaymentPlanMapper
                .selectByPrimaryKey(recordDetail.getPaymentPlanId());
        // 自定义字段值 & 选项值
        List<BaseModuleFieldValue> fvs = contractPaymentRecordFieldService.getModuleFieldValuesByResourceId(id);
        fvs = contractPaymentRecordFieldService.setBusinessRefFieldValue(List.of(recordDetail),
                moduleFormService.getFlattenFormFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
                        paymentRecord.getOrganizationId()),
                new HashMap<>(Map.of(id, fvs))).get(id);
        ModuleFormConfigDTO recordFormConf = moduleFormCacheService
                .getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), paymentRecord.getOrganizationId());
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(recordFormConf, fvs);
        optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_OWNER.getBusinessKey(),
                moduleFormService.getBusinessFieldOption(List.of(recordDetail),
                        ContractPaymentRecordGetResponse::getOwner, ContractPaymentRecordGetResponse::getOwnerName));
        if (contract != null) {
            recordDetail.setContractName(contract.getName());
            optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_CONTRACT.getBusinessKey(),
                    moduleFormService.getBusinessFieldOption(List.of(recordDetail),
                            ContractPaymentRecordGetResponse::getContractId,
                            ContractPaymentRecordGetResponse::getContractName));
        }
        if (contractPaymentPlan != null) {
            recordDetail.setPaymentPlanName(contractPaymentPlan.getName());
            optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_PLAN.getBusinessKey(),
                    moduleFormService.getBusinessFieldOption(List.of(recordDetail),
                            ContractPaymentRecordGetResponse::getPaymentPlanId,
                            ContractPaymentRecordGetResponse::getPaymentPlanName));
        }
        recordDetail.setModuleFields(fvs);
        recordDetail.setOptionMap(optionMap);
        recordDetail
                .setAttachmentMap(moduleFormService.getAttachmentMap(recordFormConf, recordDetail.getModuleFields()));

        if (recordDetail.getOwner() != null) {
            UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(recordDetail.getOwner(),
                    paymentRecord.getOrganizationId());
            if (userDeptDTO != null) {
                recordDetail.setDepartmentId(userDeptDTO.getDeptId());
                recordDetail.setDepartmentName(userDeptDTO.getDeptName());
            }
        }
        return recordDetail;
    }

    /**
     * 获取回款记录详情（⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 回款记录ID
     * @return 回款记录详情
     */
    public ContractPaymentRecordGetResponse getSimple(String id) {
        ContractPaymentRecord paymentRecord = contractPaymentRecordMapper.selectByPrimaryKey(id);
        if (paymentRecord == null) {
            return null;
        }
        ContractPaymentRecordGetResponse response = BeanUtils.copyBean(new ContractPaymentRecordGetResponse(),
                paymentRecord);
        List<BaseModuleFieldValue> fvs = contractPaymentRecordFieldService.getModuleFieldValuesByResourceId(id);
        response.setModuleFields(fvs);
        // 部门信息
        if (response.getOwner() != null) {
            response.setDepartmentId(baseService.getDeptIdByUserId(response.getOwner(), paymentRecord.getOrganizationId()));
        }
        return response;
    }

    /**
     * 批量获取回款记录详情 (用于数据源批量查询优化)
     *
     * @param ids 回款记录ID集合
     * @return 回款记录详情列表
     */
    public List<ContractPaymentRecordGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<ContractPaymentRecord> records = contractPaymentRecordMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(records)) {
            return Collections.emptyList();
        }
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = contractPaymentRecordFieldService
                .getResourceFieldMap(ids, true);

        return records.stream().map(record -> {
            ContractPaymentRecordGetResponse response = BeanUtils.copyBean(new ContractPaymentRecordGetResponse(),
                    record);
            response.setModuleFields(fieldValueMap.get(record.getId()));
            return response;
        }).toList();
    }

    public ResourceTabEnableDTO getTabEnableConfig(String userId, String orgId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(userId, orgId);
        return PermissionUtils.getTabEnableConfig(userId, PermissionConstants.CONTRACT_PAYMENT_RECORD_READ,
                rolePermissions);
    }

    /**
     * 下载导入的模板
     *
     * @param response 响应
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response,
                EasyExcelExporter.processDuplicateLastLevelHeads(moduleFormService
                        .getCustomImportHeadsNoRef(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg)),
                Translator.get("payment.record.import_tpl.name"), Translator.get(SheetKey.DATA),
                Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(moduleFormService
                        .getAllCustomImportFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg)),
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
            List<BaseField> fields = moduleFormService
                    .getAllCustomImportFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg);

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
                    "contract_payment_record",
                    "contract_payment_record_field",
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
            log.error("Payment record import pre-check error", e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 回款记录导入
     *
     * @param file        导入文件
     * @param currentOrg  当前组织
     * @param currentUser 当前用户
     * @return 导入返回信息
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentOrg, String currentUser) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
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

            ModuleFormConfigDTO moduleFormConfigDTO = moduleFormCacheService
                    .getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg);

            CustomImportAfterDoConsumer<ContractPaymentRecord, BaseResourceSubField> afterDo = (records, recordFields,
                    recordFieldBlobs) -> {
                List<LogDTO> logs = new ArrayList<>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                case ADD -> {
                    Optional<BaseField> serialOptional = fields.stream().filter(field -> Strings.CI
                            .equals(field.getInternalKey(), BusinessModuleField.CONTRACT_PAYMENT_RECORD_NO.getKey()))
                            .findAny();
                    // 获取当前表单中计算类型字段公式包含serialOptional流水号的所有字段（排除显示字段中的计算类型字段）
                    List<BaseField> formulaFields = serialOptional
                            .map(serial -> serialNumberFormulaService.serialNumberFormulaFields(fields, serial))
                            .orElseGet(List::of);
                    records.forEach(record -> {
                        if (serialOptional.isPresent()) {
                            List<String> serialNumberRules = ((SerialNumberField) serialOptional.get())
                                    .getSerialNumberRules();
                            String serialNo = serialNumGenerator.generateByRules(serialNumberRules, currentOrg,
                                    FormKey.CONTRACT_PAYMENT_RECORD.getKey());
                            record.setNo(serialNo);
                            // 根据获取到的计算字段，进行占位符替换，比如serialOptional流水号字段的name是订单编号 如果计算字段包含 ${订单编号} 则获取到的serialNo替换掉占位符，然后set到order的对应计算字段中
                            serialNumberFormulaService.fillSerialNumberFormulas(record, serialOptional.get(),
                                    formulaFields, recordFields, serialNo);
                        }
                        logs.add(new LogDTO(currentOrg, record.getId(), currentUser, LogType.ADD,
                                LogModule.CONTRACT_PAYMENT_RECORD, record.getName()));
                    });
                    contractPaymentRecordMapper.batchInsert(records);
                    contractPaymentRecordFieldMapper.batchInsert(recordFields.stream()
                            .map(field -> BeanUtils.copyBean(new ContractPaymentRecordField(), field)).toList());
                    contractPaymentRecordFieldBlobMapper.batchInsert(recordFieldBlobs.stream()
                            .map(field -> BeanUtils.copyBean(new ContractPaymentRecordFieldBlob(), field)).toList());
                    // record logs
                    logService.batchAdd(logs);
                }
                case UPDATE -> {
                    List<String> ids = records.stream().map(ContractPaymentRecord::getId).toList();
                    if (CollectionUtils.isEmpty(ids)) {
                        break;
                    }
                    //原数据
                    List<ContractPaymentRecord> originRecords = contractPaymentRecordMapper.selectByIds(ids);
                    if (CollectionUtils.isEmpty(originRecords)) {
                        break;
                    }
                    Map<String, ContractPaymentRecord> originRecordMaps = originRecords.stream()
                            .collect(Collectors.toMap(ContractPaymentRecord::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> originFieldValueMap = contractPaymentRecordFieldService
                            .getResourceFieldMap(ids, true);

                    List<ContractPaymentRecordField> insertField = new ArrayList<>();
                    List<ContractPaymentRecordFieldBlob> insertFieldBlob = new ArrayList<>();
                    SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                    ExtContractPaymentRecordMapper batchMapper = sqlSession
                            .getMapper(ExtContractPaymentRecordMapper.class);
                    CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);

                    if (CollectionUtils.isNotEmpty(records)) {
                        records.forEach(batchMapper::updateRecord);
                    }

                    if (CollectionUtils.isNotEmpty(recordFields)) {
                        List<ContractPaymentRecordField> fieldList = contractPaymentRecordFieldMapper
                                .selectByIds(recordFields.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractPaymentRecordField> fieldMap = fieldList.stream()
                                .collect(Collectors.toMap(ContractPaymentRecordField::getId, Function.identity()));
                        recordFields.forEach(recordField -> {
                            if (fieldMap.containsKey(recordField.getId())) {
                                commonMapper.updateCustomerField("contract_payment_record_field", recordField);
                            } else {
                                insertField.add(BeanUtils.copyBean(new ContractPaymentRecordField(), recordField));
                            }
                        });
                    }

                    if (CollectionUtils.isNotEmpty(recordFieldBlobs)) {
                        List<ContractPaymentRecordFieldBlob> blobList = contractPaymentRecordFieldBlobMapper
                                .selectByIds(recordFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, ContractPaymentRecordFieldBlob> blobMap = blobList.stream()
                                .collect(Collectors.toMap(ContractPaymentRecordFieldBlob::getId, Function.identity()));
                        recordFieldBlobs.forEach(recordFieldBlob -> {
                            if (blobMap.containsKey(recordFieldBlob.getId())) {
                                commonMapper.updateCustomerField("contract_payment_record_field_blob", recordFieldBlob);
                            } else {
                                insertFieldBlob
                                        .add(BeanUtils.copyBean(new ContractPaymentRecordFieldBlob(), recordFieldBlob));
                            }
                        });
                    }

                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                    if (CollectionUtils.isNotEmpty(insertField)) {
                        contractPaymentRecordFieldMapper.batchInsert(insertField);
                    }
                    if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                        contractPaymentRecordFieldBlobMapper.batchInsert(insertFieldBlob);
                    }

                    SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                    currentSession.clearCache();

                    Map<String, ContractPaymentRecord> modifiedRecordMaps = contractPaymentRecordMapper.selectByIds(ids)
                            .stream().collect(Collectors.toMap(ContractPaymentRecord::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = contractPaymentRecordFieldService
                            .getResourceFieldMap(ids, true);

                    ids.forEach(id -> {
                        ContractPaymentRecord originDate = originRecordMaps.get(id);
                        ContractPaymentRecord modifiedDate = modifiedRecordMaps.get(id);
                        baseService.handleUpdateLogWithSubTable(originDate, modifiedDate, originFieldValueMap.get(id),
                                modifiedFieldValueMap.get(id),
                                id, modifiedDate.getName(), Translator.get("products_info"), moduleFormConfigDTO);
                        LogContextInfo contextInfo = OperationLogContext.getContext();
                        if (contextInfo != null) {
                            LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                    LogModule.CONTRACT_PAYMENT_RECORD, modifiedDate.getName());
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
            CustomFieldImportEventListener<ContractPaymentRecord> eventListener = new CustomFieldImportEventListener<>(
                    fields, ContractPaymentRecord.class, currentOrg, currentUser,
                    "contract_payment_record_field", "contract_payment_record_field_blob", afterDo, 2000,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(),
                    request.getImportType(), FormKey.CONTRACT_PAYMENT_RECORD.getKey());
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("Payment record import error", e);
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }

    /**
     * 汇总客户回款记录列表金额
     *
     * @param request            筛选条件
     * @param userId             用户ID
     * @param organizationId     组织ID
     * @param deptDataPermission 数据权限
     * @return 汇总结果
     */
    public CustomerPaymentRecordStatisticResponse sumCustomerPaymentAmount(
            CustomerContractPaymentRecordStatisticRequest request, String userId, String organizationId,
            DeptDataPermissionDTO deptDataPermission) {
        // 原三项金额以合同为基础，新增字段只汇总当前客户列表中可见的回款记录。
        CustomerPaymentRecordStatisticResponse response = extContractPaymentRecordMapper.sumCustomerRecordAmount(
                request, userId, organizationId, deptDataPermission);
        if (CollectionUtils.isNotEmpty(request.getAggregateFields())) {
            var result = listStatisticService.query(FormKey.CONTRACT_PAYMENT_RECORD, request, userId, organizationId,
                    deptDataPermission, extContractPaymentRecordMapper);
            // 同一会话中的时间轴查询可能复用原金额对象，按需汇总不能写回该对象。
            response = BeanUtils.copyBean(new CustomerPaymentRecordStatisticResponse(), response);
            response.setAggregateValues(result.aggregateValues());
        }
        return response;
    }

    /**
     * 更新自定义字段值
     *
     * @param contractPaymentRecord 回款记录
     * @param moduleFields          自定义字段值
     * @param currentOrg            当前组织
     * @param currentUser           当前用户
     */
    private void updateModuleField(ContractPaymentRecord contractPaymentRecord, List<BaseModuleFieldValue> moduleFields,
            String currentOrg, String currentUser) {
        if (moduleFields == null) {
            return;
        }
        // 删除已有的再保存
        contractPaymentRecordFieldService.deleteByResourceId(contractPaymentRecord.getId());
        contractPaymentRecordFieldService.saveModuleField(contractPaymentRecord, currentOrg, currentUser, moduleFields,
                true);
    }

    /**
     * 构建列表扩展数据
     *
     * @param list       列表数据
     * @param currentOrg 当前组织
     * @return 列表扩展数据
     */
    public List<ContractPaymentRecordResponse> buildListExtra(List<ContractPaymentRecordResponse> list,
            String currentOrg) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }
        List<String> recordIds = list.stream().map(ContractPaymentRecordResponse::getId).filter(StringUtils::isNotBlank)
                .toList();
        List<String> refPlanIds = distinctNonBlank(
                list.stream().map(ContractPaymentRecordResponse::getPaymentPlanId).collect(Collectors.toList()));
        List<ContractPaymentPlan> contractPaymentPlans = CollectionUtils.isEmpty(refPlanIds) ? Collections.emptyList()
                : contractPaymentPlanMapper.selectByIds(refPlanIds);
        Map<String, String> paymentPlanMap = contractPaymentPlans.stream()
                .collect(Collectors.toMap(ContractPaymentPlan::getId, ContractPaymentPlan::getName));
        Map<String, List<BaseModuleFieldValue>> resourceFieldMap = CollectionUtils.isEmpty(recordIds)
                ? Collections.emptyMap()
                : contractPaymentRecordFieldService.getResourceFieldMap(recordIds, true);
        Map<String, List<BaseModuleFieldValue>> resolvefieldValueMap = contractPaymentRecordFieldService
                .setBusinessRefFieldValue(list,
                        moduleFormService.getFlattenFormFields(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg),
                        resourceFieldMap);

        List<String> ownerIds = distinctNonBlank(
                list.stream().map(ContractPaymentRecordResponse::getOwner).collect(Collectors.toList()));
        List<String> createUserIds = distinctNonBlank(
                list.stream().map(ContractPaymentRecordResponse::getCreateUser).collect(Collectors.toList()));
        List<String> updateUserIds = distinctNonBlank(
                list.stream().map(ContractPaymentRecordResponse::getUpdateUser).collect(Collectors.toList()));
        List<String> userIds = Stream.of(ownerIds, createUserIds, updateUserIds)
                .flatMap(Collection::stream).distinct().toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);
        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, currentOrg);
        list.forEach(item -> {
            item.setModuleFields(resolvefieldValueMap.getOrDefault(item.getId(), Collections.emptyList()));
            item.setCreateUserName(baseService.getAndCheckOptionName(userNameMap.get(item.getCreateUser())));
            item.setUpdateUserName(baseService.getAndCheckOptionName(userNameMap.get(item.getUpdateUser())));
            item.setOwnerName(baseService.getAndCheckOptionName(userNameMap.get(item.getOwner())));
            item.setPaymentPlanName(paymentPlanMap.get(item.getPaymentPlanId()));
            if (userDeptMap.containsKey(item.getOwner())) {
                UserDeptDTO userDept = userDeptMap.get(item.getOwner());
                item.setDepartmentId(userDept.getDeptId());
                item.setDepartmentName(userDept.getDeptName());
            }
        });
        return list;
    }

    /**
     * 处理选项数据
     *
     * @param list       列表数据
     * @param currentOrg 当前组织
     * @return 选项数据
     */
    private Map<String, List<OptionDTO>> buildOptionMap(List<ContractPaymentRecordResponse> list, String currentOrg) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO formConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(), currentOrg);
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig,
                moduleFormService.getBaseModuleFieldValues(list, ContractPaymentRecordResponse::getModuleFields));

        // 补充业务字段选项数据 {负责人, 合同, 回款计划}
        optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_OWNER.getBusinessKey(),
                moduleFormService.getBusinessFieldOption(list,
                        ContractPaymentRecordResponse::getOwner, ContractPaymentRecordResponse::getOwnerName));
        optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_CONTRACT.getBusinessKey(),
                moduleFormService.getBusinessFieldOption(list,
                        ContractPaymentRecordResponse::getContractId, ContractPaymentRecordResponse::getContractName));
        optionMap.put(BusinessModuleField.CONTRACT_PAYMENT_RECORD_PLAN.getBusinessKey(),
                moduleFormService.getBusinessFieldOption(list,
                        ContractPaymentRecordResponse::getPaymentPlanId,
                        ContractPaymentRecordResponse::getPaymentPlanName));

        return optionMap;
    }

    /**
     * 校验回款金额是否超出 &amp;&amp; 大于0
     *
     * @param contractId 合同ID
     * @param payAmount  回款金额
     */
    private void checkContractPaymentAmount(String contractId, BigDecimal payAmount, String excludeRecordId) {
        if (payAmount == null || payAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new GenericException(Translator.getWithArgs("record.amount.illegal"));
        }
        LambdaQueryWrapper<ContractPaymentRecord> recordLambdaQueryWrapper = new LambdaQueryWrapper<>();
        recordLambdaQueryWrapper.eq(ContractPaymentRecord::getContractId, contractId);
        if (StringUtils.isNotEmpty(excludeRecordId)) {
            recordLambdaQueryWrapper.nq(ContractPaymentRecord::getId, excludeRecordId);
        }
        Contract contract = contractMapper.selectByPrimaryKey(contractId);
        if (contract == null) {
            throw new GenericException(Translator.get("contract.not.exist"));
        }
    }

    /**
     * 获取回款记录名称
     *
     * @param id 回款记录ID
     * @return 回款记录名称
     */
    public String getRecordNameById(String id) {
        ContractPaymentRecord record = contractPaymentRecordMapper.selectByPrimaryKey(id);
        if (record != null) {
            return record.getName();
        }
        return null;
    }

    /**
     * 通过名称获取回款记录集合
     *
     * @param names 名称集合
     * @return 回款记录集合
     */
    public List<ContractPaymentRecord> getRecordListByNames(List<String> names) {
        if (CollectionUtils.isEmpty(names)) {
            return Collections.emptyList();
        }
        LambdaQueryWrapper<ContractPaymentRecord> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(ContractPaymentRecord::getName, names);
        return contractPaymentRecordMapper.selectListByLambda(lambdaQueryWrapper);
    }

    /**
     * 通过ID集合获取回款记录名称
     *
     * @param ids id集合
     * @return 回款记录名称
     */
    public String getRecordNameByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return StringUtils.EMPTY;
        }
        List<ContractPaymentRecord> records = contractPaymentRecordMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(records)) {
            List<String> names = records.stream().map(ContractPaymentRecord::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    private List<String> distinctNonBlank(Collection<String> values) {
        if (CollectionUtils.isEmpty(values)) {
            return Collections.emptyList();
        }
        return values.stream().filter(StringUtils::isNotBlank).distinct().toList();
    }

    /**
     * 统计
     */
    public ContractPaymentRecordStatisticResponse searchStatistic(ContractPaymentRecordStatisticRequest request,
            String userId, String orgId, DeptDataPermissionDTO deptDataPermission) {
        if (CollectionUtils.isNotEmpty(request.getAggregateFields())) {
            return listStatisticService.aggregate(FormKey.CONTRACT_PAYMENT_RECORD, request, userId, orgId,
                    deptDataPermission, extContractPaymentRecordMapper, new ContractPaymentRecordStatisticResponse());
        }
        ContractPaymentRecordStatisticResponse response = extContractPaymentRecordMapper.searchStatistic(request, orgId,
                userId, deptDataPermission);
        return Optional.ofNullable(response).orElse(new ContractPaymentRecordStatisticResponse());
    }
}
