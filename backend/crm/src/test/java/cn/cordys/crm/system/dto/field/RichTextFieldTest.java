package cn.cordys.crm.system.dto.field;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.dto.field.base.BaseField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RichTextFieldTest {

    @Test
    void deserializesRichTextFieldByType() {
        String json = """
                {"type":"RICH_TEXT","id":"field-1","name":"富文本","readable":true,"defaultValue":{"type":"doc","content":[{"type":"paragraph"}]}}
                """;

        BaseField field = JSON.parseObject(json, BaseField.class);

        RichTextField richTextField = assertInstanceOf(RichTextField.class, field);
        assertEquals("field-1", richTextField.getId());
        assertEquals("富文本", richTextField.getName());
        assertEquals("doc", JSON.MAPPER.valueToTree(richTextField.getDefaultValue()).path("type").asString());
        assertTrue(JSON.toJSONString(richTextField).contains("\"type\":\"RICH_TEXT\""));
    }

    @Test
    void storesRichTextValueAsBlob() {
        assertTrue(BaseField.isBlob("RICH_TEXT"));
    }

    @Test
    void excludesRichTextFromImportAndExport() {
        RichTextField field = new RichTextField();
        field.setType("RICH_TEXT");
        field.setReadable(true);

        // 富文本与多行文本一致, 不支持导入导出
        assertFalse(BaseField.canImport(field));
        assertFalse(field.canExport());
    }
}
