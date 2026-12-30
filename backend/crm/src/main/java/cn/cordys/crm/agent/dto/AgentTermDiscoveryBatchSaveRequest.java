package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class AgentTermDiscoveryBatchSaveRequest {

    @NotEmpty
    @Size(max = 1000)
    @Schema(description = "术语发现列表，一次最多 1000 条", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<@NotNull @Valid DiscoveryItem> discoveries;

    @Data
    public static class DiscoveryItem {

        @NotBlank
        @Size(max = 255)
        @Schema(description = "未收录术语，服务端按此值去重", requiredMode = Schema.RequiredMode.REQUIRED)
        private String freeTerm;

        @Size(max = 255)
        @Schema(description = "建议映射：已有标准术语或解释")
        private String reference;
    }
}
