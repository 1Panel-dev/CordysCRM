package cn.cordys.crm.product.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.request.PosRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.ServiceUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.opportunity.domain.OpportunityQuotationField;
import cn.cordys.crm.opportunity.domain.OpportunityQuotationFieldBlob;
import cn.cordys.crm.product.domain.ProductPrice;
import cn.cordys.crm.product.domain.ProductPriceField;
import cn.cordys.crm.product.domain.ProductPriceFieldBlob;
import cn.cordys.crm.product.dto.request.ProductPriceAddRequest;
import cn.cordys.crm.product.dto.request.ProductPriceEditRequest;
import cn.cordys.crm.product.dto.request.ProductPricePageRequest;
import cn.cordys.crm.product.dto.response.ProductPriceGetResponse;
import cn.cordys.crm.product.dto.response.ProductPriceResponse;
import cn.cordys.crm.product.mapper.ExtProductPriceMapper;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.ImportType;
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
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFieldExtService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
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
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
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
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author song-cc-rock
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class ProductPriceService {

    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ModuleFieldExtService moduleFieldExtService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private BaseMapper<ProductPrice> productPriceMapper;
    @Resource
    private BaseMapper<ProductPriceField> productPriceFieldMapper;
    @Resource
    private BaseMapper<ProductPriceFieldBlob> productPriceFieldBlobMapper;
    @Resource
    private ProductPriceFieldService productPriceFieldService;
    @Resource
    private ExtProductPriceMapper extProductPriceMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private LogService logService;
    @Resource
    private BaseMapper<OpportunityQuotationField> opportunityFieldMapper;
    @Resource
    private BaseMapper<OpportunityQuotationFieldBlob> opportunityQuotationFieldBlobBaseMapper;
    @Resource
    private AttachmentService attachmentService;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private SerialNumGenerator serialNumGenerator;

    public static final int MAX_NAME_SPLIT_LENGTH = 243;

    /**
     * 价格列表
     *
     * @param request    请求参数
     * @param currentOrg 当前组织
     * @return 价格列表
     */
    public PagerWithOption<List<ProductPriceResponse>> list(ProductPricePageRequest request, String currentOrg) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ProductPriceResponse> list = extProductPriceMapper.list(request, currentOrg);
        List<ProductPriceResponse> results = buildList(list);
        // 处理自定义字段选项
        ModuleFormConfigDTO priceFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                currentOrg);
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(results,
                ProductPriceResponse::getModuleFields);
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(priceFormConfig, moduleFieldValues);
        return PageUtils.setPageInfoWithOption(page, processList(results, priceFormConfig), optionMap);
    }

    public ListStatisticResponse statistic(ListStatisticRequest request, String userId, String orgId) {
        return listStatisticService.aggregate(FormKey.PRICE, request, userId, orgId, null,
                extProductPriceMapper, new ListStatisticResponse());
    }

    /**
     * 新增价格表
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param currentOrg  当前组织
     * @return 价格表
     */
    @OperationLog(module = LogModule.PRODUCT_PRICE_MANAGEMENT, type = LogType.ADD, resourceName = "{#request.name}", operator = "{#currentUser}")
    public ProductPrice add(ProductPriceAddRequest request, String currentUser, String currentOrg) {
        ProductPrice productPrice = BeanUtils.copyBean(new ProductPrice(), request);
        productPrice.setId(IDGenerator.nextStr());
        productPrice.setOrganizationId(currentOrg);
        productPrice.setPos(getNextOrder(currentOrg));
        productPrice.setCreateTime(System.currentTimeMillis());
        productPrice.setUpdateTime(System.currentTimeMillis());
        productPrice.setCreateUser(currentUser);
        productPrice.setUpdateUser(currentUser);
        // 设置子表格字段值
        request.getModuleFields().add(new BaseModuleFieldValue("products", request.getProducts()));
        productPriceFieldService.saveModuleField(productPrice, currentOrg, currentUser, request.getModuleFields(),
                false);
        productPriceMapper.insert(productPrice);
        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.PRICE.getKey(), productPrice.getId(), currentOrg);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.PRICE.getKey(), productPrice.getId(), currentOrg);
        // 处理日志上下文
        ModuleFormConfigDTO priceFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                currentOrg);
        baseService.handleAddLogWithSubTable(productPrice, request.getModuleFields(), Translator.get("products_info"),
                priceFormConfig);
        return productPrice;
    }

    /**
     * 修改价格表
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param currentOrg  当前组织
     * @return 价格表
     */
    @OperationLog(module = LogModule.PRODUCT_PRICE_MANAGEMENT, type = LogType.UPDATE, operator = "{#currentUser}")
    public ProductPrice update(ProductPriceEditRequest request, String currentUser, String currentOrg) {
        ProductPrice oldPrice = productPriceMapper.selectByPrimaryKey(request.getId());
        if (oldPrice == null) {
            throw new GenericException(Translator.get("product.price.not.exist"));
        }
        List<BaseModuleFieldValue> originFields = productPriceFieldService
                .getModuleFieldValuesByResourceId(request.getId());
        ProductPrice productPrice = BeanUtils.copyBean(new ProductPrice(), request);
        productPrice.setUpdateTime(System.currentTimeMillis());
        productPrice.setUpdateUser(currentUser);

        // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
        // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.PRICE.getKey(), List.of(request.getId()), currentOrg);

        // 设置子表格字段值
        request.getModuleFields().add(new BaseModuleFieldValue("products", request.getProducts()));
        updateFields(request.getModuleFields(), productPrice, currentOrg, currentUser);
        productPriceMapper.update(productPrice);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
        // 处理日志上下文
        ModuleFormConfigDTO priceFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                currentOrg);
        baseService.handleUpdateLogWithSubTable(oldPrice, productPrice, originFields, request.getModuleFields(),
                request.getId(), productPrice.getName(), Translator.get("products_info"), priceFormConfig);
        return productPriceMapper.selectByPrimaryKey(request.getId());
    }

    /**
     * ⚠️反射调用; 勿修改入参, 返回, 方法名!
     *
     * @param id 价格表ID
     * @return 价格表详情
     */
    public ProductPriceGetResponse get(String id) {
        ProductPrice price = productPriceMapper.selectByPrimaryKey(id);
        if (price == null) {
            return null;
        }
        ProductPriceGetResponse priceDetail = BeanUtils.copyBean(new ProductPriceGetResponse(), price);
        // 处理自定义字段(包括详情附件)
        List<BaseModuleFieldValue> fieldValues = productPriceFieldService.getModuleFieldValuesByResourceId(id);
        ModuleFormConfigDTO priceFormConf = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                price.getOrganizationId());
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(priceFormConf, fieldValues);
        priceDetail.setOptionMap(optionMap);
        moduleFormService.processBusinessFieldValues(priceDetail, fieldValues, priceFormConf);
        priceDetail.setAttachmentMap(moduleFormService.getAttachmentMap(priceFormConf, priceDetail.getModuleFields()));
        return baseService.setCreateAndUpdateUserName(priceDetail);
    }

    /**
     * 获取价格表详情-简化版 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 价格表ID
     * @return 价格表详情
     */
    public ProductPriceGetResponse getSimple(String id) {
        ProductPrice price = productPriceMapper.selectByPrimaryKey(id);
        if (price == null) {
            return null;
        }
        ProductPriceGetResponse response = BeanUtils.copyBean(new ProductPriceGetResponse(), price);
        // 处理自定义字段(包括详情附件)
        ModuleFormConfigDTO priceFormConf = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                price.getOrganizationId());
        List<BaseModuleFieldValue> fvs = productPriceFieldService.getModuleFieldValuesByResourceId(id);
        moduleFormService.processBusinessFieldValues(response, fvs, priceFormConf);
        return response;
    }

    /**
     * 批量获取价格表详情 (用于数据源批量查询优化)
     *
     * @param ids 价格表ID集合
     * @return 价格表详情列表
     */
    public List<ProductPriceGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<ProductPrice> prices = productPriceMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(prices)) {
            return Collections.emptyList();
        }
        ModuleFormConfigDTO priceFormConf = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                prices.getFirst().getOrganizationId());
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = productPriceFieldService.getResourceFieldMap(ids, true);

        return prices.stream().map(price -> {
            ProductPriceGetResponse response = BeanUtils.copyBean(new ProductPriceGetResponse(), price);
            List<BaseModuleFieldValue> fvs = fieldValueMap.get(price.getId());
            if (CollectionUtils.isNotEmpty(fvs)) {
                moduleFormService.processBusinessFieldValues(response, fvs, priceFormConf);
            }
            return response;
        }).toList();
    }

    /**
     * 删除价格表
     *
     * @param id 价格表ID
     */
    @OperationLog(module = LogModule.PRODUCT_PRICE_MANAGEMENT, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        // 1. 查询价格表，不存在则抛错
        ProductPrice price = Optional.ofNullable(
                productPriceMapper.selectByPrimaryKey(id)).orElseThrow(
                        () -> new GenericException(
                                Translator.get("product.price.not.exist")));

        // 2. 检查是否被引用（报价单等）
        List<OpportunityQuotationField> opportunityFields = opportunityFieldMapper.selectListByLambda(
                new LambdaQueryWrapper<OpportunityQuotationField>()
                        .eq(OpportunityQuotationField::getFieldValue, id));

        List<OpportunityQuotationFieldBlob> opportunityBlobFields = opportunityQuotationFieldBlobBaseMapper
                .selectListByLambda(
                        new LambdaQueryWrapper<OpportunityQuotationFieldBlob>()
                                .eq(OpportunityQuotationFieldBlob::getFieldValue, id));

        if (!opportunityFields.isEmpty() || !opportunityBlobFields.isEmpty()) {
            throw new GenericException(
                    Translator.get("product.price.in.use.cannot.delete"));
        }

        // 3. 删除主表和自定义字段表数据
        // 删除会同时毁掉关联字段的值, 所以「这条价格表被谁关联了」只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.PRICE.getKey(), List.of(id), OrganizationContext.getOrganizationId());
        productPriceMapper.deleteByPrimaryKey(id);
        productPriceFieldService.deleteByResourceId(id);
        // 删完再重算, 此时被删的那条已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        // 4. 记录日志上下文（用于审计）
        OperationLogContext.setResourceName(price.getName());
    }

    /**
     * 复制价格表
     *
     * @param id          价格表ID
     * @param currentUser 当前用户
     * @param currentOrg  当前组织
     * @return 复制后价格表
     */
    @OperationLog(module = LogModule.PRODUCT_PRICE_MANAGEMENT, type = LogType.ADD, operator = "{#currentUser}")
    public ProductPrice copy(String id, String currentUser, String currentOrg) {
        // 1. 查询价格表，不存在则抛错
        ProductPrice price = Optional.ofNullable(productPriceMapper.selectByPrimaryKey(id))
                .orElseThrow(() -> new GenericException(Translator.get("product.price.not.exist")));
        // 2. 复制价格表基础信息
        price.setId(IDGenerator.nextStr());
        price.setPos(getNextOrder(currentOrg));
        if (price.getName() != null && price.getName().length() > MAX_NAME_SPLIT_LENGTH) {
            price.setName(price.getName().substring(0, 243));
        }
        price.setName(price.getName() + "_copy_" + RandomStringUtils.random(6, 0, 0, true, true, null, new Random()));
        price.setCreateUser(currentUser);
        price.setCreateTime(System.currentTimeMillis());
        price.setUpdateUser(currentUser);
        price.setUpdateTime(System.currentTimeMillis());
        price.setOrganizationId(currentOrg);
        productPriceMapper.insert(price);
        // 3. 复制价格表自定义字段信息
        copyPriceFields(id, price.getId(), currentOrg, currentUser);
        // 4. 处理日志上下文
        ModuleFormConfigDTO priceFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                currentOrg);
        List<BaseModuleFieldValue> fvs = productPriceFieldService.getModuleFieldValuesByResourceId(price.getId());
        baseService.handleAddLogWithSubTable(price, fvs, Translator.get("products_info"), priceFormConfig);
        OperationLogContext.getContext().setResourceId(price.getId());
        OperationLogContext.getContext().setResourceName(price.getName());
        return price;
    }

    /**
     * 批量更新价格表
     *
     * @param request     请求参数
     * @param currentUser 当前用户
     * @param currentOrg  当前组织
     */
    public void batchUpdate(ResourceBatchEditRequest request, String currentUser, String currentOrg) {
        BaseField field = productPriceFieldService.getAndCheckField(request.getFieldId(), currentOrg);
        List<ProductPrice> prices = productPriceMapper.selectByIds(request.getIds());
        // 统计字段: 批量编辑只改一个字段, 改的若是关联字段, 下面这批价格的关联关系会整批换人 ——
        // 换之前它们指向的宿主得先捕下来, 否则那些宿主的统计值会一直偏大; 改的不是关联字段时
        // 这一步在服务内部直接短路, 只多一次反查
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHostsForFieldChange(
                FormKey.PRICE.getKey(), request.getFieldId(), request.getIds(), currentOrg);
        productPriceFieldService.batchUpdate(request, field, prices, ProductPrice.class,
                LogModule.PRODUCT_PRICE_MANAGEMENT, extProductPriceMapper::batchUpdate, currentUser, currentOrg, true);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, request.getIds());
    }

    /**
     * 下载导入的模板
     *
     * @param response 响应
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response,
                EasyExcelExporter.processDuplicateLastLevelHeads(
                        moduleFormService.getCustomImportHeadsNoRef(FormKey.PRICE.getKey(), currentOrg)),
                Translator.get("product.price.import_tpl.name"),
                Translator.get(SheetKey.DATA), Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(
                        moduleFormService.getAllCustomImportFields(FormKey.PRICE.getKey(), currentOrg)),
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
                    FormKey.PRICE.getKey(),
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
                    "product_price",
                    "product_price_field",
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
            log.error("price import pre-check error: {}", e.getMessage(), e);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 价格表导入
     *
     * @param file        导入文件
     * @param currentOrg  当前组织
     * @param currentUser 当前用户
     * @return 导入返回信息
     */
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentOrg, String currentUser) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(
                    FormKey.PRICE.getKey(),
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
            CustomFieldImportEventListener<ProductPrice> eventListener = getPriceEventListener(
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
            log.error("价格表导入失败, 原因: {}", e.getMessage(), e);
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }

    /**
     * 价格表导入监听器
     *
     * @param currentOrg  当前组织
     * @param currentUser 当前用户
     * @param fields      自定义字段集合
     * @return 导入监听器
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CustomFieldImportEventListener<ProductPrice> getPriceEventListener(
            String currentOrg,
            String currentUser,
            List<BaseField> fields,
            Map<Integer, List<CellExtra>> mergeCellMap,
            Map<Integer, Map<Integer, String>> mergeRowDataMap,
            ImportRequest request) {
        AtomicLong initPos = new AtomicLong(getNextOrder(currentOrg));
        ModuleFormConfigDTO priceFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.PRICE.getKey(),
                currentOrg);

        CustomImportAfterDoConsumer<ProductPrice, BaseResourceSubField> afterDo = (prices, priceFields,
                priceFieldBlobs) -> {
            List<LogDTO> logs = new ArrayList<>();
            ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
            switch (importType) {
            case ADD -> {
                prices.forEach(price -> {
                    price.setPos(initPos.getAndAdd(ServiceUtils.POS_STEP));
                    logs.add(new LogDTO(currentOrg, price.getId(), currentUser, LogType.ADD,
                            LogModule.PRODUCT_PRICE_MANAGEMENT, price.getName()));
                });
                productPriceMapper.batchInsert(prices);
                productPriceFieldMapper.batchInsert(
                        priceFields.stream().map(field -> BeanUtils.copyBean(new ProductPriceField(), field)).toList());
                productPriceFieldBlobMapper.batchInsert(priceFieldBlobs.stream()
                        .map(field -> BeanUtils.copyBean(new ProductPriceFieldBlob(), field)).toList());
                logService.batchAdd(logs);
            }
            case UPDATE -> {
                List<String> ids = prices.stream().map(ProductPrice::getId).toList();
                if (org.apache.commons.collections.CollectionUtils.isEmpty(ids)) {
                    break;
                }
                //原数据
                List<ProductPrice> originList = productPriceMapper.selectByIds(ids);
                if (CollectionUtils.isEmpty(originList)) {
                    break;
                }
                Map<String, ProductPrice> originMaps = originList.stream()
                        .collect(Collectors.toMap(ProductPrice::getId, Function.identity()));
                Map<String, List<BaseModuleFieldValue>> originFieldValueMap = productPriceFieldService
                        .getResourceFieldMap(ids, true);

                List<ProductPriceField> insertField = new ArrayList<>();
                List<ProductPriceFieldBlob> insertFieldBlob = new ArrayList<>();
                SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                ExtProductPriceMapper batchMapper = sqlSession.getMapper(ExtProductPriceMapper.class);
                CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);

                if (CollectionUtils.isNotEmpty(prices)) {
                    prices.forEach(batchMapper::updateProductPrice);
                }

                if (CollectionUtils.isNotEmpty(priceFields)) {
                    List<ProductPriceField> fieldList = productPriceFieldMapper
                            .selectByIds(priceFields.stream().map(BaseResourceSubField::getId).toList());
                    Map<String, ProductPriceField> fieldMap = fieldList.stream()
                            .collect(Collectors.toMap(ProductPriceField::getId, Function.identity()));
                    priceFields.forEach(priceField -> {
                        if (fieldMap.containsKey(priceField.getId())) {
                            commonMapper.updateCustomerField("product_price_field", priceField);
                        } else {
                            insertField.add(BeanUtils.copyBean(new ProductPriceField(), priceField));
                        }
                    });
                }

                if (org.apache.commons.collections.CollectionUtils.isNotEmpty(priceFieldBlobs)) {
                    List<ProductPriceFieldBlob> blobList = productPriceFieldBlobMapper
                            .selectByIds(priceFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                    Map<String, ProductPriceFieldBlob> blobMap = blobList.stream()
                            .collect(Collectors.toMap(ProductPriceFieldBlob::getId, Function.identity()));
                    priceFieldBlobs.forEach(priceFieldBlob -> {
                        if (blobMap.containsKey(priceFieldBlob.getId())) {
                            commonMapper.updateCustomerField("product_price_field_blob", priceFieldBlob);
                        } else {
                            insertFieldBlob.add(BeanUtils.copyBean(new ProductPriceFieldBlob(), priceFieldBlob));
                        }
                    });
                }

                sqlSession.flushStatements();
                SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                if (org.apache.commons.collections.CollectionUtils.isNotEmpty(insertField)) {
                    productPriceFieldMapper.batchInsert(insertField);
                }
                if (org.apache.commons.collections.CollectionUtils.isNotEmpty(insertFieldBlob)) {
                    productPriceFieldBlobMapper.batchInsert(insertFieldBlob);
                }

                SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                currentSession.clearCache();

                Map<String, ProductPrice> modifiedMaps = productPriceMapper.selectByIds(ids).stream()
                        .collect(Collectors.toMap(ProductPrice::getId, Function.identity()));
                Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = productPriceFieldService
                        .getResourceFieldMap(ids, true);

                ids.forEach(id -> {
                    ProductPrice originDate = originMaps.get(id);
                    ProductPrice modifiedDate = modifiedMaps.get(id);
                    baseService.handleUpdateLogWithSubTable(originDate, modifiedDate, originFieldValueMap.get(id),
                            modifiedFieldValueMap.get(id), id, modifiedDate.getName(), Translator.get("products_info"),
                            priceFormConfig);
                    LogContextInfo contextInfo = OperationLogContext.getContext();
                    if (contextInfo != null) {
                        LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                LogModule.PRODUCT_PRICE_MANAGEMENT, modifiedDate.getName());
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

        return new CustomFieldImportEventListener<>(
                fields,
                ProductPrice.class,
                currentOrg,
                currentUser,
                "product_price_field",
                "product_price_field_blob",
                afterDo,
                2000,
                mergeCellMap,
                mergeRowDataMap,
                request.getImportType(),
                FormKey.PRICE.getKey());
    }

    /**
     * 构建列表数据
     *
     * @param listData 列表数据
     * @return 列表数据
     */
    public List<ProductPriceResponse> buildList(List<ProductPriceResponse> listData) {
        // 查询列表数据的自定义字段
        Map<String, List<BaseModuleFieldValue>> dataFieldMap = productPriceFieldService.getResourceFieldMap(
                listData.stream().map(ProductPriceResponse::getId).toList(), true);
        // 列表项设置自定义字段&&用户名
        listData.forEach(item -> item.setModuleFields(dataFieldMap.get(item.getId())));
        return baseService.setCreateAndUpdateUserName(listData);
    }

    /**
     * 处理列表数据
     *
     * @param listData 列表数据
     * @return 列表数据
     */
    public List<ProductPriceResponse> processList(List<ProductPriceResponse> listData,
            ModuleFormConfigDTO priceFormConf) {
        // 查询列表数据的自定义字段
        Map<String, List<BaseModuleFieldValue>> dataFieldMap = productPriceFieldService.getResourceFieldMap(
                listData.stream().map(ProductPriceResponse::getId).toList(), true);
        // 列表项设置自定义字段&&用户名
        listData.forEach(item -> {
            if (!dataFieldMap.containsKey(item.getId())) {
                return;
            }
            moduleFormService.processBusinessFieldValues(item, dataFieldMap.get(item.getId()), priceFormConf);
        });
        return baseService.setCreateAndUpdateUserName(listData);
    }

    /**
     * 更新自定义字段
     *
     * @param fields      自定义字段集合
     * @param price       价格表
     * @param currentOrg  当前组织
     * @param currentUser 当前用户
     */
    private void updateFields(List<BaseModuleFieldValue> fields, ProductPrice price, String currentOrg,
            String currentUser) {
        if (fields == null) {
            return;
        }
        productPriceFieldService.deleteByResourceId(price.getId());
        productPriceFieldService.saveModuleField(price, currentOrg, currentUser, fields, true);
    }

    /**
     * 拖拽排序
     *
     * @param request 请求参数
     */
    public void editPos(PosRequest request) {
        ServiceUtils.updatePosFieldByAsc(request,
                ProductPrice.class,
                null,
                null,
                productPriceMapper::selectByPrimaryKey,
                extProductPriceMapper::getPrePos,
                extProductPriceMapper::getLastPos,
                productPriceMapper::update);
    }

    /**
     * 获取下一个排序值
     *
     * @param orgId 组织ID
     * @return 下一个排序值
     */
    public Long getNextOrder(String orgId) {
        Long pos = extProductPriceMapper.getPos(orgId);
        return (pos == null ? 0 : pos) + ServiceUtils.POS_STEP;
    }

    /**
     * 获取价格表名称
     *
     * @param id id
     * @return 名称
     */
    public String getProductPriceName(String id) {
        ProductPrice productPrice = productPriceMapper.selectByPrimaryKey(id);
        return Optional.ofNullable(productPrice).map(ProductPrice::getName).orElse(null);
    }

    /**
     * 通过ID集合获取价格表名称串
     *
     * @param ids ID集合
     * @return 名称字符串
     */
    public String getProductPriceNameByIds(List<String> ids) {
        List<ProductPrice> productPrices = productPriceMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(productPrices)) {
            List<String> names = productPrices.stream().map(ProductPrice::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    /**
     * 通过名称获取价格表集合
     *
     * @param names 名称集合
     * @return 价格表集合
     */
    public List<ProductPrice> getProductPriceListByNames(List<String> names) {
        LambdaQueryWrapper<ProductPrice> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(ProductPrice::getName, names);
        return productPriceMapper.selectListByLambda(lambdaQueryWrapper);
    }

    /**
     * 复制价格表自定义字段信息
     *
     * @param sourceId 源价格表ID
     * @param targetId 目标价格表ID
     */
    private void copyPriceFields(String sourceId, String targetId, String currentOrg, String currentUser) {
        // 表单字段配置 (用于识别流水号字段)
        Map<String, BaseField> fieldConfigMap = moduleFormService.getAllFields(FormKey.PRICE.getKey(), currentOrg)
                .stream().collect(Collectors.toMap(BaseField::getId, Function.identity(), (prev, next) -> next));

        // 1 普通字段
        LambdaQueryWrapper<ProductPriceField> fieldQuery = new LambdaQueryWrapper<>();
        fieldQuery.eq(ProductPriceField::getResourceId, sourceId);
        List<ProductPriceField> sourceFields = productPriceFieldMapper.selectListByLambda(fieldQuery);

        if (CollectionUtils.isNotEmpty(sourceFields)) {
            Map<String, String> bizIdMap = new HashMap<>();
            List<ProductPriceField> targetFields = sourceFields.stream()
                    .peek(field -> {
                        field.setId(IDGenerator.nextStr());
                        field.setResourceId(targetId);
                        // 流水号字段需要重新生成, 避免复制后与原价格表的流水号重复
                        BaseField fieldConfig = fieldConfigMap.get(field.getFieldId());
                        if (fieldConfig instanceof SerialNumberField serialNumberField
                                && field.getFieldValue() != null) {
                            String formulaPrefix = field.getFieldValue().toString()
                                    .replace("${" + serialNumberField.getName() + "}", StringUtils.EMPTY);
                            String newSerialNo = serialNumGenerator.generateByRules(
                                    serialNumberField.getSerialNumberRules(formulaPrefix), currentOrg,
                                    FormKey.PRICE.getKey());
                            if (StringUtils.isNotBlank(newSerialNo)) {
                                field.setFieldValue(newSerialNo);
                            }
                        }
                        // 同一行的 bizID 保持一致
                        String originBizId = field.getBizId();
                        if (StringUtils.isNotBlank(originBizId)) {
                            if (bizIdMap.containsKey(originBizId)) {
                                field.setBizId(bizIdMap.get(originBizId));
                            } else {
                                field.setBizId(IDGenerator.nextStr());
                                bizIdMap.put(originBizId, field.getBizId());
                            }
                        }
                    })
                    .toList();

            productPriceFieldMapper.batchInsert(targetFields);
        }

        // 2 Blob 字段（含附件）
        LambdaQueryWrapper<ProductPriceFieldBlob> blobQuery = new LambdaQueryWrapper<>();
        blobQuery.eq(ProductPriceFieldBlob::getResourceId, sourceId);
        List<ProductPriceFieldBlob> sourceBlobs = productPriceFieldBlobMapper.selectListByLambda(blobQuery);

        Map<String, String> attachmentIdMap = new HashMap<>(8);
        List<String> attachmentFieldIds = moduleFieldExtService.getFieldIdsOfForm(FormKey.PRICE.getKey(), currentOrg);

        if (CollectionUtils.isNotEmpty(sourceBlobs)) {
            List<ProductPriceFieldBlob> targetBlobs = sourceBlobs.stream()
                    .peek(blob -> {
                        blob.setId(IDGenerator.nextStr());
                        blob.setResourceId(targetId);

                        BaseField config = fieldConfigMap.get(blob.getFieldId());
                        if (config != null && FieldType.RICH_TEXT.name().equals(config.getType())
                                && blob.getFieldValue() != null) {
                            String copy = richTextImageService.copyField(currentOrg, currentUser, sourceId,
                                    FormKey.PRICE.getKey(), blob.getFieldId(), blob.getFieldValue());
                            blob.setFieldValue(richTextImageService.saveField(FormKey.PRICE.getKey(), currentOrg,
                                    targetId, currentUser, blob.getFieldId(), copy));
                        } else if (attachmentFieldIds.contains(blob.getFieldId()) && blob.getFieldValue() != null) {
                            List<String> attachmentIds = JSON.parseArray(
                                    blob.getFieldValue().toString(),
                                    String.class);

                            List<String> copyAttachmentIds = new ArrayList<>();
                            attachmentIds.forEach(id -> {
                                attachmentIdMap.putIfAbsent(id, IDGenerator.nextStr());
                                copyAttachmentIds.add(attachmentIdMap.get(id));
                            });

                            blob.setFieldValue(JSON.toJSONString(copyAttachmentIds));
                        }
                    })
                    .toList();

            productPriceFieldBlobMapper.batchInsert(targetBlobs);
        }

        // 3 复制附件实体
        attachmentService.batchCopyOfIdMap(attachmentIdMap, targetId, currentUser);
    }

    /**
     * 获取数据
     */
    public Set<String> getPriceData(Object resourceId, String fieldId, Object fieldValue) {
        List<ProductPriceField> productPriceFields = extProductPriceMapper.getPriceData(resourceId, fieldId,
                fieldValue);
        return productPriceFields.stream().map(ProductPriceField::getBizId).collect(Collectors.toSet());
    }

    public Set<String> getPriceBlobData(Object resourceId, String fieldId, String fieldValue) {
        List<ProductPriceField> productPriceFields = extProductPriceMapper.getPriceBlobData(resourceId, fieldId,
                fieldValue);
        return productPriceFields.stream().map(ProductPriceField::getBizId).collect(Collectors.toSet());
    }

    /**
     * 匹配bizId
     */
    public Set<String> getBizIdsByResource(Object resourceId, String productName) {
        List<String> bizIds = extProductPriceMapper.getBizIdsByResource(resourceId.toString(), productName);
        return CollectionUtils.isNotEmpty(bizIds) ? new HashSet<>(bizIds) : new HashSet<>(0);
    }
}
