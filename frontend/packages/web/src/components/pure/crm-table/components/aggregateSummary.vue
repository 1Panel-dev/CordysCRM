<template>
  <div class="mt-[8px] flex min-w-0 shrink-0 items-center gap-[8px] text-[var(--text-n2)]">
    <span class="shrink-0 font-medium">{{ t('crmTable.aggregateLabel') }}</span>
    <n-ellipsis class="min-w-0 leading-[24px]">
      <span
        v-for="group in displayGroups"
        :key="group.fieldId"
        class="mr-[8px] rounded-[4px] bg-[var(--info-5)] px-[4px] py-[2px] last:mr-0"
      >
        <span class="font-medium">{{ group.label }}</span>
        <span v-for="item in group.items" :key="item.method" class="ml-[4px]">
          {{ item.label }} <span class="font-medium text-[var(--info-blue)]">{{ item.value }}</span>
        </span>
      </span>
      <template #tooltip>
        <div v-for="group in displayGroups" :key="group.fieldId" class="max-w-[80vw] break-words">
          <span class="font-medium">{{ group.label }}</span>
          <span v-for="item in group.items" :key="item.method" class="ml-[4px]">{{ item.label }} {{ item.value }}</span>
        </div>
      </template>
    </n-ellipsis>
  </div>
</template>

<script setup lang="ts">
  import { NEllipsis } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { abbreviateNumber } from '@lib/shared/method';

  import type { AggregateFieldConfig, AggregateMethod, AggregateValues } from '../type';

  const props = defineProps<{
    groups: (AggregateFieldConfig & { name: string })[];
    values?: AggregateValues;
  }>();
  const { t } = useI18n();
  const methodLabels: Record<AggregateMethod, string> = {
    SUM: 'crmTable.columnSetting.sum',
    AVG: 'crmTable.columnSetting.average',
    MAX: 'crmTable.columnSetting.max',
    MIN: 'crmTable.columnSetting.min',
  };

  function formatValue(rawValue: number | string | null | undefined) {
    // 未返回统计结果时保留占位符，字段全空时才把空的聚合结果显示为 0。
    if (rawValue === undefined) return '—';
    if (rawValue === null || rawValue === '') return '0';
    const numericValue = Number(rawValue);
    if (!Number.isFinite(numericValue)) return '—';
    const { value, unit } = abbreviateNumber(numericValue, '');
    return `${value}${unit}`;
  }

  const displayGroups = computed(() =>
    props.groups.map(({ fieldId, name, methods }) => ({
      fieldId,
      label: t('crmTable.aggregateFieldLabel', { name }),
      items: methods.map((method) => ({
        method,
        label: t(methodLabels[method]),
        value: formatValue(props.values?.[fieldId]?.[method]),
      })),
    }))
  );
</script>
