package cn.cordys.crm.system.mapper;

import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtOrganizationConfigDetailMapper {

    OrganizationConfigDetail getOrganizationConfigDetail(@Param("configId") String configId);

    OrganizationConfigDetail getOrgConfigDetailByIdAndType(@Param("configId") String configId,
            @Param("type") String type);

    List<OrganizationConfigDetail> getOrganizationConfigDetails(@Param("configId") String configId,
            @Param("name") String name);

    List<OrganizationConfigDetail> getOrgConfigDetailByType(@Param("configId") String configId,
            @Param("name") String name, @Param("types") List<String> types);

    int updateStatus(@Param("enable") Boolean enable, @Param("type") String type, @Param("configId") String configId);

    List<OrganizationConfigDetail> getEnableOrganizationConfigDetails(@Param("configId") String configId,
            @Param("types") List<String> types);

}
