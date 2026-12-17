package cn.cordys.crm.system.dto.request;

import cn.cordys.common.statistic.ListStatisticRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class PoolListStatisticRequest extends ListStatisticRequest {

    @NotBlank
    @Schema(description = "公海或线索池 ID")
    private String poolId;

    /**
     * 切换池后，已保存的汇总配置可能包含当前池隐藏的字段。
     */
    public void excludeHiddenFields(List<String> hiddenFieldIds) {
        if (getAggregateFields() != null && !hiddenFieldIds.isEmpty()) {
            setAggregateFields(getAggregateFields().stream()
                    .filter(field -> !hiddenFieldIds.contains(field.fieldId())).toList());
        }
    }
}
