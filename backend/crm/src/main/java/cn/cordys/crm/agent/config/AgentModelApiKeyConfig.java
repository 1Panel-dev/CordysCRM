package cn.cordys.crm.agent.config;

import cn.cordys.common.util.EncryptUtils;
import cn.cordys.config.MybatisInterceptorConfig;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 系统和个人模型共用的 API Key 存储配置。
 */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class AgentModelApiKeyConfig implements ApplicationRunner {

    private static final String PREFIX = "ENC:";
    private static final int MAX_LENGTH = 1000;

    private final ExtAgentModelMapper agentModelMapper;

    @Bean
    public static List<MybatisInterceptorConfig> agentModelConfigs() {
        return List.of(new MybatisInterceptorConfig(AgentModel.class, "apiKey", AgentModelApiKeyConfig.class,
                "encrypt", "decrypt"));
    }

    public static String encrypt(Object value) {
        String key = (String) value;
        if (StringUtils.isBlank(key)) {
            return key;
        }
        String encrypted = encode(key);
        if (encrypted.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Model API key is too long");
        }
        return encrypted;
    }

    private static String encode(String key) {
        return PREFIX + EncryptUtils.aesEncrypt(key);
    }

    public static String decrypt(Object value) {
        String key = (String) value;
        // 只解密带标记的值，历史明文直接使用。
        return key != null && key.startsWith(PREFIX) ? EncryptUtils.aesDecrypt(key.substring(PREFIX.length())) : key;
    }

    // 返回 null 表示不更新，避免重复加密或截断超出原列容量的历史值。
    static String encryptLegacyKey(String key) {
        if (StringUtils.isBlank(key) || key.startsWith(PREFIX)) {
            return null;
        }
        String encrypted = encode(key);
        return encrypted.length() <= MAX_LENGTH ? encrypted : null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        // 唯一键保证多节点只执行一次，迁移失败时标记和数据一起回滚。
        if (agentModelMapper.markApiKeyMigration() == 0) {
            return;
        }
        for (AgentModel model : agentModelMapper.selectLegacyApiKeysForUpdate(PREFIX)) {
            String encrypted = encryptLegacyKey(model.getApiKey());
            if (encrypted != null) {
                agentModelMapper.updateEncryptedApiKey(model.getId(), encrypted);
            }
        }
    }
}
