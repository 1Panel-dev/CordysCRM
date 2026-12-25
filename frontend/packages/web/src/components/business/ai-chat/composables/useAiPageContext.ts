import { cloneDeep, isEqual } from 'lodash-es';

import { describeListScope } from '@lib/shared/ai-chat/composables/useAiBusiness';
import {
  canReference as hasReferenceAccess,
  isFollowUp,
  toAiReference,
  toCrmFormKey,
} from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import type { AiEntityType, AiFilterCondition, AiPageContext, AiReference } from '@lib/shared/models/ai';
import type { TableQueryParams } from '@lib/shared/models/common';

import { operatorOptionsMap } from '@/components/pure/crm-advance-filter';
import type { ConditionsItem, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
import type { CrmDataTableColumn } from '@/components/pure/crm-table/type';

import useAppStore from '@/store/modules/app';
import useViewStore from '@/store/modules/view';
import { hasPermission } from '@/utils/permission';

import { useFollowListConditions } from './useAiFollowConditions';

export function canReference(type: AiEntityType) {
  return hasReferenceAccess(type, hasPermission, useAppStore().moduleConfigList);
}

// 按页面挂载、抽屉打开顺序登记。接口返回只更新内容，避免慢请求将底层抽屉重新置顶。
const sources = shallowReactive(new Map<symbol, () => AiPageContext | undefined>());

function useContextSource(active: () => boolean, read: () => AiPageContext | undefined) {
  const key = Symbol('aiPageContext');
  const mounted = ref(false);
  onMounted(() => {
    mounted.value = true;
  });
  onActivated(() => {
    mounted.value = true;
  });
  onDeactivated(() => {
    mounted.value = false;
  });
  watch(
    () => mounted.value && active(),
    (enabled) => {
      if (enabled) sources.set(key, read);
      else sources.delete(key);
    },
    { flush: 'sync' }
  );
  onScopeDispose(() => sources.delete(key));
}

export function useAiPageContext() {
  return computed(() => Array.from(sources.values()).at(-1)?.());
}

export function useAiDetailContext(
  type: MaybeRefOrGetter<AiEntityType>,
  show: Ref<boolean>,
  sourceId: () => string,
  canRead?: () => boolean
) {
  const record = shallowRef<AiReference>();
  watch(
    [show, sourceId, () => toValue(type)],
    () => {
      record.value = undefined;
    },
    { flush: 'sync' }
  );
  useContextSource(
    () => show.value,
    () => {
      const page = toValue(type);
      return canReference(page) && canRead?.() !== false ? { page, record: record.value } : undefined;
    }
  );
  return (detail?: Record<string, unknown>) => {
    if (!detail?.id) {
      record.value = undefined;
    } else if (show.value && String(detail.id) === sourceId()) {
      record.value = detail.hasPermission === false ? undefined : toAiReference(toValue(type), detail);
    }
  };
}

const operators = new Map(
  Object.values(operatorOptionsMap)
    .flat()
    .map(({ value, label }) => [value, label])
);

function isFilterValue(value: unknown): value is string | number | boolean {
  if (typeof value === 'string') return value.trim().length > 0 && value.length <= 1000;
  if (typeof value === 'boolean') return true;
  return (
    typeof value === 'number' && Number.isFinite(value) && (!Number.isInteger(value) || Number.isSafeInteger(value))
  );
}

function toFilterCondition(item: ConditionsItem): AiFilterCondition | undefined {
  if (!item || typeof item !== 'object') return undefined;
  const { name, operator, value } = item;
  if (typeof name !== 'string' || !name.trim() || name.length > 255) return undefined;
  if (typeof operator !== 'string' || !/^[A-Z_]{1,32}$/.test(operator)) return undefined;
  if (operator === 'EMPTY' || operator === 'NOT_EMPTY') return { name, operator };
  if (isFilterValue(value)) return { name, operator, value };
  if (Array.isArray(value) && value.length && value.length <= 100) {
    const values = [...value];
    if (values.every(isFilterValue)) return { name, operator, value: values };
  }
  return undefined;
}

// 表头筛选与高级筛选分别保留原分组，避免同一字段被不同查询逻辑合并。
function toListFilter(query: TableQueryParams, selectionIncomplete: boolean): AiPageContext['listFilter'] {
  const incomplete = { all: [], any: [], incomplete: true };
  const filters: ConditionsItem[] = query.filters ?? [];
  const combined: FilterResult = query.combineSearch ?? {};
  if (selectionIncomplete || typeof combined !== 'object' || Array.isArray(combined)) return incomplete;
  const { conditions = [], searchMode = 'AND' } = combined;
  if (!Array.isArray(filters) || !Array.isArray(conditions)) return incomplete;
  if (!filters.length && !conditions.length) return undefined;
  if (conditions.length && searchMode !== 'AND' && searchMode !== 'OR') return incomplete;
  if (filters.length > 50 || conditions.length > 50) return incomplete;
  const all = Array.from(filters, toFilterCondition);
  const advanced = Array.from(conditions, toFilterCondition);
  if (!all.every((item) => item !== undefined) || !advanced.every((item) => item !== undefined)) return incomplete;
  if (searchMode === 'AND' && advanced.length) return { all, and: advanced, any: [] };
  return { all, any: advanced };
}

type FilterLabel = Pick<FilterFormItem, 'dataIndex' | 'title' | 'selectedUserList'>;

function describeFilters(
  query: TableQueryParams,
  columns: Pick<CrmDataTableColumn, 'title' | 'fieldId' | 'key' | 'filterOptions'>[],
  appliedFields?: FilterLabel[]
) {
  const { t } = useI18n();
  const describe = (condition: ConditionsItem, field?: FilterLabel) => {
    if (!condition || typeof condition !== 'object') return '';
    const { name, operator, type, value } = condition;
    const column = columns.find((item) => item.key === name || item.fieldId === name);
    const title = typeof column?.title === 'string' ? column.title : field?.title ?? name;
    const label = operator && operators.get(operator);
    const isUser =
      type === FieldTypeEnum.USER_SELECT || type === FieldTypeEnum.MEMBER || type === FieldTypeEnum.MEMBER_MULTIPLE;
    const values: unknown[] = Array.isArray(value) ? value : [value];
    const text = values
      .filter((item) => ['string', 'boolean', 'number'].includes(typeof item))
      .map((item) => {
        const selected = field?.selectedUserList?.find((user) => String(user.id) === String(item));
        const option = column?.filterOptions?.find((entry) => entry.value === item);
        return selected?.name ?? option?.label ?? (isUser ? t('common.optionNotExist') : item);
      });
    return [title, label ? t(label) : operator, text.join(', ')].filter(Boolean).join(' ');
  };
  const combined: FilterResult = query.combineSearch ?? {};
  const filters: ConditionsItem[] = query.filters ?? [];
  return [
    ...(Array.isArray(filters) ? filters.map((item) => describe(item)) : []),
    Array.isArray(combined.conditions) &&
      combined.conditions
        .map((item, index) => {
          // 同一字段可重复筛选，按已应用的条件顺序取名称，查询仍使用原始 ID。
          const field = appliedFields?.[index];
          return describe(item, field?.dataIndex === item?.name ? field : undefined);
        })
        .join(combined.searchMode === 'OR' ? ' OR ' : ' AND '),
  ];
}

const MAX_SELECTED = 50;

interface AiContextTable<Row> {
  propsRes: Ref<{ columns: CrmDataTableColumn[]; data: Row[]; loading?: boolean }>;
  listConditions: Readonly<Ref<TableQueryParams>>;
  tableQueryParams: Readonly<Ref<TableQueryParams>>;
}

export function useAiListContext<Row extends Record<string, unknown>>(
  page: AiEntityType,
  active: () => boolean,
  checked: MaybeRefOrGetter<(string | number)[]>,
  { propsRes: table, listConditions: conditions, tableQueryParams }: AiContextTable<Row>,
  appliedForm: Readonly<Ref<{ list: FilterLabel[] } | undefined>>,
  approval?: { ready: Ref<boolean>; canRead: (row: Row) => boolean }
) {
  const { t } = useI18n();
  const views = useViewStore();
  const selected = shallowRef<AiReference[]>([]);
  type Selection = { pageNumber: number; record: AiReference };
  let previous = new Map<string, Selection>();

  // 加载中重复搜索时，useTable 可能跳过新请求。按发起查询时的条件快照判断结果是否仍适用。
  const requestedConditions = shallowRef<TableQueryParams>();
  const queryCurrent = computed(() => isEqual(conditions.value, requestedConditions.value));
  watch(conditions, () => previous.clear(), { deep: true, flush: 'sync' });
  watch(
    tableQueryParams,
    ({ sort, pageSize }, last) => {
      if (sort !== last.sort || pageSize !== last.pageSize) previous.clear();
      requestedConditions.value = cloneDeep(conditions.value);
      const { viewId } = requestedConditions.value;
      if (viewId && isFollowUp(page) && active() && canReference(page)) {
        const lists = useFollowListConditions();
        lists.value = { ...lists.value, [page]: { ...requestedConditions.value, viewId } };
      }
    },
    { flush: 'sync' }
  );

  // 只缓存同一次查询下其他页的勾选引用。当前页刷新后消失的记录不可继续引用。
  watchEffect(() => {
    const enabled = active() && canReference(page) && approval?.ready.value !== false;
    if (!enabled) previous.clear();
    if (!enabled || !queryCurrent.value || table.value.loading) {
      selected.value = [];
      return;
    }
    const ids = toValue(checked).slice(0, MAX_SELECTED).map(String);
    const current = new Map<string, Selection>();
    if (ids.length) {
      const pageNumber = tableQueryParams.value.current ?? 1;
      const selectedIds = new Set(ids);
      const rows = new Map(
        table.value.data.filter((row) => selectedIds.has(String(row.id))).map((row) => [String(row.id), row])
      );
      ids.forEach((id) => {
        const row = rows.get(id);
        if (row) {
          if (row.hasPermission === false || approval?.canRead(row) === false) return;
          const record = toAiReference(page, row);
          if (record) current.set(id, { pageNumber, record });
        } else {
          const cached = previous.get(id);
          if (cached && cached.pageNumber !== pageNumber) current.set(id, cached);
        }
      });
    }
    previous = current;
    selected.value = Array.from(current.values(), (item) => item.record);
  });

  useContextSource(active, () => {
    if (!canReference(page)) return undefined;
    const query = conditions.value;
    const formKey = toCrmFormKey(page);
    const view = [...(views.internalViews[formKey] ?? []), ...(views.customViews[formKey] ?? [])].find(
      ({ id }) => id === query.viewId
    );
    const selectedKeys = toValue(checked);
    const filters = [
      selectedKeys.length > MAX_SELECTED && t('aiContext.limited', { count: selectedKeys.length, limit: MAX_SELECTED }),
      selected.value.length < Math.min(selectedKeys.length, MAX_SELECTED) &&
        t('aiContext.incomplete', { count: selected.value.length }),
      describeListScope(query, view?.name),
      ...describeFilters(query, table.value.columns, appliedForm.value?.list),
    ]
      .filter(Boolean)
      .join(' · ');
    return {
      page,
      selected: selected.value.length ? selected.value : undefined,
      viewId: query.viewId?.trim() || undefined,
      keyword: query.keyword?.trim() || undefined,
      listFilter: toListFilter(query, selectedKeys.length !== selected.value.length),
      filters: filters.length > 1000 ? `${filters.slice(0, 999)}…` : filters || undefined,
    };
  });
}

export function useAiDashboardContext(
  title?: () => string | undefined,
  active: () => boolean = () => hasPermission('DASHBOARD:READ')
) {
  useContextSource(active, () => ({ page: 'dashboard', filters: title?.()?.slice(0, 1000) || undefined }));
}

export function describeAiChart(
  page: string,
  viewId: string,
  metric: string,
  filters: FilterResult,
  fields: FilterLabel[]
) {
  const { t } = useI18n();
  const views = useViewStore();
  const view = [...(views.internalViews[page] ?? []), ...(views.customViews[page] ?? [])].find(
    ({ id }) => id === viewId
  );
  return [view?.name, metric, ...describeFilters({ combineSearch: filters }, [], fields)].filter(Boolean).join(' · ');
}
