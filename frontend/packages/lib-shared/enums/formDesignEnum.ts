// 枚举值对应已保存的表单键和联动配置，保留线索的历史取值。
export enum FormDesignKeyEnum {
  LEAD = 'clue', // 线索
  LEAD_TRANSITION_CUSTOMER = 'clueTransitionCustomer', // 转为客户
  LEAD_POOL = 'cluePool', // 线索池
  FOLLOW_PLAN_LEAD = 'planClue', // 线索跟进计划
  FOLLOW_RECORD_LEAD = 'recordClue', // 线索跟进记录
  CUSTOMER = 'customer', // 客户
  CUSTOMER_OPEN_SEA = 'customerOpenSea', // 公海客户
  CONTACT = 'contact', // 联系人
  CUSTOMER_CONTACT = 'customerContact', // 客户下的联系人
  FOLLOW_RECORD_CUSTOMER = 'record', // 客户跟进记录
  FOLLOW_PLAN_CUSTOMER = 'plan', // 客户跟进计划
  BUSINESS = 'opportunity', // 商机
  FOLLOW_RECORD_BUSINESS = 'recordBusiness', // 商机跟进记录
  FOLLOW_PLAN_BUSINESS = 'planBusiness', // 商机跟进计划
  PRODUCT = 'product', // 产品
  BUSINESS_CONTACT = 'opportunityContact', // 商机联系人
  CUSTOMER_OPPORTUNITY = 'customerOpportunity', // 客户商机
  FOLLOW_PLAN = 'followPlan',
  FOLLOW_RECORD = 'followRecord',
  CONTRACT = 'contract', // 合同
  CONTRACT_SNAPSHOT = 'contractSnapshot', // 合同快照
  CONTRACT_PAYMENT = 'contractPaymentPlan', // 回款计划
  CONTRACT_CONTRACT_PAYMENT = 'contractContractPayment', // 合同下的回款计划
  CONTRACT_PAYMENT_RECORD = 'contractPaymentRecord', // 回款记录
  INVOICE = 'invoice', // 发票
  INVOICE_SNAPSHOT = 'invoiceSnapshot', // 发票快照
  CONTRACT_INVOICE = 'contractInvoice', // 合同下的发票
  PRICE = 'price', // 价格表
  OPPORTUNITY_QUOTATION = 'quotation', // 商机报价单
  OPPORTUNITY_QUOTATION_SNAPSHOT = 'quotationSnapshot', // 商机快照报价单
  BUSINESS_TITLE = 'businessTitle', // 工商抬头(数据源，无表单配置入口)
  ORDER = 'order', // 订单
  ORDER_SNAPSHOT = 'orderSnapshot', // 订单快照
  CONTRACT_ORDER = 'contractOrder', // 合同下的订单
  CUSTOMER_ORDER = 'customerOrder', // 客户下的订单
  CUSTOM_FORM = 'customForm', // 自定义表单
  // 全局搜索
  SEARCH_ADVANCED_LEAD = 'searchAdvancedClue', // 线索
  SEARCH_ADVANCED_CUSTOMER = 'searchAdvancedCustomer', // 客户
  SEARCH_ADVANCED_CONTACT = 'searchAdvancedContact', // 联系人
  SEARCH_ADVANCED_PUBLIC = 'searchAdvancedPublic', // 公海
  SEARCH_ADVANCED_LEAD_POOL = 'searchAdvancedCluePool', // 线索池
  SEARCH_ADVANCED_OPPORTUNITY = 'searchAdvancedOpportunity', // 商机
}

export enum FieldTypeEnum {
  TIME_RANGE_PICKER = 'TIME_RANGE_PICKER',
  INPUT = 'INPUT',
  TEXTAREA = 'TEXTAREA',
  INPUT_NUMBER = 'INPUT_NUMBER',
  DATE_TIME = 'DATE_TIME',
  RADIO = 'RADIO',
  CHECKBOX = 'CHECKBOX',
  SELECT = 'SELECT',
  SELECT_MULTIPLE = 'SELECT_MULTIPLE',
  USER_TAG_SELECTOR = 'USER_TAG_SELECTOR',
  MEMBER = 'MEMBER',
  MEMBER_MULTIPLE = 'MEMBER_MULTIPLE',
  DEPARTMENT = 'DEPARTMENT',
  DEPARTMENT_MULTIPLE = 'DEPARTMENT_MULTIPLE',
  DIVIDER = 'DIVIDER',
  INPUT_MULTIPLE = 'INPUT_MULTIPLE',
  TREE_SELECT = 'TREE_SELECT',
  USER_SELECT = 'USER_SELECT',
  // 高级字段
  RICH_TEXT = 'RICH_TEXT',
  PICTURE = 'PICTURE',
  LOCATION = 'LOCATION',
  PHONE = 'PHONE',
  DATA_SOURCE = 'DATA_SOURCE',
  DATA_SOURCE_MULTIPLE = 'DATA_SOURCE_MULTIPLE',
  SERIAL_NUMBER = 'SERIAL_NUMBER', // 流水号
  LINK = 'LINK', // 链接
  ATTACHMENT = 'ATTACHMENT',
  INDUSTRY = 'INDUSTRY',
  FORMULA = 'FORMULA', // 计算公式
  SUB_PRODUCT = 'SUB_PRODUCT',
  SUB_PRICE = 'SUB_PRICE',
  INPUT_NUMBER_WITH_UNIT = 'INPUT_NUMBER_WITH_UNIT', // 数值带单位组件，用于到到期提醒等场景X年、月、天、小时
  STATISTIC = 'STATISTIC',
}

export enum FieldRuleEnum {
  REQUIRED = 'required',
  UNIQUE = 'unique',
  NUMBER_RANGE = 'numberRange',
}

export enum FieldDataSourceTypeEnum {
  CUSTOMER = 'CUSTOMER', // 客户
  CONTACT = 'CONTACT', // 联系人
  BUSINESS = 'OPPORTUNITY', // 商机
  PRODUCT = 'PRODUCT', // 产品
  LEAD = 'CLUE', // 线索
  CUSTOMER_OPTIONS = 'CUSTOMER_OPTIONS', // 客户选项
  USER_OPTIONS = 'USER_OPTIONS', // 成员选项
  PRICE = 'PRICE', // 价格表
  CONTRACT = 'CONTRACT',
  QUOTATION = 'QUOTATION', // 报价单
  CONTRACT_PAYMENT = 'PAYMENT_PLAN',
  CONTRACT_PAYMENT_RECORD = 'CONTRACT_PAYMENT_RECORD', // 回款记录
  BUSINESS_TITLE = 'BUSINESS_TITLE', // 工商抬头
  ORDER = 'ORDER', // 订单
  INVOICE = 'INVOICE', // 发票
}

export enum FormLinkScenarioEnum {
  LEAD_TO_CUSTOMER = 'CLUE_TO_CUSTOMER', // 线索转客户
  LEAD_TO_OPPORTUNITY = 'CLUE_TO_OPPORTUNITY', // 线索转商机
  CUSTOMER_TO_OPPORTUNITY = 'CUSTOMER_TO_OPPORTUNITY', // 客户转商机
  LEAD_TO_RECORD = 'CLUE_TO_RECORD', // 线索转跟进记录
  CUSTOMER_TO_RECORD = 'CUSTOMER_TO_RECORD', // 客户转跟进记录
  OPPORTUNITY_TO_RECORD = 'OPPORTUNITY_TO_RECORD', // 商机转跟进记录
  PLAN_TO_RECORD = 'PLAN_TO_RECORD', // 跟进计划转跟进记录
  CONTRACT_TO_INVOICE = 'CONTRACT_TO_INVOICE', // 合同开票
  LEAD_TO_CONTACT = 'CLUE_TO_CONTACT', // 线索转联系人
  CONTRACT_TO_ORDER = 'CONTRACT_TO_ORDER', // 合同创建订单
}
