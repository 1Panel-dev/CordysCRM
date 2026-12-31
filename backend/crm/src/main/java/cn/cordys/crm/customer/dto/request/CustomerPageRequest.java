package cn.cordys.crm.customer.dto.request;

import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * @author jianxing
 */
@Data
public class CustomerPageRequest extends BasePageRequest {

    @Schema(description = "公海ID{公海客户列表时传参}")
    private String poolId;

    // 仅线索转换服务可以指定关联客户的查询范围，列表与导出请求不可覆盖。
    @JsonIgnore
    private Boolean transition;

    @JsonIgnore
    private List<String> transitionPoolIds;

    @JsonIgnore
    private DeptDataPermissionDTO transitionDataPermission;
}
