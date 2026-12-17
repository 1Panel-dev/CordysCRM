package cn.cordys.crm.product.mapper;

import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.product.domain.ProductPrice;
import cn.cordys.crm.product.domain.ProductPriceField;
import cn.cordys.crm.product.dto.request.ProductPricePageRequest;
import cn.cordys.crm.product.dto.response.ProductPriceResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author song-cc-rock
 */
public interface ExtProductPriceMapper extends StatisticSqlMapper, ListStatisticMapper {

    /**
     * 查询价格列表
     *
     * @param request 请求参数
     * @param orgId   当前组织
     * @return 价格列表
     */
    List<ProductPriceResponse> list(@Param("request") ProductPricePageRequest request,
            @Param("orgId") String orgId);

    /**
     * 获取位置值
     *
     * @param orgId 组织ID
     * @return 位置值
     */
    Long getPos(@Param("orgId") String orgId);

    /**
     * 获取前置值
     *
     * @param orgId        组织ID
     * @param basePos      基础值
     * @param userId       用户ID
     * @param resourceType 资源类型
     * @return 位置值
     */
    Long getPrePos(@Param("orgId") String orgId, @Param("basePos") Long basePos, @Param("userId") String userId,
            @Param("resourceType") String resourceType);

    /**
     * 获取后置位置值
     *
     * @param orgId        组织ID
     * @param basePos      基础值
     * @param userId       用户ID
     * @param resourceType 资源类型
     * @return 位置值
     */
    Long getLastPos(@Param("orgId") String orgId, @Param("basePos") Long basePos, @Param("userId") String userId,
            @Param("resourceType") String resourceType);

    /**
     * 批量更新
     *
     * @param request 请求参数
     */
    void batchUpdate(@Param("request") BatchUpdateDbParam request);

    /**
     * 根据ID列表查询价格表信息
     *
     * @param ids ID列表
     * @return 价格信息列表
     */
    List<ProductPriceResponse> selectByIds(@Param("ids") List<String> ids);

    void updateProductPrice(@Param("productPrice") ProductPrice productPrice);

    List<String> getBizIdsByResource(@Param("resourceId") String resourceId, @Param("productName") String productName);

    List<ProductPriceField> getPriceData(@Param("resourceId") Object resourceId, @Param("fieldId") String fieldId,
            @Param("fieldValue") Object fieldValue);

    List<ProductPriceField> getPriceBlobData(@Param("resourceId") Object resourceId, @Param("fieldId") String fieldId,
            @Param("fieldValue") String fieldValue);
}
