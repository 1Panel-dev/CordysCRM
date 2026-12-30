<template>
  <span v-if="!links.length">-</span>
  <CrmTagGroup v-else-if="multiple" :tags="links" label-key="label" class="min-w-0" :class="alignClasses[align]">
    <template #item="{ index }">
      <n-button v-if="links[index]?.active" text type="primary" class="max-w-full" @click.stop="open(index)">
        <span class="one-line-text">{{ links[index].label }}</span>
      </n-button>
      <span v-else>{{ links[index]?.label }}</span>
    </template>
  </CrmTagGroup>
  <div v-else class="flex min-w-0 flex-1 items-center overflow-hidden" :class="alignClasses[align]">
    <div v-if="links[0].active" class="max-w-full" @click.stop>
      <CrmTableButton :class="description ? 'crm-form-description-link-button' : ''" @click="open(0)">
        <template #trigger>{{ links[0].label }}</template>
        {{ links[0].label }}
      </CrmTableButton>
    </div>
    <n-ellipsis v-else class="max-w-full">{{ links[0].label }}</n-ellipsis>
  </div>
</template>

<script setup lang="ts">
  import { NButton, NEllipsis } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmTagGroup from '@/components/pure/crm-tag-group/index.vue';
  import getSourceDrawer from '@/components/business/crm-data-source-detail/config';

  import useDataSourceDetail, { type SourceOrigin, sourceOriginKey } from '@/hooks/useDataSourceDetail';

  import type { DataSourceItem } from './values';

  const props = withDefaults(
    defineProps<{
      items: DataSourceItem[];
      multiple?: boolean;
      disabled?: boolean;
      description?: boolean;
      align?: 'start' | 'end' | 'center';
      origin?: SourceOrigin;
    }>(),
    { align: 'start' }
  );

  const { t } = useI18n();
  const alignClasses = { start: 'justify-start', center: 'justify-center', end: 'justify-end' };
  const host = useDataSourceDetail();
  const detailOrigin = inject(sourceOriginKey, undefined);
  const source = computed(() => props.origin ?? detailOrigin);
  const links = computed(() =>
    props.items.map((item) => {
      const target = !props.disabled && host && source.value && getSourceDrawer(item);
      return {
        label: item.name || t('common.optionNotExist'),
        active: !!target && target.key !== source.value?.key && item.name !== t('common.optionNotExist'),
      };
    })
  );

  function open(index: number) {
    if (source.value && links.value[index]?.active) host?.open(props.items[index], source.value);
  }
</script>
