package cn.cordys.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * 表单回显选项。客户和线索额外携带当前的入池状态，供前端选择详情入口。
 */
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class FormOptionDTO extends OptionDTO {

    @Schema(description = "是否在客户公海或线索池中")
    private Boolean inSharedPool;

    @Schema(description = "客户公海或线索池 ID")
    private String poolId;

    public FormOptionDTO(Object id, String name) {
        super(id, name);
    }

    public FormOptionDTO(Object id, String name, Boolean inSharedPool, String poolId) {
        super(id, name);
        this.inSharedPool = inSharedPool;
        this.poolId = poolId;
    }

    public static List<FormOptionDTO> fromOptions(List<OptionDTO> options) {
        return options.stream().map(option -> new FormOptionDTO(option.getId(), option.getName())).toList();
    }
}
