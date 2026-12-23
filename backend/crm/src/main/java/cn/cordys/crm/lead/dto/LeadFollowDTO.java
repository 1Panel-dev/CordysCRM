package cn.cordys.crm.lead.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeadFollowDTO {

    /**
     * 最新跟进人
     */
    private String follower;
    /**
     * 最新跟进时间
     */
    private Long followerTime;
}
