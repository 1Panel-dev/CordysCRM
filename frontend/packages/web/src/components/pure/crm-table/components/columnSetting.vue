<template>
  <n-popover
    v-model:show="popoverVisible"
    trigger="click"
    placement="bottom-end"
    class="crm-table-column-setting-popover"
    @update:show="handleUpdateShow"
  >
    <template #trigger>
      <n-button
        :ghost="popoverVisible"
        :type="popoverVisible ? 'primary' : 'default'"
        :disabled="disabled"
        class="outline--secondary px-[8px]"
      >
        <CrmIcon
          type="iconicon_set_up"
          :class="`cursor-pointer ${popoverVisible ? 'text-[var(--primary-8)]' : ''}`"
          :size="16"
        />
      </n-button>
    </template>
    <div class="mb-[4px] p-[8px]">
      <n-radio-group v-model:value="layoutType" name="layoutType" size="small">
        <n-radio-button v-for="e in layoutTypeList" :key="e.value" :value="e.value" :label="e.label" />
      </n-radio-group>
    </div>
    <n-scrollbar class="my-[4px] max-h-[416px] max-w-[340px] px-[4px]">
      <div v-if="layoutType === 'columnHeaderSet'">
        <div class="mb-[4px] flex h-[24px] items-center justify-between pr-[8px] text-[12px]">
          <div class="one-line-text font-medium text-[var(--text-n1)]">
            {{ t('crmTable.columnSetting.tableHeaderDisplaySettings') }}
          </div>
          <n-button text type="primary" size="tiny" :disabled="!hasChange" @click="handleReset">
            {{ t('crmTable.columnSetting.resetDefault') }}
          </n-button>
        </div>
        <div
          v-for="element in notAllowSortCachedColumns"
          :key="element.key"
          class="crm-table-column-setting-item pr-[8px]"
        >
          <div class="flex flex-1 items-center gap-[8px] overflow-hidden">
            <CrmIcon type="iconicon_move" class="cursor-not-allowed text-[var(--text-n6)]" :size="12" />
            <CrmIcon
              :type="element.fixed ? 'iconicon_pin_filled' : 'iconicon_pin'"
              :class="`${element.columnSelectorDisabled ? 'cursor-not-allowed' : 'cursor-pointer'} ${
                element.fixed ? 'text-[var(--primary-8)]' : 'text-[var(--text-n1)]'
              }`"
              :size="12"
            />
            <n-tooltip trigger="hover" placement="top">
              <template #trigger>
                <span class="one-line-text ml-[8px] text-[12px]">
                  {{ t(element.title as string) }}
                </span>
              </template>
              {{ t(element.title as string) }}
            </n-tooltip>
          </div>
          <n-switch
            v-model:value="element.showInTable"
            :disabled="element.columnSelectorDisabled"
            size="small"
            :rubber-band="false"
            @update:value="handleChange"
          />
        </div>

        <VueDraggable v-model="allowSortCachedColumns" handle=".sort-handle" @change="handleChange">
          <div v-for="element in allowSortCachedColumns" :key="element.key" class="crm-table-column-setting-item">
            <div class="flex flex-1 items-center gap-[8px] overflow-hidden">
              <CrmIcon type="iconicon_move" class="sort-handle cursor-move text-[var(--text-n4)]" :size="12" />
              <CrmIcon
                :type="element.fixed ? 'iconicon_pin_filled' : 'iconicon_pin'"
                :class="`cursor-pointer ${element.fixed ? 'text-[var(--primary-8)]' : 'text-[var(--text-n1)]'}`"
                :size="12"
                @click="toggleFixedColumn(element)"
              />
              <n-tooltip trigger="hover" placement="top">
                <template #trigger>
                  <span class="one-line-text ml-[8px] text-[12px]">
                    {{ t(element.title as string) }}
                  </span>
                </template>
                {{ t(element.title as string) }}
              </n-tooltip>
            </div>
            <n-switch
              v-model:value="element.showInTable"
              size="small"
              :rubber-band="false"
              @update:value="handleChange"
            />
          </div>
        </VueDraggable>
        <div v-if="operationCachedColumn" class="crm-table-column-setting-item">
          <div class="flex flex-1 items-center gap-[8px] overflow-hidden">
            <CrmIcon type="iconicon_move" class="cursor-not-allowed text-[var(--text-n6)]" :size="12" />
            <CrmIcon
              :type="operationCachedColumn.fixed ? 'iconicon_pin_filled' : 'iconicon_pin'"
              :class="`cursor-pointer ${
                operationCachedColumn.fixed ? 'text-[var(--primary-8)]' : 'text-[var(--text-n1)]'
              }`"
              :size="12"
              @click="toggleFixedColumn(operationCachedColumn)"
            />
            <n-tooltip trigger="hover" placement="top">
              <template #trigger>
                <span class="one-line-text ml-[8px] text-[12px]">
                  {{ t(operationCachedColumn.title as string) }}
                </span>
              </template>
              {{ t(operationCachedColumn.title as string) }}
            </n-tooltip>
          </div>
          <n-switch
            v-model:value="operationCachedColumn.showInTable"
            disabled
            size="small"
            :rubber-band="false"
            @update:value="handleChange"
          />
        </div>
      </div>
      <div v-else-if="layoutType === 'aggregateSet'" class="px-[4px]">
        <n-table size="small" :bordered="false" class="aggregate-setting-table">
          <thead>
            <tr>
              <th scope="col"></th>
              <th scope="col">{{ t('crmTable.columnSetting.aggregateField') }}</th>
              <th scope="col">{{ t('crmTable.columnSetting.aggregateMethod') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="field in aggregateFieldOptions" :key="field.id">
              <td>
                <n-tooltip trigger="hover" :disabled="!isAggregateFieldDisabled(field)">
                  <template #trigger>
                    <span class="inline-flex" :class="{ 'cursor-not-allowed': isAggregateFieldDisabled(field) }">
                      <n-checkbox
                        :checked="selectedAggregateFieldIds.includes(fieldKey(field))"
                        :disabled="isAggregateFieldDisabled(field)"
                        :aria-label="field.name"
                        @update:checked="(checked) => toggleAggregateField(field, checked)"
                      />
                    </span>
                  </template>
                  {{ t('crmTable.columnSetting.aggregateLimit') }}
                </n-tooltip>
              </td>
              <td>
                <n-ellipsis>{{ field.name }}</n-ellipsis>
              </td>
              <td>
                <n-form-item
                  size="small"
                  :show-label="false"
                  :show-feedback="missingAggregateMethodIds.includes(fieldKey(field))"
                  :validation-status="missingAggregateMethodIds.includes(fieldKey(field)) ? 'error' : undefined"
                  :feedback="t('crmTable.columnSetting.aggregateMethodRequired')"
                  feedback-style="min-height: 16px"
                >
                  <n-select
                    size="small"
                    multiple
                    :max-tag-count="2"
                    :value="aggregateMethodsByField[fieldKey(field)] ?? []"
                    :options="aggregateMethodOptions"
                    :placeholder="t('common.pleaseSelect')"
                    @update:value="(methods) => updateAggregateMethods(field, methods)"
                  />
                </n-form-item>
              </td>
            </tr>
            <tr v-if="!aggregateFieldOptions.length">
              <td colspan="3" class="text-center">{{ t('crmTable.columnSetting.noAggregateField') }}</td>
            </tr>
          </tbody>
        </n-table>
      </div>
      <div v-else-if="layoutType === 'lineHeightSet'" class="px-[8px]">
        <div class="h-[24px] font-medium text-[var(--text-n1)]">
          {{ t('crmTable.columnSetting.tableLineHeightSettings') }}
        </div>
        <div class="mt-[4px] flex w-full gap-[4px]">
          <div @click="changeActiveLayoutType('compact')">
            <div :class="`layout-type-item flex flex-col gap-[4px] ${activeLayoutType === 'compact' ? 'active' : ''}`">
              <n-skeleton
                v-for="(width, index) in ['60%', '100%', '100%', '100%', '100%']"
                :key="index"
                height="12px"
                :width="width"
                :sharp="false"
              />
            </div>
            <div :class="`layout-type-item-name text-center ${activeLayoutType === 'compact' ? 'active' : ''}`">
              {{ t('crmTable.columnSetting.compact') }}
            </div>
          </div>
          <div @click="changeActiveLayoutType('loose')">
            <div :class="`layout-type-item flex flex-col gap-[4px] ${activeLayoutType === 'loose' ? 'active' : ''}`">
              <n-skeleton
                v-for="(width, index) in ['60%', '100%', '100%', '100%']"
                :key="index"
                height="12px"
                :width="width"
                :sharp="false"
              />
            </div>
            <div :class="`layout-type-item-name text-center ${activeLayoutType === 'loose' ? 'active' : ''}`">
              {{ t('crmTable.columnSetting.loose') }}
            </div>
          </div>
        </div>
      </div>
      <n-radio-group
        v-else-if="!props.noPagination"
        v-model:value="paginationType"
        name="layoutType"
        size="small"
        class="px-[4px]"
        @update:value="handleChange"
      >
        <n-radio-button value="scrollPagination" :label="t('crmTable.columnSetting.scrollPagination')" />
        <n-radio-button value="pagePagination" :label="t('crmTable.columnSetting.pagePagination')" />
      </n-radio-group>
    </n-scrollbar>
    <div v-if="layoutType === 'aggregateSet'" class="flex justify-end gap-[8px] p-[8px]">
      <n-button size="small" @click="closeAggregateSettings">{{ t('common.cancel') }}</n-button>
      <n-button size="small" type="primary" :disabled="hasAggregateSettingsError" @click="confirmAggregateSettings">
        {{ t('common.confirm') }}
      </n-button>
    </div>
  </n-popover>
</template>

<script setup lang="ts">
  import {
    NButton,
    NCheckbox,
    NEllipsis,
    NFormItem,
    NPopover,
    NRadioButton,
    NRadioGroup,
    NScrollbar,
    NSelect,
    NSkeleton,
    NSwitch,
    NTable,
    NTooltip,
  } from 'naive-ui';
  import { VueDraggable } from 'vue-draggable-plus';

  import { SpecialColumnEnum, TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import {
    type AggregateFieldConfig,
    type AggregateMethod,
    type CrmDataTableColumn,
    MAX_AGGREGATE_FIELDS,
    type PaginationType,
  } from '@/components/pure/crm-table/type';
  import type { FormCreateField } from '@/components/business/crm-form-create/types';

  import useTableStore from '@/hooks/useTableStore';

  const props = defineProps<{
    tableKey: TableKeyEnum | string;
    noPagination?: boolean;
    disabled: boolean;
    hiddenColumnKeys?: string[];
    aggregateFields?: FormCreateField[];
    savedAggregateFields?: AggregateFieldConfig[];
  }>();

  const emit = defineEmits<{
    (e: 'changeColumnsSetting'): void; //  数据发生变化
    (e: 'changeAggregateFields', value: AggregateFieldConfig[]): void;
  }>();

  const { t } = useI18n();
  const tableStore = useTableStore();

  const popoverVisible = ref(false);
  const hasChange = ref(false); // 是否有改动

  const notAllowSortCachedColumns = ref<CrmDataTableColumn[]>([]);
  const allowSortCachedColumns = ref<CrmDataTableColumn[]>([]);
  const operationCachedColumn = ref<CrmDataTableColumn>();
  const cachedColumns = ref<CrmDataTableColumn[]>([]);
  const activeLayoutType = ref<string>('compact');
  const paginationType = ref<PaginationType>('scrollPagination');
  const selectedAggregateFieldIds = ref<string[]>([]);
  const aggregateMethodsByField = ref<Record<string, AggregateMethod[]>>({});
  const missingAggregateMethodIds = computed(() =>
    selectedAggregateFieldIds.value.filter((fieldId) => !aggregateMethodsByField.value[fieldId]?.length)
  );

  const hasAggregateSettingsError = computed(
    () => selectedAggregateFieldIds.value.length > MAX_AGGREGATE_FIELDS || missingAggregateMethodIds.value.length > 0
  );

  const aggregateFieldOptions = computed(() => props.aggregateFields ?? []);
  const aggregateMethodOptions = computed(() => [
    { label: t('crmTable.columnSetting.sum'), value: 'SUM' },
    { label: t('crmTable.columnSetting.average'), value: 'AVG' },
    { label: t('crmTable.columnSetting.max'), value: 'MAX' },
    { label: t('crmTable.columnSetting.min'), value: 'MIN' },
  ]);

  function fieldKey(field: FormCreateField) {
    return field.resourceFieldId ? field.id : field.businessKey || field.id;
  }

  function isAggregateFieldDisabled(field: FormCreateField) {
    return (
      selectedAggregateFieldIds.value.length >= MAX_AGGREGATE_FIELDS &&
      !selectedAggregateFieldIds.value.includes(fieldKey(field))
    );
  }

  function updateAggregateMethods(field: FormCreateField, methods: AggregateMethod[]) {
    aggregateMethodsByField.value[fieldKey(field)] = methods;
  }

  function toggleAggregateField(field: FormCreateField, checked: boolean) {
    const fieldId = fieldKey(field);
    if (!checked) {
      selectedAggregateFieldIds.value = selectedAggregateFieldIds.value.filter((id) => id !== fieldId);
    } else if (!isAggregateFieldDisabled(field) && !selectedAggregateFieldIds.value.includes(fieldId)) {
      selectedAggregateFieldIds.value.push(fieldId);
    }
  }

  async function getCachedColumns() {
    const columns = await tableStore.getCanSetColumns(props.tableKey);
    cachedColumns.value = columns;
    const hiddenColumnKeys = new Set(props.hiddenColumnKeys);
    const visibleColumns = columns.filter((column) => !hiddenColumnKeys.has(String(column.key)));
    notAllowSortCachedColumns.value = visibleColumns.filter((e) => e.columnSelectorDisabled);
    allowSortCachedColumns.value = visibleColumns.filter(
      (e) => !e.columnSelectorDisabled && e.key !== SpecialColumnEnum.OPERATION
    );
    operationCachedColumn.value = visibleColumns.find((e) => e.key === SpecialColumnEnum.OPERATION);
    activeLayoutType.value = (await tableStore.getTableLineHeight(props.tableKey)) as string;
    paginationType.value = await tableStore.getTablePaginationType(props.tableKey);
  }

  const layoutTypeList = computed(() => {
    const list = [
      {
        value: 'columnHeaderSet',
        label: t('crmTable.columnSetting.tableHeaderSettings'),
      },
      {
        value: 'lineHeightSet',
        label: t('crmTable.columnSetting.tableLineHeightSettings'),
      },
    ];
    if (!props.noPagination) {
      list.push({
        value: 'pageSet',
        label: t('crmTable.columnSetting.tableLinePageSettings'),
      });
    }
    if (props.aggregateFields) {
      list.push({ value: 'aggregateSet', label: t('crmTable.columnSetting.aggregateSettings') });
    }
    return list;
  });

  function handleReset() {
    getCachedColumns();
    hasChange.value = false;
  }

  function handleChange() {
    hasChange.value = true;
  }

  function restoreHiddenColumns(columns: CrmDataTableColumn[]) {
    const hiddenColumnKeys = new Set(props.hiddenColumnKeys);
    const result = [...columns];
    cachedColumns.value
      .filter((column) => hiddenColumnKeys.has(String(column.key)))
      .forEach((hiddenColumn) => {
        const hiddenIndex = cachedColumns.value.findIndex((column) => column.key === hiddenColumn.key);
        const previousVisibleColumn = cachedColumns.value
          .slice(0, hiddenIndex)
          .reverse()
          .find((column) => !hiddenColumnKeys.has(String(column.key)) && column.key !== SpecialColumnEnum.OPERATION);
        const insertIndex = previousVisibleColumn
          ? result.findIndex((column) => column.key === previousVisibleColumn.key) + 1
          : 0;
        result.splice(insertIndex, 0, hiddenColumn);
      });
    return result;
  }

  async function handleUpdateShow(show: boolean) {
    if (!show) {
      if (hasChange.value) {
        await tableStore.setColumns(
          props.tableKey,
          restoreHiddenColumns([
            ...notAllowSortCachedColumns.value,
            ...allowSortCachedColumns.value,
            ...(operationCachedColumn.value ? [operationCachedColumn.value] : []),
          ])
        );
        await tableStore.setTableLineHeight(props.tableKey, activeLayoutType.value);
        await tableStore.setTablePaginationType(props.tableKey, paginationType.value);
        emit('changeColumnsSetting');
        hasChange.value = false;
      }
    }
  }

  async function closeAggregateSettings() {
    popoverVisible.value = false;
    await handleUpdateShow(false);
  }

  async function confirmAggregateSettings() {
    if (hasAggregateSettingsError.value) return;
    const selectedIds = new Set(selectedAggregateFieldIds.value);
    const fieldIds = new Set([...selectedIds, ...Object.keys(aggregateMethodsByField.value)]);
    const fields = Array.from(fieldIds).flatMap((fieldId) => {
      const methods = aggregateMethodsByField.value[fieldId] ?? [];
      const selected = selectedIds.has(fieldId);
      return selected || methods.length ? [{ fieldId, methods, selected }] : [];
    });
    await closeAggregateSettings();
    emit('changeAggregateFields', fields);
  }

  function toggleFixedColumn(ele: CrmDataTableColumn) {
    if (ele.key === SpecialColumnEnum.OPERATION && operationCachedColumn.value) {
      operationCachedColumn.value.fixed = operationCachedColumn.value.fixed ? undefined : 'right';
      hasChange.value = true;
      return;
    }
    allowSortCachedColumns.value = allowSortCachedColumns.value.map((item) => {
      if (item.key === ele.key) {
        if (item.fixed) {
          item.fixed = undefined;
        } else {
          item.fixed = item.key === SpecialColumnEnum.OPERATION ? 'right' : 'left';
        }
        return item;
      }
      return item;
    });
    hasChange.value = true;
  }

  const layoutType = ref('columnHeaderSet');

  function changeActiveLayoutType(type: string) {
    activeLayoutType.value = type;
    hasChange.value = true;
  }

  watch(
    () => props.tableKey,
    () => {
      getCachedColumns();
    }
  );

  watch(
    () => popoverVisible.value,
    (val) => {
      if (val && props.tableKey) {
        const savedFields = (props.savedAggregateFields || []).filter((item) =>
          aggregateFieldOptions.value.some((field) => fieldKey(field) === item.fieldId)
        );
        selectedAggregateFieldIds.value = savedFields
          .filter((item) => item.selected !== false)
          .map((item) => item.fieldId);
        aggregateMethodsByField.value = Object.fromEntries(savedFields.map((item) => [item.fieldId, item.methods]));
        getCachedColumns();
      }
    }
  );

  watch(
    () => props.hiddenColumnKeys,
    () => {
      if (popoverVisible.value) getCachedColumns();
    },
    { deep: true }
  );
</script>

<style lang="less">
  .crm-table-column-setting-popover {
    padding: 0 !important;
    .crm-table-column-setting-item {
      padding: 5px 8px;
      max-width: 300px;
      border-radius: @border-radius-small;
      @apply flex items-center justify-between;
      &:hover {
        background: var(--text-n9);
      }
    }
  }
</style>

<style lang="less" scoped>
  .aggregate-setting-table {
    width: 334px;
    table-layout: fixed;
    thead th {
      font-weight: normal;
      border-top-width: 1px;
      background-color: transparent;
    }
    th:first-child {
      width: 32px;
    }
    th:last-child {
      width: 176px;
    }
  }
  .layout-type-item {
    padding: 8px;
    width: 83px;
    height: 76px;
    border: 1px solid var(--text-n6);
    border-radius: 4px;
    &.active {
      border: 1px solid var(--primary-8);
    }
  }
  .layout-type-item-name {
    padding: 8px 0;
    color: var(--text-n1);
    &.active {
      color: var(--primary-8);
    }
  }
</style>
