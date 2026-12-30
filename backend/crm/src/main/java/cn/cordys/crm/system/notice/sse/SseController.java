package cn.cordys.crm.system.notice.sse;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/sse")
@Tag(name = "消息通知-SSE")
public class SseController {

    private final SseService sseService;

    public SseController(SseService sseService) {
        this.sseService = sseService;
    }

    /**
     * 客户端订阅 SSE 事件流。必填的 clientId 交给服务统一检查，确保缺失与空白都在建流前返回。
     */
    @GetMapping(value = "/subscribe", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "客户端订阅 SSE 事件流")
    @CrossOrigin
    public ResponseEntity<Flux<String>> subscribe(@RequestParam(required = false) String userId,
            @Parameter(required = true) @RequestParam(required = false) String clientId) {
        Flux<String> stream;
        try {
            stream = sseService.addClient(userId, clientId);
        } catch (GenericException e) {
            // EventSource 只接受事件流，订阅被拒时直接返回空响应，避免尝试协商 JSON 错误体。
            var code = e.getErrorCode();
            if (code == CrmHttpResultCode.FORBIDDEN) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            if (code == CrmHttpResultCode.UNAUTHORIZED) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            if (code == CrmHttpResultCode.VALIDATE_FAILED) {
                return ResponseEntity.badRequest().build();
            }
            throw e;
        }
        return ResponseEntity.ok()
                .header("X-Accel-Buffering", "no")
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .body(stream);
    }

    /**
     * 主动断开客户端连接
     */
    @GetMapping("/close")
    @Operation(summary = "主动断开客户端连接")
    public void close(@RequestParam(required = false) String userId, @RequestParam String clientId) {
        sseService.removeClient(userId, clientId);
    }
}
