package cn.cordys.common.service;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.context.SourceDetailResolveContext;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceField;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.WriteReceiptEvidence;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.field.base.SubField;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.RichTextDocument;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.EntityTableMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.collections.ListUtils;
import org.apache.commons.collections.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static cn.cordys.common.constants.CommonResultCode.FIELD_VALIDATE_ERROR;

/**
 * 资源与模块字段值的公共处理类
 *
 * @author jianxing
 */
@Slf4j
public abstract class BaseResourceFieldService<T extends BaseResourceField, V extends BaseResourceField>
        extends BaseResourceService {

    @Resource
    private SerialNumGenerator serialNumGenerator;
    @Resource
    private CommonMapper commonMapper;
    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;
    @Resource
    private FieldReferenceService fieldReferenceService;
    @Resource
    private RichTextImageService richTextImageService;

    private static final String ROW_BIZ_ID = "id";
    public static final String DETAIL_FIELD_PARAM_NAME = FieldReferenceService.DETAIL_FIELD_PARAM_NAME;
    private static final String PRICE_SUB_ROW_KEY = "price_sub";
    public static final int MAX_NUMBER_LENGTH = 50;
    public static final String REF_UNDERLINE = FieldReferenceService.REF_UNDERLINE;

    /**
     * 获取资源字段类型 (T)
     *
     * @return 资源字段类型
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    private Class<T> getResourceFieldClass() {
        Type type = getGenericType(0);
        if (type instanceof Class tClass) {
            return tClass;
        } else {
            throw new IllegalArgumentException("Type cannot be converted to Class: " + type);
        }
    }

    /**
     * 获取资源大字段类型 (V)
     *
     * @return 资源大字段类型
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    private Class<V> getResourceFieldBlobClass() {
        Type type = getGenericType(1);
        if (type instanceof Class vClass) {
            return vClass;
        } else {
            throw new IllegalArgumentException("Type cannot be converted to Class: " + type);
        }
    }

    /**
     * 获取泛型类型
     *
     * @param index 泛型参数索引
     * @return 泛型类型
     */
    protected Type getGenericType(int index) {
        // 获取当前类的泛型父类
        Type superclass = getClass().getGenericSuperclass();

        // 检查是否是ParameterizedType
        if (superclass instanceof ParameterizedType parameterizedType) {
            // 获取泛型类型的实际类型参数
            Type[] typeArguments = parameterizedType.getActualTypeArguments();

            // 返回第一个泛型类型参数
            return typeArguments[index];
        }

        throw new IllegalStateException("No generic type found");
    }

    /**
     * 获取表单Key
     *
     * @return 表单Key
     */
    protected abstract String getFormKey();

    /**
     * 获取资源字段Mapper
     *
     * @return FieldMapper
     */
    protected abstract BaseMapper<T> getResourceFieldMapper();

    /**
     * 获取资源大字段Mapper
     *
     * @return BlobFieldMapper
     */
    protected abstract BaseMapper<V> getResourceFieldBlobMapper();

    /**
     * 获取资源所有字段值
     *
     * @param resourceId 资源ID
     * @return 字段值集合
     */
    public List<BaseModuleFieldValue> getModuleFieldValuesByResourceId(String resourceId) {
        List<BaseModuleFieldValue> fieldValues = getResourceFieldMap(List.of(resourceId), true).get(resourceId);
        return fieldValues == null ? new ArrayList<>(0) : fieldValues;
    }

    /**
     * 业务快照和附件清理必须区分真实空值与读取失败，避免用容错空结果覆盖或删除原数据。
     */
    public List<BaseModuleFieldValue> getModuleFieldValuesByResourceIdStrict(String resourceId) {
        List<BaseModuleFieldValue> fieldValues = getResourceFieldMap(List.of(resourceId), true, true).get(resourceId);
        return fieldValues == null ? new ArrayList<>(0) : fieldValues;
    }

    /**
     * 保存字段值
     *
     * @param resource          资源
     * @param orgId             组织ID
     * @param userId            用户ID
     * @param moduleFieldValues 自定义字段值
     * @param update            是否更新
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public <K> void saveModuleField(K resource, String orgId, String userId,
            List<BaseModuleFieldValue> moduleFieldValues, boolean update) {
        List<BaseField> allFields = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                .getAllFields(getFormKey(), OrganizationContext.getOrganizationId());
        if (CollectionUtils.isEmpty(allFields)) {
            return;
        }

        String resourceId = (String) getResourceFieldValue(resource, "id");

        Map<String, BaseModuleFieldValue> fieldValueMap;
        if (CollectionUtils.isNotEmpty(moduleFieldValues)) {
            fieldValueMap = moduleFieldValues.stream()
                    .collect(Collectors.toMap(BaseModuleFieldValue::getFieldId, v -> v));
        } else {
            fieldValueMap = new HashMap<>(8);
        }

        // 校验业务字段，字段值是否重复
        businessFieldRepeatCheck(orgId, resource, update ? List.of(resourceId) : List.of(), allFields);

        syncAttachmentFields(orgId, resourceId, userId, allFields, fieldValueMap);
        for (BaseField field : allFields) {
            BaseModuleFieldValue submitted = fieldValueMap.get(field.getId());
            if (FieldType.RICH_TEXT.name().equals(field.getType()) && submitted != null && !submitted.valid()
                    && StringUtils.isBlank(field.getResourceFieldId())) {
                richTextImageService.saveField(getFormKey(), orgId, resourceId, userId, field.getId(), null);
            }
        }

        // 处理字段值
        Map<String, String> serialNumCache = new HashMap<>(2);
        List<T> customerFields = new ArrayList<>();
        List<V> customerFieldBlobs = new ArrayList<>();
        allFields.stream()
                .filter(field -> {
                    BaseModuleFieldValue fieldValue = fieldValueMap.get(field.getId());
                    return (fieldValue != null && fieldValue.valid()) || field.isSerialNumber() || field.isSubField()
                            || field.includeFormula();
                })
                .sorted(Comparator.comparing((BaseField f) -> !f.isSerialNumber())
                        .thenComparing(f -> f.getPos() != null ? f.getPos() : Long.MAX_VALUE))
                .forEach(field -> {
                    // 引用字段跳过
                    if (StringUtils.isNotEmpty(field.getResourceFieldId())) {
                        return;
                    }
                    BaseModuleFieldValue fieldValue = processSpecialFieldValue(resource, field, fieldValueMap,
                            serialNumCache, update, orgId);
                    // 空值跳过
                    if (fieldValue == null || fieldValue.getFieldValue() == null) {
                        return;
                    }
                    // 处理子表格值
                    if (field.isSubField() && fieldValue.getFieldValue() != null) {
                        saveSubFieldValue(resourceId, (SubField) field, fieldValue, customerFields, customerFieldBlobs);
                        return;
                    }

                    if (field.needRepeatCheck()) {
                        checkUnique(fieldValue, field, null);
                    }

                    // 获取字段解析器
                    AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                            .getResolver(field.getType());
                    // 校验参数值
                    customFieldResolver.validate(field, fieldValue.getFieldValue());
                    // 将参数值转换成字符串入库
                    String strValue = customFieldResolver.convertToString(field, fieldValue.getFieldValue());
                    if (FieldType.RICH_TEXT.name().equals(field.getType())) {
                        strValue = richTextImageService.saveField(getFormKey(), orgId, resourceId, userId,
                                field.getId(), strValue);
                        // 快照和操作日志仍使用本次提交的字段对象，统一使用实际入库的正文。
                        fieldValue.setFieldValue(RichTextDocument.read(strValue));
                    }
                    if (field.isBlob()) {
                        customerFieldBlobs.add(supplyNewResource(this::newResourceFieldBlob, resourceId,
                                fieldValue.getFieldId(), strValue));
                    } else {
                        customerFields.add(supplyNewResource(this::newResourceField, resourceId,
                                fieldValue.getFieldId(), strValue));
                    }
                });

        // 字段值入库
        if (CollectionUtils.isNotEmpty(customerFields)) {
            Integer rows = getResourceFieldMapper().batchInsert(customerFields);
            WriteReceiptEvidence.fieldsInserted(customerFields, rows);
        }
        if (CollectionUtils.isNotEmpty(customerFieldBlobs)) {
            Integer rows = getResourceFieldBlobMapper().batchInsert(customerFieldBlobs);
            WriteReceiptEvidence.fieldsInserted(customerFieldBlobs, rows);
        }
    }

    /**
     * 保存子字段值
     *
     * @param resourceId 资源ID
     * @param subField   子字段信息
     * @param fieldValue 子字段值
     * @param fields     字段值集合
     * @param fieldBlobs 大字段值集合
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void saveSubFieldValue(String resourceId, SubField subField, BaseModuleFieldValue fieldValue,
            List<T> fields, List<V> fieldBlobs) {
        List<Map<String, Object>> subValues = (List) fieldValue.getFieldValue();
        if (CollectionUtils.isEmpty(subValues)) {
            return;
        }
        Map<String, BaseField> subFieldMap = new HashMap<>(subField.getSubFields().size());
        subField.getSubFields().forEach(f -> {
            if (StringUtils.isNotEmpty(f.getResourceFieldId())) {
                return;
            }
            if (StringUtils.isNotEmpty(f.getBusinessKey())) {
                subFieldMap.put(f.getBusinessKey(), f);
            } else {
                subFieldMap.put(f.getId(), f);
            }
        });
        List<Map<String, Object>> normalizedRows = null;
        int rowId = 1;
        for (Map<String, Object> subValue : subValues) {
            Map<String, Object> normalizedRow = null;
            // 子表行数据, 如果存在ID, 则使用旧ID作为bizId, 不存在则生成一个唯一ID, 保证行数据关联正确
            String bizId = subValue.containsKey("id") ? subValue.get("id").toString() : IDGenerator.nextStr();
            int fieldSize = fields.size();
            int blobSize = fieldBlobs.size();
            for (Map.Entry<String, Object> kv : subValue.entrySet()) {
                if (Strings.CS.equals(kv.getKey(), PRICE_SUB_ROW_KEY) && kv.getValue() != null) {
                    T t = supplyNewResource(this::newResourceField, resourceId, kv.getKey(), kv.getValue().toString());
                    setResourceFieldValue(t, "rowId", String.valueOf(rowId));
                    setResourceFieldValue(t, "refSubId", subField.getId());
                    setResourceFieldValue(t, "bizId", bizId);
                    fields.add(t);
                    continue;
                }
                BaseField field = subFieldMap.get(kv.getKey());
                if (field == null) {
                    continue;
                }
                AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                        .getResolver(field.getType());
                customFieldResolver.validate(field, kv.getValue());
                if (kv.getValue() == null) {
                    continue;
                }
                String strValue = customFieldResolver.convertToString(field, kv.getValue());
                if (FieldType.RICH_TEXT.name().equals(field.getType())) {
                    strValue = RichTextDocument.withoutManagedImages(strValue);
                    if (!Objects.equals(strValue, kv.getValue())) {
                        if (normalizedRow == null) {
                            normalizedRow = new LinkedHashMap<>(subValue);
                        }
                        normalizedRow.put(kv.getKey(), RichTextDocument.read(strValue));
                    }
                }
                if (field.isBlob()) {
                    V v = supplyNewResource(this::newResourceFieldBlob, resourceId, kv.getKey(), strValue);
                    setResourceFieldValue(v, "rowId", String.valueOf(rowId));
                    setResourceFieldValue(v, "refSubId", subField.getId());
                    setResourceFieldValue(v, "bizId", bizId);
                    fieldBlobs.add(v);
                } else {
                    T t = supplyNewResource(this::newResourceField, resourceId, kv.getKey(), strValue);
                    setResourceFieldValue(t, "rowId", String.valueOf(rowId));
                    setResourceFieldValue(t, "refSubId", subField.getId());
                    setResourceFieldValue(t, "bizId", bizId);
                    fields.add(t);
                }
            }
            if (fields.size() == fieldSize && fieldBlobs.size() == blobSize) {
                // 空行也保存行标记，避免后续行号断档
                T rowMarker = supplyNewResource(this::newResourceField, resourceId, ROW_BIZ_ID, bizId);
                setResourceFieldValue(rowMarker, "rowId", String.valueOf(rowId));
                setResourceFieldValue(rowMarker, "refSubId", subField.getId());
                setResourceFieldValue(rowMarker, "bizId", bizId);
                fields.add(rowMarker);
            }
            // 仅复制发生变更的行，兼容调用方传入不可变的行或列表。
            if (normalizedRow != null) {
                if (normalizedRows == null) {
                    normalizedRows = new ArrayList<>(subValues);
                }
                normalizedRows.set(rowId - 1, normalizedRow);
            }
            rowId++;
        }
        if (normalizedRows != null) {
            fieldValue.setFieldValue(normalizedRows);
        }
    }

    /**
     * 校验业务字段，字段值是否重复
     *
     * @param <K>       资源类型
     * @param orgId     组织ID
     * @param resource  资源
     * @param updateIds 资源ID集合
     * @param allFields 所有字段
     */
    private <K> void businessFieldRepeatCheck(String orgId, K resource, List<String> updateIds,
            List<BaseField> allFields) {
        Map<String, BusinessModuleField> businessModuleFieldMap = Arrays.stream(BusinessModuleField.values())
                .collect(Collectors.toMap(BusinessModuleField::getKey, Function.identity()));

        allFields.forEach(field -> {
            if (businessModuleFieldMap.containsKey(field.getInternalKey())) {
                BusinessModuleField businessModuleField = businessModuleFieldMap.get(field.getInternalKey());
                businessFieldRepeatCheck(orgId, resource, updateIds, field, businessModuleField.getBusinessKey());
            }
        });
    }

    /**
     * 批量更新自定义字段或业务字段值
     *
     * @param <K>                资源类型
     * @param request            批量参数
     * @param field              字段信息
     * @param originResourceList 旧的字段值
     * @param clazz              资源类对象
     * @param logModule          日志类型
     * @param batchInsertFunc    批量更新回调函数
     * @param userId             当前用户ID
     * @param orgId              当前组织ID
     */
    public <K> void batchUpdate(ResourceBatchEditRequest request,
            BaseField field,
            List<K> originResourceList,
            Class<K> clazz,
            String logModule,
            Consumer<BatchUpdateDbParam> batchInsertFunc,
            String userId,
            String orgId,
            boolean saveLog) {
        if (field.needRepeatCheck() && request.getIds().size() > 1 && isNotBlank(request.getFieldValue())) {
            // 如果字段唯一，则校验不能同时修改多条
            throw OperationFailure.DUPLICATE_VALUE.exception("common.field_value.repeat", field.getName());
        }

        BatchUpdateDbParam updateParam = new BatchUpdateDbParam();
        updateParam.setIds(request.getIds());
        // 修改更新时间和用户
        updateParam.setUpdateTime(System.currentTimeMillis());
        updateParam.setUpdateUser(userId);

        if (StringUtils.isNotBlank(field.getBusinessKey())) {
            // 设置值&&唯一性校验
            K resource = newInstance(clazz);
            setResourceFieldValue(resource, field.getBusinessKey(), request.getFieldValue());
            businessFieldRepeatCheck(orgId, resource, request.getIds(), field, field.getBusinessKey());
            updateParam.setFieldName(field.getBusinessKey());
            updateParam.setFieldValue(request.getFieldValue());
            if (saveLog) {
                // 添加日志
                addBusinessFieldBatchUpdateLog(originResourceList, field, request, logModule, userId, orgId);
            }
        } else {
            ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(request.getFieldId());
            List<? extends BaseResourceField> originFields;
            if (field.isBlob()) {
                originFields = getResourceFieldBlob(request.getIds(), request.getFieldId());
            } else {
                originFields = getResourceField(request.getIds(), request.getFieldId());
            }
            // 删除旧值 && 唯一性校验 && 添加新值
            batchDeleteFieldValues(request, moduleField);
            if (field.needRepeatCheck() && isNotBlank(request.getFieldValue())) {
                checkUnique(BeanUtils.copyBean(new BaseModuleFieldValue(), request), field, null);
            }
            if (isNotBlank(request.getFieldValue())) {
                batchUpdateFieldValues(request, field, moduleField);
            }
            if (saveLog) {
                // 添加日志
                addCustomFieldBatchUpdateLog(originResourceList, originFields, request, field, logModule, userId,
                        orgId);
            }
        }
        // 批量修改业务字段和更新时间等
        batchInsertFunc.accept(updateParam);
        WriteReceiptEvidence.batchUpdated(updateParam);
    }

    /**
     * 查询指定资源的模块字段值
     *
     * @param resourceIds 资源ID集合
     * @param withBlob    是否包含大文本字段
     * @return 字段集合
     */
    public Map<String, List<BaseModuleFieldValue>> getResourceFieldMap(List<String> resourceIds, boolean withBlob) {
        return getResourceFieldMap(resourceIds, withBlob, false);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private Map<String, List<BaseModuleFieldValue>> getResourceFieldMap(List<String> resourceIds, boolean withBlob,
            boolean strict) {
        if (CollectionUtils.isEmpty(resourceIds)) {
            return new HashMap<>(2);
        }
        SourceDetailResolveContext.start();
        try {
            List<BaseField> flattenFormFields = Objects
                    .requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                    .getFlattenFormFields(getFormKey(), OrganizationContext.getOrganizationId());
            Map<String, BaseField> fieldConfigMap = flattenFormFields.stream()
                    .collect(Collectors.toMap(BaseField::getId, f -> f, (prev, next) -> next));
            Map<String, List<BaseModuleFieldValue>> resourceMap = new HashMap<>(8);
            List<T> resourceFields = getResourceField(resourceIds);
            fieldReferenceService.loadSourceDetails(flattenFormFields, resourceFields);
            resourceFields.forEach(resourceField -> {
                if (resourceField instanceof BaseResourceSubField subResourceField
                        && StringUtils.isNotEmpty(subResourceField.getRefSubId())) {
                    return;
                }
                if (resourceField.getFieldValue() != null) {
                    BaseField fieldConfig = fieldConfigMap.get(resourceField.getFieldId());
                    if (fieldConfig == null) {
                        return;
                    }
                    // 获取字段解析器
                    AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                            .getResolver(fieldConfig.getType());
                    // 将数据库中的字符串值,转换为对应的对象值
                    Object objectValue = null;
                    try {
                        objectValue = customFieldResolver.convertToValue(fieldConfig,
                                resourceField.getFieldValue().toString());
                        resourceField.setFieldValue(objectValue);
                    } catch (Exception e) {
                        if (strict) {
                            throw e;
                        }
                        log.error("Convert field value error, fieldId={}", resourceField.getFieldId(), e);
                    }

                    if (objectValue == null) {
                        return;
                    }
                    String resourceId = resourceField.getResourceId();
                    resourceMap.putIfAbsent(resourceId, new ArrayList<>());
                    resourceMap.get(resourceId).add(new BaseModuleFieldValue(resourceField.getFieldId(), objectValue));
                    // 处理数据源字段显示值
                    if (fieldConfig instanceof DatasourceField sourceField
                            && CollectionUtils.isNotEmpty(sourceField.getShowFields())) {
                        // 处理展示列
                        Map<String, Object> detailMap = SourceDetailResolveContext.getSourceMap()
                                .get(objectValue.toString());
                        if (MapUtils.isEmpty(detailMap)) {
                            return;
                        }
                        sourceField.getShowFields().forEach(id -> {
                            BaseField showFieldConfig = fieldConfigMap.get(sourceField.getId() + REF_UNDERLINE + id);
                            if (showFieldConfig == null) {
                                return;
                            }
                            Object value = getFieldValueOfDetailMap(showFieldConfig, detailMap, sourceField);
                            if (value == null) {
                                return;
                            }
                            resourceMap.get(resourceId).add(new BaseModuleFieldValue(showFieldConfig.getId(), value));
                        });
                    }
                }
            });
            // 提前获取大文本字段值
            List<V> resourceFieldBlobs = getResourceFieldBlob(resourceIds);
            // 处理子表格字段值
            setResourceSubFieldValue(resourceMap, fieldConfigMap, ListUtils.union(resourceFields, resourceFieldBlobs));
            if (!withBlob) {
                return resourceMap;
            }
            resourceFieldBlobs.forEach(resourceFieldBlob -> {
                if (resourceFieldBlob instanceof BaseResourceSubField subResourceField
                        && StringUtils.isNotEmpty(subResourceField.getRefSubId())) {
                    return;
                }
                // 处理大文本
                if (resourceFieldBlob != null && resourceFieldBlob.getFieldValue() != null) {
                    BaseField fieldConfig = fieldConfigMap.get(resourceFieldBlob.getFieldId());
                    if (fieldConfig == null) {
                        return;
                    }
                    AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                            .getResolver(fieldConfig.getType());
                    Object objectValue = null;
                    try {
                        objectValue = customFieldResolver.convertToValue(fieldConfig,
                                resourceFieldBlob.getFieldValue().toString());
                    } catch (Exception e) {
                        log.error("Convert blob field value error, fieldId={}", resourceFieldBlob.getFieldId(), e);
                    }
                    String resourceId = resourceFieldBlob.getResourceId();
                    resourceMap.putIfAbsent(resourceId, new ArrayList<>());
                    resourceMap.get(resourceId)
                            .add(new BaseModuleFieldValue(resourceFieldBlob.getFieldId(), objectValue));
                }
            });
            return resourceMap;
        } catch (Exception e) {
            if (strict) {
                throw e;
            }
            log.error(e.getMessage(), e);
            return new HashMap<>(2);
        } finally {
            SourceDetailResolveContext.end();
        }
    }

    public Map<String, List<BaseModuleFieldValue>> setBusinessRefFieldValue(
            List<?> details, List<BaseField> fields, Map<String, List<BaseModuleFieldValue>> resourceFieldMap) {
        return fieldReferenceService.setBusinessRefFieldValue(details, fields, resourceFieldMap);
    }

    public Object getFieldValueOfDetailMap(BaseField field, Map<String, Object> sourceDetailMap,
            DatasourceField refSourceField) {
        return fieldReferenceService.getFieldValueOfDetailMap(field, sourceDetailMap, refSourceField);
    }

    public Object matchSubFieldValueOfDetailMap(String targetId, Map<String, Object> sourceDetail, String subKey,
            String rowKey) {
        return fieldReferenceService.matchSubFieldValueOfDetailMap(targetId, sourceDetail, subKey, rowKey);
    }

    /**
     * 删除指定资源的模块字段值
     *
     * @param resourceId 资源ID
     */
    public void deleteByResourceId(String resourceId) {
        T example = newResourceField();
        example.setResourceId(resourceId);
        getResourceFieldMapper().delete(example);

        V blobExample = newResourceFieldBlob();
        blobExample.setResourceId(resourceId);
        getResourceFieldBlobMapper().delete(blobExample);
        reconcileDeletedRichTextFields(List.of(resourceId));
    }

    /**
     * 删除指定资源的模块字段值
     *
     * @param resourceIds 资源ID集合
     */
    public void deleteByResourceIds(List<String> resourceIds) {
        LambdaQueryWrapper<T> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(BaseResourceField::getResourceId, resourceIds);
        getResourceFieldMapper().deleteByLambda(wrapper);

        LambdaQueryWrapper<V> blobWrapper = new LambdaQueryWrapper<>();
        blobWrapper.in(BaseResourceField::getResourceId, resourceIds);
        getResourceFieldBlobMapper().deleteByLambda(blobWrapper);
        reconcileDeletedRichTextFields(resourceIds);
    }

    /**
     * 统一处理编辑重建和资源删除。提交前读取最终字段值，再清理已失效的图片引用。
     */
    private void reconcileDeletedRichTextFields(List<String> resourceIds) {
        String orgId = OrganizationContext.getOrganizationId();
        for (String resourceId : resourceIds.stream().distinct().sorted().toList()) {
            richTextImageService.afterFieldRowsDeleted(orgId, resourceId,
                    () -> getResourceFieldBlob(List.of(resourceId)).stream()
                            .filter(row -> row.getFieldValue() != null)
                            .collect(Collectors.groupingBy(BaseResourceField::getFieldId,
                                    Collectors.mapping(row -> row.getFieldValue().toString(), Collectors.toList()))));
        }
    }

    /**
     * 批量更新自定义字段值
     *
     * @param request 批量编辑参数
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void batchUpdateFieldValues(ResourceBatchEditRequest request, BaseField field, ModuleField moduleField) {
        // 获取字段解析器
        AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory.getResolver(field.getType());
        // 校验参数值
        customFieldResolver.validate(field, request.getFieldValue());
        // 将参数值转换成字符串入库
        String convertedValue = customFieldResolver.convertToString(field, request.getFieldValue());
        boolean richText = FieldType.RICH_TEXT.name().equals(field.getType());
        String strValue = richText ? RichTextDocument.withoutManagedImages(convertedValue) : convertedValue;
        if (richText) {
            request.setFieldValue(RichTextDocument.read(strValue));
        }
        if (moduleField == null) {
            throw OperationFailure.FIELD_NOT_FOUND.exception("module.field.not_exist");
        }
        if (BaseField.isBlob(moduleField.getType())) {
            List<V> resourceFields = request.getIds().stream()
                    .map(id -> supplyNewResource(this::newResourceFieldBlob, id, request.getFieldId(), strValue))
                    .collect(Collectors.toList());
            getResourceFieldBlobMapper().batchInsert(resourceFields);
        } else {
            List<T> resourceFields = request.getIds().stream()
                    .map(id -> supplyNewResource(this::newResourceField, id, request.getFieldId(), strValue))
                    .collect(Collectors.toList());
            getResourceFieldMapper().batchInsert(resourceFields);
        }
    }

    /**
     * 批量删除自定义字段值
     *
     * @param request 批量参数
     */
    public void batchDeleteFieldValues(ResourceBatchEditRequest request, ModuleField moduleField) {
        if (moduleField == null) {
            throw OperationFailure.FIELD_NOT_FOUND.exception("module.field.not_exist");
        }
        if (BaseField.isBlob(moduleField.getType())) {
            // 先删除
            LambdaQueryWrapper<V> example = new LambdaQueryWrapper<>();
            example.eq(BaseResourceField::getFieldId, request.getFieldId());
            example.in(BaseResourceField::getResourceId, request.getIds());
            getResourceFieldBlobMapper().deleteByLambda(example);
            if (FieldType.RICH_TEXT.name().equals(moduleField.getType())) {
                reconcileDeletedRichTextFields(request.getIds());
            }
        } else {
            // 先删除
            LambdaQueryWrapper<T> example = new LambdaQueryWrapper<>();
            example.eq(BaseResourceField::getFieldId, request.getFieldId());
            example.in(BaseResourceField::getResourceId, request.getIds());
            getResourceFieldMapper().deleteByLambda(example);
        }
    }

    /**
     * MCP 更新已有记录时，按表单校验业务字段，仅写入本次提交的自定义字段。
     *
     * @param <K>                  资源类型
     * @param resource             资源对象
     * @param originCustomerFields 原有字段值
     * @param moduleFields         新的字段值
     * @param orgId                组织ID
     * @param userId               当前用户ID
     */
    public <K> void updateModuleFieldByAgent(K resource, List<BaseModuleFieldValue> originCustomerFields,
            List<BaseModuleFieldValue> moduleFields, String orgId, String userId) {
        if (moduleFields == null) {
            // 只改名称等业务字段时，仍需排除当前记录查重，不触发自定义字段和附件写入。
            List<BaseField> fields = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                    .getAllFields(getFormKey(), orgId);
            String resourceId = (String) getResourceFieldValue(resource, "id");
            businessFieldRepeatCheck(orgId, resource, List.of(resourceId), fields);
            return;
        }
        if (CollectionUtils.isEmpty(originCustomerFields)) {
            // 首次补充自定义字段时主记录已存在，唯一性检查仍需排除自身，且不能重新生成流水号。
            saveModuleField(resource, orgId, userId, moduleFields, true);
        } else {
            updateModuleField(resource, orgId, userId, moduleFields, true);
        }
    }

    /**
     * 更新自定义字段值
     *
     * @param <K>               资源类型
     * @param resource          资源对象
     * @param orgId             组织ID
     * @param userId            当前用户ID
     * @param moduleFieldValues 字段值集合
     * @param update            是否更新操作
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public <K> void updateModuleField(K resource, String orgId, String userId,
            List<BaseModuleFieldValue> moduleFieldValues, boolean update) {
        List<BaseField> allFields = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                .getAllFields(getFormKey(), OrganizationContext.getOrganizationId());
        if (CollectionUtils.isEmpty(allFields)) {
            return;
        }

        String resourceId = (String) getResourceFieldValue(resource, "id");
        List<BaseResourceField> resourceFields = new ArrayList<>(getResourceField(List.of(resourceId)));
        resourceFields.addAll(getResourceFieldBlob(List.of(resourceId)));
        Map<String, BaseModuleFieldValue> moduleFieldValueMap = moduleFieldValues.stream()
                .collect(Collectors.toMap(BaseModuleFieldValue::getFieldId, t -> t));

        // 校验业务字段，字段值是否重复
        businessFieldRepeatCheck(orgId, resource, List.of(resourceId), allFields);
        List<T> updateFields = new ArrayList<>();
        List<V> updateBlobFields = new ArrayList<>();

        resourceFields.forEach(resourceField -> {
            if (moduleFieldValueMap.containsKey(resourceField.getFieldId())) {
                BaseModuleFieldValue fieldValue = moduleFieldValueMap.get(resourceField.getFieldId());
                BaseField base = allFields.stream()
                        .filter(baseField -> baseField.getId().equals(resourceField.getFieldId())).findFirst()
                        .orElse(null);
                if (base != null) {
                    if (base.needRepeatCheck() && fieldValue.valid()) {
                        // Agent 补齐的未变字段仍在库中，原地更新只排除当前记录。
                        checkUnique(fieldValue, base, resourceId);
                    }
                    // 获取字段解析器
                    AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                            .getResolver(base.getType());
                    // 校验参数值
                    customFieldResolver.validate(base, fieldValue.getFieldValue());
                    // 将参数值转换成字符串入库
                    String strValue = customFieldResolver.convertToString(base, fieldValue.getFieldValue());
                    if (FieldType.RICH_TEXT.name().equals(base.getType())) {
                        strValue = richTextImageService.saveField(getFormKey(), orgId, resourceId, userId,
                                base.getId(), StringUtils.defaultString(strValue));
                        fieldValue.setFieldValue(RichTextDocument.read(strValue));
                    }
                    if (base.isBlob()) {
                        V fieldBlob = newResourceFieldBlob();
                        fieldBlob.setId(resourceField.getId());
                        fieldBlob.setResourceId(resourceField.getResourceId());
                        fieldBlob.setFieldId(resourceField.getFieldId());
                        fieldBlob.setFieldValue(strValue);
                        updateBlobFields.add(fieldBlob);
                    } else {
                        T field = newResourceField();
                        field.setId(resourceField.getId());
                        field.setResourceId(resourceField.getResourceId());
                        field.setFieldId(resourceField.getFieldId());
                        field.setFieldValue(strValue);
                        updateFields.add(field);
                    }
                }
            }
        });
        Set<String> existingFieldIds = resourceFields.stream().map(BaseResourceField::getFieldId)
                .collect(Collectors.toSet());
        Map<String, BaseField> allbaseFieldMap = allFields.stream()
                .collect(Collectors.toMap(BaseField::getId, Function.identity()));
        List<BaseModuleFieldValue> addlist = moduleFieldValues.stream()
                .filter(moduleField -> allbaseFieldMap.containsKey(moduleField.getFieldId())
                        && !existingFieldIds.contains(moduleField.getFieldId()))
                .toList();

        updateData(updateFields, updateBlobFields);
        saveModuleField(resource, orgId, userId, addlist, update);
    }

    /**
     * 批量更新字段值
     *
     * @param updateFields     更新字段值
     * @param updateBlobFields 更新大字段值
     */
    private void updateData(List<T> updateFields, List<V> updateBlobFields) {
        for (T resourceField : updateFields) {
            Integer rows = getResourceFieldMapper().update(resourceField);
            WriteReceiptEvidence.fieldUpdated(resourceField, rows);
        }

        for (V updateBlobField : updateBlobFields) {
            Integer rows = getResourceFieldBlobMapper().update(updateBlobField);
            WriteReceiptEvidence.fieldUpdated(updateBlobField, rows);
        }
    }

    /**
     * 处理子表格字段值 (查询)
     *
     * @param resourceMap    返回的资源字段值
     * @param fieldConfigMap 字段配置
     * @param resourceFields 值集合
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    private void setResourceSubFieldValue(Map<String, List<BaseModuleFieldValue>> resourceMap,
            Map<String, BaseField> fieldConfigMap,
            List<? extends BaseResourceField> resourceFields) {
        Map<String, BaseField> subFieldMap = fieldConfigMap.values().stream().filter(f -> f instanceof SubField)
                .collect(Collectors.toMap(BaseField::getId, Function.identity()));
        if (!subFieldMap.isEmpty()) {
            Set<String> refSubSet = subFieldMap.keySet();
            List<BaseField> subFields = subFieldMap.values().stream()
                    .map(subField -> ((SubField) subField).getSubFields()).flatMap(List::stream).toList();
            Map<String, BaseField> subFieldConfigMap = subFields.stream()
                    .filter(f -> StringUtils.isEmpty(f.getResourceFieldId()))
                    .collect(Collectors.toMap(BaseField::idOrBusinessKey, f -> f, (f1, f2) -> f1));
            Map<String, BaseField> subFieldIdConfigMap = subFields.stream()
                    .collect(Collectors.toMap(BaseField::getId, f -> f, (f1, f2) -> f1));

            Map<String, ? extends List<? extends BaseResourceField>> subResourceMap = resourceFields.stream()
                    .filter(r -> refSubSet.contains(((BaseResourceSubField) r).getRefSubId()))
                    .collect(Collectors.groupingBy(BaseResourceField::getResourceId));
            subResourceMap.forEach((resourceId, subResources) -> {
                subResources.sort(Comparator
                        .comparingInt(resource -> Integer.parseInt(((BaseResourceSubField) resource).getRowId()))
                        .thenComparing(resource -> Strings.CS.equals(((BaseResourceSubField) resource).getFieldId(),
                                PRICE_SUB_ROW_KEY) ? 0 : 1));
                Map<String, List<Map<String, Object>>> subFieldValueMap = new HashMap<>(8);
                subResources.forEach(resource -> {
                    if (resource.getFieldValue() != null) {
                        BaseResourceSubField subResource = (BaseResourceSubField) resource;
                        subFieldValueMap.putIfAbsent(subResource.getRefSubId(), new ArrayList<>());
                        int rowIndex = Integer.parseInt(subResource.getRowId()) - 1;
                        List<Map<String, Object>> subFieldValues = subFieldValueMap.get(subResource.getRefSubId());
                        // 兼容历史空行未入库形成的行号断档
                        while (subFieldValues.size() < rowIndex) {
                            Map<String, Object> emptyRow = new HashMap<>(1);
                            emptyRow.put(ROW_BIZ_ID, IDGenerator.nextStr());
                            subFieldValues.add(emptyRow);
                        }
                        if (subFieldValues.size() == rowIndex) {
                            Map<String, Object> initRowMap = new HashMap<>(8);
                            initRowMap.put(ROW_BIZ_ID, subResource.getBizId());
                            subFieldValues.add(initRowMap);
                        }
                        Map<String, Object> rowMap = subFieldValues.get(rowIndex);
                        if (Strings.CS.equals(resource.getFieldId(), PRICE_SUB_ROW_KEY)) {
                            rowMap.put(subResource.getFieldId(), resource.getFieldValue());
                            return;
                        }
                        BaseField fieldConfig = subFieldConfigMap.get(resource.getFieldId());
                        if (fieldConfig == null) {
                            return;
                        }
                        AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                                .getResolver(fieldConfig.getType());
                        Object objectValue = null;
                        try {
                            objectValue = customFieldResolver.convertToValue(fieldConfig,
                                    resource.getFieldValue().toString());
                            rowMap.put(subResource.getFieldId(), objectValue);
                        } catch (Exception e) {
                            log.error("Convert sub field value error, fieldId={}", resource.getFieldId(), e);
                        }
                        if (objectValue == null
                                || !SourceDetailResolveContext.getSourceMap().containsKey(objectValue.toString())) {
                            return;
                        }
                        if (fieldConfig instanceof DatasourceField sourceField
                                && CollectionUtils.isNotEmpty(sourceField.getShowFields())) {
                            // 处理展示列
                            Map<String, Object> detailMap = SourceDetailResolveContext.getSourceMap()
                                    .get(objectValue.toString());
                            if (MapUtils.isEmpty(detailMap)) {
                                return;
                            }
                            sourceField.getShowFields().forEach(id -> {
                                BaseField showFieldConfig = subFieldIdConfigMap
                                        .get(sourceField.getId() + REF_UNDERLINE + id);
                                if (showFieldConfig == null) {
                                    return;
                                }
                                if (StringUtils.isNotEmpty(showFieldConfig.getSubTableFieldId())
                                        && rowMap.containsKey(PRICE_SUB_ROW_KEY)) {
                                    Object matchVal = matchSubFieldValueOfDetailMap(showFieldConfig.idOrBusinessKey(),
                                            detailMap, BusinessModuleField.PRICE_PRODUCT_TABLE.getBusinessKey(),
                                            rowMap.get(PRICE_SUB_ROW_KEY).toString());
                                    if (matchVal != null) {
                                        rowMap.put(showFieldConfig.getId(), matchVal);
                                    }
                                } else {
                                    rowMap.put(showFieldConfig.getId(),
                                            getFieldValueOfDetailMap(showFieldConfig, detailMap, sourceField));
                                }
                            });
                        }
                        subFieldValueMap.get(subResource.getRefSubId()).set(rowIndex, rowMap);
                    }
                });
                List<BaseModuleFieldValue> subTableFieldValues = new ArrayList<>();
                subFieldValueMap.forEach((subFieldId, subFieldValues) -> {
                    BaseModuleFieldValue fieldValue = new BaseModuleFieldValue();
                    fieldValue.setFieldId(subFieldId);
                    fieldValue.setFieldValue(subFieldValues);
                    subTableFieldValues.add(fieldValue);
                });
                resourceMap.putIfAbsent(resourceId, new ArrayList<>());
                resourceMap.get(resourceId).addAll(subTableFieldValues);
            });
        }
    }

    /**
     * 处理字段值中的附件类型字段: 转存新增的临时附件, 移除已删除的正式附件
     *
     * @param orgId         组织ID
     * @param resourceId    资源ID
     * @param userId        当前用户ID
     * @param fields        表单字段配置
     * @param fieldValueMap 提交的字段值(以字段ID为键)
     */
    public void processAttachmentFields(String orgId, String resourceId, String userId,
            List<BaseField> fields, Map<String, BaseModuleFieldValue> fieldValueMap) {
        if (CollectionUtils.isEmpty(fields) || MapUtils.isEmpty(fieldValueMap)
                || fields.stream().noneMatch(field -> field.isAttachment()
                        && StringUtils.isBlank(field.getResourceFieldId())
                        && fieldValueMap.containsKey(field.getId()))) {
            return;
        }
        syncAttachmentFields(orgId, resourceId, userId, fields, fieldValueMap);
    }

    /**
     * 仅清理本资源原有字段中已经失效的附件引用，不放过本次新增的非法附件ID。
     */
    public void normalizeAttachmentReferences(String orgId, String resourceId,
            List<BaseModuleFieldValue> fieldValues, List<BaseModuleFieldValue> originFields) {
        if (CollectionUtils.isEmpty(fieldValues) || CollectionUtils.isEmpty(originFields)) {
            return;
        }
        Set<String> attachmentFieldIds = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                .getAllFields(getFormKey(), orgId).stream()
                .filter(field -> field.isAttachment() && StringUtils.isBlank(field.getResourceFieldId()))
                .map(BaseField::getId).collect(Collectors.toSet());
        List<String> originIds = originFields.stream()
                .filter(field -> attachmentFieldIds.contains(field.getFieldId()))
                .map(BaseModuleFieldValue::getFieldValue).filter(List.class::isInstance)
                .flatMap(value -> ((List<?>) value).stream())
                .filter(String.class::isInstance).map(String.class::cast).distinct().toList();
        if (originIds.isEmpty()) {
            return;
        }
        Set<String> staleIds = Objects.requireNonNull(CommonBeanFactory.getBean(AttachmentService.class))
                .findStaleAttachmentReferences(originIds);
        if (staleIds.isEmpty()) {
            return;
        }
        for (int i = 0; i < fieldValues.size(); i++) {
            BaseModuleFieldValue field = fieldValues.get(i);
            if (attachmentFieldIds.contains(field.getFieldId()) && field.getFieldValue() instanceof List<?> ids) {
                List<?> retainedIds = ids.stream().filter(id -> !staleIds.contains(id)).toList();
                if (retainedIds.size() != ids.size()) {
                    fieldValues.set(i, new BaseModuleFieldValue(field.getFieldId(), retainedIds));
                }
            }
        }
    }

    private void syncAttachmentFields(String orgId, String resourceId, String userId,
            List<BaseField> fields, Map<String, BaseModuleFieldValue> fieldValueMap) {
        List<BaseField> attachmentFields = fields.stream()
                .filter(field -> field.isAttachment() && StringUtils.isBlank(field.getResourceFieldId()))
                .toList();
        if (attachmentFields.isEmpty()) {
            return;
        }
        Set<String> attachmentFieldIds = attachmentFields.stream().map(BaseField::getId).collect(Collectors.toSet());
        Map<String, BaseModuleFieldValue> fullValues = new HashMap<>();
        List<BaseResourceField> storedFields = new ArrayList<>(getResourceField(List.of(resourceId)));
        storedFields.addAll(getResourceFieldBlob(List.of(resourceId)));
        for (BaseResourceField stored : storedFields) {
            if (attachmentFieldIds.contains(stored.getFieldId())) {
                Object value = stored.getFieldValue();
                if (value instanceof String jsonValue) {
                    value = JSON.parseArray(jsonValue, String.class);
                }
                fullValues.put(stored.getFieldId(), new BaseModuleFieldValue(stored.getFieldId(), value));
            }
        }
        // 局部更新覆盖对应字段，未提交的附件字段保留；空数组覆盖旧值，表示明确移除。
        fullValues.putAll(fieldValueMap);
        List<String> attachmentIds = attachmentFields.stream().map(field -> fullValues.get(field.getId()))
                .filter(Objects::nonNull).filter(BaseModuleFieldValue::valid)
                .flatMap(field -> ((List<?>) field.getFieldValue()).stream())
                .map(String.class::cast).distinct().toList();
        Objects.requireNonNull(CommonBeanFactory.getBean(AttachmentService.class))
                .processTemp(new UploadTransferRequest(orgId, resourceId, userId, attachmentIds));
    }

    /**
     * 处理特殊的字段值
     *
     * @param field         字段信息
     * @param fieldValueMap 字段值集合
     * @param update        是否更新操作
     * @param orgId         组织ID
     * @return 字段值
     */
    private <K> BaseModuleFieldValue processSpecialFieldValue(K resource, BaseField field,
            Map<String, BaseModuleFieldValue> fieldValueMap,
            Map<String, String> serialNumCache, boolean update, String orgId) {
        // 流水号 (需缓存, 公式字段要做占位替换)
        if (field.isSerialNumber() && !update) {
            if (StringUtils.isNotEmpty(field.getBusinessKey())) {
                // 流水号作为业务字段, 从业务资源中获取前缀值
                Object serialNoPrefix = getResourceFieldValue(resource, field.getBusinessKey());
                String serialNo = serialNumGenerator.generateByRules(((SerialNumberField) field).getSerialNumberRules(
                        serialNoPrefix != null
                                ? serialNoPrefix.toString().replace("${" + field.getName() + "}", StringUtils.EMPTY)
                                : StringUtils.EMPTY),
                        orgId, getFormKey());
                // 业务流水号字段过长, SQL错误
                if (serialNo.length() > MAX_NUMBER_LENGTH) {
                    throw new GenericException(Translator.get("number.length.exceed"));
                }
                setResourceFieldValue(resource, field.getBusinessKey(), serialNo);
                serialNumCache.put("${" + field.getName() + "}", serialNo);
                return null;
            } else {
                // 流水号作为自定义字段, 需要统一生成.
                BaseModuleFieldValue fieldValue = new BaseModuleFieldValue();
                fieldValue.setFieldId(field.getId());
                BaseModuleFieldValue fv = fieldValueMap.get(field.getId());
                String serialNo = serialNumGenerator.generateByRules(((SerialNumberField) field).getSerialNumberRules(
                        (fv != null && fv.getFieldValue() != null)
                                ? fv.getFieldValue().toString().replace("${" + field.getName() + "}", StringUtils.EMPTY)
                                : StringUtils.EMPTY),
                        orgId, getFormKey());
                fieldValue.setFieldValue(serialNo);
                serialNumCache.put("${" + field.getName() + "}", serialNo);
                return fieldValue;
            }
        }

        // 子表格
        if (field.isSubField()) {
            BaseModuleFieldValue fieldValue = new BaseModuleFieldValue();
            fieldValue.setFieldId(field.getId());
            String businessKey = field.getBusinessKey();
            if (StringUtils.isNotEmpty(businessKey)) {
                fieldValue.setFieldValue(fieldValueMap.get(businessKey).getFieldValue());
            } else {
                fieldValue = fieldValueMap.get(field.getId());
            }
            return fieldValue;
        }

        // 公式字段
        if (field.includeFormula()) {
            if (StringUtils.isNotEmpty(field.getBusinessKey())) {
                // 业务字段直接替换, 公式字段的业务字段不入库.
                Object serialNo = getResourceFieldValue(resource, field.getBusinessKey());
                if (serialNo != null) {
                    String strValue = replaceSerialNumberPlaceholder(serialNo.toString(), serialNumCache);
                    setResourceFieldValue(resource, field.getBusinessKey(), strValue);
                }
                return null;
            } else {
                // 自定义字段需要替换占位符&&入库.
                BaseModuleFieldValue fieldValue = fieldValueMap.get(field.getId());
                if (fieldValue != null && fieldValue.getFieldValue() != null) {
                    String strValue = replaceSerialNumberPlaceholder(fieldValue.getFieldValue().toString(),
                            serialNumCache);
                    fieldValue.setFieldValue(strValue);
                }
                return fieldValue;
            }
        }

        // 其他字段直接返回
        return fieldValueMap.get(field.getId());
    }

    /**
     * 替换字符串中的流水号占位符
     *
     * @param text         包含占位符的字符串，格式如：xxxx${fieldName}
     * @param serialNumMap 流水号缓存Map
     * @return 替换后的字符串，如果未找到对应流水号则保持不变
     */
    private String replaceSerialNumberPlaceholder(String text, Map<String, String> serialNumMap) {
        if (StringUtils.isEmpty(text) || MapUtils.isEmpty(serialNumMap)) {
            return text;
        }
        String result = text;
        for (Map.Entry<String, String> entry : serialNumMap.entrySet()) {
            String placeholder = entry.getKey();
            if (result.contains(placeholder)) {
                result = result.replace(placeholder, entry.getValue());
            }
        }
        return result;
    }

    /**
     * 获取资源字段值
     *
     * @param resourceId 资源ID
     * @param fieldId    字段ID
     * @return 字段值
     */
    public Object getResourceFieldValue(String resourceId, String fieldId) {
        T example = newResourceField();
        example.setResourceId(resourceId);
        example.setFieldId(fieldId);
        T resourceField = getResourceFieldMapper().selectOne(example);
        if (resourceField != null) {
            return resourceField.getFieldValue();
        }
        return null;
    }

    /**
     * 单据新建或重建快照时，批量补齐已落库的统计值。空结果不存值行，也要移除请求中的旧值。
     * 只处理单据自身的统计字段，数据源引用值由快照的引用解析流程填充。
     */
    public List<BaseModuleFieldValue> resolveSnapshotStatistics(String resourceId, List<BaseField> fields,
            List<BaseModuleFieldValue> values) {
        if (!StatisticFieldService.supportsStatisticSnapshot(getFormKey())) {
            return values;
        }
        List<String> statisticIds = fields.stream()
                .filter(StatisticField.class::isInstance)
                .filter(field -> StringUtils.isBlank(field.getResourceFieldId())
                        && StringUtils.isBlank(field.getSubTableFieldId()))
                .map(BaseField::getId)
                .filter(StringUtils::isNotBlank)
                .toList();
        if (statisticIds.isEmpty()) {
            return values;
        }

        List<BaseModuleFieldValue> result = values == null ? new ArrayList<>() : new ArrayList<>(values);
        result.removeIf(value -> statisticIds.contains(value.getFieldId()));
        LambdaQueryWrapper<T> query = new LambdaQueryWrapper<>();
        query.eq(BaseResourceField::getResourceId, resourceId);
        query.in(BaseResourceField::getFieldId, statisticIds);
        for (T field : getResourceFieldMapper().selectListByLambda(query)) {
            result.add(new BaseModuleFieldValue(field.getFieldId(), field.getFieldValue()));
        }
        return result;
    }

    /**
     * 获取资源字段值集合
     *
     * @param resourceIds 资源ID集合
     * @return 字段值集合
     */
    private List<T> getResourceField(List<String> resourceIds) {
        LambdaQueryWrapper<T> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(BaseResourceField::getResourceId, resourceIds);
        return getResourceFieldMapper().selectListByLambda(wrapper);
    }

    /**
     * 获取资源指定字段值集合
     *
     * @param resourceIds 资源ID集合
     * @param fieldId     字段ID
     * @return 指定字段值集合
     */
    private List<T> getResourceField(List<String> resourceIds, String fieldId) {
        LambdaQueryWrapper<T> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(BaseResourceField::getResourceId, resourceIds);
        wrapper.eq(BaseResourceField::getFieldId, fieldId);
        return getResourceFieldMapper().selectListByLambda(wrapper);
    }

    /**
     * 获取资源大字段值集合
     *
     * @param resourceIds 资源ID集合
     * @return 大字段值集合
     */
    private List<V> getResourceFieldBlob(List<String> resourceIds) {
        LambdaQueryWrapper<V> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(BaseResourceField::getResourceId, resourceIds);
        return getResourceFieldBlobMapper().selectListByLambda(wrapper);
    }

    /**
     * 获取资源指定大字段值集合
     *
     * @param resourceIds 资源ID集合
     * @param fieldId     大字段ID
     * @return 指定大字段值集合
     */
    private List<V> getResourceFieldBlob(List<String> resourceIds, String fieldId) {
        LambdaQueryWrapper<V> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(BaseResourceField::getResourceId, resourceIds);
        wrapper.eq(BaseResourceField::getFieldId, fieldId);
        return getResourceFieldBlobMapper().selectListByLambda(wrapper);
    }

    /**
     * 提供新的字段或大字段实例 (通用&amp;新增)
     *
     * @param <R>        字段类型
     * @param instance   字段值实例
     * @param resourceId 资源ID
     * @param fieldId    字段ID
     * @param strValue   字段值
     * @return 字段实例
     */
    private <R extends BaseResourceField> R supplyNewResource(Supplier<R> instance, String resourceId, String fieldId,
            String strValue) {
        R resourceField = instance.get();
        resourceField.setId(IDGenerator.nextStr());
        resourceField.setResourceId(resourceId);
        resourceField.setFieldId(fieldId);
        resourceField.setFieldValue(strValue);
        return resourceField;
    }

    /**
     * 创建新的资源字段实例
     *
     * @return 资源字段实例
     */
    private T newResourceField() {
        try {
            return getResourceFieldClass().getConstructor().newInstance();
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            throw new GenericException(e);
        }
    }

    /**
     * 创建新的资源大字段实例
     *
     * @return 资源大字段实例
     */
    private V newResourceFieldBlob() {
        try {
            return getResourceFieldBlobClass().getConstructor().newInstance();
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            throw new GenericException(e);
        }
    }

    /**
     * 字段值唯一性校验
     *
     * @param fieldValue        字段值
     * @param field             字段信息
     * @param excludeResourceId 原地更新时需排除的记录 ID，插入时为空
     */
    protected void checkUnique(BaseModuleFieldValue fieldValue, BaseField field, String excludeResourceId) {
        LambdaQueryWrapper<T> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(BaseResourceField::getFieldId, fieldValue.getFieldId());
        wrapper.eq(BaseResourceField::getFieldValue, fieldValue.getFieldValue());
        wrapper.nq(BaseResourceField::getResourceId, excludeResourceId);
        if (!getResourceFieldMapper().selectListByLambda(wrapper).isEmpty()) {
            throw OperationFailure.DUPLICATE_VALUE.exception("common.field_value.repeat", field.getName());
        }
    }

    /**
     * 获取并校验字段是否存在
     *
     * @param fieldId        字段ID
     * @param organizationId 组织ID
     * @return 字段信息
     */
    public BaseField getAndCheckField(String fieldId, String organizationId) {
        List<BaseField> flattenFormFields = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class))
                .getFlattenFormFields(getFormKey(), organizationId);
        return flattenFormFields.stream().filter(f -> fieldId.equals(f.getId()))
                .findFirst()
                .orElseThrow(() -> OperationFailure.FIELD_NOT_FOUND.exception("module.field.not_exist"));
    }

    /**
     * 仅允许批量编辑顶层表单字段，并校验字段范围和字段值。
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public BaseField getAndCheckBatchUpdateField(ResourceBatchEditRequest request, String organizationId) {
        ModuleFormService forms = Objects.requireNonNull(CommonBeanFactory.getBean(ModuleFormService.class));
        // 平铺字段不保证带有子表标记，从顶层查找可避免把子表内部字段当作普通字段写入。
        BaseField field = forms.getBusinessFormConfig(getFormKey(), organizationId).getFields().stream()
                .filter(f -> request.getFieldId().equals(f.getId()))
                .findFirst()
                .orElseThrow(() -> OperationFailure.FIELD_NOT_FOUND.exception("module.field.not_exist"));
        if (field.isSys() || Boolean.FALSE.equals(field.getEditable()) || field.isSubField()
                || field.isSerialNumber() || field.isAttachment()
                || StringUtils.isNotBlank(field.getSubTableFieldId())
                || StringUtils.isNotBlank(field.getResourceFieldId())
                || Strings.CS.equalsAny(field.getType(), FieldType.FORMULA.name(), FieldType.STATISTIC.name(),
                        FieldType.DIVIDER.name())) {
            throw OperationFailure.FIELD_NOT_EDITABLE.exception("module.field.not_match_type");
        }
        if (field.needRequireCheck() && !isNotBlank(request.getFieldValue())) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED, Translator.getWithArgs(FIELD_VALIDATE_ERROR.getMessage(), field.getName()));
        }
        AbstractModuleFieldResolver resolver = ModuleFieldResolverFactory.getResolver(field.getType());
        resolver.validate(field, request.getFieldValue());
        forms.setFieldBusinessParam(field);
        return field;
    }

    /**
     * 校验业务字段值是否重复
     *
     * @param <K>       资源类型
     * @param orgId     组织ID
     * @param resource  资源对象
     * @param updateIds 排除的ID集合
     * @param field     字段信息
     * @param fieldName 字段名称
     */
    private <K> void businessFieldRepeatCheck(String orgId, K resource, List<String> updateIds, BaseField field,
            String fieldName) {
        if (!field.needRepeatCheck() || StringUtils.containsAny(field.getId(), REF_UNDERLINE)) {
            return;
        }
        Class<?> clazz = resource.getClass();
        String tableName = EntityTableMapper.generateTableName(clazz);
        Object fieldValue = getResourceFieldValue(resource, fieldName);
        if (isNotBlank(fieldValue)) {
            boolean repeat;
            if (CollectionUtils.isNotEmpty(updateIds)) {
                repeat = commonMapper.checkUpdateExist(tableName, fieldName, fieldValue.toString(), orgId, updateIds);
            } else {
                repeat = commonMapper.checkAddExist(tableName, fieldName, fieldValue.toString(), orgId);
            }
            if (repeat) {
                throw OperationFailure.DUPLICATE_VALUE.exception("common.field_value.repeat", field.getName());
            }
        }
    }
}
