package cn.cordys.crm.system.dto.response;

import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.search.response.advanced.AdvancedCustomerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
public class RepeatCustomerResponse {

    @Schema(description = "客户重复数据")
    private List<AdvancedCustomerResponse> customerData;

    @Schema(description = "线索重复数据")
    private List<LeadListResponse> clueList;

}
