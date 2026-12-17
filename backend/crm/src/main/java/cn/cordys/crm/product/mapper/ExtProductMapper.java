package cn.cordys.crm.product.mapper;

import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.product.domain.Product;
import cn.cordys.crm.product.dto.request.ProductPageRequest;
import cn.cordys.crm.product.dto.response.ProductListResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author jianxing
 */
public interface ExtProductMapper extends StatisticSqlMapper, ListStatisticMapper {

    List<ProductListResponse> list(@Param("request") ProductPageRequest request, @Param("orgId") String orgId);

    List<Product> listIdNameByIds(@Param("ids") List<String> ids);

    List<Product> listByIds(@Param("ids") List<String> ids);

    void batchUpdate(@Param("request") BatchUpdateDbParam request);

    List<OptionDTO> getOptions(@Param("orgId") String orgId);

    List<OptionDTO> getProductOptions(@Param("keyword") String keyword, @Param("orgId") String orgId);

    Long getPos(@Param("orgId") String orgId);

    Long getPrePos(@Param("orgId") String orgId, @Param("basePos") Long basePos, @Param("userId") String userId,
            @Param("resourceType") String resourceType);

    Long getLastPos(@Param("orgId") String orgId, @Param("basePos") Long basePos, @Param("userId") String userId,
            @Param("resourceType") String resourceType);

    void updateProduct(@Param("product") Product product);

    List<ProductListResponse> selectByIds(@Param("ids") List<String> ids);
}
