<template>
  <n-scrollbar class="h-full" @scroll="handleReachBottom">
    <div class="min-h-full p-[24px]">
      <div class="mb-[16px] flex items-center justify-between">
        <div class="font-semibold">{{ props.title || t('common.changeRecord') }}</div>
        <n-button type="default" class="outline--secondary px-[8px]" @click="loadRecords()">
          <CrmIcon type="iconicon_refresh" :size="16" />
        </n-button>
      </div>
      <n-spin :show="loading">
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
              <div
                v-if="[OperationTypeEnum.UPDATE, OperationTypeEnum.MERGE].includes(record.type as OperationTypeEnum)"
                class="flex flex-col gap-[8px]"
              >
                <div
                  v-for="field in record.diffs || []"
                  :key="field.column"
                  class="flex flex-col gap-[8px] rounded-[var(--border-radius-small)] border border-solid border-[var(--text-n8)] p-[12px] text-[12px]"
                >
                  <div class="font-semibold">{{ field.columnName }}:</div>
                  <div
                    v-if="getDiffValue(field.oldValueName, field.oldValue)"
                    class="change-record-value bg-[var(--error-5)]"
                  >
                    <span class="line-through">{{ getDiffValue(field.oldValueName, field.oldValue) }}</span>
                  </div>
                  <div
                    v-if="getDiffValue(field.newValueName, field.newValue)"
                    class="change-record-value bg-[var(--success-5)]"
                  >
                    {{ getDiffValue(field.newValueName, field.newValue) }}
                  </div>
                </div>
              </div>
              <div v-else class="rounded-[var(--border-radius-small)] bg-[var(--text-n9)] p-[12px] text-[12px]">
                <div>{{ getTypeLabel(record.type) }}</div>
                <span>{{ record.detail }}</span>
              </div>
            </div>
          </div>
        </div>
        <n-empty v-else :description="t('common.noData')" class="pt-[80px]" />
      </n-spin>
    </div>
  </n-scrollbar>
</template>

<script setup lang="ts">
  import { NButton, NEmpty, NScrollbar, NSpin, NTooltip } from 'naive-ui';
  import dayjs from 'dayjs';

  import { OperationTypeEnum } from '@lib/shared/enums/systemEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { ChangeRecordQueryParams } from '@lib/shared/models/changeRecord';
  import type { OperationLogDetail } from '@lib/shared/models/system/log';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';

  import { logTypeOption } from '@/config/system';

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
  const loading = ref(false);
  const allRecords = shallowRef<OperationLogDetail[]>([]);
  const pageSize = 20;
  const visibleCount = ref(pageSize);
  const records = computed(() => allRecords.value.slice(0, visibleCount.value));
  let requestId = 0;

  async function loadRecords() {
    const id = ++requestId;
    if (!props.sourceId) {
      loading.value = false;
      return;
    }
    loading.value = true;
    try {
      const list = await props.fetcher({
        sourceId: props.sourceId,
        approvalTaskId: props.approvalTaskId,
        approvalInstanceId: props.approvalInstanceId,
        commentMentionId: props.commentMentionId,
      });
      if (id === requestId) {
        allRecords.value = list;
        visibleCount.value = pageSize;
      }
    } finally {
      if (id === requestId) loading.value = false;
    }
  }

  function handleReachBottom(event: Event) {
    const element = event.target as HTMLElement;
    if (element.scrollHeight - element.scrollTop <= element.clientHeight + 24) {
      if (visibleCount.value < allRecords.value.length) visibleCount.value += pageSize;
    }
  }

  function getDiffValue(displayValue?: unknown, value?: unknown) {
    const targetValue = displayValue ?? value;
    if (targetValue === null || targetValue === undefined || targetValue === '') {
      return '';
    }
    return typeof targetValue === 'string' ? targetValue : JSON.stringify(targetValue);
  }

  function getTypeLabel(type: string) {
    return t(logTypeOption.find((item) => item.value === type)?.label ?? '');
  }

  watch(
    [() => props.sourceId, () => props.approvalTaskId, () => props.approvalInstanceId, () => props.commentMentionId],
    () => {
      allRecords.value = [];
      loadRecords();
    },
    { immediate: true }
  );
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
