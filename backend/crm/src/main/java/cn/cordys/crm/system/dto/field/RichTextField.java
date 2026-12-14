package cn.cordys.crm.system.dto.field;

import cn.cordys.crm.system.dto.field.base.BaseField;
import com.fasterxml.jackson.annotation.JsonTypeName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 富文本字段，默认值为 Tiptap 文档。
 */
@Data
@JsonTypeName(value = "RICH_TEXT")
@EqualsAndHashCode(callSuper = true)
public class RichTextField extends BaseField {
    @Schema(description = "Tiptap JSON 默认文档")
    private Object defaultValue;
}
