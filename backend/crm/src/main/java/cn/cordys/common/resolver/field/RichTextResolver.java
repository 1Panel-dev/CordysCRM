package cn.cordys.common.resolver.field;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.service.RichTextDocument;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;

/**
 * API 使用 Tiptap 文档对象，Blob 字段保存 JSON 字符串。
 */
public class RichTextResolver extends AbstractModuleFieldResolver<BaseField> {

    @Override
    public void validate(BaseField field, Object value) {
        if (value != null && !(value instanceof Map<?, ?>) && !(value instanceof ObjectNode)) {
            throwValidateException(field.getName());
        }
    }

    @Override
    public String convertToString(BaseField field, Object value) {
        return value == null || value instanceof String ? (String) value : JSON.toJSONString(value);
    }

    @Override
    public Object convertToValue(BaseField field, String value) {
        return RichTextDocument.read(value);
    }

    @Override
    public Object transformToValue(BaseField field, String value) {
        return convertToValue(field, value);
    }
}
