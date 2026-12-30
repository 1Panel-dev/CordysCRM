import { FieldDataSourceTypeEnum as Source, FormDesignKeyEnum as Form } from '@lib/shared/enums/formDesignEnum';
import { getDataSourceFormKey } from '@lib/shared/method/formCreate';

import type { DataSourceItem } from '@/components/business/crm-data-source-link/values';
import { formKeyMap } from '@/components/business/crm-data-source-select/config';

import { detailKey } from '@/hooks/useDataSourceDetail';
import { systemDetailTabTableConfigMap } from '@/hooks/useFormDetailTabTable';
import { hasAnyPermission } from '@/utils/permission';

import type { Component } from 'vue';

// 默认用 visible 控制显隐、sourceId 传入记录 ID。只有参数约定不同的抽屉才需要指定 model 或 param。
export interface DrawerConfig {
  load: () => Promise<{ default: Component }>;
  model?: 'show' | 'visible'; // 使用 v-model:show 还是 v-model:visible
  param?: 'detail' | 'id' | 'sourceId'; // 使用 sourceId、id 还是 detail 传参
  events: string[]; // 	哪些事件发生后需要刷新来源数据
  edit?: boolean; // 	是否需要父组件负责打开编辑抽屉
}

const drawers: Partial<Record<Form, DrawerConfig>> = {
  [Form.CUSTOMER]: {
    load: () => import('@/views/customer/components/customerOverviewDrawer.vue'),
    model: 'show',
    events: ['saved', 'refresh', 'deleted', 'transfer', 'deleteApproved', 'approvalSuccess'],
  },
  [Form.CUSTOMER_OPEN_SEA]: {
    load: () => import('@/views/customer/components/openSeaOverviewDrawer.vue'),
    model: 'show',
    events: ['change', 'delete', 'approvalSuccess'],
  },
  [Form.LEAD]: {
    load: () => import('@/views/leadManagement/lead/components/leadOverviewDrawer.vue'),
    param: 'detail',
    model: 'show',
    events: ['saved', 'refresh', 'remove', 'approvalSuccess'],
  },
  [Form.LEAD_POOL]: {
    load: () => import('@/views/leadManagement/leadPool/components/leadPoolOverviewDrawer.vue'),
    param: 'detail',
    model: 'show',
    events: ['refresh', 'remove', 'approvalSuccess'],
  },
  [Form.CONTACT]: {
    load: () => import('@/views/customer/components/contactDetailDrawer.vue'),
    edit: true,
    events: [],
  },
  [Form.BUSINESS]: {
    load: () => import('@/views/opportunity/components/optOverviewDrawer.vue'),
    param: 'detail',
    model: 'show',
    events: ['refresh', 'remove', 'approvalSuccess'],
  },
  [Form.PRODUCT]: {
    load: () => import('@/views/product/components/detail.vue'),
    edit: true,
    events: [],
  },
  [Form.PRICE]: {
    load: () => import('@/views/product/components/priceDetailDrawer.vue'),
    param: 'id',
    model: 'show',
    edit: true,
    events: [],
  },
  [Form.OPPORTUNITY_QUOTATION]: {
    load: () => import('@/views/opportunity/components/quotation/detail.vue'),
    events: ['refresh', 'remove', 'approvalSuccess'],
  },
  [Form.CONTRACT]: {
    load: () => import('@/views/contract/contract/components/detail.vue'),
    events: ['refresh', 'delete', 'approvalSuccess'],
  },
  [Form.CONTRACT_PAYMENT]: {
    load: () => import('@/views/contract/contractPaymentPlan/components/detail.vue'),
    events: ['refresh', 'delete'],
  },
  [Form.CONTRACT_PAYMENT_RECORD]: {
    load: () => import('@/views/contract/contractPaymentRecord/components/detail.vue'),
    events: ['refresh', 'delete'],
  },
  [Form.INVOICE]: {
    load: () => import('@/views/contract/invoice/components/detail.vue'),
    events: ['refresh', 'delete', 'approvalSuccess'],
  },
  [Form.ORDER]: {
    load: () => import('@/views/order/order/components/detail.vue'),
    events: ['refresh', 'delete', 'approvalSuccess'],
  },
  [Form.BUSINESS_TITLE]: {
    load: () => import('@/views/contract/businessTitle/components/detail.vue'),
    events: ['load'],
  },
  [Form.CUSTOM_FORM]: {
    load: () => import('@/views/customForm/components/detail.vue'),
    edit: true,
    events: ['refresh', 'delete', 'approvalSuccess'],
  },
};

const extraPermissions: Partial<Record<Form, string[]>> = {
  [Form.LEAD_POOL]: ['CLUE_MANAGEMENT_POOL:READ'],
  [Form.CUSTOMER_OPEN_SEA]: ['CUSTOMER_MANAGEMENT_POOL:READ'],
  [Form.BUSINESS_TITLE]: ['CONTRACT_BUSINESS_TITLE:READ'],
  [Form.CUSTOM_FORM]: ['CUSTOM_FORM:READ'],
};

export default function getSourceDrawer(item: DataSourceItem) {
  if (!item.type || !item.id || !item.name || item.name === '-') return undefined;
  let form = getDataSourceFormKey(item.type, formKeyMap);

  // 公海和线索池
  if (form === Form.CUSTOMER || form === Form.LEAD) {
    if (item.inSharedPool && !item.poolId) return undefined;
    if (item.poolId) form = item.type === Source.LEAD ? Form.LEAD_POOL : Form.CUSTOMER_OPEN_SEA;
  }
  if (!form) return undefined;
  const config = drawers[form];
  // 这里仅判断目标模块的查看权限，具体记录的访问权限由详情接口校验。
  const permissions = extraPermissions[form] ?? systemDetailTabTableConfigMap[form]?.permission;
  if (!config || !permissions || !hasAnyPermission(permissions)) return undefined;
  const key = detailKey(form === Form.CUSTOM_FORM ? item.type : form, item.id);
  return { form, config, key };
}
