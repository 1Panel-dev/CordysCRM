package cn.cordys.crm.approval.controller;

import cn.cordys.common.pager.Pager;
import cn.cordys.crm.approval.dto.request.ApprovalTaskPageRequest;
import cn.cordys.crm.approval.dto.request.ApprovalTodoPageRequest;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/approval-todo")
@Tag(name = "审核代办")
public class ApprovalTodoController {

    @Resource
    private ApprovalTodoService approvalTodoService;

    @PostMapping("/pending/page")
    @Operation(summary = "审核代办-当前用户待审核资源分页", description = "返回值：Pager<List<ApprovalTodoItemResponse>>")
    public Pager<List<ApprovalTodoItemResponse>> todo(@Validated @RequestBody ApprovalTaskPageRequest request) {
        return approvalTodoService.getTodoPage(request, SessionUtils.getUserId());
    }

    @PostMapping("/processed/page")
    @Operation(summary = "审核代办-当前用户已处理审批分页", description = "返回值：Pager<List<ApprovalTodoItemResponse>>")
    public Pager<List<ApprovalTodoItemResponse>> processedPage(
            @Validated @RequestBody ApprovalTaskPageRequest request) {
        return approvalTodoService.getProcessedPage(request, SessionUtils.getUserId());
    }

    @PostMapping("/initiated/page")
    @Operation(summary = "审核代办-我发起的审批分页", description = "返回值：Pager<List<ApprovalTodoItemResponse>>")
    public Pager<List<ApprovalTodoItemResponse>> initiatedPage(
            @Validated @RequestBody ApprovalTodoPageRequest request) {
        return approvalTodoService.getInitiatedPage(request, SessionUtils.getUserId());
    }

    @PostMapping("/cc/page")
    @Operation(summary = "审核代办-抄送我的审批分页", description = "返回值：Pager<List<ApprovalTodoItemResponse>>")
    public Pager<List<ApprovalTodoItemResponse>> ccPage(@Validated @RequestBody ApprovalTodoPageRequest request) {
        return approvalTodoService.getCcPage(request, SessionUtils.getUserId());
    }

    @PostMapping("/mention/page")
    @Operation(summary = "审核代办-评论@我的审批分页", description = "返回值：Pager<List<ApprovalTodoItemResponse>>")
    public Pager<List<ApprovalTodoItemResponse>> mentionPage(@Validated @RequestBody ApprovalTodoPageRequest request) {
        return approvalTodoService.getMentionPage(request, SessionUtils.getUserId());
    }

    @GetMapping("/pending/count")
    @Operation(summary = "审核代办-待我审批统计", description = "返回值：key 与 getFlowFormOptions 保持一致（标准表单为 clue/customer/opportunity/quotation/contract/order/invoice，自定义表单为 customFormId），value 为对应待审批数量")
    public Map<String, Integer> pendingCount() {
        return approvalTodoService.getPendingCount(SessionUtils.getUserId());
    }
}
