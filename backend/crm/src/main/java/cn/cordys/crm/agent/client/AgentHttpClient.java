package cn.cordys.crm.agent.client;

import cn.cordys.common.security.ApiKeyHandler;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.service.UserKeyService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.io.Serial;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Agent HTTP 调用基类，封装认证头、JSON 解析与错误处理。
 */
abstract class AgentHttpClient {

    private static final String JSON_TYPE = "application/json";
    protected static final Duration LOOKUP_TIMEOUT = Duration.ofSeconds(5);

    protected HttpClient httpClient;
    protected String normalizedBaseUrl;
    @Value("${cockpit.base.url}")
    private String baseUrl;
    @Value("${cockpit.call-timeout}")
    private Duration callTimeout;
    @Resource
    private UserKeyService userKeyService;

    @PostConstruct
    public void init() {
        if (baseUrl != null && baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        this.normalizedBaseUrl = baseUrl;
        this.httpClient = HttpClient.newBuilder().connectTimeout(callTimeout).build();
    }

    /** 路径段只能是单个标识，禁止空值和相对路径跳转。 */
    protected static String path(String value) {
        if (StringUtils.isBlank(value) || ".".equals(value) || "..".equals(value)) {
            throw new IllegalArgumentException("Agent 路径标识无效");
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    protected String url(String path) {
        return normalizedBaseUrl + (path.startsWith("/") ? path : "/" + path);
    }

    protected Map<String, String> resolveUserHeaders(String userId, boolean createIfAbsent) throws IOException {
        UserKey key = resolveUserKey(userId, createIfAbsent);
        return Map.of(ApiKeyHandler.ACCESS_KEY, key.getAccessKey(), ApiKeyHandler.SECRET_KEY, key.getSecretKey());
    }

    /**
     * 仅主动请求且完全没有密钥时允许初始化。已停用、过期或不属于该用户的密钥均不可用，也不能触发补建。
     */
    private UserKey resolveUserKey(String userId, boolean createIfAbsent) throws IOException {
        if (StringUtils.isBlank(userId)) {
            throw new MissingUserKeyException();
        }
        List<UserKey> keys = userKeyService.getUserKeysInfo(userId);
        if (createIfAbsent && keys.isEmpty()) {
            userKeyService.addUserKey(userId);
            keys = userKeyService.getUserKeysInfo(userId);
        }
        long now = System.currentTimeMillis();
        return keys.stream()
                .filter(key -> UserKeyService.isUsable(key, now) && userId.equals(key.getCreateUser()))
                .findFirst()
                .orElseThrow(MissingUserKeyException::new);
    }

    protected HttpRequest.Builder baseBuilder(String path, String userId, String orgId) throws IOException {
        return streamBuilder(path, userId, orgId).timeout(callTimeout);
    }

    /**
     * 后台核对只能使用原用户仍有效的密钥。密钥被停用或删除后不得代用户创建新密钥。
     */
    protected HttpRequest archiveQuery(String path, String userId, String orgId) throws IOException {
        UserKey key = resolveUserKey(userId, false);
        return HttpRequest.newBuilder(URI.create(url(path)))
                .timeout(LOOKUP_TIMEOUT)
                .header(ApiKeyHandler.ACCESS_KEY, key.getAccessKey())
                .header(ApiKeyHandler.SECRET_KEY, key.getSecretKey())
                .header("X-Org-Id", orgId)
                .header("Accept", JSON_TYPE).GET().build();
    }

    /**
     * SSE 长连接不设置单次请求超时，由 Agent 运行终态关闭连接。
     */
    protected HttpRequest.Builder streamBuilder(String path, String userId, String orgId) throws IOException {
        return authenticatedBuilder(path, orgId, resolveUserHeaders(userId, false));
    }

    private HttpRequest.Builder authenticatedBuilder(String path, String orgId, Map<String, String> headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path))).header("X-Org-Id", orgId);
        headers.forEach(builder::header);
        return builder;
    }

    protected HttpRequest.Builder postJsonBuilder(String path, Object body, String userId, String orgId,
            boolean createIfAbsent) throws IOException {
        return authenticatedBuilder(path, orgId, resolveUserHeaders(userId, createIfAbsent)).timeout(callTimeout)
                .header("Content-Type", JSON_TYPE)
                .header("Accept", JSON_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(body)));
    }

    protected HttpRequest.Builder putJsonBuilder(String path, Object body, String userId, String orgId)
            throws IOException {
        return baseBuilder(path, userId, orgId)
                .header("Content-Type", JSON_TYPE)
                .header("Accept", JSON_TYPE)
                .PUT(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(body)));
    }

    protected HttpRequest.Builder deleteBuilder(String path, String userId, String orgId) throws IOException {
        return baseBuilder(path, userId, orgId).DELETE();
    }

    /**
     * 同步发起请求并解析 JSON 响应；type 为 null 时不解析响应体。
     */
    protected <T> T execute(HttpRequest request, Class<T> type) throws IOException, InterruptedException {
        String body = internalCall(request);
        return type == null ? null : parseJson(body, type);
    }

    /** 所有非流式请求共用从发送到收完响应体的时限。 */
    protected String internalCall(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = AgentHttpExchange.send(httpClient, request);
        checkStatus(response);
        return response.body();
    }

    protected void checkStatus(HttpResponse<String> response) throws IOException {
        if (response.statusCode() / 100 == 2) {
            return;
        }
        throw statusException(response.statusCode(), response.body());
    }

    protected IOException statusException(int status, String body) {
        return AgentHttpException.from(status, body);
    }

    protected <T> T parseJson(String body, Class<T> type) throws IOException {
        T parsed = JSON.parseObject(body, type);
        if (parsed == null) {
            throw new IOException("Agent returned empty body");
        }
        return parsed;
    }

    /**
     * HTTP 客户端尚未发送请求，不能将原始异常消息中的请求头或密钥写入日志。
     */
    static final class RequestPreparationException extends IOException {
        @Serial
        private static final long serialVersionUID = 1L;

        RequestPreparationException(RuntimeException failure) {
            super("Agent 请求构建失败 (" + failure.getClass().getSimpleName() + ")");
        }
    }

    static final class MissingUserKeyException extends IOException {
        @Serial
        private static final long serialVersionUID = 1L;

        private MissingUserKeyException() {
            super("没有可用的 API Key，请在个人中心检查密钥状态和有效期");
        }
    }
}
