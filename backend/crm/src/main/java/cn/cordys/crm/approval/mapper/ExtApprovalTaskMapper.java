package cn.cordys.crm.approval.mapper;

import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.dto.response.ApprovalTodoTypeCount;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 审批任务扩展Mapper
 */
public interface ExtApprovalTaskMapper {
    /**
     * 查询资源最近一次审批实例（按提交时间和ID倒序）。
     */
    ApprovalInstance selectLatestInstanceByResourceId(@Param("resourceId") String resourceId);

    /**
     * 用户是否在指定组织资源的历史审批实例中作为提交人或审批人/抄送人参与过。
     */
    boolean existsResourceParticipant(@Param("resourceId") String resourceId, @Param("userId") String userId,
            @Param("organizationId") String organizationId);

    /**
     * 用户是否参与过指定组织资源下该附件关联的审批实例。
     */
    boolean existsAttachmentParticipant(@Param("attachmentId") String attachmentId,
            @Param("resourceId") String resourceId, @Param("userId") String userId,
            @Param("organizationId") String organizationId);

    /**
     * 分页查询待我审批任务，按创建时间和ID倒序。
     */
    List<ApprovalTodoItemResponse> selectPendingTasks(@Param("approverId") String approverId,
            @Param("pendingStatus") String pendingStatus,
            @Param("resourceType") String resourceType,
            @Param("resourceName") String resourceName,
            @Param("taskIds") List<String> taskIds,
            @Param("organizationId") String organizationId);

    List<ApprovalTodoItemResponse> selectProcessedTasks(@Param("approverId") String approverId,
            @Param("resourceType") String resourceType,
            @Param("keyword") String keyword,
            @Param("taskIds") List<String> taskIds,
            @Param("organizationId") String organizationId);

    List<ApprovalTodoItemResponse> selectInitiatedTasks(@Param("submitterId") String submitterId,
            @Param("resourceType") String resourceType,
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId);

    List<ApprovalTodoItemResponse> selectCcTasks(@Param("approverId") String approverId,
            @Param("resourceType") String resourceType,
            @Param("keyword") String keyword,
            @Param("organizationId") String organizationId);

    /**
     * 按资源类型统计当前组织内待指定用户审批的实例数，包含自定义表单。
     */
    List<ApprovalTodoTypeCount> countPendingGroupByType(@Param("approverId") String approverId,
            @Param("pendingStatus") String pendingStatus, @Param("organizationId") String organizationId);

    void updateTaskById(@Param("approvalTask") ApprovalTask approvalTask);

    /**
     * 仅同意仍处于审批中且审批人未变更的任务，返回实际更新行数。
     */
    int approvePendingTask(@Param("approvalTask") ApprovalTask approvalTask);

    /**
     * 仅驳回仍处于审批中且审批人未变更的任务，返回实际更新行数。
     */
    int rejectPendingTask(@Param("approvalTask") ApprovalTask approvalTask);

    /**
     * 移动加签的根节点
     *
     * @param oldRootId 旧的根节点ID
     * @param newRootId 新的根节点ID
     */
    void moveAddSignRoot(@Param("oldRootId") String oldRootId, @Param("newRootId") String newRootId);

    /**
     * 更新加签根节点的下一个指向
     *
     * @param oldRootId 旧的根节点ID
     * @param newRootId 新的根节点ID
     */
    void updateRootNext(@Param("oldRootId") String oldRootId, @Param("newRootId") String newRootId);

    void updateApprover(@Param("approverId") String approverId);
}
