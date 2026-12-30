package cn.cordys.common.security;

import cn.cordys.common.util.CodingUtils;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.service.ApiKeyUsageService;
import cn.cordys.crm.system.service.UserKeyService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import static cn.cordys.aspectj.handler.OperationLogService.REQUEST_SOURCE_HEADER;

/**
 * 业务 API 和无会话身份查询共用的密钥认证入口。每次请求都读取当前密钥状态。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyHandler {
    public static final String ACCESS_KEY = "X-Access-Key";
    public static final String SECRET_KEY = "X-Secret-Key";
    private static final long SIGNATURE_WINDOW = Duration.ofMinutes(30).toMillis();
    private static final String RECORDED = ApiKeyHandler.class.getName() + ".recorded";

    private final UserKeyService keys;
    private final ApiKeyUsageService usage;
    private final AtomicBoolean usageFailureLogged = new AtomicBoolean();

    static boolean hasCredentials(HttpServletRequest request) {
        return request.getHeader(ACCESS_KEY) != null || request.getHeader(SECRET_KEY) != null
                || request.getHeader(HttpHeaders.AUTHORIZATION) != null || request.getHeader("X-MCP") != null;
    }

    /**
     * 仅接受一组凭据。直接比较 AK/SK，历史 Authorization 客户端沿用原验签协议。
     * 不从来源标记、会话或请求属性推断密钥归属。
     */
    public String verify(HttpServletRequest request) {
        String accessKey = request.getHeader(ACCESS_KEY);
        String secretKey = request.getHeader(SECRET_KEY);
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        boolean paired = accessKey != null || secretKey != null;
        String signature = null;
        if (paired) {
            if (authorization != null || StringUtils.isAnyBlank(accessKey, secretKey)
                    || !singleHeader(request, ACCESS_KEY) || !singleHeader(request, SECRET_KEY)) {
                return null;
            }
        } else {
            if (StringUtils.isBlank(authorization) || !singleHeader(request, HttpHeaders.AUTHORIZATION)) {
                return null;
            }
            String[] parts = authorization.split(":", 2);
            if (parts.length != 2 || StringUtils.isAnyBlank(parts)) {
                return null;
            }
            accessKey = parts[0];
            signature = parts[1];
        }

        UserKey key = keys.getUserKey(accessKey);
        long now = System.currentTimeMillis();
        if (!UserKeyService.isUsable(key, now) || !accessKey.equals(key.getAccessKey())) {
            return null;
        }
        boolean valid = paired
                ? MessageDigest.isEqual(key.getSecretKey().getBytes(StandardCharsets.UTF_8),
                        secretKey.getBytes(StandardCharsets.UTF_8))
                : validSignature(key, signature, now);
        return valid ? key.getCreateUser() : null;
    }

    private static boolean singleHeader(HttpServletRequest request, String name) {
        return Collections.list(request.getHeaders(name)).size() == 1;
    }

    private static boolean validSignature(UserKey key, String signature, long now) {
        try {
            String accessKey = key.getAccessKey();
            String payload = CodingUtils.aesDecrypt(signature, key.getSecretKey(), accessKey.getBytes(StandardCharsets.UTF_8));
            String[] parts = payload.split("\\|", -1);
            if (parts.length < 2 || !accessKey.equals(parts[0])) {
                return false;
            }
            long time = Long.parseLong(parts[parts.length - 1]);
            return time >= now - SIGNATURE_WINDOW && time <= now + SIGNATURE_WINDOW;
        } catch (RuntimeException ex) {
            // 无效签名和时间戳统一拒绝，不记录凭据或原始异常。
            return false;
        }
    }

    static String source(HttpServletRequest request) {
        return ApiKeyUsageService.normalizeSource(request.getHeader(REQUEST_SOURCE_HEADER)).name();
    }

    /** 仅在确认身份后记录一次用量，统计故障不能影响业务调用。 */
    public void recordUsage(HttpServletRequest request, String userId) {
        if (Boolean.TRUE.equals(request.getAttribute(RECORDED))) {
            return;
        }
        request.setAttribute(RECORDED, true);
        try {
            usage.record(userId, source(request));
        } catch (RuntimeException ex) {
            if (usageFailureLogged.compareAndSet(false, true)) {
                log.warn("API 调用统计提交失败（{}）", ex.getClass().getSimpleName());
            }
        }
    }
}
