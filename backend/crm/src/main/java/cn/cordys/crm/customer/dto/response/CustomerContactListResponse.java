package cn.cordys.crm.customer.dto.response;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.dto.CustomerOptionSource;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * @author jianxing
 */
@Data
public class CustomerContactListResponse extends CustomerContact implements CustomerOptionSource {

    @Schema(description = "负责人名称")
    private String ownerName;

    @Schema(description = "归属部门")
    private String departmentId;

    @Schema(description = "归属部门名称")
    private String departmentName;

    @Schema(description = "客户名称")
    private String customerName;

    @JsonIgnore
    private Boolean inCustomerPool;

    @JsonIgnore
    private String poolId;

    @Schema(description = "创建人名称")
    private String createUserName;

    @Schema(description = "更新人名称")
    private String updateUserName;

    @Schema(description = "自定义字段集合")
    private List<BaseModuleFieldValue> moduleFields;
}
