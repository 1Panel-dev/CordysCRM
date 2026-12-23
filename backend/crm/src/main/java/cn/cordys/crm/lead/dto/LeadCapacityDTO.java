package cn.cordys.crm.lead.dto;

import cn.cordys.crm.lead.domain.LeadCapacity;
import cn.cordys.crm.system.dto.ScopeNameDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
@Schema(name = "ClueCapacityDTO")
public class LeadCapacityDTO extends LeadCapacity {

    @Schema(description = "成员集合")
    private List<ScopeNameDTO> members;
}
