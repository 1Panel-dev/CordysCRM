package cn.cordys.crm.lead.dto.request;

import cn.cordys.crm.opportunity.dto.request.OpportunityAddRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author song-cc-rock
 */
@Data
public class LeadTransitionOpportunityRequest extends OpportunityAddRequest {

    @Schema(description = "线索ID")
    private String clueId;
}
