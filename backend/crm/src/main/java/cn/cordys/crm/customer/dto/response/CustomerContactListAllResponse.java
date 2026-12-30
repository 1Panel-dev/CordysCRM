package cn.cordys.crm.customer.dto.response;

import cn.cordys.common.dto.FormOptionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * @author jianxing
 */
@Data
public class CustomerContactListAllResponse {
    @Schema(description = "列表数据")
    private List<CustomerContactListResponse> list;

    /**
     * 选项集合
     */
    @Schema(description = "选项集合")
    private Map<String, List<FormOptionDTO>> optionMap;
}
