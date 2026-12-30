package cn.cordys.common.response.handler;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

/**
 * 可选的写入回执。仅反映本次操作的结果，不包含字段值和审批详情。
 */
public record WriteReceipt(int version, Action action, String module, List<Item> items) {
    public static final String HEADER = "X-Cordys-Write-Receipt";
    public static final String AGENT = "agent-v1";

    public enum Action {
        CREATE, UPDATE, DELETE, BATCH_UPDATE
    }

    public enum Status {
        APPLIED, APPROVAL_PENDING, APPROVAL_REQUIRED, REJECTED, UNCHANGED, UNKNOWN
    }

    public record Item(String id, Status status, @JsonInclude(JsonInclude.Include.NON_NULL) String reasonCode) {
    }

    public static boolean requested(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String mode = request.getHeader(HEADER);
        return "1".equals(mode) || AGENT.equals(mode);
    }
}
