<template>
  <div class="flex h-full flex-col">
    <div class="flex flex-wrap items-center justify-between gap-[12px] px-[24px] pb-[16px] pt-[24px]">
      <div class="flex items-center gap-[16px]">
        <div class="font-semibold">{{ props.title || t('common.changeRecord') }}</div>
        <n-select
          v-model:value="operator"
          class="w-[240px]"
          :options="operatorOptions"
          :render-label="renderOperatorOption"
          :render-tag="renderSelectedOperator"
          :show-checkmark="false"
          :disabled="operatorOptions.length === 1"
          :loading="loading"
          :aria-label="t('common.changeRecord.operator')"
        />
      </div>
      <div class="flex items-center gap-[12px]">
        <CrmSearchInput
          v-model:value="keyword"
          placeholder="common.changeRecord.search"
          :input-props="{ 'aria-label': t('common.changeRecord.search') }"
        />
        <n-button
          :disabled="loading"
          :aria-label="t('common.refresh')"
          type="default"
          class="outline--secondary px-[8px]"
          @click="refreshRecords"
        >
          <CrmIcon type="iconicon_refresh" :size="16" />
        </n-button>
      </div>
    </div>
    <n-scrollbar ref="scrollbar" class="min-h-0 flex-1" @scroll="handleReachBottom">
      <n-spin :show="loading" class="min-h-[100px] px-[24px] pb-[24px]">
        <div v-if="records.length" class="change-record-list">
          <div v-for="record in records" :key="record.id" class="flex gap-[16px]">
            <div class="change-record-timeline">
              <div class="change-record-timeline-dot"></div>
              <div class="change-record-timeline-line"></div>
            </div>
            <div class="mb-[16px] flex min-w-0 flex-1 flex-col gap-[8px]">
              <div class="flex items-center">
                <span>{{ dayjs(record.createTime).format('YYYY-MM-DD HH:mm:ss') }}</span>
                <CrmAvatar :size="24" :word="record.operatorName" :is-user="false" class="ml-[16px] mr-[8px]" />
                <n-tooltip :delay="300">
                  <template #trigger>
                    <span class="one-line-text max-w-[300px]">{{ record.operatorName }}</span>
                  </template>
                  {{ record.operatorName }}
                </n-tooltip>
              </div>
              <div v-if="showsFieldChanges(record.type)" class="flex flex-col gap-[8px]">
                <div
                  v-for="field in record.diffs || []"
                  :key="field.column"
                  class="flex flex-col gap-[8px] rounded-[var(--border-radius-small)] border border-solid border-[var(--text-n8)] p-[12px] text-[12px]"
                >
                  <div class="font-semibold"><HighlightText :text="field.columnName" />:</div>
                  <div
                    v-if="getDiffValue(field.oldValueName, field.oldValue)"
                    class="change-record-value bg-[var(--error-5)]"
                  >
                    <span class="line-through"
                      ><HighlightText :text="getDiffValue(field.oldValueName, field.oldValue)"
                    /></span>
                  </div>
                  <div
                    v-if="getDiffValue(field.newValueName, field.newValue)"
                    class="change-record-value bg-[var(--success-5)]"
                  >
                    <HighlightText :text="getDiffValue(field.newValueName, field.newValue)" />
                  </div>
                </div>
              </div>
              <div v-else class="rounded-[var(--border-radius-small)] bg-[var(--text-n9)] p-[12px] text-[12px]">
                <div><HighlightText :text="getTypeLabel(record.type)" /></div>
                <span><HighlightText :text="record.detail" /></span>
              </div>
            </div>
          </div>
        </div>
        <n-empty
          v-else-if="!loading"
          :description="failed ? t('common.changeRecord.loadError') : emptyText"
          class="pt-[80px]"
        />
      </n-spin>
    </n-scrollbar>
  </div>
</template>

<script setup lang="ts">
  import { useResizeObserver } from '@vueuse/core';
  import { NButton, NEmpty, NScrollbar, NSelect, NSpin, NTooltip } from 'naive-ui';
  import dayjs from 'dayjs';

  import { getDiffValue, showsFieldChanges, useChangeRecords } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { ChangeRecordQueryParams } from '@lib/shared/models/changeRecord';
  import type { OperationLogDetail } from '@lib/shared/models/system/log';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';

  import { logTypeOption } from '@/config/system';

  import type { SelectOption } from 'naive-ui';

  export type ChangeRecordFetcher = (params: ChangeRecordQueryParams) => Promise<OperationLogDetail[]>;

  const props = defineProps<{
    sourceId: string;
    fetcher: ChangeRecordFetcher;
    title?: string;
    approvalTaskId?: string;
    approvalInstanceId?: string;
    commentMentionId?: string;
  }>();

  const { t } = useI18n();
  function getTypeLabel(type: string) {
    return t(logTypeOption.find((item) => item.value === type)?.label ?? '');
  }

  const operator = defineModel<string>('operator', { required: true });
  const keyword = defineModel<string>('keyword', { required: true });
  const scrollbar = ref<InstanceType<typeof NScrollbar>>();
  const scrollContainer = computed(() => scrollbar.value?.scrollbarInstRef?.containerRef);
  const { records, loading, failed, emptyText, operatorOptions, showMore, refresh, HighlightText } = useChangeRecords(
    keyword,
    operator,
    () =>
      props.sourceId &&
      JSON.stringify([props.sourceId, props.approvalTaskId, props.approvalInstanceId, props.commentMentionId]),
    () =>
      props.fetcher({
        sourceId: props.sourceId,
        approvalTaskId: props.approvalTaskId,
        approvalInstanceId: props.approvalInstanceId,
        commentMentionId: props.commentMentionId,
      }),
    getTypeLabel
  );

  function renderSelectedOperator({ option }: { option: SelectOption }) {
    return h('span', { class: 'flex min-w-0 items-center gap-[12px]' }, [
      h('span', { class: 'shrink-0 text-[var(--text-n4)]' }, t('common.changeRecord.operator')),
      h('span', { class: 'truncate' }, String(option.label)),
    ]);
  }

  function renderOperatorOption(option: SelectOption) {
    return h('span', { class: 'flex w-full min-w-0 items-center justify-between gap-[8px]' }, [
      h('span', { class: 'truncate', title: String(option.label) }, String(option.label)),
      h('span', { class: 'shrink-0 text-[var(--text-n4)]' }, String(option.count)),
    ]);
  }

  watch([keyword, operator], () => scrollbar.value?.scrollTo({ top: 0 }));

  async function refreshRecords() {
    await refresh();
    if (!failed.value && !loading.value) {
      await nextTick();
      scrollbar.value?.scrollTo({ top: 0 });
    }
  }

  function fillViewport() {
    const container = scrollContainer.value;
    if (!loading.value && container && container.clientHeight > 0 && container.scrollHeight <= container.clientHeight) {
      showMore();
    }
  }

  watch([records, loading], fillViewport, { flush: 'post' });
  useResizeObserver(scrollContainer, fillViewport);

  function handleReachBottom(event: Event) {
    const element = event.target as HTMLElement;
    if (element.scrollHeight - element.scrollTop <= element.clientHeight + 24) showMore();
  }
</script>

<style scoped lang="less">
  .change-record-timeline {
    padding-top: 8px;
    width: 8px;
    gap: 8px;

    @apply flex flex-col items-center;
    &-dot {
      width: 8px;
      height: 8px;
      border: 2px solid var(--text-n7);
      border-radius: 50%;
      flex-shrink: 0;
    }
    &-line {
      width: 2px;
      height: 100%;
      background: var(--text-n8);
    }
  }
  .change-record-value {
    padding: 2px 8px;
    width: fit-content;
    border-radius: var(--border-radius-small);
    color: var(--text-n1);

    @apply whitespace-pre-line;
  }
</style>
