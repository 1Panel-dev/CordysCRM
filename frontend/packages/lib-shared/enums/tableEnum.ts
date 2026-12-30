export enum TableKeyEnum {
  ROLE_MEMBER = 'roleMember',
  AUTH = 'auth',
  SYSTEM_ORG_TABLE = 'systemOrgTable',
  SYSTEM_MODEL_SETTINGS = 'systemModelSettings',
  SYSTEM_AGENT_FEEDBACK = 'systemAgentFeedback',
  SYSTEM_GLOBAL_TASK = 'systemGlobalTask',
  SYSTEM_GLOBAL_TASK_EXECUTION_RECORD = 'systemGlobalTaskExecutionRecord',
  SYSTEM_TERM = 'systemTerm',
  SYSTEM_TERM_DISCOVERY = 'systemTermDiscovery',
  SYSTEM_MESSAGE_TABLE = 'systemMessageTable',
  SYSTEM_ANNOUNCEMENT_TABLE = 'systemAnnouncementTable',
  MODULE_OPPORTUNITY_RULE_TABLE = 'moduleOpportunityRuleTable',
  MODULE_LEAD_POOL = 'moduleCluePool',
  MODULE_OPEN_SEA = 'moduleOpenSea',
  OPPORTUNITY_HEAD_LIST = 'opportunityHeadList',
  CUSTOMER = 'customer',
  CUSTOMER_CONTRACT = 'customerContract',
  BUSINESS_CONTRACT = 'businessContract',
  CUSTOMER_FOLLOW_RECORD = 'customerFollowRecord',
  CUSTOMER_FOLLOW_PLAN = 'customerFollowPlan',
  CUSTOMER_COLLABORATOR = 'customerCollaborator',
  CUSTOMER_OPEN_SEA = 'customerOpenSea',
  LEAD = 'clue',
  LEAD_CONVERT_CUSTOMER = 'clueConvertCustomer',
  LEAD_POOL = 'cluePool',
  PRODUCT = 'product',
  BUSINESS = 'business',
  OPPORTUNITY_QUOTATION = 'opportunityQuotation',
  LOG = 'log',
  AI_EXECUTION_LOG = 'aiExecutionLog',
  LOGIN_LOG = 'loginLog',
  FOLLOW_PLAN = 'followPlan',
  FOLLOW_RECORD = 'followRecord',
  CONTRACT = 'contract',
  CONTRACT_PAYMENT = 'contractPayment',
  CONTRACT_PAYMENT_RECORD = 'contractPaymentRecord',
  PRICE = 'price',
  INVOICE = 'invoice',
  CONTRACT_INVOICE = 'contractInvoice',
  ORDER = 'order', // 订单
  CONTRACT_ORDER = 'contractOrder', // 合同下的订单
  // 内置详情标签按入口保存设置，同一入口的不同记录共用。
  CUSTOMER_DETAIL_CONTACT = 'customerDetailContact',
  CUSTOMER_DETAIL_OPPORTUNITY = 'customerDetailOpportunity',
  CUSTOMER_DETAIL_CONTRACT = 'customerDetailContract',
  CUSTOMER_DETAIL_PAYMENT_PLAN = 'customerDetailPaymentPlan',
  CUSTOMER_DETAIL_PAYMENT_RECORD = 'customerDetailPaymentRecord',
  CUSTOMER_DETAIL_INVOICE = 'customerDetailInvoice',
  CUSTOMER_DETAIL_ORDER = 'customerDetailOrder',
  OPPORTUNITY_DETAIL_QUOTATION = 'opportunityDetailQuotation',
  CONTRACT_DETAIL_PAYMENT_PLAN = 'contractDetailPaymentPlan',
  CONTRACT_DETAIL_PAYMENT_RECORD = 'contractDetailPaymentRecord',
  // 全局搜索
  SEARCH_ADVANCED_LEAD = 'searchAdvancedClue', // 线索
  SEARCH_ADVANCED_CUSTOMER = 'searchAdvancedCustomer', // 客户
  SEARCH_ADVANCED_CONTACT = 'searchAdvancedContact', // 联系人
  SEARCH_ADVANCED_PUBLIC = 'searchAdvancedPublic', // 公海
  SEARCH_ADVANCED_LEAD_POOL = 'searchAdvancedCluePool', // 线索池
  SEARCH_ADVANCED_OPPORTUNITY = 'searchAdvancedOpportunity', // 商机
  CONTRACT_BUSINESS_NAME = 'contractBusinessName', // 工商抬头
  // 审批流
  PROCESS = 'process',
  // 自定义表单表格
  CUSTOM_FORM = 'customForm',
  CUSTOM_FORM_USER = 'customFormUser',
}

// 具有特殊功能的列
export enum SpecialColumnEnum {
  // 选择框
  SELECTION = 'selection',
  // 操作列
  OPERATION = 'operation',
  // 拖拽列
  DRAG = 'drag',
  // 序号列
  ORDER = 'crmTableOrder',
}
