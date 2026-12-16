import { computed, h, onScopeDispose, ref, shallowRef, watch } from 'vue';
import { escapeRegExp } from 'lodash-es';

import { OperationTypeEnum } from '../enums/systemEnum';
import type { OperationLogDetail } from '../models/system/log';
import { useI18n } from './useI18n';
import type { Ref, WatchSource } from 'vue';

export function useChangeRecordFilters(sources: WatchSource[]) {
  const keyword = ref('');
  const operator = ref('');
  watch(sources, () => {
    keyword.value = '';
    operator.value = '';
  });
  return { keyword, operator };
}

export function getDiffValue(displayValue?: unknown, value?: unknown): string {
  const text = displayValue ?? value;
  if (text == null) return '';
  return typeof text === 'string' ? text : JSON.stringify(text);
}

export function showsFieldChanges(type: string) {
  return type === OperationTypeEnum.UPDATE || type === OperationTypeEnum.MERGE;
}

export function useChangeRecords(
  keyword: Ref<string>,
  operator: Ref<string>,
  resourceKey: () => string,
  fetchRecords: () => Promise<OperationLogDetail[]>,
  getTypeLabel: (type: string) => string
) {
  const { t } = useI18n();
  const allRecords = shallowRef<OperationLogDetail[]>([]);
  const loading = ref(false);
  const failed = ref(false);
  const pageSize = 20;
  const visibleCount = ref(pageSize);
  let requestId = 0;
  onScopeDispose(() => {
    requestId += 1;
  });

  const operatorOptions = computed(() => {
    const stats = new Map<string, { label: string; value: string; count: number }>();
    allRecords.value.forEach((record) => {
      const entry = stats.get(record.operator);
      if (entry) {
        entry.count += 1;
      } else {
        stats.set(record.operator, { label: record.operatorName || record.operator, value: record.operator, count: 1 });
      }
    });
    return [
      { label: t('common.changeRecord.allOperators'), value: '', count: allRecords.value.length },
      ...stats.values(),
    ];
  });

  const pattern = computed(() => {
    const term = keyword.value.trim();
    return term ? new RegExp(`(${escapeRegExp(term)})`, 'i') : undefined;
  });
  const filtered = computed(() => {
    const regex = pattern.value;
    return allRecords.value.flatMap((record) => {
      if (operator.value && operator.value !== record.operator) return [];
      if (!regex) return [record];
      if (showsFieldChanges(record.type)) {
        const diffs = record.diffs?.filter((field) =>
          [
            field.columnName,
            getDiffValue(field.oldValueName, field.oldValue),
            getDiffValue(field.newValueName, field.newValue),
          ].some((text) => regex.test(text ?? ''))
        );
        return diffs?.length ? [{ ...record, diffs }] : [];
      }
      return regex.test(getTypeLabel(record.type)) || regex.test(record.detail ?? '') ? [record] : [];
    });
  });
  const records = computed(() => filtered.value.slice(0, visibleCount.value));
  const finished = computed(() => visibleCount.value >= filtered.value.length);
  const emptyText = computed(() =>
    t(operator.value || pattern.value ? 'common.changeRecord.noMatches' : 'common.noData')
  );

  function HighlightText({ text }: { text?: string }) {
    if (!text || !pattern.value) return text ?? '';
    return text
      .split(pattern.value)
      .map((part, index) =>
        index % 2 ? h('mark', { style: { backgroundColor: 'var(--primary-4)', color: 'inherit' } }, part) : part
      );
  }

  async function refresh() {
    const id = ++requestId;
    failed.value = false;
    loading.value = Boolean(resourceKey());
    if (!loading.value) return;
    try {
      const list = await fetchRecords();
      if (id !== requestId) return;
      allRecords.value = list;
      if (operator.value && !list.some((record) => record.operator === operator.value)) operator.value = '';
      visibleCount.value = pageSize;
    } catch {
      if (id === requestId) failed.value = true;
    } finally {
      if (id === requestId) loading.value = false;
    }
  }
  watch(
    resourceKey,
    () => {
      allRecords.value = [];
      refresh();
    },
    { immediate: true }
  );
  watch([operator, keyword], () => {
    visibleCount.value = pageSize;
  });

  function showMore() {
    if (!finished.value) visibleCount.value += pageSize;
  }
  return { operatorOptions, records, finished, emptyText, loading, failed, refresh, showMore, HighlightText };
}
