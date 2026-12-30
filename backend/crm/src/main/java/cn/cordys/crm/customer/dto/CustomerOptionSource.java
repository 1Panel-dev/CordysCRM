package cn.cordys.crm.customer.dto;

import cn.cordys.common.dto.FormOptionDTO;
import org.apache.commons.lang3.StringUtils;

/**
 * 从已完成权限过滤和脱敏的业务数据中读取关联客户，避免重新查询原始名称。
 */
public interface CustomerOptionSource {

    String getCustomerId();

    String getCustomerName();

    Boolean getInCustomerPool();

    String getPoolId();

    default FormOptionDTO toCustomerOption() {
        return new FormOptionDTO(getCustomerId(), StringUtils.defaultString(getCustomerName()),
                getInCustomerPool(), getPoolId());
    }
}
