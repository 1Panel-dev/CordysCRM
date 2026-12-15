package cn.cordys.common.statistic;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 由各业务 Mapper 提供主列表查询范围，一次返回旧金额指标及选定的汇总值。
 */
public interface ListStatisticMapper {

    Map<String, BigDecimal> aggregateList(@Param("request") ListStatisticRequest request,
            @Param("orgId") String orgId, @Param("userId") String userId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission, @Param("fields") List<Column> fields);

    /**
     * 业务列名只取自后端映射，为空时按字段 ID 查询自定义值。
     */
    record Column(String fieldId, String column, Set<Method> methods) {
    }
}
