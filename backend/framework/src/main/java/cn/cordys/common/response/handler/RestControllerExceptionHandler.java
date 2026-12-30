package cn.cordys.common.response.handler;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.exception.IResultCode;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.ServiceUtils;
import cn.cordys.common.util.Translator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.UnavailableSecurityManagerException;
import org.apache.shiro.authz.UnauthorizedException;
import org.apache.shiro.lang.ShiroException;
import org.eclipse.jetty.io.EofException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.HashMap;
import java.util.Map;

/**
 * 全局异常处理器，处理各类异常并返回统一格式的错误响应。
 */
@RestControllerAdvice
@Slf4j
public class RestControllerExceptionHandler {

    /**
     * 处理 NOT_FOUND 异常，拼接资源名称以提供更详细的错误信息。
     *
     * @param message 错误信息模板
     * @return String 拼接后的错误信息
     */
    private static String getNotFoundMessage(String message) {
        String resourceName = ServiceUtils.getResourceName();
        if (StringUtils.isNotBlank(resourceName)) {
            message = String.format(message, Translator.get(resourceName, resourceName));
        } else {
            message = String.format(message, Translator.get("resource.name"));
        }
        ServiceUtils.clearResourceName();
        return message;
    }

    /**
     * 仅在服务端记录异常，避免向客户端暴露 SQL 和调用栈。
     */
    private ResultHolder serverError(Exception e) {
        log.error("请求处理失败", e);
        return ResultHolder.error(CrmHttpResultCode.FAILED.getCode(), CrmHttpResultCode.FAILED.getMessage());
    }

    /**
     * 字段校验错误按字段名返回，跨字段校验错误按对象名返回。
     *
     * @param ex MethodArgumentNotValidException 异常
     * @return ResultHolder 返回封装的错误信息，HTTP 状态码 400
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResultHolder handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String name = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
            errors.put(name, error.getDefaultMessage());
        });
        return validationError(errors);
    }

    /**
     * 请求体缺失或无法解析时保留原有客户端提示，不回显原始值或异常详情。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResultHolder> handleUnreadableBody(HttpServletRequest request) {
        // 旧客户端按原有服务端错误分支显示提示。只有请求机器回执的调用方区分反序列化失败。
        if (!WriteReceipt.requested(request)) {
            return ResponseEntity.internalServerError().body(ResultHolder.error(
                    CrmHttpResultCode.FAILED.getCode(), CrmHttpResultCode.FAILED.getMessage()));
        }
        return ResponseEntity.badRequest().body(ResultHolder.error(
                CrmHttpResultCode.VALIDATE_FAILED.getCode(), CrmHttpResultCode.VALIDATE_FAILED.getMessage()));
    }

    /**
     * 方法入参校验与请求体校验使用相同的错误格式，返回值校验失败仍按服务端异常处理。
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ResultHolder> handleMethodValidationException(HandlerMethodValidationException ex) {
        if (ex.isForReturnValue()) {
            return ResponseEntity.internalServerError().body(serverError(ex));
        }
        Map<String, String> errors = new HashMap<>();
        for (var result : ex.getParameterValidationResults()) {
            String parameterName = result.getMethodParameter().getParameter().getName();
            for (var error : result.getResolvableErrors()) {
                String name = error instanceof FieldError fieldError ? fieldError.getField() : parameterName;
                errors.put(name, error.getDefaultMessage());
            }
        }
        return ResponseEntity.badRequest().body(validationError(errors));
    }

    private ResultHolder validationError(Map<String, String> errors) {
        return ResultHolder.error(CrmHttpResultCode.VALIDATE_FAILED.getCode(),
                CrmHttpResultCode.VALIDATE_FAILED.getMessage(), errors);
    }

    /**
     * 处理请求方法不支持的异常，返回 HTTP 状态码 405。
     *
     * @param response  HttpServletResponse 响应
     * @param exception 异常信息
     * @return ResultHolder 返回错误信息
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResultHolder handleHttpRequestMethodNotSupportedException(HttpServletResponse response,
            Exception exception) {
        response.setStatus(HttpStatus.METHOD_NOT_ALLOWED.value());
        return ResultHolder.error(HttpStatus.METHOD_NOT_ALLOWED.value(), exception.getMessage());
    }

    /**
     * 处理业务异常，独立返回已明确标记的原因码，保留原有 HTTP 状态码和业务状态码。
     *
     * @param e 业务异常
     * @return ResponseEntity 返回响应实体，包含错误信息
     */
    @ExceptionHandler(GenericException.class)
    public ResponseEntity<ResultHolder> handlerGenericException(GenericException e) {
        IResultCode errorCode = e.getErrorCode();
        if (errorCode == null) {
            ResultHolder body = ResultHolder.error(CrmHttpResultCode.FAILED.getCode(), e.getMessage());
            body.setReasonCode(e.getReasonCode());
            return ResponseEntity.internalServerError().body(body);
        }

        int code = errorCode.getCode();
        String message = errorCode.getMessage();
        message = Translator.get(message, message);
        Object messageDetail = e.getMessageDetail() == null ? e.getMessage() : e.getMessageDetail();

        if (errorCode instanceof CrmHttpResultCode) {
            // 如果是 CrmHttpResultCode 类型，使用其状态码的后三位作为 HTTP 状态码
            if (errorCode.equals(CrmHttpResultCode.NOT_FOUND)) {
                message = getNotFoundMessage(message);
            }
            if (errorCode.equals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR)) {
                // 有权限位，但是没有数据权限，返回 403
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(ResultHolder.error(code, message, messageDetail));
            }
            return ResponseEntity.status(code % 1000)
                    .body(ResultHolder.error(code, message, messageDetail));
        } else {
            // 其他类型的错误，返回 500 状态码
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ResultHolder.error(code, Translator.get(message, message), messageDetail));
        }
    }

    /**
     * 处理未被其他处理器捕获的异常，返回 HTTP 状态码 500。
     *
     * @param e Exception 异常
     * @return ResponseEntity 返回响应实体，包含错误信息
     */
    @ExceptionHandler({ Exception.class })
    public ResponseEntity<ResultHolder> handleException(Exception e) {
        // 校验器读取组织上下文时，Hibernate Validator 会包装原有的权限异常。
        if (e instanceof ValidationException && e.getCause() instanceof GenericException cause
                && cause.getErrorCode() == CrmHttpResultCode.FORBIDDEN) {
            return handlerGenericException(cause);
        }
        return ResponseEntity.internalServerError().body(serverError(e));
    }

    /**
     * 缺失资源保留 HTTP 404。图片等请求也返回统一错误体，避免序列化含请求路径的异常详情。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ResultHolder> handleNoResourceFoundException(NoResourceFoundException e) {
        var code = CrmHttpResultCode.NOT_FOUND;
        return ResponseEntity.status(e.getStatusCode()).contentType(MediaType.APPLICATION_JSON)
                .body(ResultHolder.error(code.getCode(), code.getMessage()));
    }

    /**
     * 处理 EOF 异常，判断请求路径并返回适当的响应。
     *
     * @param request HttpServletRequest 请求
     * @param e       异常信息
     * @return ResponseEntity 返回响应实体，包含错误信息
     */
    @ExceptionHandler({ EofException.class })
    public ResponseEntity<Object> handleEofException(HttpServletRequest request, Exception e) {
        String requestURI = request.getRequestURI();
        if (requestURI != null && (requestURI.startsWith("/assets")
                || requestURI.startsWith("/fonts")
                || requestURI.startsWith("/images")
                || requestURI.startsWith("/templates"))) {
            return ResponseEntity.internalServerError().body(null);
        }
        return ResponseEntity.internalServerError().body(serverError(e));
    }

    /**
     * 处理 Shiro 异常，返回 HTTP 状态码 401。
     *
     * @param request   HttpServletRequest 请求
     * @param response  HttpServletResponse 响应
     * @param exception 异常信息
     * @return ResultHolder 返回错误信息
     */
    @ExceptionHandler(ShiroException.class)
    public ResultHolder exceptionHandler(HttpServletRequest request, HttpServletResponse response,
            Exception exception) {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        // 安全管理器异常可能包含内部上下文信息，沿用 Shiro 的 401 响应格式。
        String message = exception instanceof UnavailableSecurityManagerException
                ? CrmHttpResultCode.UNAUTHORIZED.getMessage() : exception.getMessage();
        return ResultHolder.error(HttpStatus.UNAUTHORIZED.value(), message);
    }

    /**
     * 处理 Shiro 未授权异常，返回 HTTP 状态码 403。
     *
     * @param request   HttpServletRequest 请求
     * @param response  HttpServletResponse 响应
     * @param exception 异常信息
     * @return ResultHolder 返回错误信息
     */
    @ExceptionHandler(UnauthorizedException.class)
    public ResultHolder unauthorizedExceptionHandler(HttpServletRequest request, HttpServletResponse response,
            Exception exception) {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        return ResultHolder.error(HttpStatus.FORBIDDEN.value(), exception.getMessage());
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public ResultHolder asyncRequestNotUsableExceptionHandler(HttpServletRequest request, HttpServletResponse response,
            Exception exception) {
        return null;
    }
}
