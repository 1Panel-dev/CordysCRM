package cn.cordys.crm.contract.dto.request;

import cn.cordys.common.dto.ExportSelectRequest;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class ContractPaymentRecordExportSelectRequest extends ExportSelectRequest {

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*\\P{javaWhitespace}.*")
    @Schema(description = "客户详情回款记录标签的客户 ID")
    private String customerId;
}
