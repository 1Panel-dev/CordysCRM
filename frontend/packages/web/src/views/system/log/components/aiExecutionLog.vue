<template>
  <CrmCard no-content-bottom-padding hide-footer :special-height="64">
    <CrmTable
      ref="tableRef"
      v-bind="propsRes"
      class="crm-ai-execution-log-table"
      :row-class-name="rowClassName"
      :hidden-column-keys="hiddenColumns"
      @page-change="propsEvent.pageChange"
      @page-size-change="propsEvent.pageSizeChange"
      @sorter-change="propsEvent.sorterChange"
      @refresh="search"
    >
      <template #tableTop>
        <div class="log-filter">
          <n-input
            v-model:value="keyword"
            :placeholder="t('log.searchTask')"
            clearable
            @update:value="searchLater"
            @keydown.enter="search"
          >
            <template #prefix>
              <n-icon :component="SearchOutline" class="text-[var(--text-n3)]" />
            </template>
          </n-input>
          <CrmUserSelect
            v-model:value="operator"
            value-field="id"
            label-field="name"
            mode="remote"
            clearable
            filterable
            :placeholder="t('common.operator')"
            :fetch-api="getOperators"
            @change="search"
          />
          <n-select
            v-model:value="status"
            :options="statusOptions"
            :placeholder="t('log.aiExecutionLogStatus')"
            clearable
            @update:value="search"
          />
          <n-date-picker
            v-model:value="time"
            type="datetimerange"
            :is-date-disabled="isDateDisabled"
            :shortcuts="shortcuts"
            :aria-label="t('log.executionTime')"
            @update:value="selectRange"
          />
          <n-button class="outline--secondary" @click="reset">{{ t('common.reset') }}</n-button>
        </div>
      </template>
    </CrmTable>
  </CrmCard>

  <AiExecutionLogDetailDrawer
    v-if="selected"
    v-model:show="show"
    :row="selected"
    :has-previous="selectedIndex > 0"
    :has-next="selectedIndex >= 0 && selectedIndex + 1 < propsRes.data.length"
    @move="open(propsRes.data[selectedIndex + $event])"
    @cancel="selected = undefined"
  />
</template>

<script setup lang="ts">
  import { NButton, NDatePicker, NIcon, NInput, NSelect } from 'naive-ui';
  import { SearchOutline } from '@vicons/ionicons5';
  import { debounce } from 'lodash-es';
  import dayjs from 'dayjs';

  import { TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiExecutionLogItem, AiExecutionLogParams, AiExecutionLogStatus } from '@lib/shared/models/system/log';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import type { CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmUserSelect from '@/components/business/crm-user-select/index.vue';
  import AiExecutionLogDetailDrawer from './aiExecutionLogDetailDrawer.vue';
  import AiLogCopy from './aiLogCopy.vue';
  import AiLogStatus from './aiLogStatus.vue';

  import { getUserOptions } from '@/api/modules';
  import { aiExecutionLogList } from '@/api/modules/system/log';

  import { formatCount, formatLatency, formatTime, hasMetrics, operatorName } from './aiLog';

  defineProps<{
    isDateDisabled: (ts: number, type: 'start' | 'end', range: [number, number] | null) => boolean;
  }>();
  const { t } = useI18n();
  const tableRef = ref<InstanceType<typeof CrmTable>>();
  const keyword = ref('');
  const operator = ref<string | null>(null);
  const status = ref<AiExecutionLogStatus | null>(null);
  const statusOptions = [
    { label: t('common.success'), value: 'success' },
    { label: t('log.partial'), value: 'partial' },
    { label: t('common.fail'), value: 'failed' },
    { label: t('log.cancelled'), value: 'cancelled' },
  ];

  function defaultRange(): [number, number] {
    return [dayjs().subtract(1, 'month').valueOf(), Date.now()];
  }
  const time = ref(defaultRange());
  let customTime = false;
  const shortcuts = {
    [t('log.today')]: (): [number, number] => [dayjs().startOf('day').valueOf(), Date.now()],
    [t('common.lastSevenDays')]: (): [number, number] => [dayjs().subtract(7, 'day').valueOf(), Date.now()],
    [t('common.lastThirtyDays')]: (): [number, number] => [dayjs().subtract(30, 'day').valueOf(), Date.now()],
  };

  async function getOperators(params: { keyword?: string }) {
    const users = await getUserOptions(params);
    const auto = { id: 'auto', name: t('log.autoExecution') };
    return auto.name.includes(params.keyword?.trim() || '') ? [auto, ...users] : users;
  }

  const selected = shallowRef<AiExecutionLogItem>();
  const show = ref(false);

  function open(row: AiExecutionLogItem) {
    selected.value = row;
    show.value = true;
  }

  function rowClassName(row: AiExecutionLogItem) {
    return show.value && row.id === selected.value?.id ? 'log-selected' : '';
  }

  const columns: CrmDataTableColumn<AiExecutionLogItem>[] = [
    {
      title: t('system.business.globalTask.taskName'),
      key: 'name',
      width: 275,
      minWidth: 215,
      render: (row) => {
        const label = () => row.name || row.id;
        return h(CrmTableButton, { onClick: () => open(row) }, { default: label, trigger: label });
      },
    },
    {
      title: t('log.aiExecutionLogStatus'),
      key: 'status',
      width: 128,
      render: (row) => h(AiLogStatus, { status: row.status }),
    },
    {
      title: t('common.operator'),
      key: 'operatorName',
      width: 136,
      ellipsis: { tooltip: true },
      render: operatorName,
    },
    {
      title: t('log.tokenCost'),
      key: 'totalTokens',
      width: 120,
      render: (row) => formatCount(row.totalTokens),
    },
    {
      title: t('log.runId'),
      key: 'runId',
      width: 208,
      render: (row) =>
        row.runId
          ? h('div', { class: 'flex items-center gap-[8px]' }, [
              h('span', { class: 'one-line-text text-[13px] text-[var(--text-n2)]', title: row.runId }, row.runId),
              h(AiLogCopy, { compact: true, label: t('log.runId'), text: row.runId }),
            ])
          : '—',
    },
    {
      title: t('log.callCount'),
      key: 'callCount',
      width: 100,
      render: (row) => (hasMetrics(row) ? formatCount(row.callCount) : '—'),
    },
    {
      title: t('log.modelLatency'),
      key: 'totalLatencyMs',
      width: 112,
      render: (row) => (hasMetrics(row) ? formatLatency(row.totalLatencyMs) : '—'),
    },
    {
      title: t('log.executionTime'),
      key: 'callTime',
      width: 192,
      minWidth: 184,
      sortOrder: false,
      sorter: true,
      render: (row) => formatTime(row.callTime),
    },
  ];

  // 历史接口没有采集模型指标。首次加载到实测记录后保留指标列，避免滚动时重复扫描列表。
  const showMetrics = ref(false);
  const hiddenColumns = computed(() => (showMetrics.value ? ['runId'] : ['callCount', 'totalLatencyMs']));
  const { propsRes, propsEvent, loadList, setLoadListParams } = useTable<AiExecutionLogItem>(
    aiExecutionLogList,
    {
      showSetting: false,
      keepLatestQuery: true,
      columns,
      tableKey: TableKeyEnum.AI_EXECUTION_LOG,
      containerClass: '.crm-ai-execution-log-table',
    },
    (item) => {
      if (hasMetrics(item)) showMetrics.value = true;
      return item;
    }
  );
  const selectedIndex = computed(() => propsRes.value.data.findIndex((row) => row.id === selected.value?.id));

  function applyFilters() {
    show.value = false;
    if (!customTime) time.value = defaultRange();
    const params: AiExecutionLogParams = {
      operator: operator.value,
      status: status.value,
      keyword: keyword.value.trim(),
      startTime: time.value[0],
      endTime: time.value[1],
    };
    setLoadListParams(params);
    tableRef.value?.scrollTo({ top: 0 });
    loadList();
  }

  const searchLater = debounce(applyFilters, 350);

  function search() {
    searchLater.cancel();
    applyFilters();
  }

  function selectRange() {
    customTime = true;
    search();
  }

  function reset() {
    keyword.value = '';
    status.value = null;
    operator.value = null;
    customTime = false;
    search();
  }

  onMounted(search);
  onBeforeUnmount(() => searchLater.cancel());
</script>

<style scoped lang="less">
  .log-filter {
    display: grid;
    grid-template-columns: minmax(145px, 1.5fr) minmax(122px, 1fr) minmax(112px, 0.8fr) minmax(367px, 2fr) auto;
    gap: 10px;
  }
  .crm-ai-execution-log-table {
    :deep(.log-selected td) {
      background: var(--primary-7);
    }
    :deep(.log-selected td:first-child) {
      box-shadow: inset 3px 0 var(--primary-8);
    }
  }
</style>
