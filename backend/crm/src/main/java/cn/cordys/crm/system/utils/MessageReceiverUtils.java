package cn.cordys.crm.system.utils;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.formula.FormulaRecordSnapshotService;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.domain.ModuleField;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 消息接收人中的「表单成员字段」解析。
 * 接收人配置里保存的是字段 id，真正的接收人是这条记录中该字段保存的成员(userId)。
 */
public final class MessageReceiverUtils {

    private static final Logger log = LoggerFactory.getLogger(MessageReceiverUtils.class);

    /**
     * 可作为接收人的成员类型字段
     */
    private static final Set<String> MEMBER_FIELD_TYPES = Set.of(FieldType.MEMBER.name(), FieldType.MEMBER_MULTIPLE.name());

    private MessageReceiverUtils() {
    }

    public static boolean isMemberFieldType(String type) {
        return type != null && MEMBER_FIELD_TYPES.contains(type);
    }

    /**
     * 成员字段在记录值(Map)中的 key：系统/业务字段用 businessKey(如 owner)，自定义字段用字段 id。
     */
    public static String memberFieldValueKey(ModuleField field) {
        if (StringUtils.isBlank(field.getInternalKey())) {
            return field.getId();
        }
        BusinessModuleField businessField = BusinessModuleField.ofKey(field.getInternalKey());
        return businessField != null ? businessField.getBusinessKey() : field.getId();
    }

    /**
     * 加载某条系统表单记录的字段值(实体字段 + 自定义字段，按业务键/字段id)，供接收人取值回退。
     * 仅支持系统表单；自定义表单以本次携带的字段值为准。解析失败返回空 map，不影响发送。
     */
    public static Map<String, Object> loadRecordValues(String formKey, String id, String organizationId) {
        if (StringUtils.isAnyBlank(formKey, id, organizationId)) {
            return Map.of();
        }
        try {
            FormulaRecordSnapshotService service = CommonBeanFactory.getBean(FormulaRecordSnapshotService.class);
            if (service == null) {
                return Map.of();
            }
            Map<String, Object> loaded = service.load(formKey, id, organizationId);
            if (loaded == null || loaded.isEmpty()) {
                return Map.of();
            }
            Map<String, Object> values = new HashMap<>(loaded);
            Object moduleFields = values.remove("moduleFields");
            if (moduleFields instanceof Collection<?> collection) {
                for (Object item : collection) {
                    if (item instanceof BaseModuleFieldValue fieldValue
                            && StringUtils.isNotBlank(fieldValue.getFieldId())) {
                        values.put(fieldValue.getFieldId(), fieldValue.getFieldValue());
                    }
                }
            }
            return values;
        } catch (Exception e) {
            log.warn("消息接收人回退加载记录字段值失败, formKey:{}, id:{}", formKey, id, e);
            return Map.of();
        }
    }

    /**
     * 从记录字段值中解析成员 userId 列表，兼容单值、集合、JSON 数组字符串。
     */
    public static List<String> toUserIds(Object value) {
        if (value == null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        addUserIds(ids, value);
        return ids.stream().filter(StringUtils::isNotBlank).distinct().toList();
    }

    private static void addUserIds(List<String> ids, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof Collection<?> collection) {
            collection.forEach(item -> addUserIds(ids, item));
            return;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return;
        }
        if (text.startsWith("[") && text.endsWith("]")) {
            try {
                List<String> parsed = JSON.parseArray(text, String.class);
                if (parsed != null) {
                    parsed.forEach(item -> addUserIds(ids, item));
                    return;
                }
            } catch (Exception ignored) {
                // 非法 JSON 数组按单值处理
            }
        }
        if (!"null".equalsIgnoreCase(text)) {
            ids.add(text);
        }
    }
}
