package cn.cordys.crm.contract.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.constants.ThirdConfigTypeConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.common.utils.BeanCopyUtils;
import cn.cordys.crm.contract.constants.BusinessTitleType;
import cn.cordys.crm.contract.constants.ContractApprovalStatus;
import cn.cordys.crm.contract.domain.BusinessTitle;
import cn.cordys.crm.contract.domain.BusinessTitleConfig;
import cn.cordys.crm.contract.domain.ContractInvoice;
import cn.cordys.crm.contract.dto.request.BusinessTitleAddRequest;
import cn.cordys.crm.contract.dto.request.BusinessTitleApprovalRequest;
import cn.cordys.crm.contract.dto.request.BusinessTitlePageRequest;
import cn.cordys.crm.contract.dto.request.BusinessTitleUpdateRequest;
import cn.cordys.crm.contract.dto.response.BusinessTitleListResponse;
import cn.cordys.crm.contract.excel.domain.BusinessTitleExcelDataFactory;
import cn.cordys.crm.contract.excel.handler.BusinessTitleTemplateWriteHandler;
import cn.cordys.crm.contract.excel.listener.BusinessTitleCheckEventListener;
import cn.cordys.crm.contract.excel.listener.BusinessTitleImportEventListener;
import cn.cordys.crm.contract.mapper.ExtBusinessTitleMapper;
import cn.cordys.crm.integration.common.dto.ThirdConfigBaseDTO;
import cn.cordys.crm.integration.common.request.QccThirdConfigRequest;
import cn.cordys.crm.integration.common.utils.HttpClientUtils;
import cn.cordys.crm.integration.qcc.constant.QccApiPaths;
import cn.cordys.crm.integration.qcc.dto.EnterpriseInfo;
import cn.cordys.crm.integration.qcc.dto.InfoData;
import cn.cordys.crm.integration.qcc.dto.NameInfo;
import cn.cordys.crm.integration.qcc.dto.Paging;
import cn.cordys.crm.integration.qcc.dto.QccEnterpriseInfo;
import cn.cordys.crm.integration.qcc.dto.QccFuzzyQueryInfo;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.domain.UserExcelDataFactory;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.service.IntegrationConfigService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class BusinessTitleService {

    @Resource
    private BaseMapper<BusinessTitle> businessTitleMapper;
    @Resource
    private BaseMapper<ContractInvoice> contractInvoiceMapper;
    @Resource
    private ExtBusinessTitleMapper extBusinessTitleMapper;
    @Resource
    private LogService logService;
    @Resource
    private BaseService baseService;
    @Resource
    private BaseMapper<BusinessTitleConfig> businessTitleConfigMapper;
    @Resource
    private IntegrationConfigService integrationConfigService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private SqlSessionFactory sqlSessionFactory;

    /**
     * 添加工商抬头
     */
    @OperationLog(module = LogModule.CONTRACT_BUSINESS_TITLE, type = LogType.ADD, resourceName = "{#request.name}")
    public BusinessTitle add(BusinessTitleAddRequest request, String userId, String orgId) {
        checkName(request.getName(), orgId, null);

        BusinessTitle businessTitle = BeanUtils.copyBean(new BusinessTitle(), request);
        if (Strings.CI.equals(BusinessTitleType.CUSTOM.name(), businessTitle.getType())) {
            businessTitle.setApprovalStatus(ContractApprovalStatus.APPROVING.name());
        } else {
            businessTitle.setApprovalStatus(ContractApprovalStatus.APPROVED.name());
        }
        businessTitle.setCreateTime(System.currentTimeMillis());
        businessTitle.setCreateUser(userId);
        businessTitle.setUpdateTime(System.currentTimeMillis());
        businessTitle.setUpdateUser(userId);
        businessTitle.setId(IDGenerator.nextStr());
        businessTitle.setOrganizationId(orgId);

        businessTitleMapper.insert(businessTitle);
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(businessTitle.getId())
                        .resourceName(businessTitle.getName())
                        .modifiedValue(businessTitle)
                        .build());
        return businessTitle;
    }

    /**
     * 校验名称
     */
    private void checkName(String businessName, String orgId, String id) {
        if (extBusinessTitleMapper.countByName(businessName, orgId, id) > 0) {
            throw new GenericException(Translator.get("business_title.exist"));
        }
    }

    /**
     * 编辑工商抬头
     */
    @OperationLog(module = LogModule.CONTRACT_BUSINESS_TITLE, type = LogType.UPDATE, resourceId = "{#request.id}")
    public BusinessTitle update(BusinessTitleUpdateRequest request, String userId, String orgId) {
        BusinessTitle oldTitle = checkTitle(request.getId(), orgId);
        checkName(request.getName(), orgId, request.getId());

        BusinessTitle newTitle = BeanUtils.copyBean(new BusinessTitle(), request);
        if (Strings.CI.equals(BusinessTitleType.CUSTOM.name(), newTitle.getType())) {
            newTitle.setApprovalStatus(ContractApprovalStatus.APPROVING.name());
        } else {
            newTitle.setApprovalStatus(ContractApprovalStatus.APPROVED.name());
        }
        newTitle.setUpdateTime(System.currentTimeMillis());
        newTitle.setUpdateUser(userId);
        businessTitleMapper.update(newTitle);

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(request.getName())
                        .originalValue(oldTitle)
                        .modifiedValue(newTitle)
                        .build());
        return newTitle;
    }

    private BusinessTitle checkTitle(String id, String orgId) {
        BusinessTitle title = businessTitleMapper.selectByPrimaryKey(id);
        if (title == null || StringUtils.isBlank(orgId) || !orgId.equals(title.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        return title;
    }

    /**
     * 删除
     */
    @OperationLog(module = LogModule.CONTRACT_BUSINESS_TITLE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String orgId) {
        BusinessTitle businessTitle = checkTitle(id, orgId);
        if (!checkHasInvoice(id)) {
            businessTitleMapper.deleteByPrimaryKey(id);
            OperationLogContext.setResourceName(businessTitle.getName());
        }
    }

    /**
     * 校验是否开过票
     */
    public boolean checkHasInvoice(String id) {
        LambdaQueryWrapper<ContractInvoice> invoiceLambdaQueryWrapper = new LambdaQueryWrapper<>();
        invoiceLambdaQueryWrapper.eq(ContractInvoice::getBusinessTitleId, id);
        List<ContractInvoice> contractInvoices = contractInvoiceMapper.selectListByLambda(invoiceLambdaQueryWrapper);
        return !CollectionUtils.isEmpty(contractInvoices);
    }

    /**
     * 列表
     */
    public Pager<List<BusinessTitleListResponse>> list(BusinessTitlePageRequest request, String userId, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<BusinessTitleListResponse> list = extBusinessTitleMapper.list(request, orgId, userId);
        baseService.setCreateAndUpdateUserName(list);
        return PageUtils.setPageInfo(page, list);
    }

    /**
     * 详情
     */
    public BusinessTitleListResponse get(String id) {
        BusinessTitle businessTitle = businessTitleMapper.selectByPrimaryKey(id);
        if (businessTitle == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        businessTitle
                .setCompanyNumber("CO.NO." + String.format("%08d", Long.parseLong(businessTitle.getCompanyNumber())));
        BusinessTitleListResponse businessTitleListResponse = BeanUtils.copyBean(new BusinessTitleListResponse(),
                businessTitle);
        baseService.setCreateAndUpdateUserName(List.of(businessTitleListResponse));
        return businessTitleListResponse;
    }

    /**
     * 获取工商抬头详情 （⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 抬头ID
     * @return 工商抬头详情
     */
    public BusinessTitleListResponse getSimple(String id) {
        BusinessTitle businessTitle = businessTitleMapper.selectByPrimaryKey(id);
        if (businessTitle == null) {
            return null;
        }
        businessTitle
                .setCompanyNumber("CO.NO." + String.format("%08d", Long.parseLong(businessTitle.getCompanyNumber())));
        return BeanUtils.copyBean(new BusinessTitleListResponse(), businessTitle);
    }

    /**
     * 批量获取工商抬头详情 (用于数据源批量查询优化)
     *
     * @param ids 抬头ID集合
     * @return 工商抬头详情列表
     */
    public List<BusinessTitleListResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<BusinessTitle> titles = businessTitleMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(titles)) {
            return Collections.emptyList();
        }
        for (BusinessTitle title : titles) {
            title.setCompanyNumber("CO.NO." + String.format("%08d", Long.parseLong(title.getCompanyNumber())));
        }
        return titles.stream().map(title -> BeanUtils.copyBean(new BusinessTitleListResponse(), title)).toList();
    }

    /**
     * 审核通过/不通过
     */
    public void approvalContract(BusinessTitleApprovalRequest request, String userId, String orgId) {
        BusinessTitle businessTitle = checkTitle(request.getId(), orgId);

        String state = businessTitle.getApprovalStatus();
        businessTitle.setApprovalStatus(request.getApprovalStatus());
        businessTitle.setUpdateTime(System.currentTimeMillis());
        businessTitle.setUpdateUser(userId);
        businessTitleMapper.update(businessTitle);
        // 添加日志上下文
        LogDTO logDTO = getApprovalLogDTO(orgId, request.getId(), userId, businessTitle.getName(), state,
                request.getApprovalStatus());
        logService.add(logDTO);
    }

    private LogDTO getApprovalLogDTO(String orgId, String id, String userId, String response, String state,
            String newState) {
        LogDTO logDTO = new LogDTO(orgId, id, userId, LogType.APPROVAL, LogModule.CONTRACT_BUSINESS_TITLE, response);
        Map<String, String> oldMap = new HashMap<>();
        oldMap.put("approvalStatus", Translator.get("contract.approval_status." + state.toLowerCase()));
        logDTO.setOriginalValue(oldMap);
        Map<String, String> newMap = new HashMap<>();
        newMap.put("approvalStatus", Translator.get("contract.approval_status." + newState.toLowerCase()));
        logDTO.setModifiedValue(newMap);
        return logDTO;
    }

    /**
     * 撤销审核
     */
    public String revoke(String id, String userId, String orgId) {
        if (StringUtils.isBlank(userId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        BusinessTitle title = checkTitle(id, orgId);
        if (!userId.equals(title.getCreateUser())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        String currentStatus = title.getApprovalStatus();
        String revoked = ContractApprovalStatus.REVOKED.name();
        if (!ContractApprovalStatus.APPROVING.name().equals(currentStatus)
                || extBusinessTitleMapper.revokeApprovingTitle(title, revoked, System.currentTimeMillis()) != 1) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }

        logService.add(getApprovalLogDTO(orgId, id, userId, title.getName(), currentStatus, revoked));
        return revoked;
    }

    /**
     * 下载模板
     */
    public void downloadImportTpl(HttpServletResponse response, String orgId) {
        //获取表头字段
        List<List<String>> heads = getTemplateHead();

        new EasyExcelExporter()
                .exportMultiSheetTplWithSharedHandler(response, heads,
                        Translator.get("business_title_import_tpl.name"), Translator.get(SheetKey.DATA),
                        Translator.get(SheetKey.COMMENT),
                        new BusinessTitleTemplateWriteHandler(heads, getBusinessTitleConfig(orgId)),
                        new CustomHeadColWidthStyleStrategy());
    }

    private Map<String, Boolean> getBusinessTitleConfig(String orgId) {
        LambdaQueryWrapper<BusinessTitleConfig> configWrapper = new LambdaQueryWrapper<>();
        configWrapper.eq(BusinessTitleConfig::getOrganizationId, orgId);
        List<BusinessTitleConfig> businessTitleConfigs = businessTitleConfigMapper.selectListByLambda(configWrapper);
        return businessTitleConfigs.stream()
                .collect(Collectors.toMap(BusinessTitleConfig::getField, BusinessTitleConfig::getRequired));
    }

    private List<List<String>> getTemplateHead() {
        return new BusinessTitleExcelDataFactory().getExcelDataLocal().getHead();
    }

    /**
     * 导入检查
     */
    public ImportResponse importPreCheck(MultipartFile file, String orgId, ImportRequest request) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        return checkImportExcel(file, orgId, request);
    }

    /**
     * 检查导入文件
     */
    private ImportResponse checkImportExcel(MultipartFile file, String orgId, ImportRequest request) {
        try {
            Class<?> clazz = new UserExcelDataFactory().getExcelDataByLocal();
            BusinessTitleCheckEventListener eventListener = new BusinessTitleCheckEventListener(clazz,
                    getBusinessTitleConfig(orgId), orgId, getTemplateHead(), request);
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(1).ignoreEmptyRow(true).sheet()
                    .doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("import pre-check error: {}", e.getMessage());
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 导入
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, String userId, String orgId, ImportRequest request) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        try {
            Class<?> clazz = new UserExcelDataFactory().getExcelDataByLocal();

            ImportType businessTitleImportType = EnumUtils.valueOf(ImportType.class, request.getImportType());
            Consumer<List<BusinessTitle>> afterDto = null;
            switch (businessTitleImportType) {
            case ADD -> {
                afterDto = (businessTitles) -> {
                    List<LogDTO> logs = new ArrayList<>();
                    businessTitles.forEach(title -> {
                        title.setType(BusinessTitleType.CUSTOM.name());
                        title.setApprovalStatus(ContractApprovalStatus.APPROVING.name());
                        logs.add(new LogDTO(orgId, title.getId(), userId, LogType.ADD,
                                LogModule.CONTRACT_BUSINESS_TITLE, title.getName()));
                    });
                    businessTitleMapper.batchInsert(businessTitles);
                    logService.batchAdd(logs);
                };
            }
            case UPDATE -> {
                SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                ExtBusinessTitleMapper mapper = sqlSession.getMapper(ExtBusinessTitleMapper.class);
                afterDto = (businessTitles) -> {
                    List<BusinessTitle> titleList = businessTitleMapper
                            .selectByIds(businessTitles.stream().map(BusinessTitle::getId).toList());
                    Map<String, BusinessTitle> idMap = titleList.stream()
                            .collect(Collectors.toMap(BusinessTitle::getId, Function.identity()));
                    List<LogDTO> logs = new ArrayList<>();
                    Set<String> titleSet = new HashSet<>();
                    businessTitles.removeIf(user -> !titleSet.add(user.getName()));
                    businessTitles.forEach(title -> {
                        if (idMap.containsKey(title.getId())) {
                            BusinessTitle originTitle = idMap.get(title.getId());
                            BeanCopyUtils.fillEmptyFields(title, originTitle);
                            title.setUpdateTime(System.currentTimeMillis());
                            title.setUpdateUser(userId);
                            mapper.updateById(title);
                            LogDTO logDTO = new LogDTO(orgId, title.getId(), userId, LogType.UPDATE,
                                    LogModule.CONTRACT_BUSINESS_TITLE, title.getName());
                            logDTO.setOriginalValue(originTitle);
                            logDTO.setModifiedValue(title);
                            logs.add(logDTO);
                        }
                    });
                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);
                    logService.batchAdd(logs);
                };
            }
            }

            var eventListener = new BusinessTitleImportEventListener<>(clazz, BusinessTitle.class,
                    getBusinessTitleConfig(orgId), orgId, userId, afterDto, getTemplateHead(), request);
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(1).ignoreEmptyRow(true).sheet()
                    .doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("importExcel error", e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 三方查询
     */
    public BusinessTitle thirdQuery(String keyword, String orgId) {
        BusinessTitle businessTitle = new BusinessTitle();
        ThirdConfigBaseDTO<?> thirdConfig = integrationConfigService
                .getThirdConfigForPublic(ThirdConfigTypeConstants.QCC.name(), orgId);
        if (thirdConfig.getVerify()) {
            QccThirdConfigRequest qccConfig = JSON.MAPPER.convertValue(thirdConfig.getConfig(),
                    QccThirdConfigRequest.class);
            if (qccConfig != null && qccConfig.getQccEnable()) {
                businessTitle = getTitleInfo(keyword, qccConfig);
            }
        }

        return businessTitle;
    }

    private BusinessTitle getTitleInfo(String keyword, QccThirdConfigRequest qccConfig) {
        Map<String, String> headers = buildHeaders(qccConfig);
        try {
            String url = HttpClientUtils.urlTransfer(
                    qccConfig.getQccAddress().concat(QccApiPaths.ENTERPRISE_INFO_VERIFY_API),
                    qccConfig.getQccAccessKey(), keyword);
            String json = HttpClientUtils.sendGetRequest(url, headers);
            QccEnterpriseInfo qccEnterpriseInfo = JSON.parseObject(json, QccEnterpriseInfo.class);
            if (!Strings.CI.equals("200", qccEnterpriseInfo.getStatus())) {
                throw new GenericException(qccEnterpriseInfo.getMessage());
            }
            return buildBusinessTitle(qccEnterpriseInfo.getResult());
        } catch (Exception e) {
            log.error("查询企业信息异常", e);
            throw new GenericException(e.getMessage());
        }
    }

    private BusinessTitle buildBusinessTitle(EnterpriseInfo enterpriseInfo) {
        BusinessTitle businessTitle = new BusinessTitle();
        if (enterpriseInfo != null) {
            InfoData data = enterpriseInfo.getData();
            businessTitle.setName(data.getName());
            businessTitle.setIdentificationNumber(data.getTaxNo());
            if (data.getBankInfo() != null) {
                businessTitle.setOpeningBank(data.getBankInfo().getBank());
                businessTitle.setBankAccount(data.getBankInfo().getBankAccount());
            }
            businessTitle.setRegistrationAddress(data.getAddress());
            if (data.getContactInfo() != null) {
                businessTitle.setPhoneNumber(data.getContactInfo().getTel());
            }
            businessTitle.setRegisteredCapital(data.getRegisterCapi());
            businessTitle.setCompanySize(data.getPersonScope());
            businessTitle.setRegistrationNumber(data.getNo());
            if (data.getArea() != null) {
                String province = data.getArea().getProvince();
                String city = data.getArea().getCity();
                businessTitle.setProvince(province);
                businessTitle.setCity(city);
            }
            businessTitle.setScale(data.getScale());
            if (data.getIndustry() != null) {
                businessTitle.setIndustry(data.getIndustry().getSubIndustry());
            }
        }
        return businessTitle;
    }

    /**
     * 分页查询
     */
    public Pager<List<String>> thirdQueryOption(String keyword, Integer pageIndex, String orgId) {
        Pager<List<String>> page = new Pager<>();
        ThirdConfigBaseDTO<?> thirdConfig = integrationConfigService
                .getThirdConfigForPublic(ThirdConfigTypeConstants.QCC.name(), orgId);
        if (thirdConfig.getVerify()) {
            QccThirdConfigRequest qccConfig = JSON.MAPPER.convertValue(thirdConfig.getConfig(),
                    QccThirdConfigRequest.class);
            if (qccConfig != null && qccConfig.getQccEnable()) {
                getNameList(keyword, qccConfig, String.valueOf(pageIndex), page);
            }
        }
        return page;
    }

    private void getNameList(String keyword, QccThirdConfigRequest qccConfig, String pageIndex,
            Pager<List<String>> page) {
        Map<String, String> headers = buildHeaders(qccConfig);
        try {
            String url = HttpClientUtils.urlTransfer(
                    qccConfig.getQccAddress().concat(QccApiPaths.FUZZY_SEARCH_LIST_API), qccConfig.getQccAccessKey(),
                    keyword, pageIndex);
            String json = HttpClientUtils.sendGetRequest(url, headers);
            QccFuzzyQueryInfo queryInfo = JSON.parseObject(json, QccFuzzyQueryInfo.class);
            if (!Strings.CI.equals("200", queryInfo.getStatus())) {
                throw new GenericException(queryInfo.getMessage());
            }
            buildPageInfo(queryInfo, page);
        } catch (Exception e) {
            log.error("查询企业信息异常", e);
            throw new GenericException(e.getMessage());
        }
    }

    private void buildPageInfo(QccFuzzyQueryInfo queryInfo, Pager<List<String>> page) {
        if (queryInfo.getPaging() != null) {
            Paging paging = queryInfo.getPaging();
            page.setTotal(paging.getTotalRecords());
            page.setPageSize(paging.getPageSize());
            page.setCurrent(paging.getPageIndex());
        }

        if (queryInfo.getResult() != null) {
            List<String> names = queryInfo.getResult().stream().map(NameInfo::getName).toList();
            page.setList(names);
        }
    }

    private Map<String, String> buildHeaders(QccThirdConfigRequest qccConfig) {
        long time = System.currentTimeMillis() / 1000;
        String token = CodingUtils.md5(qccConfig.getQccAccessKey() + time + qccConfig.getQccSecretKey()).toUpperCase();
        Map<String, String> headers = new HashMap<>();
        headers.put("Token", token);
        headers.put("Timespan", String.valueOf(time));
        return headers;
    }

    public ModuleFormConfigDTO getBusinessFormConfig() {
        ModuleFormConfigDTO moduleFormConfigDTO = new ModuleFormConfigDTO();
        List<BaseField> fields = moduleFormService.initBusinessTitleFields();
        moduleFormConfigDTO.setFields(fields);
        return moduleFormConfigDTO;
    }

    public List<BusinessTitle> selectByIds(List<String> ids) {
        return businessTitleMapper.selectByIds(ids);
    }

    public BusinessTitle selectById(String id) {
        if (StringUtils.isBlank(id)) {
            return null;
        }
        return businessTitleMapper.selectByPrimaryKey(id);
    }

    public String getBusinessTitleName(String string) {
        BusinessTitle businessTitle = businessTitleMapper.selectByPrimaryKey(string);
        return Optional.ofNullable(businessTitle).map(BusinessTitle::getName).orElse(null);
    }

    /**
     * 通过名称获取工商表头集合
     *
     * @param names 名称
     * @return 工商表头集合
     */
    public List<BusinessTitle> getBusinessTitleListByNames(List<String> names) {
        LambdaQueryWrapper<BusinessTitle> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(BusinessTitle::getName, names);
        return businessTitleMapper.selectListByLambda(lambdaQueryWrapper);
    }

    /**
     * 通过ID集合获取工商表头名称
     *
     * @param ids id集合
     * @return 工商表头名称
     */
    public String getTitleNameByIds(List<String> ids) {
        List<BusinessTitle> titles = businessTitleMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(titles)) {
            List<String> names = titles.stream().map(BusinessTitle::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }
}
