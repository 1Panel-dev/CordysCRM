package cn.cordys.common.response;

import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.domain.BaseResourceField;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 只在显式请求回执时保存本次写入的核验线索，随 HTTP 请求结束释放。
 * 这些标记可能在事务提交前写入，仍须在控制器正常返回后对照持久化状态。
 */
public final class WriteReceiptEvidence {
    static final String KEY = WriteReceiptEvidence.class.getName();
    final Set<String> requestedFields = new HashSet<>();
    final Map<String, Set<String>> persistedFields = new HashMap<>();
    final Map<String, Long> batchTimes = new HashMap<>();
    final Set<String> deleteTargets = new HashSet<>();
    final Set<String> transferTargets = new HashSet<>();
    final Set<String> transferred = new HashSet<>();
    String targetOwner;
    final Set<String> approvalAttempts = new HashSet<>();
    final Map<String, String> approvalStates = new HashMap<>();

    private static WriteReceiptEvidence current() {
        try {
            return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                    && attributes.getRequest().getAttribute(KEY) instanceof WriteReceiptEvidence evidence
                    ? evidence : null;
        } catch (IllegalStateException ignored) {
            // 异步回调可能晚于 HTTP 请求结束，回执不可干扰原业务。
            return null;
        }
    }

    /**
     * 表单配置可能在实际提交前变化，已移除的字段会被保存逻辑跳过。只记录写入成功的 ID，不保存值。
     */
    public static void fieldsInserted(List<? extends BaseResourceField> fields, Integer rows) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null && rows != null && rows == fields.size()) {
            fields.forEach(evidence::fieldWritten);
        }
    }

    public static void fieldUpdated(BaseResourceField field, Integer rows) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null && Integer.valueOf(1).equals(rows)) {
            evidence.fieldWritten(field);
        }
    }

    private void fieldWritten(BaseResourceField field) {
        // BaseMapper.update 只更新非空列。即使命中一行，null 也不能证明旧 field_value 被清空。
        if (field.getFieldValue() != null && requestedFields.contains(field.getFieldId())) {
            persistedFields.computeIfAbsent(field.getResourceId(), key -> new HashSet<>()).add(field.getFieldId());
        }
    }

    boolean fieldsConfirmed(String id) {
        return requestedFields.isEmpty() || persistedFields.getOrDefault(id, Set.of()).containsAll(requestedFields);
    }

    /**
     * 只记录通过业务权限筛选后真正交给批量更新语句的 ID 和时间戳。
     */
    public static void batchUpdated(BatchUpdateDbParam params) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null && params.getIds() != null) {
            params.getIds().forEach(id -> evidence.batchTimes.put(id, params.getUpdateTime()));
        }
    }

    /**
     * 负责人转移不一定修改更新时间，须对比业务筛选后的目标和实际负责人。
     */
    public static void transferred(List<String> permitted, List<String> changed, String owner) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null) {
            evidence.transferTargets.addAll(permitted);
            evidence.transferred.addAll(changed);
            evidence.targetOwner = owner;
        }
    }

    public static void batchDeleted(List<? extends BaseModel> records) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null) {
            records.forEach(row -> evidence.deleteTargets.add(row.getId()));
        }
    }

    public static void batchDeleteEligible(List<String> permitted) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null) {
            evidence.deleteTargets.addAll(permitted);
        }
    }

    /**
     * 提审可能在提交后的回调内失败，不能仅凭主表更新时间宣称编辑已生效。
     */
    public static void approvalExpected(String id) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null) {
            evidence.approvalAttempts.add(id);
        }
    }

    public static void approvalCreated(ApprovalInstance instance, Integer rows) {
        WriteReceiptEvidence evidence = current();
        if (evidence != null && Integer.valueOf(1).equals(rows)) {
            String id = instance.getResourceId();
            String status = instance.getApprovalStatus();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        evidence.approvalStates.put(id, status);
                    }
                });
            } else if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                evidence.approvalStates.put(id, status);
            }
        }
    }
}
