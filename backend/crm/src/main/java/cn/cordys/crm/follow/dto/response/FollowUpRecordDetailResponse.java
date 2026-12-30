package cn.cordys.crm.follow.dto.response;

import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.crm.system.domain.Attachment;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class FollowUpRecordDetailResponse extends FollowUpRecordListResponse {

    @Schema(description = "选项集合")
    private Map<String, List<FormOptionDTO>> optionMap;

    /**
     * 附件集合
     */
    @Schema(description = "附件集合")
    private Map<String, List<Attachment>> attachmentMap;
}
