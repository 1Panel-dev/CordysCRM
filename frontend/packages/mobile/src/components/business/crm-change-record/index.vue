<template>
  <div class="flex h-full flex-col overflow-hidden bg-[var(--text-n9)]">
    <div role="group" :aria-label="props.title || t('common.changeRecord')" class="top-bar shrink-0">
      <van-dropdown-menu class="operator-menu w-[96px] shrink-0" :class="{ 'operator-menu--filtered': operator }">
        <van-dropdown-item ref="dropdown" :title="operatorTitle" :disabled="operatorOptions.length === 1">
          <van-cell
            v-for="option in operatorOptions"
            :key="option.value"
            clickable
            :title="option.label"
            title-class="min-w-0 truncate"
            :value="option.count"
            value-class="ml-[12px] !flex-none"
            :class="{ 'text-[var(--primary-8)]': operator === option.value }"
            @click="selectOperator(option.value)"
          />
        </van-dropdown-item>
      </van-dropdown-menu>
      <van-search
        v-model="keyword"
        shape="round"
        class="crm-search min-w-0"
        :placeholder="t('common.changeRecord.search')"
        :aria-label="t('common.changeRecord.search')"
      />
    </div>
    <div ref="scroller" class="min-h-0 flex-1 overflow-auto bg-[var(--text-n10)] p-[16px]">
      <van-pull-refresh v-model="refreshing" :disabled="loading" @refresh="handleRefresh">
        <van-empty v-if="!records.length && !loading && !failed" :description="emptyText" />
        <van-list
          :loading="loading"
          :error="failed"
          :error-text="t('common.listLoadErrorTip')"
          :finished="!loading && !failed && finished"
          :finished-text="records.length ? t('common.listFinishedTip') : ''"
          @load="showMore"
          @update:error="retryLoad"
        >
          <div v-for="item in records" :key="item.id" class="flex gap-[12px]">
            <div class="change-record-timeline">
              <div class="change-record-timeline-dot"></div>
              <div class="change-record-timeline-line"></div>
            </div>
            <div class="mb-[16px] min-w-0 flex-1">
              <div class="mb-[8px] flex items-center gap-[8px] text-[var(--text-n2)]">
                <span class="shrink-0 text-[var(--text-n1)]">
                  {{ dayjs(item.createTime).format('YYYY-MM-DD HH:mm:ss') }}
                </span>
                <CrmAvatar class="shrink-0" :size="24" :text="item.operatorName" :is-user="false" />
                <span class="one-line-text min-w-0 flex-1">{{ item.operatorName }}</span>
              </div>
              <div v-if="showsFieldChanges(item.type)" class="flex flex-col gap-[8px]">
                <div
                  v-for="field in item.diffs || []"
                  :key="field.column"
                  class="rounded-[var(--border-radius-small)] border border-[var(--text-n8)] bg-[var(--text-n10)] p-[12px]"
                >
                  <div class="mb-[8px] font-semibold text-[var(--text-n1)]"
                    ><HighlightText :text="field.columnName" />：</div
                  >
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
                    class="change-record-value mt-[8px] bg-[var(--success-5)]"
                  >
                    <HighlightText :text="getDiffValue(field.newValueName, field.newValue)" />
                  </div>
                </div>
              </div>
              <div
                v-else
                class="rounded-[var(--border-radius-small)] bg-[var(--text-n9)] p-[12px] text-[14px] text-[var(--text-n2)]"
              >
                <div><HighlightText :text="getTypeLabel(item.type)" /></div>
                <div v-if="item.detail" class="mt-[4px] break-words"><HighlightText :text="item.detail" /></div>
              </div>
            </div>
          </div>
        </van-list>
      </van-pull-refresh>
    </div>
  </div>
</template>

<script setup lang="ts">
  import dayjs from 'dayjs';

  import { OperationTypeEnum } from '@lib/shared/enums/systemEnum';
  import {
    getDiffValue,
    showsFieldChanges,
    useChangeRecordFilters,
    useChangeRecords,
  } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmAvatar from '@/components/business/crm-avatar/index.vue';

  import { getChangeLogList } from '@/api/modules';

  import type { DropdownItemInstance } from 'vant';

  const props = defineProps<{
    sourceId: string;
    formKey: string;
    title?: string;
    approvalTaskId?: string;
    approvalInstanceId?: string;
    commentMentionId?: string;
  }>();

  const { t } = useI18n();
  const typeLabelMap: Partial<Record<OperationTypeEnum, string>> = {
    [OperationTypeEnum.ADD]: 'common.new',
    [OperationTypeEnum.DELETE]: 'common.delete',
    [OperationTypeEnum.IMPORT]: 'common.import',
    [OperationTypeEnum.EXPORT]: 'common.export',
    [OperationTypeEnum.SYNC]: 'common.sync',
    [OperationTypeEnum.MOVE_TO_CUSTOMER_POOL]: 'customer.moveToSeaOrPool',
    [OperationTypeEnum.PICK]: 'common.claim',
    [OperationTypeEnum.ASSIGN]: 'common.distribute',
    [OperationTypeEnum.CANCEL]: 'common.cancel',
    [OperationTypeEnum.ADD_USER]: 'common.addUser',
    [OperationTypeEnum.REMOVE_USER]: 'common.removeUser',
    [OperationTypeEnum.APPROVAL]: 'common.approval',
    [OperationTypeEnum.VOIDED]: 'common.voided',
    [OperationTypeEnum.CANCEL_VOID]: 'common.cancelVoid',
    [OperationTypeEnum.DOWNLOAD]: 'common.download',
    [OperationTypeEnum.FREEZE]: 'common.freeze',
    [OperationTypeEnum.UNFREEZE]: 'common.unfreeze',
  };

  function getTypeLabel(type: string) {
    return t(typeLabelMap[type as OperationTypeEnum] || '');
  }

  const dropdown = ref<DropdownItemInstance>();
  const scroller = ref<HTMLElement>();
  const refreshing = ref(false);
  const resourceKey = () =>
    props.formKey &&
    props.sourceId &&
    JSON.stringify([
      props.formKey,
      props.sourceId,
      props.approvalTaskId,
      props.approvalInstanceId,
      props.commentMentionId,
    ]);
  const { keyword, operator } = useChangeRecordFilters([resourceKey]);
  const { records, finished, loading, failed, emptyText, operatorOptions, showMore, refresh, HighlightText } =
    useChangeRecords(
      keyword,
      operator,
      resourceKey,
      () =>
        getChangeLogList(props.formKey, {
          sourceId: props.sourceId,
          approvalTaskId: props.approvalTaskId,
          approvalInstanceId: props.approvalInstanceId,
          commentMentionId: props.commentMentionId,
        }),
      getTypeLabel
    );
  const operatorTitle = computed(() => {
    const selected = operatorOptions.value.find((option) => option.value === operator.value);
    return selected?.label || t('common.changeRecord.allOperators');
  });

  function selectOperator(value: string) {
    operator.value = value;
    dropdown.value?.toggle(false);
  }
  watch([keyword, operator], () => scroller.value?.scrollTo({ top: 0 }));

  async function handleRefresh() {
    await refresh();
    refreshing.value = false;
  }

  function retryLoad(error: boolean) {
    if (!error && failed.value && !loading.value) refresh();
  }
</script>

<style scoped lang="less">
  .operator-menu {
    --van-dropdown-menu-height: 32px;
    --van-dropdown-menu-shadow: none;
    --van-dropdown-menu-title-font-size: 14px;
    --van-dropdown-menu-title-text-color: var(--text-n3);
    --van-dropdown-menu-title-padding: 0 8px 0 0;

    padding-right: 4px;
  }
  .operator-menu--filtered {
    --van-dropdown-menu-title-text-color: var(--primary-8);
  }
  .change-record-timeline {
    display: flex;
    align-items: center;
    padding-top: 8px;
    width: 8px;
    flex-direction: column;
    gap: 8px;
  }
  .change-record-timeline-dot {
    width: 8px;
    height: 8px;
    flex-shrink: 0;
    border: 2px solid var(--text-n7);
    border-radius: 50%;
  }
  .change-record-timeline-line {
    width: 2px;
    height: 100%;
    background: var(--text-n8);
  }
  .change-record-value {
    padding: 2px 8px;
    width: fit-content;
    border-radius: var(--border-radius-small);
    white-space: pre-line;
    color: var(--text-n1);
  }
</style>
