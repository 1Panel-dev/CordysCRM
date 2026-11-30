package cn.cordys.crm.system.service;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.approval.service.ApprovalFlowLogService;
import cn.cordys.crm.clue.service.ClueLogService;
import cn.cordys.crm.contract.service.ContractLogService;
import cn.cordys.crm.customer.service.ContractInvoiceLogService;
import cn.cordys.crm.customer.service.ContractPaymentPlanLogService;
import cn.cordys.crm.customer.service.ContractPaymentRecordLogService;
import cn.cordys.crm.customer.service.CustomerContactLogService;
import cn.cordys.crm.customer.service.CustomerLogService;
import cn.cordys.crm.customer.service.RoleLogService;
import cn.cordys.crm.follow.service.FollowUpPlanLogService;
import cn.cordys.crm.follow.service.FollowUpRecordLogService;
import cn.cordys.crm.form.service.CustomFormDataLogService;
import cn.cordys.crm.form.service.CustomFormLogService;
import cn.cordys.crm.opportunity.service.OpportunityLogService;
import cn.cordys.crm.opportunity.service.OpportunityQuotationalLogService;
import cn.cordys.crm.order.service.OrderLogService;
import cn.cordys.crm.product.service.PriceLogService;
import cn.cordys.crm.product.service.ProductLogService;

import java.util.HashMap;

public class ModuleLogServiceFactory {

    private static final HashMap<String, BaseModuleLogService> logServiceMap = new HashMap<>();

    static {
        logServiceMap.put(LogModule.CUSTOMER_INDEX, CommonBeanFactory.getBean(CustomerLogService.class));
        logServiceMap.put(LogModule.CUSTOMER_POOL, CommonBeanFactory.getBean(CustomerLogService.class));
        logServiceMap.put(LogModule.CUSTOMER_CONTACT, CommonBeanFactory.getBean(CustomerContactLogService.class));
        logServiceMap.put(LogModule.OPPORTUNITY_INDEX, CommonBeanFactory.getBean(OpportunityLogService.class));
        logServiceMap.put(LogModule.OPPORTUNITY_QUOTATION,
                CommonBeanFactory.getBean(OpportunityQuotationalLogService.class));
        logServiceMap.put(LogModule.SYSTEM_ORGANIZATION, CommonBeanFactory.getBean(OrganizationLogService.class));
        logServiceMap.put(LogModule.PRODUCT_MANAGEMENT, CommonBeanFactory.getBean(ProductLogService.class));
        logServiceMap.put(LogModule.PRODUCT_PRICE_MANAGEMENT, CommonBeanFactory.getBean(PriceLogService.class));
        logServiceMap.put(LogModule.CONTRACT_INDEX, CommonBeanFactory.getBean(ContractLogService.class));
        logServiceMap.put(LogModule.CLUE_INDEX, CommonBeanFactory.getBean(ClueLogService.class));
        logServiceMap.put(LogModule.CLUE_POOL_INDEX, CommonBeanFactory.getBean(ClueLogService.class));
        logServiceMap.put(LogModule.FOLLOW_UP_RECORD, CommonBeanFactory.getBean(FollowUpRecordLogService.class));
        logServiceMap.put(LogModule.FOLLOW_UP_PLAN, CommonBeanFactory.getBean(FollowUpPlanLogService.class));
        logServiceMap.put(LogModule.SYSTEM_ROLE, CommonBeanFactory.getBean(RoleLogService.class));
        logServiceMap.put(LogModule.SYSTEM_MODULE, CommonBeanFactory.getBean(SystemModuleLogService.class));
        logServiceMap.put(LogModule.CONTRACT_PAYMENT, CommonBeanFactory.getBean(ContractPaymentPlanLogService.class));
        logServiceMap.put(LogModule.CONTRACT_PAYMENT_RECORD,
                CommonBeanFactory.getBean(ContractPaymentRecordLogService.class));
        logServiceMap.put(LogModule.CONTRACT_INVOICE, CommonBeanFactory.getBean(ContractInvoiceLogService.class));
        logServiceMap.put(LogModule.ORDER_INDEX, CommonBeanFactory.getBean(OrderLogService.class));
        logServiceMap.put(LogModule.APPROVAL_FLOW, CommonBeanFactory.getBean(ApprovalFlowLogService.class));
        logServiceMap.put(LogModule.CUSTOM_FORM, CommonBeanFactory.getBean(CustomFormLogService.class));
        logServiceMap.put(LogModule.CUSTOM_FORM_DATA, CommonBeanFactory.getBean(CustomFormDataLogService.class));
        logServiceMap.put(LogModule.SYSTEM_MESSAGE_MESSAGE, CommonBeanFactory.getBean(MessageTaskLogService.class));
        registerAgentLogService();
    }

    /**
     * Agent 模块位于可选的 xpack 包中，使用反射注册，避免 CRM 基础模块反向依赖 xpack。
     */
    private static void registerAgentLogService() {
        try {
            Class<?> serviceClass = Class.forName("cn.cordys.xpack.crm.agent.service.AgentLogService");
            Object service = CommonBeanFactory.getBean(serviceClass);
            if (service instanceof BaseModuleLogService agentLogService) {
                logServiceMap.put(LogModule.AGENT_MODEL_CONFIG, agentLogService);
                logServiceMap.put(LogModule.AGENT_TERM_CONFIG, agentLogService);
                logServiceMap.put(LogModule.AGENT_TASK_CONFIG, agentLogService);
            }
        } catch (ClassNotFoundException ignored) {
            // 未安装 xpack 时不影响 CRM 基础模块的日志功能。
        }
    }

    public static BaseModuleLogService getModuleLogService(String type) {
        return logServiceMap.get(type);
    }
}
