package cn.cordys.crm.system.job.schedule;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.MessageTask;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtScheduleReminderMapper;
import cn.cordys.crm.system.service.ModuleFieldService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 定时提醒通用解析器
 * <p>
 * 由配置的 fieldId 反查字段元数据，定位业务主表并区分内置/自定义，任何系统模块与自定义表单都适用：
 * <ul>
 *   <li>fieldId 命中 {@code sys_module_field.id} → field → form → 主表；
 *       无 internalKey 视为自定义字段（join {@code <表>_field}），有 internalKey 视为内置字段（映射主表列）。</li>
 *   <li>系统表单走 {@code FormKey}→主表映射；自定义表单数据在 {@code custom_form_data}，按 {@code custom_form_id} 过滤。</li>
 *   <li>fieldId 不是模块字段 id 时，兼容旧的“fieldId 直接是内置列名”写法（按 event 兜底定位主表）。</li>
 * </ul>
 * 通知展示名称统一取业务记录自身名称（无 name 时取 content/id）；
 * 跟进记录/跟进计划主表无名称，改取关联的客户/商机/线索名称（type=CLUE 取线索，否则优先商机、再客户）。
 * </p>
 */
@Slf4j
@Component
public class ScheduleReminderResolver {

    private static final String CUSTOM_FORM_TABLE = "custom_form_data";
    private static final String CUSTOM_FORM_FIELD_TABLE = "custom_form_data_field";
    private static final String CUSTOM_FORM_ID_COLUMN = "custom_form_id";

    private static final String ID = "id";
    private static final String NAME = "name";
    private static final String CONTENT = "content";
    private static final String OWNER = "owner";
    private static final String CREATE_USER = "create_user";
    private static final String DUE_TIME = "due_time";

    /**
     * 跟进记录/跟进计划主表自身没有名称列，展示名称取关联资源的名称
     */
    private static final Set<String> FOLLOW_UP_TABLES = Set.of("follow_up_record", "follow_up_plan");
    private static final String FOLLOW_UP_TYPE_CLUE = "CLUE";

    /**
     * 旧格式（fieldId 为内置列名）按 event 兜底定位主表
     */
    private static final Map<String, String> EVENT_TABLE = Map.of(
            NotificationConstants.Event.CONTRACT_EXPIRED, "contract",
            NotificationConstants.Event.CONTRACT_EXPIRING, "contract",
            NotificationConstants.Event.BUSINESS_QUOTATION_EXPIRED, "opportunity_quotation",
            NotificationConstants.Event.BUSINESS_QUOTATION_EXPIRING, "opportunity_quotation",
            NotificationConstants.Event.FOLLOW_UP_PLAN_DUE, "follow_up_plan");

    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;
    @Resource
    private ModuleFieldService moduleFieldService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ExtScheduleReminderMapper extScheduleReminderMapper;

    public List<ScheduleHit> findDue(MessageTask task, String fieldId, long start, long end) {
        if (StringUtils.isBlank(fieldId)
                || NotificationConstants.Event.CONTRACT_PAYMENT_EXPIRED.equals(task.getEvent())
                || NotificationConstants.Event.CONTRACT_PAYMENT_EXPIRING.equals(task.getEvent())) {
            return List.of();
        }
        Target target = resolveTarget(task, fieldId);
        if (target == null) {
            return List.of();
        }
        List<Map<String, Object>> rows = target.builtInColumn() != null
                ? extScheduleReminderMapper.selectRowsByColumn(target.mainTable(), target.builtInColumn(),
                        task.getOrganizationId(), start, end, target.formColumn(), target.formValue())
                : extScheduleReminderMapper.selectRowsByCustomField(target.mainTable(), target.fieldTable(), fieldId,
                        task.getOrganizationId(), start, end, target.formColumn(), target.formValue());
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<String> hitIds = rows.stream().map(row -> str(row.get(ID)))
                .filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, Map<String, Object>> fieldValues = loadFieldValues(target, hitIds);
        // 跟进记录/跟进计划自身没有名称，展示名称取关联的客户/商机/线索名称
        Map<String, String> resourceNames = resolveFollowUpResourceNames(target.mainTable(), rows);
        // 锚点字段的显示名，供通知模板 ${fieldId} 渲染
        String fieldLabel = resolveFieldLabel(task, fieldId);
        List<ScheduleHit> hits = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String id = str(row.get(ID));
            ScheduleHit hit = toHit(row, target, fieldValues.getOrDefault(id, Map.of()), fieldLabel,
                    resourceNames.get(id));
            if (hit != null) {
                hits.add(hit);
            }
        }
        return hits;
    }

    /**
     * 解析提醒锚点字段的显示名称，供通知模板 ${fieldId} 渲染：
     * fieldId 命中 sys_module_field 时取字段配置名称；
     * 旧格式(fieldId 为内置业务字段 key，如 endTime/untilTime)时按表单字段配置取名称，解析失败回退 fieldId。
     */
    private String resolveFieldLabel(MessageTask task, String fieldId) {
        if (StringUtils.isBlank(fieldId)) {
            return null;
        }
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(fieldId);
        if (moduleField != null) {
            return StringUtils.defaultIfBlank(moduleField.getName(), fieldId);
        }
        FormKey formKey = resolveFormKeyByBusinessKey(fieldId);
        if (formKey != null) {
            try {
                ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(formKey.getKey(),
                        task.getOrganizationId());
                return formConfig.getFields().stream()
                        .filter(field -> Strings.CS.equals(field.getBusinessKey(), fieldId))
                        .map(BaseField::getName)
                        .filter(StringUtils::isNotBlank)
                        .findFirst()
                        .orElse(fieldId);
            } catch (Exception e) {
                log.warn("解析定时提醒字段名称失败, fieldId:{}", fieldId, e);
            }
        }
        return fieldId;
    }

    /**
     * 旧格式 fieldId 为内置业务字段 key(如 endTime/untilTime)，按 businessKey 反查所属表单。
     */
    private FormKey resolveFormKeyByBusinessKey(String businessKey) {
        return Arrays.stream(BusinessModuleField.values())
                .filter(field -> Strings.CS.equals(businessKey, field.getBusinessKey()) && field.getFormKey() != null)
                .map(field -> FormKey.ofKey(field.getFormKey()))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /**
     * 批量加载命中记录的字段值(fieldId -> value)，供成员字段接收人取人；失败不影响提醒发送
     */
    private Map<String, Map<String, Object>> loadFieldValues(Target target, List<String> resourceIds) {
        if (resourceIds.isEmpty()) {
            return Map.of();
        }
        String fieldTable = target.fieldTable() != null ? target.fieldTable()
                : (target.formColumn() == null ? target.mainTable() + "_field" : CUSTOM_FORM_FIELD_TABLE);
        try {
            Map<String, Map<String, Object>> result = new HashMap<>(8);
            for (Map<String, Object> row : extScheduleReminderMapper.selectFieldValues(fieldTable, resourceIds)) {
                String resourceId = str(row.get("resource_id"));
                String fieldId = str(row.get("field_id"));
                Object value = row.get("field_value");
                if (StringUtils.isAnyBlank(resourceId, fieldId) || value == null) {
                    continue;
                }
                result.computeIfAbsent(resourceId, k -> new HashMap<>()).put(fieldId, value);
            }
            return result;
        } catch (Exception e) {
            log.warn("定时提醒加载记录字段值失败, fieldTable:{}", fieldTable, e);
            return Map.of();
        }
    }

    private Target resolveTarget(MessageTask task, String fieldId) {
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(fieldId);
        if (moduleField != null) {
            // 只支持日期时间类型字段作为提醒锚点
            if (!FieldType.DATE_TIME.name().equals(moduleField.getType())) {
                return null;
            }
            ModuleForm form = moduleFormMapper.selectByPrimaryKey(moduleField.getFormId());
            if (form == null || StringUtils.isBlank(form.getFormKey())) {
                return null;
            }
            String formKey = form.getFormKey();
            boolean systemForm = FormKey.ofKey(formKey) != null;
            String mainTable = systemForm ? moduleFieldService.getTableByFormKey(formKey) : CUSTOM_FORM_TABLE;
            if (StringUtils.isBlank(mainTable)) {
                return null;
            }
            String formColumn = systemForm ? null : CUSTOM_FORM_ID_COLUMN;
            String formValue = systemForm ? null : formKey;
            // 内置列字段：internalKey 命中主表列（如合同 start_time/end_time）时直接查主表列
            String column = StringUtils.isBlank(moduleField.getInternalKey())
                    ? null : columnOfInternalKey(moduleField.getInternalKey());
            if (column == null) {
                // 无对应主表列：自定义日期字段，或已迁移到字段值表的内置字段（如计划回款时间 plan_end_time）。
                // 值存于 <表>_field（自定义表单固定 custom_form_data_field），按 field_id 关联。
                String fieldTable = systemForm ? mainTable + "_field" : CUSTOM_FORM_FIELD_TABLE;
                return new Target(mainTable, fieldTable, null, formColumn, formValue);
            }
            return new Target(mainTable, null, column, formColumn, formValue);
        }
        // fieldId 不是模块字段 id：可能是内置字段的 businessKey(如 startTime/endTime/untilTime)，
        // 也可能是旧格式的主表列名。二者列名都取 camelToSnake(fieldId)，差异仅在主表如何定位。
        if (!isSafeIdentifier(fieldId)) {
            return null;
        }
        String column = camelToSnake(fieldId);
        // 优先按 businessKey 反查所属系统表单主语表：用户新建的系统内置字段定时提醒，
        // 事件为 CUSTOM_EVENT_xxx 无法用 EVENT_TABLE 兜底，需由 businessKey 定位主表。
        FormKey formKey = resolveFormKeyByBusinessKey(fieldId);
        if (formKey != null) {
            String mainTable = moduleFieldService.getTableByFormKey(formKey.getKey());
            if (StringUtils.isNotBlank(mainTable)) {
                return new Target(mainTable, null, column, null, null);
            }
        }
        // 兼容旧格式：按 event 兜底定位主表
        String table = EVENT_TABLE.get(task.getEvent());
        if (table == null) {
            return null;
        }
        return new Target(table, null, column, null, null);
    }

    private String columnOfInternalKey(String internalKey) {
        for (BusinessModuleField field : BusinessModuleField.values()) {
            if (StringUtils.equals(field.getKey(), internalKey)) {
                return camelToSnake(field.getBusinessKey());
            }
        }
        return null;
    }

    private ScheduleHit toHit(Map<String, Object> row, Target target, Map<String, Object> fieldValues,
            String fieldLabel, String resourceName) {
        String id = str(row.get(ID));
        if (StringUtils.isBlank(id) || isInactive(row)) {
            return null;
        }
        Long due = target.builtInColumn() != null ? number(row.get(target.builtInColumn())) : number(row.get(DUE_TIME));
        if (due == null) {
            return null;
        }
        String name = resourceName;
        if (StringUtils.isBlank(name)) {
            name = str(row.get(NAME));
        }
        if (StringUtils.isBlank(name)) {
            name = str(row.get(CONTENT));
        }
        if (StringUtils.isBlank(name)) {
            name = id;
        }
        String owner = str(row.get(OWNER));
        if (StringUtils.isBlank(owner)) {
            owner = str(row.get(CREATE_USER));
        }
        return new ScheduleHit(id, name, owner, str(row.get(CREATE_USER)), due, fieldValues, fieldLabel);
    }

    /**
     * 跟进记录/跟进计划主表没有名称列，展示名称需要取关联资源名称：
     * type=CLUE 取线索名称；否则优先商机(opportunity_id)，再回退客户(customer_id)，
     * 与评论通知 {@code buildTargetInfo} 的取名称口径保持一致。返回 记录id -> 资源名称。
     */
    private Map<String, String> resolveFollowUpResourceNames(String mainTable, List<Map<String, Object>> rows) {
        if (!FOLLOW_UP_TABLES.contains(mainTable) || rows.isEmpty()) {
            return Map.of();
        }
        Map<String, String> recordToTable = new HashMap<>(rows.size());
        Map<String, String> recordToResourceId = new HashMap<>(rows.size());
        Map<String, Set<String>> idsByTable = new HashMap<>(3);
        for (Map<String, Object> row : rows) {
            String recordId = str(row.get(ID));
            if (StringUtils.isBlank(recordId)) {
                continue;
            }
            String table;
            String resourceId;
            if (Strings.CI.equals(str(row.get("type")), FOLLOW_UP_TYPE_CLUE)) {
                table = "clue";
                resourceId = str(row.get("clue_id"));
            } else {
                String opportunityId = str(row.get("opportunity_id"));
                if (StringUtils.isNotBlank(opportunityId)) {
                    table = "opportunity";
                    resourceId = opportunityId;
                } else {
                    table = "customer";
                    resourceId = str(row.get("customer_id"));
                }
            }
            if (StringUtils.isBlank(resourceId)) {
                continue;
            }
            recordToTable.put(recordId, table);
            recordToResourceId.put(recordId, resourceId);
            idsByTable.computeIfAbsent(table, k -> new HashSet<>()).add(resourceId);
        }
        if (idsByTable.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, String>> namesByTable = new HashMap<>(idsByTable.size());
        for (Map.Entry<String, Set<String>> entry : idsByTable.entrySet()) {
            Map<String, String> nameMap = new HashMap<>(entry.getValue().size());
            try {
                for (Map<String, Object> nameRow : extScheduleReminderMapper.selectNamesByIds(
                        entry.getKey(), new ArrayList<>(entry.getValue()))) {
                    nameMap.put(str(nameRow.get(ID)), str(nameRow.get(NAME)));
                }
            } catch (Exception e) {
                log.warn("定时提醒加载关联资源名称失败, table:{}", entry.getKey(), e);
            }
            namesByTable.put(entry.getKey(), nameMap);
        }
        Map<String, String> result = new HashMap<>(recordToTable.size());
        recordToTable.forEach((recordId, table) -> {
            String name = namesByTable.getOrDefault(table, Map.of()).get(recordToResourceId.get(recordId));
            if (StringUtils.isNotBlank(name)) {
                result.put(recordId, name);
            }
        });
        return result;
    }

    /**
     * 通用失效判断：作废/已完成/已取消/已转记录的不再提醒（列存在才判断）
     */
    private boolean isInactive(Map<String, Object> row) {
        if ("VOIDED".equals(str(row.get("approval_status")))) {
            return true;
        }
        String stage = str(row.get("stage"));
        if ("VOID".equals(stage) || "COMPLETED_PERFORMANCE".equals(stage)) {
            return true;
        }
        if (isTruthy(row.get("converted"))) {
            return true;
        }
        String status = str(row.get("status"));
        return "COMPLETED".equals(status) || "CANCELLED".equals(status);
    }

    private boolean isTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.longValue() != 0;
        }
        String text = value.toString();
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private Long number(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String str(Object value) {
        return value == null ? null : value.toString();
    }

    private boolean isSafeIdentifier(String value) {
        return value.matches("[A-Za-z_][A-Za-z0-9_]*");
    }

    private String camelToSnake(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        return value.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }

    /**
     * @param mainTable     业务主表
     * @param fieldTable    自定义字段值表（内置字段时为 null）
     * @param builtInColumn 内置时间列（自定义字段时为 null）
     * @param formColumn    自定义表单过滤列（系统表单为 null）
     * @param formValue     自定义表单过滤值（系统表单为 null）
     */
    private record Target(String mainTable, String fieldTable, String builtInColumn, String formColumn,
            String formValue) {
    }
}
