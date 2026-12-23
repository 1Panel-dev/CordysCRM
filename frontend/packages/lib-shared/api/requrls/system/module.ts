// 模块首页
export const getModuleNavConfigListUrl = '/module/list'; // 模块-首页-获取模块设置列表
export const moduleNavListSortUrl = '/module/sort'; // 模块-首页-模块排序
export const toggleModuleNavStatusUrl = '/module/switch'; // 模块-首页-单个模块开启或关闭
export const ModuleUserDeptTreeUrl = '/module/user/dept/tree'; // 模块-获取部门用户树
export const ModuleRoleTreeUrl = '/module/role/tree'; // 模块-获取角色树
export const GetAdvancedSwitchUrl = '/module/advanced-search/settings'; // 高级筛选开关
export const SetDisplayAdvancedUrl = '/module/advanced-search/switch'; // 设置高级筛选开关

// 模块--商机
export const getOpportunityListUrl = '/opportunity-rule/page'; // 模块-商机-商机规则列表
export const addOpportunityRuleUrl = '/opportunity-rule/add'; // 模块-商机-添加商机规则
export const updateOpportunityRuleUrl = '/opportunity-rule/update'; // 模块-商机-更新商机规则
export const switchOpportunityStatusUrl = '/opportunity-rule/switch'; // 模块-商机-更新商机规则状态
export const deleteOpportunityUrl = '/opportunity-rule/delete'; // 模块-商机-删除商机规则

// 模块-线索池
export const GetLeadPoolPageUrl = '/lead-pool/page'; // 分页获取线索池
export const AddLeadPoolUrl = '/lead-pool/add'; // 新增线索池
export const UpdateLeadPoolUrl = '/lead-pool/update'; // 编辑线索池
export const QuickUpdateLeadPoolUrl = '/lead-pool/quick-update'; // 快捷编辑线索池
export const SwitchLeadPoolStatusUrl = '/lead-pool/switch'; // 启用/禁用线索池
export const DeleteLeadPoolUrl = '/lead-pool/delete'; // 删除线索池
export const NoPickLeadPoolUrl = '/lead-pool/no-pick'; // 未领取线索

// 模块-线索库容
export const GetLeadCapacityPageUrl = '/lead-capacity/get'; // 获取线索库容规则
export const AddLeadCapacityUrl = '/lead-capacity/add'; // 添加线索库容规则
export const UpdateLeadCapacityUrl = '/lead-capacity/update'; // 更新线索库容规则
export const DeleteLeadCapacityUrl = '/lead-capacity/delete'; // 删除线索库容规则

// 模块-客户库容
export const GetCustomerCapacityPageUrl = '/account-capacity/get'; // 获取客户库容
export const AddCustomerCapacityUrl = '/account-capacity/add'; // 添加客户库容规则
export const UpdateCustomerCapacityUrl = '/account-capacity/update'; // 更新客户库容规则
export const DeleteCustomerCapacityUrl = '/account-capacity/delete'; // 删除客户库容规则

// 模块-公海池
export const GetCustomerPoolPageUrl = '/account-pool/page'; // 分页获取公海池
export const AddCustomerPoolUrl = '/account-pool/add'; // 新增公海池
export const UpdateCustomerPoolUrl = '/account-pool/update'; // 编辑公海池
export const QuickUpdateCustomerPoolUrl = '/account-pool/quick-update'; // 快捷编辑公海池
export const SwitchCustomerPoolStatusUrl = '/account-pool/switch'; // 启用/禁用公海池
export const DeleteCustomerPoolUrl = '/account-pool/delete'; // 删除公海池
export const NoPickCustomerPoolUrl = '/account-pool/no-pick'; // 未领取线索

// 模块-表单设计
export const GetFormDesignConfigUrl = '/module/form/config'; // 获取表单设计配置
export const SaveFormDesignConfigUrl = '/module/form/save'; // 保存表单设计配置
export const GetFormDetailTabOptionsUrl = '/module/form/related'; // 获取详情标签关联表单候选项
export const GetFormDetailTabPageUrl = '/module/form/detail-tab'; // 获取详情关联标签分页数据
export const GetFieldDeptUerTreeUrl = '/field/user/dept/tree'; // 获取部门成员树
export const GetFieldDeptTreeUrl = '/field/dept/tree'; // 获取部门树
export const GetFieldProductListUrl = '/field/source/product'; // 获取产品列表
export const GetFieldOpportunityListUrl = '/field/source/opportunity'; // 获取商机列表
export const GetFieldCustomerListUrl = '/field/source/account'; // 获取客户列表
export const GetFieldContactListUrl = '/field/source/contact'; // 获取联系人列表
export const GetFieldLeadListUrl = '/field/source/lead'; // 获取线索列表
export const GetFieldContractListUrl = '/field/source/contract'; // 获取合同列表
export const GetFieldInvoiceListUrl = '/field/source/invoice'; // 获取发票列表
export const GetFieldContractPaymentPlanListUrl = '/field/source/contract/payment-plan'; // 获取回款计划列表
export const GetFieldContractPaymentRecordListUrl = '/field/source/contract/payment-record'; // 获取回款记录列表
export const GetFieldCustomFormListUrl = '/field/source/custom-form-data'; // 自定义表单数据源列表

export const CheckRepeatUrl = '/field/check/repeat'; // 查重
export const GetFieldPriceListUrl = '/field/source/price'; // 获取价格列表
export const GetFieldQuotationListUrl = '/field/source/quotation'; // 获取报价单列表
export const GetFieldOrderListUrl = '/field/source/order'; // 获取订单列表
export const GetFieldDisplayListUrl = '/field/display';
export const GetFieldBusinessTitleListUrl = '/field/source/business-title';
export const GetFieldRefDetailListUrl = '/field/source/ref-detail'; // 批量获取数据源字段详情
export const GetFieldConfigUrl = '/field/source/config'; // 获取数据源表单配置

export const UploadRichTextImageUrl = '/rich-text/image/upload';
export const PreviewRichTextImageUrl = '/rich-text/image/preview';
export const UploadTempFileUrl = '/pic/upload/temp'; // 上传临时图片
export const PreviewPictureUrl = '/pic/preview'; // 预览图片
export const DownloadPictureUrl = '/pic/download'; // 下载图片
export const UploadTempAttachmentUrl = '/attachment/upload/temp'; // 上传临时附件
export const PreviewAttachmentUrl = '/attachment/preview'; // 预览附件
export const DownloadAttachmentUrl = '/attachment/download'; // 下载附件
export const DeleteAttachmentUrl = '/attachment/delete'; // 删除附件

// 模块配置-字典管理-原因配置
export const GetReasonUrl = '/dict/get'; // 获取原因
export const AddReasonUrl = '/dict/add'; // 添加原因
export const UpdateReasonUrl = '/dict/update'; // 更新原因
export const DeleteReasonUrl = '/dict/delete'; // 删除原因
export const GetReasonConfigUrl = '/dict/config'; // 获取原因配置
export const UpdateReasonEnableUrl = '/dict/switch'; // 更新原因开关
export const SortReasonUrl = '/dict/sort'; // 原因排序

export const SearchConfigUrl = '/search/config/save'; // 搜索设置添加配置
export const GetSearchConfigUrl = '/search/config/get'; // 获取搜索字段配置
export const ResetSearchConfigUrl = '/search/config/reset'; // 重置搜索字段配置

// 搜索模糊设置
export const ModuleMaskSearchConfigUrl = '/mask/config/save'; // 搜索设置脱敏设置
export const GetModuleMaskSearchConfigUrl = '/mask/config/get'; // 获取搜索脱敏设置

// 系统导航栏
export const GetModuleTopNavListUrl = '/navigation/list'; // 获取顶导配置
export const SetModuleTopNavSortUrl = '/navigation/sort'; // 顶导排序
