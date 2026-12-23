// 线索
export const GetLeadFormConfigUrl = '/lead/module/form'; // 获取线索表单配置
export const UpdateLeadUrl = '/lead/update'; // 更新线索
export const UpdateLeadStatusUrl = '/lead/status/update'; // 更新线索状态
export const GetLeadListUrl = '/lead/page'; // 分页查询线索
export const GetLeadStatisticUrl = '/lead/statistic'; // 线索列表统计
export const GetLeadTransitionCustomerListUrl = '/lead/transition/account/page'; // 线索转为客户列表
export const AddLeadUrl = '/lead/add'; // 添加线索
export const GetLeadUrl = '/lead/get'; // 获取线索详情
export const DeleteLeadUrl = '/lead/delete'; // 删除线索
export const BatchTransferLeadUrl = '/lead/batch/transfer'; // 批量转移线索
export const BatchToPoolLeadUrl = '/lead/batch/to-pool'; // 批量移入线索池
export const BatchDeleteLeadUrl = '/lead/batch/delete'; // 批量删除线索
export const ExportLeadAllUrl = '/lead/export'; // 导出全部线索
export const ExportLeadSelectedUrl = '/lead/export-select'; // 导出选中线索
export const ReTransitionCustomerUrl = '/lead/re-transition/account'; // 合并线索转为客户
export const MoveToPoolLeadUrl = '/lead/to-pool'; // 移入线索池
export const TransformLeadUrl = '/lead/transform'; // 转换线索
export const GetAdvancedSearchLeadListUrl = '/advanced/search/lead'; // 全局搜索线索分页查询线索
export const GetAdvancedSearchLeadDetailUrl = '/advanced/search/lead/detail'; // 全局搜索线索详情
export const GetGlobalSearchLeadListUrl = '/global/search/lead';
export const GetGlobalLeadPoolListUrl = '/global/search/clue_pool';
export const BatchUpdateLeadUrl = '/lead/batch/update'; // 批量更新线索
export const GenerateLeadChartUrl = '/lead/chart'; // 生成线索图表
export const GetLeadTransitionCustomerRecordListUrl = '/lead/transition/account/list'; // 查询线索转换客户记录

// 跟进记录
export const GetLeadFollowRecordListUrl = '/lead/follow/record/page'; // 获取跟进记录列表

// 跟进计划
export const GetLeadFollowPlanListUrl = '/lead/follow/plan/page'; // 获取跟进计划列表

export const GetLeadHeaderListUrl = '/lead/owner/history/list'; // 线索负责人记录列表

// 线索池客户
export const PickLeadUrl = '/pool/lead/pick'; // 领取线索
export const GetLeadPoolListUrl = '/pool/lead/page'; // 分页查询线索池线索
export const GetPoolLeadStatisticUrl = '/pool/lead/statistic'; // 线索池列表统计
export const BatchPickLeadUrl = '/pool/lead/batch-pick'; // 批量领取线索
export const BatchDeleteLeadPoolUrl = '/pool/lead/batch-delete'; // 批量删除线索池线索
export const BatchAssignLeadUrl = '/pool/lead/batch-assign'; // 批量分配线索
export const AssignLeadUrl = '/pool/lead/assign'; // 分配线索
export const GetPoolOptionsUrl = '/pool/lead/options'; // 获取当前用户线索池选项
export const DeleteLeadPoolUrl = '/pool/lead/delete'; // 删除线索池线索
export const GetPoolLeadUrl = '/pool/lead/get'; // 获取线索池详情
export const LeadTransitionCustomerUrl = '/lead/transition/account'; // 转为客户
export const GetAdvancedLeadPoolListUrl = '/advanced/search/lead-pool'; // 全局搜索分页查询线索池线索
export const ExportLeadPoolAllUrl = '/pool/lead/export-all'; // 导出全部线索池线索
export const ExportLeadPoolSelectedUrl = '/pool/lead/export-select'; // 导出选中线索池线索
export const BatchUpdateLeadPoolUrl = '/pool/lead/batch-update'; // 批量更新线索池线索
export const GenerateLeadPoolChartUrl = '/pool/lead/chart'; // 生成线索池图表
export const FreezeLeadUrl = '/pool/lead/freeze'; // 冻结线索池线索
export const UnfreezeLeadUrl = '/pool/lead/unfreeze'; // 解冻线索池线索

// 线索池跟进记录
export const GetLeadPoolFollowRecordListUrl = '/lead/follow/record/pool/page'; // 获取跟进记录列表

export const GetLeadTabUrl = '/lead/tab'; // 线索tab显隐

// 视图
export const GetLeadViewDetailUrl = '/lead/view/detail';
export const GetLeadViewListUrl = '/lead/view/list';
export const AddLeadViewUrl = '/lead/view/add';
export const UpdateLeadViewUrl = '/lead/view/update';
export const DeleteLeadViewUrl = '/lead/view/delete';
export const FixedLeadViewUrl = '/lead/view/fixed';
export const EnableLeadViewUrl = '/lead/view/enable';
export const DragLeadViewUrl = '/lead/view/edit/pos';

// 导入
export const PreCheckImportUrl = '/lead/import/pre-check';
export const DownloadTemplateUrl = '/lead/template/download';
export const ImportLeadUrl = '/lead/import';
export const PreCheckPoolLeadImportUrl = '/pool/lead/import/pre-check';
export const DownloadPoolLeadTemplateUrl = '/pool/lead/template/download';
export const ImportPoolLeadUrl = '/pool/lead/import';

// 线索池视图
export const GetPoolLeadViewDetailUrl = 'pool/lead/view/detail';
export const GetPoolLeadViewListUrl = 'pool/lead/view/list';
export const AddPoolLeadViewUrl = 'pool/lead/view/add';
export const UpdatePoolLeadViewUrl = 'pool/lead/view/update';
export const DeletePoolLeadViewUrl = 'pool/lead/view/delete';
export const FixedPoolLeadViewUrl = 'pool/lead/view/fixed';
export const EnablePoolLeadViewUrl = 'pool/lead/view/enable';
export const DragPoolLeadViewUrl = 'pool/lead/view/edit/pos';

export {
  AddFollowPlanUrl as AddLeadFollowPlanUrl,
  AddFollowRecordUrl as AddLeadFollowRecordUrl,
  DeleteFollowPlanUrl as DeleteLeadFollowPlanUrl,
  DeleteFollowRecordUrl as DeleteLeadFollowRecordUrl,
  GetFollowPlanUrl as GetLeadFollowPlanUrl,
  GetFollowRecordUrl as GetLeadFollowRecordUrl,
  UpdateFollowPlanStatusUrl as UpdateLeadFollowPlanStatusUrl,
  UpdateFollowPlanUrl as UpdateLeadFollowPlanUrl,
  UpdateFollowRecordUrl as UpdateLeadFollowRecordUrl,
} from '../follow';
