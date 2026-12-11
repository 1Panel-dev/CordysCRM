package cn.cordys.crm.system.dto.field;

import com.fasterxml.jackson.annotation.JsonTypeName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 富文本字段, 属性与多行文本保持一致.
 */
@Data
@JsonTypeName(value = "RICH_TEXT")
@EqualsAndHashCode(callSuper = true)
public class RichTextField extends TextAreaField {
}
