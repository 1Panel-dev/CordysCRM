<template>
  <div class="h-full px-[24px] pt-[20px]">
    <CrmTable
      ref="tableRef"
      v-bind="propsRes"
      :data="failed ? [] : propsRes.data"
      class="agent-feedback-table"
      :hidden-column-keys="hiddenColumns"
      @page-change="propsEvent.pageChange"
      @page-size-change="propsEvent.pageSizeChange"
      @sorter-change="propsEvent.sorterChange"
      @filter-change="propsEvent.filterChange"
      @refresh="refresh"
    >
      <template #tableTop>
        <div class="flex flex-wrap items-center gap-[8px]">
          <CrmSearchInput
            v-model:value="keyword"
            auto-search
            placeholder="system.business.feedback.search"
            :maxlength="feedbackDescriptionLimit"
            :count-graphemes="(text: string) => Array.from(text).length"
            @search="search"
          />
          <n-select
            v-model:value="days"
            class="!w-[140px]"
            :options="periodOptions"
            :aria-label="t('system.business.feedback.time')"
            @update:value="search()"
          />
        </div>
      </template>
      <template #actionRight>
        <n-button
          class="n-btn-outline-primary"
          type="primary"
          ghost
          :loading="exporting"
          :disabled="failed || propsRes.loading || !propsRes.data.length || (keyword || '').trim() !== filters.keyword"
          @click="download"
        >
          <template #icon><n-icon :component="DownloadOutline" /></template>
          {{ t('system.business.feedback.export') }}
        </n-button>
      </template>
      <template #other>
        <div class="reason-filters" role="group" :aria-label="t('aiChat.feedbackReasonTitle')">
          <n-button
            v-for="item in reasonOptions"
            :key="item.value || 'all'"
            size="small"
            round
            :type="reason === item.value ? 'primary' : 'default'"
            :secondary="reason === item.value"
            :aria-pressed="reason === item.value"
            @click="selectReason(item.value)"
          >
            {{ item.label }}
            <span class="ml-[6px] tabular-nums">{{ item.count?.toLocaleString() ?? '—' }}</span>
          </n-button>
        </div>
      </template>
      <template #empty>
        <div v-if="!propsRes.loading" class="text-center text-[var(--text-n3)]">
          {{ t(failed ? 'system.business.feedback.listFailed' : 'system.business.feedback.empty') }}
          <n-button v-if="failed" text type="primary" @click="search()">{{ t('common.retry') }}</n-button>
          <n-button v-else-if="reason || filters.keyword || days" text type="primary" @click="clearFilters">
            {{ t('system.business.feedback.clear') }}
          </n-button>
        </div>
      </template>
    </CrmTable>
  </div>
  <FeedbackDrawer
    v-if="selected && canReadConversation"
    v-model:show="showDrawer"
    :row="selected"
    @cancel="selected = undefined"
  />
</template>

<script setup lang="ts">
  import { NButton, NIcon, NSelect, NTooltip, type TooltipInst, useMessage } from 'naive-ui';
  import { DownloadOutline } from '@vicons/ionicons5';
  import dayjs from 'dayjs';

  import { aiFeedbackRevision } from '@lib/shared/ai-chat/composables/useAiFeedback';
  import {
    type AgentFeedbackReason,
    feedbackDescriptionLimit,
    feedbackReasonLabels,
    feedbackReasons,
  } from '@lib/shared/ai-chat/feedback';
  import { TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { downloadByteFile } from '@lib/shared/method';
  import type {
    AgentFeedbackFilter,
    AgentFeedbackItem,
    AgentFeedbackQuery,
    AgentFeedbackStats,
  } from '@lib/shared/models/system/agentFeedback';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import type { CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import FeedbackDescription from './feedbackDescription.vue';
  import FeedbackDrawer from './feedbackDrawer.vue';
  import FeedbackTags from './feedbackTags.vue';

  import { exportAgentFeedback, getAgentFeedbackList, getAgentFeedbackStats } from '@/api/modules';
  import { hasPermission } from '@/utils/permission';

  import { feedbackPeriod, recentDays } from './filters';

  const emit = defineEmits<{ recentCount: [total: number]; refreshRecent: [] }>();
  const { t } = useI18n();
  const message = useMessage();
  const tableRef = ref<InstanceType<typeof CrmTable>>();
  const privacyTooltip = ref<TooltipInst>();
  const keyword = ref('');
  const days = ref(recentDays);
  const periodOptions = [
    { value: 1, label: t('log.today') },
    ...[recentDays, 30, 90].map((value) => ({ value, label: t('system.business.feedback.recent', { days: value }) })),
    { value: 0, label: t('system.business.feedback.allTime') },
  ];
  const filters = shallowRef<AgentFeedbackFilter>({});
  const reason = ref<AgentFeedbackReason>();
  const stats = shallowRef<AgentFeedbackStats>();
  const reasonOptions = computed(() => [
    { value: undefined, label: t('common.all'), count: stats.value?.total },
    ...feedbackReasons.map((value) => ({
      value,
      label: t(feedbackReasonLabels[value]),
      count: stats.value?.counts[value],
    })),
  ]);
  const canReadConversation = computed(() => hasPermission('OPERATION_LOG:READ'));
  const hiddenColumns = computed(() => (canReadConversation.value ? [] : ['conversationTitle', 'operation']));
  const selected = shallowRef<AgentFeedbackItem>();
  const showDrawer = ref(false);
  const exporting = ref(false);

  function openConversation(row: AgentFeedbackItem) {
    selected.value = row;
    showDrawer.value = true;
  }

  const columns: CrmDataTableColumn<AgentFeedbackItem>[] = [
    {
      key: 'feedbackTime',
      title: t('system.business.feedback.time'),
      width: 154,
      minWidth: 154,
      render: (row) => dayjs(row.feedbackTime).format('YYYY-MM-DD HH:mm'),
    },
    {
      key: 'userName',
      title: t('system.business.feedback.user'),
      width: 92,
      ellipsis: { tooltip: true },
    },
    {
      key: 'reasons',
      title: t('aiChat.feedbackReasonTitle'),
      width: 156,
      render: (row) => h(FeedbackTags, { reasons: row.reasons }),
    },
    {
      key: 'description',
      title: () =>
        h('span', { class: 'flex items-center gap-[6px]' }, [
          t('system.business.feedback.description'),
          h(
            NTooltip,
            { ref: privacyTooltip, delay: 300, placement: 'top', showArrow: false },
            {
              trigger: () =>
                h(CrmIcon, {
                  'type': 'iconicon_help_circle',
                  'size': 16,
                  'class': 'cursor-help text-[var(--text-n4)] hover:text-[var(--primary-8)]',
                  'tabindex': 0,
                  'aria-label': t('aiChat.feedbackPrivacy'),
                  'onFocus': () => privacyTooltip.value?.setShow(true),
                  'onBlur': () => privacyTooltip.value?.setShow(false),
                }),
              default: () => t('aiChat.feedbackPrivacy'),
            }
          ),
        ]),
      width: 208,
      minWidth: 180,
      render: (row) => (row.description ? h(FeedbackDescription, { text: row.description, key: row.id }) : '—'),
    },
    {
      key: 'modelName',
      title: t('log.model'),
      width: 96,
      ellipsis: { tooltip: true },
    },
    {
      key: 'conversationTitle',
      title: t('system.business.feedback.conversation'),
      width: 104,
      ellipsis: { tooltip: true },
    },
    {
      key: 'operation',
      fixed: 'right',
      width: 92,
      render: (row) =>
        h(
          NButton,
          { text: true, type: 'primary', onClick: () => openConversation(row) },
          {
            default: () => t('system.business.feedback.view'),
          }
        ),
    },
  ];

  const failed = ref(false);
  let latestQuery: AgentFeedbackQuery;
  async function loadFeedback(query: AgentFeedbackQuery) {
    latestQuery = query;
    failed.value = false;
    try {
      return await getAgentFeedbackList(query);
    } catch {
      if (latestQuery === query) failed.value = true;
      return { list: [], total: 0, current: 1, pageSize: query.pageSize ?? 0 };
    }
  }

  const { propsRes, propsEvent, loadList, setLoadListParams } = useTable<AgentFeedbackItem>(loadFeedback, {
    columns,
    tableKey: TableKeyEnum.SYSTEM_AGENT_FEEDBACK,
    keepLatestQuery: true,
    containerClass: '.agent-feedback-table',
  });

  // 统计只受时间和说明关键词影响，切换原因时保留其余标签的计数。
  watch(filters, async (query, _, onCleanup) => {
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    const isRecent = days.value === recentDays && !query.keyword;
    stats.value = undefined;
    try {
      const result = await getAgentFeedbackStats(query, controller.signal);
      if (controller.signal.aborted) return;
      stats.value = result;
      if (isRecent) emit('recentCount', result.total);
    } catch {
      // 计数失败时显示占位符，保留可用的反馈列表。
    }
  });

  function selectReason(value?: AgentFeedbackReason) {
    reason.value = value;
    setLoadListParams({ ...filters.value, reason: value });
    tableRef.value?.scrollTo({ top: 0 });
    loadList();
  }

  function search(value = keyword.value) {
    filters.value = { ...feedbackPeriod(days.value), keyword: (value || '').trim() };
    selectReason(reason.value);
  }

  function clearFilters() {
    days.value = 0;
    keyword.value = '';
    reason.value = undefined;
    search();
  }

  async function download() {
    exporting.value = true;
    try {
      const file = await exportAgentFeedback({ ...filters.value, reason: reason.value });
      if (!file.type.includes('text/csv')) {
        message.error(t('common.exportFailed'));
        return;
      }
      downloadByteFile(file, `${t('system.business.tab.userFeedback')}_${dayjs().format('YYYYMMDD_HHmmss')}.csv`);
    } catch {
      message.error(t('common.exportFailed'));
    } finally {
      exporting.value = false;
    }
  }

  function refresh() {
    // 未筛选的近七天统计由列表直接回传，其他范围的页签计数需要单独刷新。
    if (days.value !== recentDays || keyword.value?.trim()) emit('refreshRecent');
    search();
  }

  watch(aiFeedbackRevision, refresh);
  onMounted(search);
</script>

<style scoped lang="less">
  .reason-filters {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 16px;
    :deep(.n-button[aria-pressed='true']) {
      box-shadow: inset 0 0 0 1px var(--primary-3);
    }
  }
</style>
