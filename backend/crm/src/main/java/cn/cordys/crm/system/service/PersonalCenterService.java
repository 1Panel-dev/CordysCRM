package cn.cordys.crm.system.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.follow.constants.FollowUpPlanStatusType;
import cn.cordys.crm.follow.dto.request.FollowUpPlanPageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpPlanListResponse;
import cn.cordys.crm.follow.dto.response.FollowUpPlanStatisticResponse;
import cn.cordys.crm.follow.mapper.ExtFollowUpPlanMapper;
import cn.cordys.crm.follow.service.FollowUpPlanService;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.Module;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.request.PersonalInfoRequest;
import cn.cordys.crm.system.dto.request.PersonalPasswordRequest;
import cn.cordys.crm.system.dto.request.SendEmailDTO;
import cn.cordys.crm.system.dto.response.UserResponse;
import cn.cordys.crm.system.mapper.ExtOrganizationUserMapper;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.utils.MailSender;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cn.cordys.security.SessionUtils.kickOutUser;

@Service
public class PersonalCenterService {

    private static final String PREFIX = "personal_email_code:"; // Redis 存储前缀
    private static final ZoneId PLAN_ZONE = ZoneId.of("Asia/Shanghai");
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private MailSender mailSender;
    @Resource
    private OrganizationUserService organizationUserService;
    @Resource
    private FollowUpPlanService followUpPlanService;
    @Resource
    private ExtFollowUpPlanMapper extFollowUpPlanMapper;
    @Resource
    private ExtUserMapper extUserMapper;
    @Resource
    private BaseMapper<User> userBaseMapper;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private BaseMapper<Module> moduleMapper;
    @Resource
    private ExtOrganizationUserMapper extOrganizationUserMapper;

    public UserResponse getUserDetail(String id, String orgId) {
        if (Strings.CS.equals(id, InternalUser.ADMIN.getValue())) {
            return BeanUtils.copyBean(new UserResponse(), userBaseMapper.selectByPrimaryKey(id));
        }
        String orgUserIdByUserId = extOrganizationUserMapper.getOrgUserIdByUserId(orgId, id);
        return organizationUserService.getUserDetail(orgUserIdByUserId, orgId);
    }

    /**
     * 发送验证码
     */
    public void sendCode(SendEmailDTO emailDTO, String organizationId) {
        String email = emailDTO.getEmail();
        String redisKey = PREFIX + email;
        if (stringRedisTemplate.hasKey(redisKey)) {
            stringRedisTemplate.delete(redisKey); // 验证通过后删除验证码
        }
        String code = generateCode();
        saveCode(email, code);

        try {
            String emailContent = Translator.get("email_setting_content")
                    .replace("${code}", code);

            mailSender.send(
                    Translator.get("email_setting_subject"),
                    emailContent,
                    new String[] { email },
                    new String[0],
                    organizationId);
        } catch (Exception e) {
            stringRedisTemplate.delete(redisKey);
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 存储验证码到 Redis，设置有效期 10 分钟
     */
    private void saveCode(String email, String code) {
        stringRedisTemplate.opsForValue().set(PREFIX + email, code, Duration.ofMinutes(10));
    }

    /**
     * 生成6位随机验证码
     */
    private String generateCode() {
        return String.valueOf(100000 + new Random().nextInt(900000));
    }

    /**
     * 重置用户密码
     *
     * @param personalPasswordRequest 包含原密码和新密码的请求对象
     * @param operatorId              操作者用户ID
     * @throws GenericException 原密码错误或新密码仍为初始密码时抛出
     */
    public void resetUserPassword(PersonalPasswordRequest personalPasswordRequest, String operatorId) {
        String password = StringUtils.trim(personalPasswordRequest.getPassword());
        if (StringUtils.isBlank(password)) {
            throw new GenericException(Translator.get("password_is_null"));
        }

        User user = userBaseMapper.selectByPrimaryKey(operatorId);
        if (user == null) {
            throw new GenericException(Translator.get("password_reset_error"));
        }

        if (UserLoginService.isDefaultPassword(operatorId, user.getPhone(), password)) {
            throw new GenericException(Translator.get("password_cannot_be_default"));
        }
        String newPasswordHash = CodingUtils.md5(password);
        String originPasswordHash = CodingUtils.md5(personalPasswordRequest.getOriginPassword());
        if (extUserMapper.updateUserPassword(newPasswordHash, operatorId, originPasswordHash) != 1) {
            throw new GenericException(Translator.get("password_reset_error"));
        }
        kickOutUser(operatorId, operatorId);
    }

    @OperationLog(module = LogModule.SYSTEM_ORGANIZATION, type = LogType.UPDATE, operator = "{#userId}")
    public UserResponse updateInfo(PersonalInfoRequest personalInfoRequest, String userId, String orgId) {
        User oldUser = userBaseMapper.selectByPrimaryKey(userId);
        int countByPhone = extUserMapper.countByPhone(personalInfoRequest.getPhone(), userId);
        if (countByPhone > 0) {
            throw new GenericException(Translator.get("phone.exist"));
        }
        int countByEmail = extUserMapper.countByEmail(personalInfoRequest.getEmail(), userId);
        if (countByEmail > 0) {
            throw new GenericException(Translator.get("email.exist"));
        }
        User user = new User();
        user.setId(userId);
        user.setPhone(personalInfoRequest.getPhone());
        user.setEmail(personalInfoRequest.getEmail());
        userBaseMapper.update(user);

        Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("phone", oldUser.getPhone());
        originalVal.put("email", oldUser.getEmail());
        Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("phone", personalInfoRequest.getPhone());
        modifiedVal.put("email", personalInfoRequest.getEmail());

        UserResponse userDetail = getUserDetail(userId, orgId);
        //添加日志上下文
        OperationLogContext.setContext(LogContextInfo.builder()
                .originalValue(originalVal)
                .resourceName(oldUser.getName())
                .modifiedValue(modifiedVal)
                .resourceId(userId)
                .build());

        return userDetail;
    }

    /**
     * 分页获取跟进计划列表
     *
     * @param request        分页查询请求参数
     * @param userId         当前用户ID
     * @param organizationId 组织ID
     * @return 分页的跟进计划列表及选项数据
     */
    public PagerWithOption<List<FollowUpPlanListResponse>> getPlanList(
            FollowUpPlanPageRequest request,
            String userId,
            String organizationId) {
        List<String> resourceTypeList = getAccessiblePlanTypes(userId, organizationId);
        if (CollectionUtils.isEmpty(resourceTypeList)) {
            // 不执行列表查询时不能启动 PageHelper，避免分页条件留给下一次查询。
            Page<Object> page = new Page<>(request.getCurrent(), request.getPageSize());
            return PageUtils.setPageInfoWithOption(page, new ArrayList<>(), new HashMap<>());
        }
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<FollowUpPlanListResponse> planList = extFollowUpPlanMapper.selectList(request, userId, organizationId,
                null, null, resourceTypeList);

        List<FollowUpPlanListResponse> enrichedList = followUpPlanService.buildListData(planList, organizationId);
        Map<String, List<FormOptionDTO>> optionMap = followUpPlanService.buildOptionMap(organizationId, planList,
                enrichedList);

        return PageUtils.setPageInfoWithOption(page, enrichedList, optionMap);
    }

    /**
     * 仅统计当前组织内本人待执行的计划，复用个人中心的可见范围，无须分页或加载明细。
     */
    public FollowUpPlanStatisticResponse getPlanStatistic(String userId, String organizationId) {
        List<String> resourceTypes = getAccessiblePlanTypes(userId, organizationId);
        if (resourceTypes.isEmpty()) {
            return new FollowUpPlanStatisticResponse();
        }
        FollowUpPlanPageRequest request = new FollowUpPlanPageRequest();
        request.setMyPlan(true);
        request.setStatus(FollowUpPlanStatusType.PREPARED.name());

        // 用同一时刻计算上海自然日和逾期界限，避免跨午夜时两项统计使用不同基准。
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, PLAN_ZONE);
        return extFollowUpPlanMapper.selectPersonalPlanStatistic(request, userId, organizationId, resourceTypes,
                today.atStartOfDay(PLAN_ZONE).toInstant().toEpochMilli(),
                today.plusDays(1).atStartOfDay(PLAN_ZONE).toInstant().toEpochMilli(),
                now.minus(Duration.ofHours(48)).toEpochMilli());
    }

    /**
     * 个人中心列表和统计在查询计划前均须检查读取权限，管理员也仅能查看当前组织启用的模块。
     */
    private List<String> getAccessiblePlanTypes(String userId, String organizationId) {
        if (StringUtils.isAnyBlank(userId, organizationId)) {
            return List.of();
        }
        boolean isAdmin = Strings.CI.equals(userId, InternalUser.ADMIN.getValue());
        // 同一用户在其他组织的角色不能授予当前组织的计划读取权限。
        Set<String> permissions = isAdmin ? Set.of() : permissionCache.getPermissionIds(userId, organizationId);
        List<String> enabledModules = moduleMapper.selectListByLambda(
                new LambdaQueryWrapper<Module>()
                        .eq(Module::getOrganizationId, organizationId)
                        .eq(Module::getEnable, true))
                .stream()
                .map(Module::getModuleKey)
                .toList();
        return buildAccessibleResourceTypes(permissions, isAdmin, enabledModules);
    }

    /**
     * 构建用户可访问的资源类型列表
     */
    private List<String> buildAccessibleResourceTypes(Set<String> permissions,
            boolean isAdmin,
            List<String> enabledModules) {
        List<String> resourceTypes = new ArrayList<>();

        // 检查客户模块权限
        if ((permissions.contains(PermissionConstants.CUSTOMER_MANAGEMENT_READ) || isAdmin)
                && enabledModules.contains(ModuleKey.CUSTOMER.getKey())) {
            resourceTypes.add(NotificationConstants.Module.CUSTOMER);
        }

        // 检查商机模块权限
        if ((permissions.contains(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ) || isAdmin)
                && enabledModules.contains(ModuleKey.BUSINESS.getKey())) {
            resourceTypes.add(NotificationConstants.Module.OPPORTUNITY);
        }

        // 检查线索模块权限
        if ((permissions.contains(PermissionConstants.LEAD_MANAGEMENT_READ) || isAdmin)
                && enabledModules.contains(ModuleKey.CLUE.getKey())) {
            resourceTypes.add(NotificationConstants.Module.CLUE);
        }

        return resourceTypes;
    }

}
