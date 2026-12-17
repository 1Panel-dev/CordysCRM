package cn.cordys.crm.form.mapper;

import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.dto.request.CustomFormDataPageRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataStatisticRequest;
import cn.cordys.crm.form.dto.response.CustomFormDataListResponse;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface ExtCustomFormDataMapper extends StatisticSqlMapper {

    List<CustomFormDataListResponse> list(@Param("request") CustomFormDataPageRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("ownerOnly") boolean ownerOnly,
            @Param("departmentIds") List<String> departmentIds);

    Map<String, BigDecimal> aggregateList(@Param("request") CustomFormDataStatisticRequest request,
            @Param("orgId") String orgId, @Param("userId") String userId, @Param("ownerOnly") boolean ownerOnly,
            @Param("departmentIds") List<String> departmentIds, @Param("fields") List<Column> fields);

    List<CustomFormDataListResponse> listForExport(@Param("request") CustomFormDataPageRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("ownerOnly") boolean ownerOnly,
            @Param("departmentIds") List<String> departmentIds,
            @Param("limit") int limit,
            @Param("offset") int offset);

    void batchUpdate(@Param("request") BatchUpdateDbParam batchUpdateDbParam);

    void deleteFormDataByCustomFormId(@Param("formId") String formId);

    List<CustomFormDataListResponse> getListByIds(@Param("ids") List<String> ids,
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("ownerOnly") boolean ownerOnly,
            @Param("departmentIds") List<String> departmentIds);

    void updateData(@Param("customFormData") CustomFormData customFormData);
}
