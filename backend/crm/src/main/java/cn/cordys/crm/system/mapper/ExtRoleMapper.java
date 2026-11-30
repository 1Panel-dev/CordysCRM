package cn.cordys.crm.system.mapper;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.crm.system.domain.Role;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author jianxing
 */
public interface ExtRoleMapper {

    boolean checkAddExist(@Param("role") Role role);

    boolean checkUpdateExist(@Param("role") Role role);

    Role selectByIdForUpdate(@Param("id") String id);

    List<String> getInternalRoleIds();

    List<OptionDTO> getIdNameByIds(@Param("ids") List<String> ids);

    Long selectNextPos(@Param("orgId") String orgId);

    List<Role> selectList(@Param("orgId") String orgId);

    void moveUpNavigation(@Param("start") Long start, @Param("end") Long end);

    void moveDownNavigation(@Param("start") Long start, @Param("end") Long end);
}
