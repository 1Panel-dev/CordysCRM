package cn.cordys.crm.form.dto.request;

import cn.cordys.common.statistic.ListStatisticRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 按指定自定义表单的列表查询范围汇总。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CustomFormDataStatisticRequest extends ListStatisticRequest {

    @NotBlank
    @Schema(description = "自定义表单ID")
    private String customFormId;
}
