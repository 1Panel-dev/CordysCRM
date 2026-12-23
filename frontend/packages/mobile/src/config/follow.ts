import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import type { CommonList } from '@lib/shared/models/common';
import type { FollowDetailItem, StatusTagKey } from '@lib/shared/models/customer';

import {
  deleteCustomerFollowPlan,
  deleteCustomerFollowRecord,
  deleteFollowPlan,
  deleteFollowRecord,
  deleteLeadFollowPlan,
  deleteLeadFollowRecord,
  deleteOptFollowPlan,
  deleteOptFollowRecord,
  getCustomerFollowPlanList,
  getCustomerFollowRecordList,
  getCustomerOpenSeaFollowRecordList,
  getFollowPLanPage,
  getFollowRecordPage,
  getLeadFollowPlanList,
  getLeadFollowRecordList,
  getLeadPoolFollowRecordList,
  getOptFollowPlanList,
  getOptFollowRecordList,
  updateCustomerFollowPlanStatus,
  updateFollowPlanStatus,
  updateLeadFollowPlanStatus,
  updateOptFollowPlanStatus,
} from '@/api/modules';

export type StatusTag = {
  label: string;
  value: CustomerFollowPlanStatusEnum;
  icon: string;
  color: string;
  iconColor?: string;
  bgColor?: string;
};

export const statusMap: Record<StatusTagKey, StatusTag> = {
  [CustomerFollowPlanStatusEnum.PREPARED]: {
    label: 'common.notStarted',
    value: CustomerFollowPlanStatusEnum.PREPARED,
    icon: 'iconicon_block_filled',
    color: 'var(--text-n1)',
    iconColor: 'var(--text-n4)',
    bgColor: 'var(--text-n6)',
  },
  [CustomerFollowPlanStatusEnum.UNDERWAY]: {
    label: 'common.inProgress',
    value: CustomerFollowPlanStatusEnum.UNDERWAY,
    icon: 'iconicon_testing',
    color: 'var(--info-blue)',
  },
  [CustomerFollowPlanStatusEnum.COMPLETED]: {
    label: 'common.completed',
    value: CustomerFollowPlanStatusEnum.COMPLETED,
    icon: 'iconicon_succeed_filled',
    color: 'var(--success-green)',
  },
  [CustomerFollowPlanStatusEnum.CANCELLED]: {
    label: 'common.canceled',
    value: CustomerFollowPlanStatusEnum.CANCELLED,
    icon: 'iconicon_block_filled',
    color: 'var(--text-n6)',
    bgColor: 'var(--text-n4)',
  },
};

export type RecordEnumType =
  | FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER
  | FormDesignKeyEnum.FOLLOW_RECORD_LEAD
  | FormDesignKeyEnum.LEAD_POOL
  | FormDesignKeyEnum.CUSTOMER_OPEN_SEA
  | FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS
  | FormDesignKeyEnum.FOLLOW_RECORD;

export const followRecordApiMap: {
  list: Record<RecordEnumType, (params: any) => Promise<CommonList<FollowDetailItem>>>;
  delete: Partial<Record<RecordEnumType, (params: string) => Promise<any>>>;
} = {
  list: {
    [FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER]: getCustomerFollowRecordList,
    [FormDesignKeyEnum.FOLLOW_RECORD_LEAD]: getLeadFollowRecordList,
    [FormDesignKeyEnum.LEAD_POOL]: getLeadPoolFollowRecordList,
    [FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS]: getOptFollowRecordList,
    [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: getCustomerOpenSeaFollowRecordList,
    [FormDesignKeyEnum.FOLLOW_RECORD]: getFollowRecordPage,
  },
  delete: {
    [FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER]: deleteCustomerFollowRecord,
    [FormDesignKeyEnum.FOLLOW_RECORD_LEAD]: deleteLeadFollowRecord,
    [FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS]: deleteOptFollowRecord,
    [FormDesignKeyEnum.FOLLOW_RECORD]: deleteFollowRecord,
  },
};

export type PlanEnumType =
  | FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER
  | FormDesignKeyEnum.FOLLOW_PLAN_LEAD
  | FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS
  | FormDesignKeyEnum.FOLLOW_PLAN;
export const followPlanApiMap = {
  list: {
    [FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER]: getCustomerFollowPlanList,
    [FormDesignKeyEnum.FOLLOW_PLAN_LEAD]: getLeadFollowPlanList,
    [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS]: getOptFollowPlanList,
    [FormDesignKeyEnum.FOLLOW_PLAN]: getFollowPLanPage,
  },
  delete: {
    [FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER]: deleteCustomerFollowPlan,
    [FormDesignKeyEnum.FOLLOW_PLAN_LEAD]: deleteLeadFollowPlan,
    [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS]: deleteOptFollowPlan,
    [FormDesignKeyEnum.FOLLOW_PLAN]: deleteFollowPlan,
  },
  changeStatus: {
    [FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER]: updateCustomerFollowPlanStatus,
    [FormDesignKeyEnum.FOLLOW_PLAN_LEAD]: updateLeadFollowPlanStatus,
    [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS]: updateOptFollowPlanStatus,
    [FormDesignKeyEnum.FOLLOW_PLAN]: updateFollowPlanStatus,
  },
};
