package cn.cordys.crm.contract.dto.response;

import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.crm.system.domain.Attachment;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class ContractGetResponse extends ContractListResponse {

    @Schema(description = "选项集合")
    private Map<String, List<FormOptionDTO>> optionMap;

    @Schema(description = "附件集合")
    private Map<String, List<Attachment>> attachmentMap;

    @Schema(description = "产品子列表")
    private List<Map<String, Object>> products;
}
