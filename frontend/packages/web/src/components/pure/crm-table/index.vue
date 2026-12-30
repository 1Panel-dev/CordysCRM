<template>
  <div
    ref="tableFullRef"
    class="relative flex h-full flex-col overflow-hidden"
    :class="[isFullScreen && !props.fullscreenTargetRef ? 'bg-[var(--text-n10)] px-[16px] pt-[16px]' : '', props.class]"
    @mousedown.capture="handleColumnResizeStart"
  >
    <BatchAction
      v-if="props.actionConfig"
      :select-row-count="checkedRowKeys.length"
      size="medium"
      :action-config="props.actionConfig"
      @clear="handleClear"
      @batch-action="handleBatchAction"
    >
      <template #actionLeft>
        <slot name="actionLeft"></slot>
      </template>
      <template #actionRight>
        <div class="flex items-center gap-[8px]">
          <slot name="actionRight"></slot>
          <ColumnSetting
            v-if="attrs.showSetting && props.actionConfig"
            :table-key="realTableKey"
            :disabled="!!notShowTable"
            :hidden-column-keys="props.hiddenColumnKeys"
            :no-pagination="props.noPagination"
            :aggregate-fields="aggregateFieldOptions"
            :saved-aggregate-fields="savedAggregateFields"
            @change-columns-setting="changeColumnsSetting"
            @change-aggregate-fields="saveAggregateFields"
          />

          <n-button
            v-if="!attrs.hiddenAllScreen && props.actionConfig"
            type="default"
            class="outline--secondary px-[8px]"
            @click="toggleFullScreen"
          >
            <CrmIcon
              class="text-[var(--text-n1)]"
              :type="isFullScreen ? 'iconicon_off_screen' : 'iconicon_full_screen_one'"
              :size="16"
            />
          </n-button>
          <n-button
            v-if="!attrs.hiddenRefresh"
            type="default"
            class="outline--secondary px-[8px]"
            @click="emit('refresh')"
          >
            <CrmIcon class="text-[var(--text-n1)]" type="iconicon_refresh" :size="16" />
          </n-button>
        </div>
      </template>
    </BatchAction>
    <div v-else class="mb-[16px] flex w-full items-center gap-[8px]">
      <div class="flex-1">
        <slot name="tableTop"></slot>
      </div>
      <div class="flex items-center gap-[8px]">
        <slot name="actionRight"></slot>
        <ColumnSetting
          v-if="attrs.showSetting && !props.actionConfig"
          :table-key="realTableKey"
          :hidden-column-keys="props.hiddenColumnKeys"
          :no-pagination="props.noPagination"
          :aggregate-fields="aggregateFieldOptions"
          :saved-aggregate-fields="savedAggregateFields"
          :disabled="!!notShowTable"
          @change-columns-setting="changeColumnsSetting"
          @change-aggregate-fields="saveAggregateFields"
        />
        <n-button
          v-if="!attrs.hiddenAllScreen && !props.actionConfig"
          type="default"
          class="outline--secondary px-[8px]"
          @click="toggleFullScreen"
        >
          <CrmIcon
            class="text-[var(--text-n1)]"
            :type="isFullScreen ? 'iconicon_off_screen' : 'iconicon_full_screen_one'"
            :size="16"
          />
        </n-button>
        <n-button
          v-if="!attrs.hiddenRefresh"
          type="default"
          class="outline--secondary px-[8px]"
          @click="emit('refresh')"
        >
          <CrmIcon class="text-[var(--text-n1)]" type="iconicon_refresh" :size="16" />
        </n-button>
      </div>
    </div>
    <slot name="view"></slot>
    <slot name="other"></slot>
    <template v-if="!props.notShowTable">
      <n-data-table
        ref="tableRef"
        v-bind="{ scrollX: scrollXWidth, ...$attrs }"
        v-model:checked-row-keys="checkedRowKeys"
        :on-unstable-column-resize="handleColumnResize"
        :columns="currentColumns as TableColumns"
        :row-key="getRowKey"
        flex-height
        :class="`${props.notShowTableFilter ? 'not-show-filter' : ''} ${
          attrs.showSetting ? crmTableLayoutClass : ''
        } flex-1`"
        :virtual-scroll="!props.notVirtualScroll"
        :virtual-scroll-x="props.virtualScrollX"
        :min-row-height="tableLineHeight"
        :header-height="tableLineHeight"
        :row-props="rowProps"
        :children-key="props.childrenKey"
        @update:sorter="handleSorterChange"
        @update:filters="handleFiltersChange"
        @update:checked-row-keys="handleCheck"
        @scroll="handleScroll"
      >
        <template #empty>
          <div class="w-full">
            <slot name="empty">
              <div class="flex items-center justify-center">
                <span class="text-[14px] text-[var(--text-n4)]">{{ t('common.noData') }}</span>
              </div>
            </slot>
          </div>
        </template>
      </n-data-table>
    </template>
    <div
      v-if="!attrs.hiddenTotal || (attrs.hiddenTotal && isFullScreen && props.noPagination) || hasFinished"
      class="flex shrink-0 flex-col"
      :class="{ 'crm-table-footer': showAggregateSummary || !showPagePagination }"
    >
      <AggregateSummary v-if="showAggregateSummary" :groups="summaryGroups" :values="displayAggregateValues" />
      <CrmPagination
        v-if="showPagePagination"
        :class="{ 'pt-[4px]': showAggregateSummary }"
        :item-count="(attrs.crmPagination as PaginationProps)?.itemCount"
        :page-size="(attrs.crmPagination as PaginationProps)?.pageSize"
        :page="(attrs.crmPagination as PaginationProps)?.page"
        show-total
        size="small"
        @handle-page-change="pageChange"
        @handle-page-size-change="pageSizeChange"
      >
        <slot name="totalRight"></slot>
      </CrmPagination>
      <div v-else class="flex h-[30px] text-center leading-[30px]">
        <div :class="`flex min-w-0 flex-1 items-center`">
          <div
            v-if="(!attrs.hiddenTotal || (attrs.hiddenTotal && isFullScreen)) && !attrs.customTotal"
            class="shrink-0"
          >
            {{ t('crmPagination.total', { count: (attrs.crmPagination as PaginationProps)?.itemCount }) }}
          </div>
          <slot name="totalRight"></slot>
        </div>
        <div
          v-if="hasFinished && !attrs.loading && !props.notShowTable"
          :class="`-ml-[24px] flex flex-1 items-start ${
            !(!attrs.hiddenTotal || (attrs.hiddenTotal && isFullScreen)) ? 'items-center justify-center' : 'items-start'
          }`"
        >
          {{ t('crmTable.tableScrollFinishedTip') }}
        </div>
        <div v-if="!attrs.hiddenBackToTop" class="flex items-center">
          <n-button size="small" type="primary" text class="text-btn-primary" @click="backToTop">
            <template #icon>
              <CrmIcon type="iconicon_backtop" :size="14" />
            </template>
            <div class="text-[14px]">{{ t('common.backToTop') }}</div>
          </n-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script lang="ts" setup>
  import { NButton, NCheckbox, NDataTable, NTooltip } from 'naive-ui';
  import { cloneDeep, isEqual } from 'lodash-es';

  import { OperatorEnum } from '@lib/shared/enums/commonEnum';
  import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
  import { SpecialColumnEnum, TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AggregateField, FilterConditionItem, SortParams, TableDraggedParams } from '@lib/shared/models/common';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmPagination from '@/components/pure/crm-pagination/index.vue';
  import {
    type AggregateFieldConfig,
    type AggregateValues,
    type CrmDataTableColumn,
    MAX_AGGREGATE_FIELDS,
    type PaginationType,
    type TableStorageConfigItem,
  } from '@/components/pure/crm-table/type';
  import CrmTagGroup from '@/components/pure/crm-tag-group/index.vue';
  import type { FormCreateField } from '@/components/business/crm-form-create/types';
  import AggregateSummary from './components/aggregateSummary.vue';
  import BatchAction from './components/batchAction.vue';
  import ColumnSetting from './components/columnSetting.vue';
  import FilterMenu from './components/filterMenu.vue';

  import useFullScreen from '@/hooks/useFullScreen';
  import useLocalForage from '@/hooks/useLocalForage';
  import useTableStore from '@/hooks/useTableStore';
  import { useAppStore } from '@/store';
  import useViewStore from '@/store/modules/view';
  import { hasAnyPermission } from '@/utils/permission';

  import { BatchActionConfig, BatchActionItem } from './type';
  import type {
    DataTableBaseColumn,
    DataTableFilterState,
    DataTableRowKey,
    DataTableSortState,
    PaginationProps,
  } from 'naive-ui';
  import type { FilterOption, InternalRowData, TableColumns } from 'naive-ui/es/data-table/src/interface';
  import { depx } from 'seemly';
  import Sortable from 'sortablejs';

  const appStore = useAppStore();
  const viewStore = useViewStore();

  const props = defineProps<{
    columns: CrmDataTableColumn[];
    tableRowKey?: string;
    actionConfig?: BatchActionConfig; // 批量操作
    notShowTable?: boolean; // 不展示表格
    notShowTableFilter?: boolean; // 不显示表头筛选
    draggable?: boolean; // 允许拖拽
    dragMoveValidator?: (fromRow: any, toRow: any) => boolean; // 拖拽限制
    notVirtualScroll?: boolean; // 不开启竖向虚拟滚动
    virtualScrollX?: boolean; // 是否开启横向虚拟滚动
    fullscreenTargetRef?: HTMLElement | null;
    class?: string; // 自定义样式类
    childrenKey?: string; // 子节点字段名
    hiddenColumnKeys?: string[]; // 仅运行时隐藏，不影响表头配置缓存
    noPagination?: boolean; // 不使用分页功能
    tableKey?: TableKeyEnum | string;
    aggregateFields?: FormCreateField[];
    defaultAggregateFields?: AggregateFieldConfig[];
    aggregateValues?: AggregateValues;
    showAggregateSummaryWithoutTable?: boolean;
  }>();
  const emit = defineEmits<{
    (e: 'aggregateFieldsChange', fields: AggregateField[]): void;
    (e: 'pageChange', value: number): void;
    (e: 'pageSizeChange', value: number): void;
    (e: 'filterChange', value: FilterConditionItem[]): void;
    (e: 'batchAction', value: ActionsItem): void;
    (e: 'sorterChange', value: SortParams): void;
    (e: 'rowKeyChange', keys: DataTableRowKey[], rows: InternalRowData[]): void;
    (e: 'drag', params: TableDraggedParams): void;
    (e: 'refresh'): void;
  }>();
  const attrs = useAttrs();
  const { t } = useI18n();
  const tableStore = useTableStore();
  const { getItem, setItem } = useLocalForage();

  const tableFullRef = ref<HTMLElement | null>(null);
  const tableRef = ref();
  const pendingColumnWidths = new Map<string, number>();
  let previousColumnsWithoutWidth: CrmDataTableColumn[] | undefined;
  let pendingSortScrollLeft: number | null = null;
  // 实际使用的全屏目标
  const actualTargetRef = computed<HTMLElement | null>(() => {
    return props.fullscreenTargetRef ?? tableFullRef.value;
  });

  const { toggleFullScreen, isFullScreen } = useFullScreen(actualTargetRef, !!attrs.hiddenAllScreen);

  function scrollTo(options: { top?: number; left?: number }) {
    tableRef.value?.scrollTo(options);
  }

  const realTableKey = computed(() => props.tableKey || (attrs.tableKey as TableKeyEnum));
  const savedAggregateFields = ref<AggregateFieldConfig[]>([]);
  watch(
    [realTableKey, () => props.defaultAggregateFields],
    async ([tableKey, defaults], _, onCleanup) => {
      let stale = false;
      onCleanup(() => {
        stale = true;
      });
      const fields = tableKey ? await tableStore.getAggregateFields(tableKey, defaults) : [];
      if (!stale) savedAggregateFields.value = fields;
    },
    { immediate: true }
  );

  async function saveAggregateFields(fields: AggregateFieldConfig[]) {
    const tableKey = realTableKey.value;
    await tableStore.setAggregateFields(tableKey, fields);
    if (tableKey === realTableKey.value) savedAggregateFields.value = fields;
  }

  const supportsAggregate = computed(() => props.aggregateValues !== undefined);
  const aggregateFieldOptions = computed(() => {
    if (!supportsAggregate.value) return undefined;
    const fields = props.aggregateFields?.filter(
      (field) =>
        field.readable &&
        !field.resourceFieldId &&
        !field.subTableFieldId &&
        ([FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.STATISTIC].includes(field.type) ||
          // 系统金额公式对应数值列，历史配置可能没有声明结果格式。
          (field.type === FieldTypeEnum.FORMULA &&
            (field.businessKey === 'amount' || field.formulaResultFormat === 'number')))
    );
    return fields ?? [];
  });

  const summaryGroups = computed(() => {
    const groups = savedAggregateFields.value.flatMap((config) => {
      if (config.selected === false) return [];
      const field = aggregateFieldOptions.value?.find((item) => (item.businessKey || item.id) === config.fieldId);
      return field && config.methods.length ? [{ ...config, name: field.name }] : [];
    });
    return groups.slice(0, MAX_AGGREGATE_FIELDS);
  });

  const showAggregateSummary = computed(
    () => summaryGroups.value.length > 0 && (!props.notShowTable || props.showAggregateSummaryWithoutTable)
  );

  watch(summaryGroups, (groups) => {
    emit(
      'aggregateFieldsChange',
      groups.map(({ fieldId, methods }) => ({ fieldId, methods }))
    );
  });

  function handleFiltersChange(filters: DataTableFilterState, initiatorColumn: DataTableBaseColumn) {
    if (!attrs.showPagination) return;
    const filterList = Object.entries(filters)
      .filter(([, value]) => (value as string[])?.length > 0)
      .map(([key, value]) => ({
        name: key,
        value,
        multipleValue:
          initiatorColumn.key === key ? !!(initiatorColumn as CrmDataTableColumn).filterMultipleValue : undefined,
        operator: OperatorEnum.IN,
        type: (initiatorColumn as CrmDataTableColumn).filedType,
      }));
    scrollTo({
      top: 0,
    });
    emit('filterChange', filterList);
  }
  const checkedRowKeys = defineModel<DataTableRowKey[]>('checkedRowKeys', { default: [] });

  function getRowKey(rowData: Record<string, any>) {
    return props.tableRowKey ? rowData[props.tableRowKey] : rowData.id;
  }

  function handleClear() {
    checkedRowKeys.value = [];
  }

  const selectedRows = ref<InternalRowData[]>([]);

  // 保留跨页勾选的行，当前页优先使用刷新后的数据。
  function getCheckedRows(keys: DataTableRowKey[], rows: InternalRowData[]) {
    const checked = new Set(keys);
    const result = new Map<DataTableRowKey, InternalRowData>();
    [...selectedRows.value, ...rows].forEach((row) => {
      if (row && checked.has(getRowKey(row))) {
        result.set(getRowKey(row), row);
      }
    });
    return Array.from(result.values());
  }

  function handleCheck(rowKeys: DataTableRowKey[], rows: InternalRowData[]) {
    selectedRows.value = getCheckedRows(rowKeys, rows);
    emit('rowKeyChange', rowKeys, selectedRows.value);
  }

  function updateSelection(keys: DataTableRowKey[]) {
    checkedRowKeys.value = keys;
    handleCheck(keys, (attrs.data ?? []) as InternalRowData[]);
  }

  watch(checkedRowKeys, (keys) => {
    if (!keys.length) {
      selectedRows.value = [];
    }
  });

  function handleBatchAction(item: BatchActionItem) {
    if (item.onBatchSelect) {
      item.onBatchSelect(getCheckedRows(checkedRowKeys.value, (attrs.data ?? []) as InternalRowData[]));
      return;
    }
    emit('batchAction', item);
  }

  const checkFilterMap = ref<Record<string, (string | number)[]>>({});
  const currentColumns = ref<CrmDataTableColumn[]>([]);

  // 处理排序和过滤图标
  function sorterAndFilterColumn(column: CrmDataTableColumn) {
    // 排序图标处理
    const sorterColumn = column.sorter
      ? {
          renderSorterIcon: (options: { order: 'descend' | 'ascend' | false }) => {
            return h('div', [
              h(CrmIcon, {
                type: 'iconicon_chevron_up',
                class: 'h-[8px] sort-up-icon',
                color: options.order === 'ascend' ? 'var( --primary-8)' : 'var(--text-n2)',
              }),
              h(CrmIcon, {
                type: 'iconicon_chevron_down',
                class: 'h-[8px] sort-down-icon',
                color: options.order === 'descend' ? 'var( --primary-8)' : 'var(--text-n2)',
              }),
            ]);
          },
        }
      : {};

    // 过滤图标处理
    const filterColumn = column.filter
      ? {
          renderFilterIcon: (options: { active: boolean; show: boolean }) => {
            return h(CrmIcon, {
              type: 'iconicon_filter',
              size: 16,
              color: options.active ? 'var( --primary-8)' : 'var(--text-n2)',
            });
          },
          renderFilterMenu: (actions: { hide: () => void }) => {
            return h(FilterMenu, {
              'filterOptions': column.filterOptions as unknown as FilterOption[],
              'columnKey': column.key as string,
              'filterApiKey': column?.remoteFilterApiKey,
              'filters': checkFilterMap.value, // 初始值
              'onUpdate:filters': (val) => {
                checkFilterMap.value = val;
              },
              'onReset': (filters: DataTableFilterState) => {
                tableRef.value?.filter(filters);
                handleFiltersChange(filters, column as DataTableBaseColumn);
                actions.hide();
              },
              'onFilter': (filters: DataTableFilterState) => {
                tableRef.value?.filter(filters);
                handleFiltersChange(filters, column as DataTableBaseColumn);
                actions.hide();
              },
            });
          },
        }
      : {};

    return { ...sorterColumn, ...filterColumn };
  }

  // 计算文本宽度
  function getTextWidth(text: string, fontSize = 14) {
    const span = document.createElement('span');
    span.style.visibility = 'hidden';
    span.style.position = 'absolute';
    span.style.fontSize = `${fontSize}px`;
    span.style.fontWeight = '500';
    span.style.whiteSpace = 'nowrap';
    span.style.fontFamily = "'Helvetica Neue', Arial, 'PingFang SC', 'Source Han Serif'";
    span.innerText = text;
    document.body.appendChild(span);
    const width = span.offsetWidth;
    document.body.removeChild(span);
    return width;
  }

  // 计算列的最小宽度
  function calculateColumnMinWidth(column: CrmDataTableColumn) {
    // 计算标题文本宽度
    const title = typeof column.title === 'string' ? column.title : (column.key as string);
    const textWidth = getTextWidth(title);
    // 增加图标空间
    const iconSpace = (column.sorter ? 23 : 0) + (column.filter ? 24 : 0);

    // 计算总宽度 = 文本宽度 + 图标空间 + 左右padding(各16px)
    return Math.ceil(textWidth + iconSpace + 32);
  }

  async function loadColumns() {
    const specialColumnsKeys = [SpecialColumnEnum.DRAG, SpecialColumnEnum.SELECTION, SpecialColumnEnum.ORDER];
    const hasSelectedColumn = props.columns.find((e) => e.type === SpecialColumnEnum.SELECTION);
    const hasOrderColumn = props.columns.find((e) => e.key === SpecialColumnEnum.ORDER);
    const hasDisabledColumn = props.columns.find(
      (e) => e.columnSelectorDisabled && !specialColumnsKeys.includes(e.key as SpecialColumnEnum)
    );
    const dragColumn: CrmDataTableColumn[] = props.draggable
      ? [
          {
            title: '',
            key: SpecialColumnEnum.DRAG,
            width: 40,
            fixed: 'left',
            resizable: false,
          },
        ]
      : [];
    const hasPermission = hasAnyPermission((attrs?.permission || []) as string[]);
    const propsColumns = props.columns.filter(
      (c) =>
        c.key !== SpecialColumnEnum.DRAG && c.type !== SpecialColumnEnum.SELECTION && c.key !== SpecialColumnEnum.ORDER
    );

    if (hasDisabledColumn) {
      const disabledIndex = propsColumns.indexOf(hasDisabledColumn);
      if (disabledIndex > -1) {
        propsColumns.splice(disabledIndex, 1);
      }
    }

    const specialColumns = [
      ...dragColumn,
      ...(hasPermission && hasSelectedColumn ? [hasSelectedColumn] : []),
      ...(hasOrderColumn ? [hasOrderColumn] : []),
      ...(hasDisabledColumn ? [hasDisabledColumn] : []),
    ];

    // 将render去掉，防止报错
    let columns = specialColumns.concat(propsColumns);
    columns = cloneDeep(columns).map((column: CrmDataTableColumn) => {
      const _col = { ...column };
      Object.keys(_col).forEach((key) => {
        if (typeof _col[key as keyof CrmDataTableColumn] === 'function') {
          delete _col[key as keyof CrmDataTableColumn];
        }
      });
      return _col;
    });
    if (realTableKey.value && props.columns.length) {
      // 判断 props.columns.length 避免接口报错导致 columns 是空的写入本地存储数据
      await tableStore.initColumn(realTableKey.value, columns);
    }
    if (attrs.showSetting) {
      columns = await tableStore.getShowInTableColumns(realTableKey.value);
    } else if (realTableKey.value) {
      const storedColumns = await getItem<TableStorageConfigItem>(realTableKey.value);
      const storedWidths = new Map(
        (storedColumns?.column ?? []).map((column) => [String(column.key), column.width] as const)
      );
      columns = columns.map((column) => ({
        ...column,
        width: storedWidths.get(String(column.key)) ?? column.width,
      }));
    }
    const hiddenColumnKeys = new Set(props.hiddenColumnKeys);
    columns = columns.filter((column) => !hiddenColumnKeys.has(String(column.key)));

    currentColumns.value = columns.map((column) => {
      const defaultRender = (row: Record<string, any>) =>
        row[column.key as string] === undefined ||
        row[column.key as string] === null ||
        row[column.key as string] === ''
          ? '-'
          : row[column.key as string];
      // 缓存不保存函数，渲染时从原始列配置恢复。
      const sourceColumn = props.columns.find((item) => item.key === column.key);
      let render = sourceColumn?.render || defaultRender;
      const disabled = sourceColumn?.disabled;
      const selectTooltip = sourceColumn?.selectTooltip;

      if (column.isTag) {
        render = (row: Record<string, any>) =>
          row[column.key as string]?.length
            ? h(CrmTagGroup, {
                tags: row[column.key as string] || [],
                ...column.tagGroupProps,
              })
            : '-';
      }

      if (column.key === SpecialColumnEnum.DRAG) {
        render = () =>
          h(
            'div',
            { class: 'crm-table-data-draggable-handle' },
            h(CrmIcon, {
              type: 'iconicon_move',
              size: 14,
              class: 'sort-handle text-[var(--text-n4)]',
            })
          );

        return {
          ...column,
          render,
        };
      }

      // 选择列
      if (column.type === SpecialColumnEnum.SELECTION) {
        if (selectTooltip) {
          return {
            title: () => {
              // 计算可选择的行的ID（排除disabled的行）
              const selectableRowIds: string[] = (attrs.data as [])
                .filter((row: Record<string, any>) => !disabled || !disabled(row))
                .map((row: Record<string, any>) => row.id);

              // 计算已选中的可选项
              const selectedSelectableCount = selectableRowIds.filter((id) =>
                checkedRowKeys.value?.includes(id)
              ).length;

              return h(NCheckbox, {
                checked: selectableRowIds.length > 0 && selectedSelectableCount === selectableRowIds.length,
                indeterminate: selectedSelectableCount > 0 && selectedSelectableCount < selectableRowIds.length,
                disabled: selectableRowIds.length === 0,
                onUpdateChecked: (val: boolean) => {
                  const currentSelected = new Set(checkedRowKeys.value || []);
                  if (val) {
                    selectableRowIds.forEach((id) => currentSelected.add(id));
                  } else {
                    selectableRowIds.forEach((id) => currentSelected.delete(id));
                  }
                  updateSelection(Array.from(currentSelected));
                },
              });
            },
            key: SpecialColumnEnum.SELECTION,
            fixed: 'left',
            width: 46,
            titleAlign: 'center',
            render: (row: Record<string, any>) => {
              const isDisabled = disabled?.(row);
              const showTooltip = selectTooltip?.showTooltip?.(row) && isDisabled;
              const checkbox = h(NCheckbox, {
                disabled: isDisabled,
                checked: checkedRowKeys.value?.includes(row.id),
                onUpdateChecked: (checked: boolean) => {
                  // 处理行选择变化
                  const newSelected = new Set(checkedRowKeys.value || []);
                  if (checked) {
                    newSelected.add(row.id);
                  } else {
                    newSelected.delete(row.id);
                  }
                  updateSelection(Array.from(newSelected));
                },
              });

              return showTooltip
                ? h(NTooltip, {}, { trigger: () => checkbox, default: () => selectTooltip?.tooltipText })
                : checkbox;
            },
          };
        }
        return {
          ...column,
          width: 46,
          titleAlign: 'center',
          disabled,
        };
      }
      // 操作列
      if (column.key === SpecialColumnEnum.OPERATION) {
        return {
          ...column,
          resizable: false,
          title: t('common.operation'),
          render,
        };
      }

      // 代码定义的初始化列宽
      const codeMinWidth = propsColumns.find((e) => e.key === column.key)?.minWidth;
      const minWidth = depx(codeMinWidth ?? column.minWidth ?? 0) || calculateColumnMinWidth(column);
      // Naive UI 按 width 累加固定列偏移，缓存宽度不足时只校正本次渲染的列宽。
      const width = Math.max(depx(column.width ?? 0) || 0, minWidth);
      return {
        ...column,
        ...sorterAndFilterColumn(column),
        title: typeof sourceColumn?.title === 'function' ? sourceColumn.title : column.title,
        titleAlign: 'left',
        resizable: column.resizable !== undefined ? column.resizable : true,
        render,
        width,
        minWidth,
        maxWidth: Math.max(300, minWidth),
      };
    });
  }

  let columnsReady: Promise<void>;
  function initColumn() {
    columnsReady = loadColumns();
    return columnsReady;
  }

  const displayAggregateValues = computed<AggregateValues | undefined>(() => {
    if (props.notShowTable || !checkedRowKeys.value.length || !summaryGroups.value.length) {
      return props.aggregateValues;
    }
    const checkedKeys = new Set(checkedRowKeys.value);
    const rows = (attrs.data ?? []) as InternalRowData[];
    const checkedRows = rows.filter((row) => checkedKeys.has(getRowKey(row)));

    return Object.fromEntries(
      summaryGroups.value.map(({ fieldId }) => {
        let sum = 0;
        let count = 0;
        let min: number | null = null;
        let max: number | null = null;
        checkedRows.forEach((row) => {
          const raw = (row.aggregateSourceValues as Record<string, unknown> | undefined)?.[fieldId];
          if (typeof raw !== 'number' && (typeof raw !== 'string' || !raw.trim())) return;
          const value = Number(
            typeof raw === 'string' && /^-?\d{1,3}(?:,\d{3})+(?:\.\d+)?$/.test(raw) ? raw.replace(/,/g, '') : raw
          );
          if (!Number.isFinite(value)) return;
          count += 1;
          sum += value;
          min = min === null ? value : Math.min(min, value);
          max = max === null ? value : Math.max(max, value);
        });
        return [fieldId, { SUM: sum, AVG: count ? sum / count : 0, MIN: min, MAX: max }];
      })
    );
  });

  const crmTableLayoutClass = ref('');
  const layOut = ref<string>('');
  async function initLayoutType() {
    if (attrs.showSetting) {
      const layout = await tableStore.getTableLineHeight(realTableKey.value);
      layOut.value = layout;
      crmTableLayoutClass.value = layout === 'compact' ? 'crm-data-table-compact' : 'crm-data-table-loose';
    }
  }

  const paginationType = ref<PaginationType>();
  const showPagePagination = computed(
    () => paginationType.value === 'pagePagination' && !props.noPagination && !props.notShowTable
  );
  async function initPaginationType(load: boolean = false) {
    if (attrs.showSetting) {
      paginationType.value = await tableStore.getTablePaginationType(realTableKey.value);
      if (load) {
        // 切换分页类型时，重置页码到1
        scrollTo({
          top: 0,
        });
        emit('refresh');
      }
    } else {
      // 默认使用滚动分页
      paginationType.value = 'scrollPagination';
    }
  }

  const tableLineHeight = computed(() => {
    if (attrs.showSetting) {
      return layOut.value === 'compact' ? 36 : 46;
    }
    return 46;
  });

  const rowProps = (_rowData: object, _rowIndex: number) => {
    return {
      'style': {
        height: layOut.value === 'compact' ? '36px' : '46px',
      },
      'data-id': getRowKey(_rowData),
    };
  };

  function changeColumnsSetting() {
    initColumn();
    initLayoutType();
    initPaginationType(true);
  }

  function handleColumnResizeStart(event: MouseEvent) {
    const { target } = event;
    if (target instanceof Element && target.closest('[data-data-table-resizable]')) {
      pendingColumnWidths.clear();
    }
  }

  function handleColumnResize(_resizedWidth: number, limitedWidth: number, column: DataTableBaseColumn) {
    if (column.key !== undefined && Number.isFinite(limitedWidth) && limitedWidth > 0) {
      const currentColumn = currentColumns.value.find((item) => item.key === column.key);
      if (currentColumn) currentColumn.width = limitedWidth;
      pendingColumnWidths.set(String(column.key), Math.round(limitedWidth));
    }
  }

  async function saveResizedColumnWidths() {
    if (!realTableKey.value || !pendingColumnWidths.size) return;

    const resizedWidths = new Map(pendingColumnWidths);
    pendingColumnWidths.clear();
    const tableColumnsMap = await getItem<TableStorageConfigItem>(realTableKey.value);
    if (!tableColumnsMap) return;

    let hasChanges = false;
    resizedWidths.forEach((width, key) => {
      const column = tableColumnsMap.column.find((item) => String(item.key) === key);
      const currentWidth = Number.parseFloat(String(column?.width ?? ''));
      if (column && width !== Math.round(currentWidth)) {
        column.width = width;
        hasChanges = true;
      }
    });
    if (hasChanges) await setItem(realTableKey.value, tableColumnsMap);
  }

  watch(
    () => props.columns,
    async (columns) => {
      const columnsWithoutWidth = cloneDeep(columns).map((column) => {
        delete column.width;
        return column;
      });
      if (previousColumnsWithoutWidth && isEqual(previousColumnsWithoutWidth, columnsWithoutWidth)) return;
      previousColumnsWithoutWidth = cloneDeep(columnsWithoutWidth);
      await initColumn();
      initLayoutType();
      initPaginationType();
    },
    { deep: true, immediate: true }
  );

  watch(
    () => props.hiddenColumnKeys,
    () => initColumn(),
    { deep: true }
  );

  onMounted(() => window.addEventListener('mouseup', saveResizedColumnWidths));
  onBeforeUnmount(() => {
    window.removeEventListener('mouseup', saveResizedColumnWidths);
  });

  watch(
    () => props.notShowTableFilter,
    (val: boolean) => {
      if (val) {
        checkFilterMap.value = {};
        tableRef.value?.filter(null);
      }
    }
  );

  let sortRevision = 0;
  function handleSorterChange(sorter?: DataTableSortState) {
    sortRevision += 1;
    currentColumns.value.forEach((column) => {
      if (column.sortOrder === undefined) return;
      if (!sorter) {
        column.sortOrder = false;
        return;
      }
      if (column.key === sorter.columnKey) {
        column.sortOrder = sorter.order;
      } else {
        column.sortOrder = false;
      }
    });
    let sortOrder = '';
    if (sorter?.order === 'ascend') {
      sortOrder = 'asc';
    } else if (sorter?.order === 'descend') {
      sortOrder = 'desc';
    }
    if (!attrs.showPagination) return;
    const scrollLeft =
      tableFullRef.value?.querySelector<HTMLElement>('.n-data-table-base-table-body .n-scrollbar-container')
        ?.scrollLeft ?? 0;
    pendingSortScrollLeft = scrollLeft;
    scrollTo({
      top: 0,
      left: scrollLeft,
    });
    emit('sorterChange', !sorter?.order ? {} : { name: sorter.columnKey as string, type: sortOrder });
  }

  async function setColumnSort(viewId: string, options?: { waitForColumns?: boolean; isCurrent?: () => boolean }) {
    const revision = sortRevision;
    const restoreSort = async () => {
      const sortObj = await viewStore.getViewSort(realTableKey.value, viewId);
      // 等待列或缓存时用户已经手动排序，优先保留用户的选择。
      if (options?.waitForColumns && revision !== sortRevision) return;
      if (options?.isCurrent && !options.isCurrent()) return;
      if (sortObj && Object.keys(sortObj).length) {
        handleSorterChange({
          columnKey: sortObj.name as string,
          order: sortObj?.type === 'desc' ? 'descend' : 'ascend',
          sorter: true,
        });
      } else {
        handleSorterChange();
      }
    };
    if (options?.waitForColumns) {
      await nextTick();
      await columnsReady;
      await restoreSort();
    } else {
      // 切换视图时可能重新生成列，保留原有的延迟恢复逻辑。
      setTimeout(restoreSort, 300);
    }
  }

  const hasFinished = ref(false);
  // 内容未超出容器或已滚动到底部时加载下一页
  function loadNextPageIfNeeded(target: HTMLElement) {
    if (paginationType.value !== 'scrollPagination') return;
    const pagination = attrs.crmPagination as any;
    hasFinished.value = false;
    const isNotScrollable = target.scrollHeight <= target.clientHeight;
    const isNearBottom = target.scrollHeight - target.scrollTop - target.clientHeight <= 40;
    if ((isNotScrollable || isNearBottom) && pagination && !attrs.loading) {
      if (pagination.itemCount > pagination.page * pagination.pageSize) {
        emit('pageChange', pagination.page + 1);
      } else {
        hasFinished.value = true;
      }
    }
  }

  function getTableBodyElement() {
    return (
      tableFullRef.value?.querySelector<HTMLElement>('.n-data-table-base-table-body .v-vl') ??
      tableFullRef.value?.querySelector<HTMLElement>('.n-data-table-base-table-body') ??
      null
    );
  }

  function checkScrollPagination() {
    const target = getTableBodyElement();
    if (target) loadNextPageIfNeeded(target);
  }

  function handleScroll(e: Event) {
    loadNextPageIfNeeded(e.target as HTMLElement);
  }

  function pageChange(page: number) {
    emit('pageChange', page);
    nextTick(() => {
      scrollTo({
        top: 0,
      });
    });
  }

  function pageSizeChange(pageSize: number) {
    emit('pageSizeChange', pageSize);
    nextTick(() => {
      scrollTo({
        top: 0,
      });
    });
  }

  const sortable = ref();
  function initSortable(el: HTMLElement) {
    sortable.value = Sortable.create(el, {
      ghostClass: 'sortable-ghost',
      handle: '.crm-table-data-draggable-handle',
      setData(dataTransfer: any) {
        dataTransfer.setData('Text', '');
      },
      onMove: (evt) => {
        if (!props.dragMoveValidator) return true;
        const draggedEl = evt.dragged as HTMLElement;
        const relatedEl = evt.related as HTMLElement;
        const children = Array.from(evt.from.children); // 所有 row（tr）
        const data = attrs.data as any[];
        const fromRow = data[children.indexOf(draggedEl)];
        const toRow = data[children.indexOf(relatedEl)];
        return props.dragMoveValidator(fromRow, toRow);
      },
      onEnd: (e: any) => {
        const { oldIndex, newIndex, item, to } = e;
        const draggedEl = item as HTMLElement;
        const draggedId = draggedEl.dataset.id;

        if (!draggedId) return;

        const newOrderEls = Array.from(to.children) as HTMLElement[];
        const newIds = newOrderEls.map((childrenEl) => childrenEl.dataset.id);

        let targetId: string | undefined;
        let moveMode: 'AFTER' | 'BEFORE' = 'BEFORE';

        // 优先取后一项作为目标
        const nextId = newIds[newIndex + 1];
        const prevId = newIds[newIndex - 1];

        if (nextId) {
          targetId = nextId;
          moveMode = 'BEFORE';
        } else if (prevId) {
          targetId = prevId;
          moveMode = 'AFTER';
        }

        if (targetId) {
          emit('drag', {
            targetId,
            moveId: draggedId,
            moveMode,
            orgId: appStore.orgId,
            oldIndex,
            newIndex,
          });
        }
      },
    });
  }
  async function setDraggerSort() {
    if (props.notVirtualScroll) {
      const el = tableRef.value?.$el?.querySelector('.n-data-table tbody');
      if (el) {
        initSortable(el);
      }
    } else {
      const observer = new MutationObserver((mutations, obs) => {
        const el = tableRef.value?.$el?.querySelector('.n-data-table tbody');
        if (el) {
          obs.disconnect();
          initSortable(el);
        }
      });

      observer.observe(tableRef.value.$el, {
        childList: true,
        subtree: true,
      });
    }
  }

  function ensureDraggable() {
    if (!props.draggable) return;

    nextTick(() => {
      if (sortable.value) {
        sortable.value.destroy();
        sortable.value = null;
      }
      setDraggerSort();
    });
  }

  watch([() => attrs.data, () => props.draggable], async () => {
    ensureDraggable();
    if (pendingSortScrollLeft === null) return;
    const scrollLeft = pendingSortScrollLeft;
    await nextTick();
    scrollTo({ left: scrollLeft });
    pendingSortScrollLeft = null;
  });

  watch(
    () => isFullScreen.value,
    (val) => {
      if (!val) {
        // 移除表格容器的 currentWidth 样式，避免全屏切换后表格宽度异常
        tableFullRef.value?.querySelector('.n-scrollbar-container')?.removeAttribute('style');
      }
      nextTick(checkScrollPagination);
    }
  );

  // 数据加载完成后，若内容仍未超出容器则继续加载下一页
  watch([() => attrs.data, () => attrs.loading], ([, loading]) => {
    if (!loading) nextTick(checkScrollPagination);
  });

  onMounted(() => {
    ensureDraggable();
  });

  const scrollXWidth = computed(() =>
    currentColumns.value.reduce((total, column) => total + (depx(column.width ?? 0) || 0), 0)
  );

  function backToTop() {
    scrollTo({ top: 0 });
  }

  defineExpose({
    scrollTo,
    setColumnSort,
    clearCheckedRowKeys: handleClear,
    isFullScreen,
  });
</script>

<style lang="less">
  .n-data-table-th--fixed-left {
    background-color: var(--text-n10) !important;
    pointer-events: auto;
  }

  // 缩小表头区域触发排序，减少拖拽列宽触发排序：官方推荐解决方案：不在排序按钮附近放置拖拽手柄，手动规避冲突区域
  .n-data-table-th {
    pointer-events: none;
    .n-data-table-th__title-wrapper {
      pointer-events: auto;
      .n-data-table-th__title {
        .n-ellipsis {
          max-width: 300px;
        }
      }
    }
    .n-data-table-resize-button {
      pointer-events: auto;
    }
    .n-data-table-filter {
      pointer-events: auto;
    }
    &.n-data-table-th--selection {
      pointer-events: auto;
    }
  }
</style>

<style lang="less" scoped>
  :deep(.sort-up-icon) {
    transform: translateY(4px);
  }
  :deep(.sort-down-icon) {
    transform: translateY(-11px);
  }
  .n-data-table :deep(.n-data-table-th__title-wrapper .n-data-table-th__title) {
    flex-shrink: 1 !important;
    .n-ellipsis {
      max-width: 100%;
    }
  }
  .not-show-filter {
    :deep(.n-data-table-filter) {
      display: none;
    }
  }
  :deep(.n-data-table-td[data-col-key='order']) {
    padding-right: 0;
  }
  :deep(.n-data-table-td) {
    vertical-align: middle;
  }
  .crm-table-footer {
    position: sticky;
    bottom: 0;
    left: 0;
    z-index: 999;
    width: 100%;
    border-radius: 4px 4px 12px 12px;
    background: var(--text-n10);
    box-shadow: 0 -4px 10px rgb(100 103 103 / 5%);
  }
</style>
