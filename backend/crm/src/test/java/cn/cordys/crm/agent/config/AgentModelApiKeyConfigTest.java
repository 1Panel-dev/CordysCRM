package cn.cordys.crm.agent.config;

import cn.cordys.common.util.EncryptUtils;
import cn.cordys.crm.agent.domain.AgentModel;
import org.junit.jupiter.api.Test;

import static cn.cordys.crm.agent.config.AgentModelApiKeyConfig.decrypt;
import static cn.cordys.crm.agent.config.AgentModelApiKeyConfig.encrypt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentModelApiKeyConfigTest {

    @Test
    void encryptsOnlyModelKeysAndReadsLegacyPlaintext() {
        var config = AgentModelApiKeyConfig.agentModelConfigs().getFirst();
        assertEquals(AgentModel.class.getName(), config.getModelName());
        assertEquals("apiKey", config.getAttrName());

        String key = "synthetic-model-key";
        String encrypted = encrypt(key);
        assertEquals("ENC:" + EncryptUtils.aesEncrypt(key), encrypted);
        assertEquals(key, decrypt(encrypted));
        assertEquals(key, decrypt(key));
        assertNull(encrypt(null));
        assertEquals("", decrypt(""));
        assertThrows(RuntimeException.class, () -> decrypt("ENC:invalid"));
    }

    @Test
    void migratesOnlyPlaintextThatFits() {
        String migrated = AgentModelApiKeyConfig.encryptLegacyKey("old-key");
        assertEquals(encrypt("old-key"), migrated);
        assertNull(AgentModelApiKeyConfig.encryptLegacyKey(migrated));
        assertNull(AgentModelApiKeyConfig.encryptLegacyKey(""));
        assertNull(AgentModelApiKeyConfig.encryptLegacyKey("a".repeat(1000)));
    }

    @Test
    void respectsTheExistingColumnCapacity() {
        String key = "a".repeat(731);
        assertEquals(1000, encrypt(key).length());
        assertEquals(key, decrypt(encrypt(key)));
        assertThrows(IllegalArgumentException.class, () -> encrypt(key + "a"));
        assertEquals("a".repeat(1000), decrypt("a".repeat(1000)));
    }
}
