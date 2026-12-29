package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.product.service.ProductPriceService;
import cn.cordys.crm.system.constants.FieldSourceType;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.mybatis.EntityTableMapper;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.metadata.CellExtra;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 自定义字段导入处理器
 *
 * @param <T> 业务实体
 * @author song-cc-rock
 */
@Slf4j
public class CustomFieldImportEventListener<T> extends CustomFieldCheckEventListener {

    /**
     * 主表数据
     */
    @Getter
    private final List<T> dataList;
    /**
     * 自定义字段集合&amp;Blob字段集合
     */
    private final List<BaseResourceSubField> fields;
    private final List<BaseResourceSubField> blobFields;
    protected final String fieldTableBlob;
    /**
     * 批次限制
     */
    private final int batchSize;
    /**
     * 业务实体
     */
    private final Class<T> entityClass;
    /**
     * 流水号计数器所属的表单，允许导入入口覆盖默认实体名。
     */
    private final String serialFormKey;
    /**
     * method cache
     */
    private final Map<String, Method> methodCache = new HashMap<>();
    /**
     * 操作人
     */
    private final String operator;
    /**
     * 后置处理函数(入库)
     */
    private final CustomImportAfterDoConsumer<T, BaseResourceSubField> consumer;
    /**
     * 序列化字段及生成器
     */
    private BaseField serialField;
    private final SerialNumGenerator serialNumGenerator;
    private final ProductPriceService productPriceService;
    /**
     * 成功条数
     */
    @Getter
    private int successCount;
    /**
     * 临时合并实体
     */
    private T mergedTmpEntity;
    private int subRowId;
    private static final String REF_SYMBOL = "🔗";
    private static final String REF_UNDERLINE = "_ref_";

    public CustomFieldImportEventListener(List<BaseField> fields, Class<T> clazz, String currentOrg, String operator,
            String fieldTable, String fieldTableBlob,
            CustomImportAfterDoConsumer<T, BaseResourceSubField> consumer, int batchSize,
            Map<Integer, List<CellExtra>> mergeCellMap, Map<Integer, Map<Integer, String>> mergeRowDataMap,
            String importType) {
        this(fields, clazz, currentOrg, operator, fieldTable, fieldTableBlob, consumer, batchSize,
                mergeCellMap, mergeRowDataMap, importType, clazz.getSimpleName().toLowerCase());
    }

    /**
     * 使用指定表单的流水号计数器，供导入与新建共用序列。
     */
    public CustomFieldImportEventListener(List<BaseField> fields, Class<T> clazz, String currentOrg, String operator,
            String fieldTable, String fieldTableBlob,
            CustomImportAfterDoConsumer<T, BaseResourceSubField> consumer, int batchSize,
            Map<Integer, List<CellExtra>> mergeCellMap, Map<Integer, Map<Integer, String>> mergeRowDataMap,
            String importType, String serialFormKey) {
        super(fields, EntityTableMapper.generateTableName(clazz), fieldTable, currentOrg, mergeCellMap, mergeRowDataMap,
                importType);
        this.entityClass = clazz;
        this.serialFormKey = serialFormKey;
        this.operator = operator;
        this.serialNumGenerator = CommonBeanFactory.getBean(SerialNumGenerator.class);
        this.productPriceService = CommonBeanFactory.getBean(ProductPriceService.class);
        this.consumer = consumer;
        this.fieldTableBlob = fieldTableBlob;
        this.batchSize = batchSize > 0 ? batchSize : 2000;
        // 初始化大小,扩容有开销
        this.dataList = new ArrayList<>(batchSize);
        this.fields = new ArrayList<>(batchSize);
        this.blobFields = new ArrayList<>(batchSize);
        // 缓存方法, 频繁反射有开销
        cacheSetterMethods();
    }

    @Override
    public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
        super.invokeHeadMap(headMap, context);
        if (Strings.CI.equals(importType, ImportType.ADD.name())) {
            // 业务流水号由对应服务在导入后处理生成，避免同一条记录重复取号。
            Optional<BaseField> anySerial = this.fieldMap.values().stream()
                    .filter(field -> field.isSerialNumber() && !field.hasBusinessKey()).findAny();
            anySerial.ifPresent(field -> serialField = field);
        }
    }

    @Override
    public void invoke(Map<Integer, String> data, AnalysisContext analysisContext) {
        super.invoke(data, analysisContext);
        Integer rowIndex = analysisContext.readRowHolder().getRowIndex();
        if (this.errRows.contains(rowIndex)) {
            // 合并的主表字段有误时，整段都不能创建或写入主表实体。
            if (mergeCellMap != null && mergeCellMap.getOrDefault(rowIndex, List.of()).stream()
                    .anyMatch(mergedFieldErrors::containsKey)) {
                return;
            }

            // 首行
            if (isMergeFirstRow(rowIndex)) {
                try {
                    createEntity(data);
                    return;
                } catch (Exception e) {
                    throw new GenericException("创建实体类失败");
                }
            }
            // 尾行
            if (isMergedLastRow(rowIndex)) {
                dataList.add(mergedTmpEntity);
                mergedTmpEntity = null;
            }
            if (Strings.CI.equals(importType, ImportType.UPDATE.name())) {
                subRowId++;
            }
            return;
        }
        // build entity by row-data
        buildEntityFromRow(rowIndex, data);
        if (dataList.size() >= batchSize) {
            batchProcessData();
        }
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext analysisContext) {
        if (CollectionUtils.isNotEmpty(this.dataList) || CollectionUtils.isNotEmpty(this.fields)
                || CollectionUtils.isNotEmpty(this.blobFields)) {
            batchProcessData();
        }
        log.info("数据导入完成, 总行数: {}", successCount);
    }

    /**
     * 批量入库操作
     */
    private void batchProcessData() {
        try {
            // 执行入库
            consumer.accept(this.dataList, this.fields, this.blobFields);
        } catch (Exception e) {
            // 入库异常,不影响后续批次
            log.error("批量插入异常", e);
            throw new GenericException(e.getCause());
        } finally {
            // 批次插入成功, 统计&&清理
            successCount += this.dataList.size();
            this.dataList.clear();
            this.fields.clear();
            this.blobFields.clear();
        }
    }

    /**
     * 构建行列数据 => 实体
     *
     * @param rowIndex 行序号
     * @param rowData  行数据
     */
    private void buildEntityFromRow(Integer rowIndex, Map<Integer, String> rowData) {
        try {
            if (isNormalRow(rowIndex) || isMergeFirstRow(rowIndex) && mergedTmpEntity == null) {
                // 非合并行才创建实体
                createEntity(rowData);
            } else {
                subRowId++;
            }
            if (mergedTmpEntity == null) {
                return;
            }
            Optional<Object> id = Optional.ofNullable(getResourceId(mergedTmpEntity));
            if (id.isEmpty()) {
                return;
            }
            String bizId = IDGenerator.nextStr();
            headMap.forEach((k, v) -> {
                v = v.replaceAll("\u00A0", "").trim();
                BaseField field = fieldMap.get(v);
                if (field == null || field.isSerialNumber()) {
                    return;
                }
                if (Strings.CI.equals(importType, ImportType.UPDATE.name()) && !field.getEditable() && !Strings.CI
                        .equalsAny(field.getType(), FieldType.FORMULA.name(), FieldType.STATISTIC.name())) {
                    return;
                }
                Object val = convertValue(rowData.get(k), field);
                if (val == null) {
                    return;
                }

                Set<String> commonBizIds = buildPriceShowField(field, val, v, rowData);
                if (CollectionUtils.isNotEmpty(commonBizIds) && commonBizIds.size() == 1) {
                    BaseResourceSubField resourceField = new BaseResourceSubField();
                    if (Strings.CI.equals(importType, ImportType.UPDATE.name())) {
                        String finalV = v;
                        String refSubId = subTable.entrySet().stream()
                                .filter(e -> e.getValue() != null && e.getValue().equals(finalV))
                                .map(Map.Entry::getKey)
                                .findFirst()
                                .orElse(null);
                        BaseResourceSubField baseResourceSubField = new BaseResourceSubField();
                        baseResourceSubField = commonMapper.getResourceField(fieldTable, id.get().toString(),
                                "price_sub", (maxHeadRow > 1 && refSubMap.containsKey(v)) ? subRowId : null, refSubId);
                        if (baseResourceSubField != null && StringUtils.isNotBlank(baseResourceSubField.getId())) {
                            resourceField.setId(baseResourceSubField.getId());
                        } else {
                            resourceField.setId(IDGenerator.nextStr());
                        }
                    } else {
                        resourceField.setId(IDGenerator.nextStr());
                    }
                    resourceField.setResourceId(id.get().toString());
                    resourceField.setFieldId("price_sub");
                    resourceField.setFieldValue(commonBizIds.stream().findFirst().get());
                    if (refSubMap.containsKey(v)) {
                        resourceField.setRefSubId(refSubMap.get(v));
                        resourceField.setRowId(String.valueOf(subRowId));
                        resourceField.setBizId(bizId);
                    }
                    fields.add(resourceField);
                }

                if (!refSubMap.containsKey(v) && !isNormalRow(rowIndex) && !isMergeFirstRow(rowIndex)) {
                    // 除合并的首行外, 其余合并行非子表字段都跳过
                    return;
                }
                if (businessFieldMap.containsKey(field.getInternalKey()) && !refSubMap.containsKey(v)) {
                    try {
                        setPropertyValue(mergedTmpEntity, businessFieldMap.get(field.getInternalKey()).getBusinessKey(),
                                val);
                    } catch (Exception e) {
                        throw new GenericException(e);
                    }
                } else {
                    BaseResourceSubField resourceField = new BaseResourceSubField();
                    if (Strings.CI.equals(importType, ImportType.UPDATE.name())) {
                        BaseResourceSubField baseResourceSubField = new BaseResourceSubField();
                        if (field.isBlob()) {
                            baseResourceSubField = commonMapper.getResourceField(fieldTableBlob, id.get().toString(),
                                    field.idOrBusinessKey(),
                                    (maxHeadRow > 1 && refSubMap.containsKey(v)) ? subRowId : null, null);
                        } else {
                            baseResourceSubField = commonMapper.getResourceField(fieldTable, id.get().toString(),
                                    field.idOrBusinessKey(),
                                    (maxHeadRow > 1 && refSubMap.containsKey(v)) ? subRowId : null, null);
                        }
                        if (baseResourceSubField != null && StringUtils.isNotBlank(baseResourceSubField.getId())) {
                            resourceField.setId(baseResourceSubField.getId());
                        } else {
                            resourceField.setId(IDGenerator.nextStr());
                        }
                    } else {
                        resourceField.setId(IDGenerator.nextStr());
                    }
                    resourceField.setResourceId(id.get().toString());
                    resourceField.setFieldId(field.idOrBusinessKey());
                    resourceField.setFieldValue(val);
                    if (refSubMap.containsKey(v)) {
                        resourceField.setRefSubId(refSubMap.get(v));
                        resourceField.setRowId(String.valueOf(subRowId));
                        resourceField.setBizId(bizId);
                    }
                    if (field.isBlob()) {
                        if (val instanceof List<?> valList) {
                            resourceField.setFieldValue(JSON.toJSONString(valList));
                        }
                        blobFields.add(resourceField);
                    } else {
                        fields.add(resourceField);
                    }
                }
            });
            if (isNormalRow(rowIndex) || isMergedLastRow(rowIndex)) {
                if (serialField != null) {
                    BaseResourceSubField serialResource = new BaseResourceSubField();
                    serialResource.setId(IDGenerator.nextStr());
                    serialResource.setResourceId(id.get().toString());
                    serialResource.setFieldId(serialField.idOrBusinessKey());
                    String serialNo = serialNumGenerator.generateByRules(
                            ((SerialNumberField) serialField).getSerialNumberRules(),
                            currentOrg, serialFormKey);
                    serialResource.setFieldValue(serialNo);
                    if (refSubMap.containsKey(serialField.getName())) {
                        serialResource.setRefSubId(refSubMap.get(serialField.getName()));
                        serialResource.setRowId(String.valueOf(subRowId));
                        serialResource.setBizId(bizId);
                    }
                    fields.add(serialResource);
                }
                // 合并最后行, 添加并清除实体
                dataList.add(mergedTmpEntity);
                mergedTmpEntity = null;
            }
        } catch (Exception e) {
            log.error("导入数据失败, 行号={}", rowIndex + 1, e);
            throw new GenericException(
                    Translator.getWithArgs("import.error", rowIndex + 1).concat(" " + e.getMessage()));
        }
    }

    /**
     * 处理价格表，子表格显示字段导入
     *
     * @param resourceId 价格表id
     */
    private Set<String> buildPriceShowField(BaseField field, Object resourceId, String v,
            Map<Integer, String> rowData) {
        Set<String> commonBizIds = null;
        if (field instanceof DatasourceField datasourceField) {
            if (Strings.CI.equals(datasourceField.getDataSourceType(), FieldSourceType.PRICE.name())
                    && refSubMap.containsKey(v)) {
                //获取到价格表的子表格所有显示字段的key
                String subName = v.split("_")[0];
                List<Integer> keys = headMap.entrySet().stream()
                        .filter(entry -> priceSubRefFieldMap.keySet().stream()
                                .anyMatch(name -> Objects.equals(entry.getValue().replaceAll("\u00A0", "").trim(),
                                        name + REF_SYMBOL) && (entry.getValue().contains(subName))))
                        .map(Map.Entry::getKey).toList();
                for (Integer key : keys) {
                    if (rowData.containsKey(key)) {
                        String data = rowData.get(key);
                        if (StringUtils.isBlank(data)) {
                            //没数据 匹配下一个字段
                            continue;
                        }
                        BaseField baseField = priceSubRefFieldMap
                                .get(headMap.get(key).replace(REF_SYMBOL, "").replaceAll("\u00A0", ""));
                        Set<String> bizIds = new HashSet<>();
                        if (baseField instanceof DatasourceField sourceField
                                && Strings.CI.equals(sourceField.getDataSourceType(), "PRODUCT")
                                && Strings.CI.equals(sourceField.getInternalKey(), "priceProduct")) {
                            bizIds = productPriceService.getBizIdsByResource(resourceId, data);
                        } else {
                            Object val = convertValue(data, baseField);
                            if (val == null) {
                                //val为空，也继续匹配下一个字段
                                continue;
                            }
                            // 价格表自定义字段按原始 ID 存储，查询时去掉引用字段的数据源前缀。
                            String fieldId = baseField.hasBusinessKey() ? baseField.getBusinessKey()
                                    : Strings.CS.removeStart(baseField.getId(), field.getId() + REF_UNDERLINE);
                            if (baseField.isBlob()) {
                                var customFieldResolver = ModuleFieldResolverFactory.getFieldResolver(baseField);
                                bizIds = productPriceService.getPriceBlobData(resourceId, fieldId,
                                        customFieldResolver.convertToString(baseField, val));
                            } else {
                                bizIds = productPriceService.getPriceData(resourceId, fieldId, val);
                            }
                        }
                        if (CollectionUtils.isEmpty(bizIds)) {
                            commonBizIds = null;
                            break;
                        }
                        if (commonBizIds == null) {
                            //第一次查询结果
                            commonBizIds = new HashSet<>(bizIds);
                        } else {
                            //求交集
                            commonBizIds.retainAll(bizIds);
                            //交集已经为空，break
                            if (commonBizIds.isEmpty()) {
                                commonBizIds = null;
                                break;
                            }
                        }
                    }
                }
            }
        }
        return commonBizIds;
    }

    private void createEntity(Map<Integer, String> rowData) throws Exception {
        String rowKey = IDGenerator.nextStr();
        if (Strings.CI.equals(importType, ImportType.UPDATE.name())) {
            Integer key = headMap.entrySet().stream()
                    .filter(entry -> Strings.CI.equals(entry.getValue(), RESOURCE_ID_COLUMN_KEY))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElse(null);
            if (key != null && rowData.containsKey(key)) {
                rowKey = rowData.get(key);
            }
        }

        mergedTmpEntity = entityClass.getDeclaredConstructor().newInstance();
        setInternal(mergedTmpEntity, rowKey);
        subRowId = 1;
    }

    /**
     * 自定义字段文本转换
     *
     * @param text  文本
     * @param field 字段
     * @return 值
     */
    private Object convertValue(String text, BaseField field) {
        if (StringUtils.isEmpty(text)) {
            return null;
        }
        try {
            var customFieldResolver = ModuleFieldResolverFactory.getFieldResolver(field);
            return customFieldResolver.textToValue(field, text);
        } catch (Exception e) {
            throw new GenericException(
                    Translator.getWithArgs("field.parse.error", field.getName(), text, e.getMessage()), e);
        }
    }

    /**
     * 缓存entity setter
     */
    private void cacheSetterMethods() {
        for (Method method : entityClass.getMethods()) {
            if (method.getName().startsWith("set") && method.getParameterCount() == 1) {
                String fieldName = method.getName().substring(3);
                String property = Character.toLowerCase(fieldName.charAt(0)) + fieldName.substring(1);
                methodCache.put("set:" + property, method);
            } else if (method.getParameterCount() == 0 && Strings.CS.equals(method.getName(), "getId")) {
                methodCache.put("get:id", method);
            }
        }
    }

    /**
     * 判断是否合并首行
     *
     * @param rowIndex 行号
     * @return 是否为合并首行
     */
    private boolean isMergeFirstRow(int rowIndex) {
        if (mergeCellMap == null) {
            return false;
        }
        List<CellExtra> cellExtras = mergeCellMap.get(rowIndex);
        return cellExtras != null && cellExtras.stream()
                .anyMatch(extra -> rowIndex == extra.getFirstRowIndex() && extra.getLastRowIndex() > rowIndex);
    }

    /**
     * 判断当前行是否为合并尾行
     *
     * @param rowIndex 行号
     * @return 是否为合并尾行
     */
    private boolean isMergedLastRow(int rowIndex) {
        if (mergeCellMap == null) {
            return false;
        }
        List<CellExtra> cellExtras = mergeCellMap.get(rowIndex);
        return cellExtras != null && cellExtras.stream().anyMatch(
                extra -> rowIndex == extra.getLastRowIndex() && extra.getLastRowIndex() > extra.getFirstRowIndex());
    }

    /**
     * 非合并行
     *
     * @param rowIndex 行号
     * @return 是否为正常行
     */
    private boolean isNormalRow(int rowIndex) {
        return mergeCellMap == null || !mergeCellMap.containsKey(rowIndex);
    }

    /**
     * 设置entity内部字段
     *
     * @param instance 实例对象
     * @param rowKey   唯一Key
     * @throws Exception 异常
     */
    private void setInternal(T instance, String rowKey) throws Exception {
        methodCache.get("set:id").invoke(instance, rowKey);
        methodCache.get("set:createUser").invoke(instance, operator);
        methodCache.get("set:createTime").invoke(instance, System.currentTimeMillis());
        methodCache.get("set:updateUser").invoke(instance, operator);
        methodCache.get("set:updateTime").invoke(instance, System.currentTimeMillis());
        methodCache.get("set:organizationId").invoke(instance, currentOrg);
    }

    /**
     * 设置属性值
     *
     * @param instance  实例对象
     * @param fieldName 字段名
     * @param value     值
     * @throws Exception 异常
     */
    private void setPropertyValue(T instance, String fieldName, Object value) throws Exception {
        Method setter = methodCache.get("set:" + fieldName);
        if (setter != null) {
            setter.invoke(instance, value);
        }
    }

    /**
     * 获取资源ID
     *
     * @param instance 实例对象
     * @return 资源ID
     * @throws Exception 异常信息
     */
    private Object getResourceId(T instance) throws Exception {
        Method getter = methodCache.get("get:id");
        if (getter != null) {
            return getter.invoke(instance);
        }
        return null;
    }
}
