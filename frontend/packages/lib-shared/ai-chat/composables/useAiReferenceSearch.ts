import { computed, onScopeDispose, type Ref, ref, watch } from 'vue';

import { CustomerSearchTypeEnum } from '../../enums/customerEnum';
import { FormDesignKeyEnum } from '../../enums/formDesignEnum';
import { ModuleConfigEnum } from '../../enums/moduleEnum';
import type { AiBusinessContext, AiEntityType, AiReference } from '../../models/ai';
import type { TableQueryParams } from '../../models/common';
import type { RequestOptions } from '../../types/axios';

const permissions: Record<AiEntityType, [ModuleConfigEnum, string]> = {
  customer: [ModuleConfigEnum.CUSTOMER_MANAGEMENT, 'CUSTOMER_MANAGEMENT:READ'],
  contact: [ModuleConfigEnum.CUSTOMER_MANAGEMENT, 'CUSTOMER_MANAGEMENT_CONTACT:READ'],
  opportunity: [ModuleConfigEnum.BUSINESS_MANAGEMENT, 'OPPORTUNITY_MANAGEMENT:READ'],
  contract: [ModuleConfigEnum.CONTRACT, 'CONTRACT:READ'],
  lead: [ModuleConfigEnum.LEAD_MANAGEMENT, 'CLUE_MANAGEMENT:READ'],
  followRecord: [ModuleConfigEnum.FOLLOW_MANAGEMENT, 'FOLLOW_RECORD:READ'],
  followPlan: [ModuleConfigEnum.FOLLOW_MANAGEMENT, 'FOLLOW_PLAN:READ'],
};

// AI 的线索类型已统一为 lead，审批和视图仍按已保存的表单键读取。
export function toCrmFormKey(type: AiEntityType) {
  return type === 'lead' ? FormDesignKeyEnum.LEAD : type;
}

export function canReference(
  type: AiEntityType,
  hasPermission: (permission: string) => boolean,
  modules: { moduleKey: string; enable: boolean }[]
) {
  if (!Object.prototype.hasOwnProperty.call(permissions, type)) return false;
  const [moduleKey, permission] = permissions[type];
  return hasPermission(permission) && modules.some((item) => item.moduleKey === moduleKey && item.enable);
}

type ReferenceRow = {
  id?: unknown;
  name?: unknown;
  opportunityName?: unknown;
  customerName?: unknown;
  clueName?: unknown;
  hasPermission?: boolean;
  createTime?: number;
};

export type FollowType = 'followRecord' | 'followPlan';
export type FollowConditions = TableQueryParams & { viewId: string };

export function isFollowUp(type: AiEntityType): type is FollowType {
  return type === 'followPlan' || type === 'followRecord';
}

export function toAiReference(type: AiEntityType, row: ReferenceRow): AiReference {
  const id = String(row.id);
  const name = isFollowUp(type) ? row.opportunityName || row.customerName || row.clueName : row.name;
  return { type, id, name: (typeof name === 'string' && name.trim() ? name.trim() : id).slice(0, 255) };
}

export const referenceLimit = 10;

export function referenceKey(item: AiReference) {
  return `${item.type}:${item.id}`;
}

export function referenceLabel(item: AiReference, group: AiReference[]) {
  const suffix = `#${item.id.slice(-6)}`;
  if (item.name === item.id) return suffix;
  // 同一对象的多条跟进共用资源名称，列表中可通过创建时间区分。
  if (isFollowUp(item.type)) return item.name;
  const duplicate = group.some((other) => other.type === item.type && other.name === item.name && other.id !== item.id);
  return duplicate ? `${item.name} · ${suffix}` : item.name;
}

// 选择跨页和跨模块保留，取消或遮罩关闭时不修改输入框里已有的引用。
export function useAiReferenceSelection(
  show: Ref<boolean>,
  references: Ref<AiReference[]>,
  canRead: (type: AiEntityType) => boolean
) {
  const draft = ref<AiReference[]>([]);
  const selected = computed(() => draft.value.filter((item) => canRead(item.type)));
  const full = computed(() => selected.value.length >= referenceLimit);
  const isSelected = (item: AiReference) =>
    selected.value.some((refItem) => referenceKey(refItem) === referenceKey(item));
  const changed = computed(
    () => references.value.length !== selected.value.length || references.value.some((item) => !isSelected(item))
  );

  watch(
    show,
    (visible) => {
      const existing = new Map(references.value.map((item) => [referenceKey(item), item]));
      draft.value = visible ? Array.from(existing.values()).filter((item) => canRead(item.type)) : [];
    },
    { immediate: true }
  );

  function toggle(item: AiReference) {
    if (isSelected(item)) {
      draft.value = selected.value.filter((entry) => referenceKey(entry) !== referenceKey(item));
    } else if (canRead(item.type) && !full.value) {
      draft.value = [...selected.value, item];
    }
  }

  function commit() {
    if (!changed.value) return;
    references.value = selected.value.slice();
    show.value = false;
  }

  return { selected, full, changed, isSelected, toggle, commit };
}

type ReferenceQuery<ViewId extends string = CustomerSearchTypeEnum> = (
  request: {
    current: number;
    pageSize: number;
    keyword: string;
    viewId: ViewId;
    sourceId: string;
  },
  options: RequestOptions
) => Promise<{ list: ReferenceRow[]; total: number }>;

export type ApprovalAccess = {
  approvalPermissionReady: Readonly<Ref<boolean>>;
  initApprovalPermission: (forceRefresh?: boolean) => Promise<void>;
  hasApprovalScopedPermission: (row: ReferenceRow, permissions: string[]) => boolean;
};

export function needsReferenceApproval(type: AiEntityType) {
  return ['customer', 'opportunity', 'contract', 'lead'].includes(type);
}

export function canReadReferenceRow(type: AiEntityType, row: ReferenceRow, approval: ApprovalAccess) {
  if (!row.id || row.hasPermission === false) return false;
  return (
    !needsReferenceApproval(type) ||
    (approval.approvalPermissionReady.value && approval.hasApprovalScopedPermission(row, [permissions[type][1]]))
  );
}

export function useAiReferenceSearch(
  show: Ref<boolean>,
  context: Readonly<Ref<AiBusinessContext | undefined>>,
  queries: Record<Exclude<AiEntityType, FollowType>, ReferenceQuery> & Record<FollowType, ReferenceQuery<string>>,
  canRead: (type: AiEntityType) => boolean,
  useApproval: (formType: Readonly<Ref<ReturnType<typeof toCrmFormKey>>>) => ApprovalAccess,
  getFollowConditions?: (type: FollowType) => Promise<FollowConditions>
) {
  const currentType = ref<AiEntityType>('customer');
  const options = computed(() => (Object.keys(permissions) as AiEntityType[]).filter(canRead));
  const formType = computed(() => toCrmFormKey(currentType.value));
  const approval = useApproval(formType);
  // 跟进记录和计划各自沿用列表筛选，弹窗中的临时搜索也按页签隔离。
  const terms = ref<Partial<Record<FollowType | 'common', string>>>({});
  const termKey = computed(() => (getFollowConditions && isFollowUp(currentType.value) ? currentType.value : 'common'));
  const keyword = computed({
    get: () => terms.value[termKey.value] ?? '',
    set(value: string) {
      terms.value[termKey.value] = value;
    },
  });
  const pageSize = 8;
  const page = ref(1);
  const total = ref(0);
  const items = ref<AiReference[]>([]);
  const createdAt = ref(new Map<string, string>());
  const failed = ref(false);
  const loading = ref(false);
  let sequence = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;

  // 请求和防抖回调都可能晚于用户切换模块、修改关键词或关闭弹窗。
  function clear() {
    sequence += 1;
    clearTimeout(timer);
    items.value = [];
    createdAt.value.clear();
    total.value = 0;
    failed.value = false;
    loading.value = false;
  }

  async function search(current = 1) {
    clear();
    const type = currentType.value;
    if (!show.value || !canRead(type)) return;
    const id = sequence;
    loading.value = true;
    page.value = current;
    const withApproval = needsReferenceApproval(type);
    try {
      const request = { current, pageSize, keyword: keyword.value.trim(), sourceId: '' };
      const requestOptions = { cancelScope: 'ai-reference' };
      let pending: ReturnType<ReferenceQuery>;
      if (isFollowUp(type) && getFollowConditions) {
        const conditions = await getFollowConditions(type);
        // 视图加载期间可能已切换页签，旧请求不能取消新页签的查询。
        if (id !== sequence || !canRead(type)) return;
        pending = queries[type](
          { ...conditions, ...request, keyword: request.keyword || conditions.keyword || '' },
          requestOptions
        );
      } else {
        pending = queries[type]({ ...request, viewId: CustomerSearchTypeEnum.ALL }, requestOptions);
      }
      const [result] = await Promise.all([pending, withApproval && approval.initApprovalPermission()]);
      if (id !== sequence || !canRead(type)) return;
      if (withApproval && !approval.approvalPermissionReady.value) {
        failed.value = true;
        return;
      }
      total.value = result.total;
      const unique = new Map<string, AiReference>();
      result.list.forEach((row) => {
        if (!canReadReferenceRow(type, row, approval)) return;
        const item = toAiReference(type, row);
        unique.set(item.id, item);
        // 时间只用于本页显示，不附加到发送给助手的引用中。
        if (row.createTime && Number.isFinite(new Date(row.createTime).getTime())) {
          createdAt.value.set(
            item.id,
            new Date(row.createTime).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' })
          );
        }
      });
      items.value = Array.from(unique.values());
    } catch {
      if (id === sequence) failed.value = true;
    } finally {
      if (id === sequence) loading.value = false;
    }
  }

  function chooseType(type: AiEntityType) {
    if (!canRead(type)) return;
    currentType.value = type;
    search();
  }

  watch(
    terms,
    () => {
      if (!show.value) return;
      clear();
      loading.value = true;
      timer = setTimeout(() => search(), 250);
    },
    { deep: true, flush: 'sync' }
  );

  watch(
    [show, options],
    ([visible, allowed]) => {
      clear();
      if (!visible) {
        terms.value = {};
        return;
      }
      const target = allowed.find((type) => type === context.value?.page) ?? allowed[0];
      if (target) chooseType(target);
    },
    { immediate: true }
  );

  onScopeDispose(clear);
  return {
    keyword,
    currentType,
    options,
    items,
    createdAt,
    failed,
    loading,
    pageSize,
    page,
    total,
    search,
    chooseType,
  };
}
