import type { CustomerSearchTypeEnum } from '../../enums/customerEnum';
import type { ProcessStatusEnum } from '../../enums/process';
import type { FormOptionMap, ModuleField, TableQueryParams } from '../common';
import type { CustomerListItem, SaveCustomerParams } from '@lib/shared/models/customer';

export interface SaveLeadParams extends SaveCustomerParams {
  contact?: string;
  phone?: string;
}

export interface UpdateLeadParams extends SaveLeadParams {
  id: string;
  approvalTaskId?: string;
}

export interface LeadTransitionCustomerParams extends SaveCustomerParams {
  clueId: string;
}

export interface LeadDetail {
  id: string;
  name: string;
  owner: string;
  ownerName: string;
  contact: string;
  phone: string;
  departmentId: string;
  departmentName: string;
  stage: string;
  lastStage: string;
  createUser: string;
  updateUser: string;
  createTime: number;
  updateTime: number;
  createUserName: string;
  updateUserName: string;
  moduleFields: ModuleField[];
  transitionType?: 'CUSTOMER' | 'OPPORTUNITY';
  approvalStatus?: ProcessStatusEnum;
  approved?: boolean;
  firstApproved?: boolean;
  submitterId?: string;
}

export interface LeadListItem extends LeadDetail {
  inSharedPool: boolean;
  latestFollowUpTime: number;
  collectionTime: number;
  reservedDays: number;
  reasonName?: string;
  hasPermission?: boolean;
}

export interface LeadPoolTableParams extends TableQueryParams {
  searchType?: CustomerSearchTypeEnum;
  poolId?: string;
}

// 线索池线索列表项
export interface LeadPoolListItem extends LeadListItem {
  follower: string; // 最新跟进人
  followerName: string; // 最新跟进人名称
  followTime: number; // 最新跟进日期
  poolId: string;
  recyclePoolName: string; // 默认回收公海名称
  frozen: boolean;
  freezeReason: string;
  unfreezeTime: number | null;
}

export interface PickLeadParams {
  clueId: string;
  poolId: string;
}

// 批量领取线索的请求参数
export interface BatchPickLeadParams {
  batchIds: (string | number)[];
  poolId: string;
}

// 分配线索的请求参数
export interface AssignLeadParams {
  clueId: string;
  assignUserId: string;
}

// 批量分配线索的请求参数
export interface BatchAssignLeadParams {
  batchIds: (string | number)[];
  assignUserId: string;
}

export interface FreezeLeadParams {
  id: string;
  freezeDays: number;
  reason: string;
}

export interface UnfreezeLeadParams {
  id: string;
  reason: string;
}

export interface ConvertLeadParams {
  clueId: string;
  oppCreated: boolean;
  oppName: string;
}

export interface LeadTransitionCustomerRecordRes {
  hasPermission: boolean;
  list: CustomerListItem[];
  optionMap: FormOptionMap;
}
