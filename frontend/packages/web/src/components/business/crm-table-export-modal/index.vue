<template>
  <CrmDrawer
    v-model:show="show"
    :title="t('common.export')"
    :width="800"
    :loading="loading || config.busy"
    :mask-closable="!loading"
    :close-on-esc="!loading"
    :show-back="false"
    :closable="!loading"
    :ok-text="t('common.export')"
    :ok-disabled="!form.fileName.trim().length || !selectedList.length"
    @confirm="confirmHandler"
    @cancel="closeHandler"
  >
    <div class="flex h-full flex-col">
      <n-alert v-if="props.showApprovalTip" type="warning" class="mb-[16px]">
        <template #icon>
          <CrmIcon type="iconicon_info_circle_filled" :size="20" />
        </template>
        {{ props.showApprovalTip }}
      </n-alert>
      <n-form
        ref="formRef"
        :model="form"
        :rules="{
          fileName: [
            {
              required: true,
              message: t('common.nameNotNull'),
            },
            {
              validator,
            },
          ],
        }"
        label-placement="left"
        label-width="auto"
        require-mark-placement="left"
        class="hidden-feedback min-w-[350px]"
      >
        <n-form-item path="fileName" :label="t('common.name')" required>
          <n-input-group>
            <n-input v-model:value="form.fileName" type="text" :maxlength="50" :placeholder="t('common.pleaseInput')" />
            <n-input-group-label>.xlsx</n-input-group-label>
          </n-input-group>
          <div class="mt-[2px] text-[12px] text-[var(--text-n4)]"> {{ t('common.exportTaskTip') }} </div>
        </n-form-item>
        <n-form-item :label="t('exportConfig.label')" :show-feedback="false" class="mb-[16px]">
          <ExportConfigSelector :config="config" />
        </n-form-item>
      </n-form>

      <div class="flex flex-1 overflow-hidden">
        <div class="flex flex-[1.5] flex-col overflow-hidden border border-[var(--text-n8)]">
          <div class="flex items-center bg-[var(--text-n9)] px-[16px] py-[8px]">
            <n-checkbox :checked="isCheckedAll" :indeterminate="indeterminate" @update:checked="handleChangeAll">
              <span class="font-semibold">
                {{ t('common.optionalFields') }}
                <span class="text-[var(--text-n4)]">({{ allList.length }})</span>
              </span>
            </n-checkbox>
          </div>

          <n-scrollbar>
            <FieldSection
              v-if="systemList.length"
              :selected-ids="selectedSystemIds"
              :items="systemList"
              :title="t('common.systemFields')"
              @select-part="(ids) => updateSelectedList(ids, systemList)"
              @select-item="selectItem"
            />

            <FieldSection
              v-if="customList.length"
              :selected-ids="selectedCustomIds"
              :items="customList"
              :title="t('common.formFields')"
              @select-part="(ids) => updateSelectedList(ids, customList)"
              @select-item="selectItem"
            />

            <FieldSection
              v-if="showFieldList.length"
              :selected-ids="selectedShowFieldIds"
              :items="showFieldList"
              :title="t('common.showFields')"
              @select-part="(ids) => updateSelectedList(ids, showFieldList)"
              @select-item="selectItem"
            />
          </n-scrollbar>
        </div>

        <div class="flex flex-1 flex-col overflow-hidden border border-l-0 border-[var(--text-n8)]">
          <div class="flex items-center justify-between bg-[var(--text-n9)] px-[16px]">
            <span class="py-[8px] font-semibold">
              {{ t('common.selectedFields') }}
              <span class="text-[var(--text-n4)]">({{ selectedList.length }})</span>
            </span>
            <n-button text type="primary" @click="handleReset">
              {{ t('common.clear') }}
            </n-button>
          </div>

          <n-scrollbar>
            <VueDraggable v-model="selectedList" ghost-class="ghost" handle=".select-item" class="m-[16px]">
              <div
                v-for="element in selectedList"
                :key="element.key"
                class="select-item mb-[8px] flex items-center justify-between rounded bg-[var(--text-n9)] px-[8px] py-[6px]"
              >
                <div class="flex items-center">
                  <CrmIcon type="iconicon_move" class="mr-[4px] cursor-move text-[var(--text-n4)]" :size="12" />
                  <n-tooltip>
                    <template #trigger>
                      {{ element.title }}
                    </template>
                    {{ element.title }}
                  </n-tooltip>
                </div>

                <n-button text size="small" @click="removeSelectedField(element.key)">
                  <template #icon>
                    <CrmIcon type="iconicon_close" class="text-[var(--text-n4)]" />
                  </template>
                </n-button>
              </div>
            </VueDraggable>
          </n-scrollbar>
        </div>
      </div>
    </div>
  </CrmDrawer>
</template>

<script setup lang="ts">
  import {
    FormInst,
    FormItemRule,
    NAlert,
    NButton,
    NCheckbox,
    NForm,
    NFormItem,
    NInput,
    NInputGroup,
    NInputGroupLabel,
    NScrollbar,
    NTooltip,
    useMessage,
  } from 'naive-ui';
  import dayjs from 'dayjs';
  import { VueDraggable } from 'vue-draggable-plus';

  import { ColumnTypeEnum } from '@lib/shared/enums/commonEnum';
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { ExportTableColumnItem } from '@lib/shared/models/common';

  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import ExportConfigSelector from './components/exportConfigSelector.vue';
  import FieldSection from './components/fieldSection.vue';

  import {
    exportBusinessTitleAll,
    exportBusinessTitleSelected,
    exportContactAll,
    exportContactSelected,
    exportContractAll,
    exportContractSelected,
    exportCustomerAll,
    exportCustomerOpenSeaAll,
    exportCustomerOpenSeaSelected,
    exportCustomerSelected,
    exportCustomFormAll,
    exportCustomFormSelected,
    exportFollowPlanAll,
    exportFollowPlanSelected,
    exportFollowRecordAll,
    exportFollowRecordSelected,
    exportInvoicedAll,
    exportInvoicedSelected,
    exportLeadAll,
    exportLeadPoolAll,
    exportLeadPoolSelected,
    exportLeadSelected,
    exportOpportunityAll,
    exportOpportunitySelected,
    exportOrderAll,
    exportOrderSelected,
    exportPaymentPlanAll,
    exportPaymentPlanSelected,
    exportPaymentRecordAll,
    exportPaymentRecordSelected,
    exportProductAll,
    exportProductPriceAll,
    exportProductPriceSelected,
    exportProductSelected,
  } from '@/api/modules';

  import useExportFieldCache from './useExportFieldCache';

  const props = defineProps<{
    params: Record<string, any>;
    // type 同时参与导出配置的本地存储键，线索沿用原表单键。
    type:
      | 'customer'
      | FormDesignKeyEnum.LEAD
      | 'opportunity'
      | FormDesignKeyEnum.LEAD_POOL
      | 'openSea'
      | 'contact'
      | 'contract'
      | 'contractPaymentPlan'
      | 'contractPaymentRecord'
      | 'product'
      | 'price'
      | 'businessTitle'
      | 'invoice'
      | 'order'
      | 'followRecord'
      | 'followPlan'
      | 'customForm';
    exportColumns: ExportTableColumnItem[];
    isExportAll?: boolean;
    showApprovalTip?: string;
    customFormTypeString?: string;
    customFormId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'createSuccess'): void;
  }>();

  const { t } = useI18n();
  const message = useMessage();

  const show = defineModel<boolean>('show', {
    required: true,
    default: false,
  });

  const typeStringMap = {
    customer: t('menu.customer'),
    [FormDesignKeyEnum.LEAD]: t('menu.lead'),
    opportunity: t('menu.opportunity'),
    [FormDesignKeyEnum.LEAD_POOL]: t('module.leadPool'),
    openSea: t('module.openSea'),
    contact: t('menu.contact'),
    contract: t('module.contract'),
    contractPaymentPlan: t('module.paymentPlan'),
    contractPaymentRecord: t('module.paymentRecord'),
    product: t('module.productManagement'),
    price: t('module.productManagementPrice'),
    businessTitle: t('module.businessTitle'),
    invoice: t('module.invoice'),
    order: t('order.all'),
    followRecord: t('crmFollowRecord.followRecord'),
    followPlan: t('common.plan'),
  };

  const loading = ref<boolean>(false);
  const formRef = ref<FormInst>();
  const form = ref<Record<string, any>>({
    fileName: '',
  });

  function validator(rule: FormItemRule, value: string) {
    if (/\//g.test(value)) {
      return Promise.reject(new Error(t('common.notAllowForwardSlash')));
    }
    return Promise.resolve();
  }

  const uniqueIdColumn: ExportTableColumnItem = {
    key: 'id',
    title: t('common.uniqueID'),
    columnType: ColumnTypeEnum.SYSTEM,
  };

  const systemList = computed(() => {
    const list = props.exportColumns.filter((item) => item.columnType === ColumnTypeEnum.SYSTEM);
    return [...list, uniqueIdColumn];
  });
  const customList = computed(() => props.exportColumns.filter((item) => item.columnType === ColumnTypeEnum.CUSTOM));
  const showFieldList = computed(() =>
    props.exportColumns.filter((item) => item.columnType === ColumnTypeEnum.SHOW_FIELD)
  );
  const allList = computed(() => [...systemList.value, ...customList.value, ...showFieldList.value]);

  const { config, selectedList, storageKey, recordExport } = useExportFieldCache(props, show, allList);

  watch(
    [show, storageKey],
    ([visible]) => {
      if (visible) {
        const typeString = props.type === 'customForm' ? props.customFormTypeString : typeStringMap[props.type];
        form.value.fileName = `${dayjs().format('YYYYMMDD-HHmmss')}-${typeString}`;
      }
    },
    { immediate: true }
  );

  const updateSelectedList = (ids: string[], sourceList: ExportTableColumnItem[]) => {
    const newItems = sourceList.filter((item) => ids.includes(item.key));
    const remainingItems = selectedList.value.filter((item) => !sourceList.some((src) => src.key === item.key));
    selectedList.value = [...remainingItems, ...newItems];
  };

  const selectedSystemIds = computed(() =>
    selectedList.value.filter((e) => e.columnType === ColumnTypeEnum.SYSTEM).map((e) => e.key)
  );

  const selectedCustomIds = computed(() =>
    selectedList.value.filter((e) => e.columnType === ColumnTypeEnum.CUSTOM).map((e) => e.key)
  );

  const selectedShowFieldIds = computed(() =>
    selectedList.value.filter((e) => e.columnType === ColumnTypeEnum.SHOW_FIELD).map((e) => e.key)
  );

  const removeSelectedField = (id: string) => {
    selectedList.value = selectedList.value.filter((item) => item.key !== id);
  };

  function selectItem(meta: { actionType: 'check' | 'uncheck'; value: string | number }) {
    if (meta.actionType === 'check') {
      const item = allList.value.find((column) => column.key === meta.value);
      if (item) selectedList.value = [...selectedList.value, item];
    } else {
      removeSelectedField(String(meta.value));
    }
  }

  // 全选
  const isCheckedAll = computed(() => {
    return selectedList.value.length === allList.value.length;
  });

  const indeterminate = computed(() => {
    return selectedList.value.length > 0 && selectedList.value.length < allList.value.length;
  });

  const handleReset = () => {
    selectedList.value = [];
  };

  const handleChangeAll = (value: boolean | (string | number | boolean)[]) => {
    if (value) {
      selectedList.value = allList.value;
    } else {
      selectedList.value = [];
    }
  };

  function closeHandler() {
    formRef.value?.restoreValidation();
  }

  const exportAllApiMap = {
    customer: exportCustomerAll,
    contact: exportContactAll,
    [FormDesignKeyEnum.LEAD]: exportLeadAll,
    opportunity: exportOpportunityAll,
    [FormDesignKeyEnum.LEAD_POOL]: exportLeadPoolAll,
    openSea: exportCustomerOpenSeaAll,
    contract: exportContractAll,
    contractPaymentPlan: exportPaymentPlanAll,
    contractPaymentRecord: exportPaymentRecordAll,
    product: exportProductAll,
    price: exportProductPriceAll,
    businessTitle: exportBusinessTitleAll,
    invoice: exportInvoicedAll,
    order: exportOrderAll,
    customForm: exportCustomFormAll,
    followRecord: exportFollowRecordAll,
    followPlan: exportFollowPlanAll,
  };

  const exportSelectedApiMap = {
    customer: exportCustomerSelected,
    contact: exportContactSelected,
    [FormDesignKeyEnum.LEAD]: exportLeadSelected,
    opportunity: exportOpportunitySelected,
    [FormDesignKeyEnum.LEAD_POOL]: exportLeadPoolSelected,
    openSea: exportCustomerOpenSeaSelected,
    contract: exportContractSelected,
    contractPaymentPlan: exportPaymentPlanSelected,
    contractPaymentRecord: exportPaymentRecordSelected,
    product: exportProductSelected,
    price: exportProductPriceSelected,
    businessTitle: exportBusinessTitleSelected,
    invoice: exportInvoicedSelected,
    order: exportOrderSelected,
    customForm: exportCustomFormSelected,
    followRecord: exportFollowRecordSelected,
    followPlan: exportFollowPlanSelected,
  };

  function confirmHandler() {
    formRef.value?.validate(async (error) => {
      if (!error && !loading.value && !config.busy) {
        try {
          loading.value = true;
          const key = storageKey.value;
          const { activeId } = config;
          const exportApi = props.isExportAll ? exportAllApiMap[props.type] : exportSelectedApiMap[props.type];
          await exportApi({
            ...props.params,
            ids: props.params.ids || [],
            fileName: form.value.fileName.trim(),
            headList: selectedList.value,
          });
          await recordExport(key, activeId);
          form.value.fileName = '';
          show.value = false;
          message.success(t('common.exportTaskCreate'));
          emit('createSuccess');
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          loading.value = false;
        }
      }
    });
  }
</script>
