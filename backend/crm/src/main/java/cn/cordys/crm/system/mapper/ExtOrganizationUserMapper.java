package cn.cordys.crm.system.mapper;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.DepartmentSourceUserDTO;
import cn.cordys.crm.system.dto.request.UserBatchEditRequest;
import cn.cordys.crm.system.dto.request.UserBatchEnableRequest;
import cn.cordys.crm.system.dto.request.UserBatchRequest;
import cn.cordys.crm.system.dto.request.UserPageRequest;
import cn.cordys.crm.system.dto.response.UserImportDTO;
import cn.cordys.crm.system.dto.response.UserPageResponse;
import cn.cordys.crm.system.dto.response.UserResponse;
import cn.cordys.security.UserDTO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author jianxing
 */
public interface ExtOrganizationUserMapper {

    int countUserByDepartmentIds(@Param("departmentIds") List<String> departmentIds, @Param("orgId") String orgId);

    List<UserPageResponse> list(@Param("request") UserPageRequest request, @Param("orgId") String orgId,
            @Param("orderByClause") String orderByClause);

    void enable(@Param("request") UserBatchEnableRequest request, @Param("operatorId") String operatorId,
            @Param("time") long time);

    int countMembers(@Param("ids") List<String> ids, @Param("orgId") String orgId);

    List<User> getUserList(@Param("request") UserBatchRequest request, @Param("orgId") String orgId);

    void deleteUserByOrgId(@Param("orgId") String orgId);

    UserDTO getEnableUser(@Param("resourceUserId") String resourceUserId);

    List<OptionDTO> selectEnableOrgUser(@Param("ids") List<String> ids, @Param("enable") boolean enable);

    void updateUserByIds(@Param("request") UserBatchEditRequest request, @Param("operatorId") String operatorId,
            @Param("orgId") String orgId);

    List<UserImportDTO> selectSupervisor(@Param("nameList") List<String> nameList, @Param("orgId") String orgId);

    List<OrganizationUser> getUserByOrgId(@Param("orgId") String orgId);

    void updateOrganizationUser(@Param("organizationUser") OrganizationUser organizationUser);

    List<OrganizationUser> selectUserByUserIds(@Param("userIds") List<String> userIds);

    List<UserResponse> getUserDepAndPhoneByUserIds(@Param("userIds") List<String> userIds,
            @Param("orgId") String orgId);

    String getOrgUserIdByUserId(@Param("orgId") String orgId, @Param("userId") String userId);

    List<UserResponse> selectByIds(@Param("ids") List<String> ids);

    void updateById(@Param("organizationUser") OrganizationUser organizationUser);

    void disableUser(@Param("organizationUser") DepartmentSourceUserDTO organizationUser);

    void updateUserByUserId(@Param("userId") String userId, @Param("time") long time,
            @Param("operatorId") String operatorId);

    String getDepartmentByUserId(@Param("userId") String userId);

    List<DepartmentSourceUserDTO> getUserBySourceId(@Param("orgId") String orgId, @Param("ids") List<String> ids);
}
