package cn.cordys.crm.system.service;

import cn.cordys.aspectj.builder.LogDTOBuilder;
import cn.cordys.aspectj.constants.LogConstants;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.HttpMethodConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.dto.request.UserKeyUpdateRequest;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;

@Service
@Transactional(rollbackFor = Exception.class)
public class UserKeyService {

    @Resource
    private BaseMapper<UserKey> userKeyMapper;

    @Resource
    private UserLoginService userLoginService;

    @Resource
    private LogService logService;

    /**
     * 获取指定用户的 API 密钥信息
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public List<UserKey> getUserKeysInfo(String userId) {
        UserKey example = new UserKey();
        example.setCreateUser(userId);
        return userKeyMapper.select(example);
    }

    /**
     * 为指定用户添加 API 密钥
     */
    public void addUserKey(String userId) {
        validateUserExistence(userId);

        UserKey userKey = generateUserKey(userId);
        userKeyMapper.insert(userKey);

        logApiKeyAction(userKey);
    }

    /**
     * 删除指定 ID 的 API 密钥
     */
    public void deleteUserKey(String id) {
        userKeyMapper.deleteByPrimaryKey(requireOwnedKeyId(id));
    }

    /**
     * 启用指定 ID 的 API 密钥
     */
    public void enableUserKey(String id) {
        updateUserKeyStatus(id, true);
    }

    /**
     * 禁用指定 ID 的 API 密钥
     */
    public void disableUserKey(String id) {
        updateUserKeyStatus(id, false);
    }

    /**
     * 根据 accessKey 获取 API 密钥信息
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public UserKey getUserKey(String accessKey) {
        UserKey example = new UserKey();
        example.setAccessKey(accessKey);
        example.setEnable(true);
        List<UserKey> userKeysList = userKeyMapper.select(example);
        return CollectionUtils.isEmpty(userKeysList) ? null : userKeysList.getFirst();
    }

    /**
     * 认证和 Agent 出站共用的密钥有效性检查。调用方仍须校验签名或匹配当前用户。
     *
     * @param now 毫秒时间戳，到期时刻起密钥失效
     */
    public static boolean isUsable(UserKey key, long now) {
        if (key == null || !Boolean.TRUE.equals(key.getEnable())
                || StringUtils.isAnyBlank(key.getCreateUser(), key.getAccessKey(), key.getSecretKey())) {
            return false;
        }
        return Boolean.TRUE.equals(key.getForever())
                || (Boolean.FALSE.equals(key.getForever()) && key.getExpireTime() != null && key.getExpireTime() > now);
    }

    /**
     * 校验 API 密钥是否存在且属于当前用户
     */
    private String requireOwnedKeyId(String id) {
        UserKey userKey = userKeyMapper.selectByPrimaryKey(id);
        if (userKey == null) {
            throw new GenericException(Translator.get("api_key_not_exist"));
        }
        String userId = SessionUtils.getUserId();
        if (StringUtils.isBlank(userId) || !userId.equals(userKey.getCreateUser())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        return userKey.getId();
    }

    /**
     * 校验用户是否存在
     */
    private void validateUserExistence(String userId) {
        if (userLoginService.authenticateUser(userId) == null) {
            throw new GenericException(Translator.get("user_not_exist") + userId);
        }
    }

    /**
     * 生成新的 API 密钥
     */
    private UserKey generateUserKey(String userId) {
        UserKey userKey = new UserKey();
        userKey.setId(IDGenerator.nextStr());
        userKey.setCreateUser(userId);
        userKey.setEnable(true);
        userKey.setAccessKey(CodingUtils.generateAK());
        userKey.setSecretKey(CodingUtils.generateSecretKey());
        userKey.setCreateTime(System.currentTimeMillis());
        userKey.setForever(true);
        return userKey;
    }

    /**
     * 更新 API 密钥的状态（启用/禁用）
     */
    private void updateUserKeyStatus(String id, boolean enable) {
        UserKey patch = new UserKey();
        patch.setId(requireOwnedKeyId(id));
        patch.setEnable(enable);
        userKeyMapper.updateById(patch);
    }

    /**
     * 仅用记录 ID 标识密钥，凭证和完整实体不得写入操作日志或异步日志上下文。
     */
    private void logApiKeyAction(UserKey userKey) {
        LogDTO logDTO = LogDTOBuilder.builder()
                .organizationId(LogConstants.SYSTEM)
                .type(LogType.ADD)
                .module(LogModule.PERSONAL_INFORMATION_APIKEY)
                .method(HttpMethodConstants.GET.name())
                .path("/user/api/key/add")
                .sourceId(userKey.getId())
                .createUser(userKey.getCreateUser())
                .content(userKey.getId())
                .build()
                .getLogDTO();

        logService.add(logDTO);
    }

    public void updateUserKey(UserKeyUpdateRequest request) {
        String id = requireOwnedKeyId(request.getId());
        if (request.getForever() == null && request.getDescription() == null) {
            return;
        }
        // 仅写入本次编辑的字段，避免用查询时的状态覆盖并发停用操作。
        UserKey patch = new UserKey();
        patch.setId(id);
        patch.setForever(request.getForever());
        if (BooleanUtils.isFalse(request.getForever())) {
            if (request.getExpireTime() == null) {
                throw new GenericException(Translator.get("expire_time_not_null"));
            }
            patch.setExpireTime(request.getExpireTime());
        }
        patch.setDescription(request.getDescription());
        userKeyMapper.updateById(patch);
    }
}
