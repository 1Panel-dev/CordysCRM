<template>
  <van-field
    v-model="fieldValue"
    :label="props.label"
    :name="props.id"
    :rules="props.rules"
    :required="props.required"
    is-link
    readonly
    :placeholder="props.placeholder || t('common.pleaseSelect')"
    :disabled="props.disabled"
    :class="props.class"
    type="textarea"
    rows="1"
    autosize
    @click="handleClick"
  >
  </van-field>
  <van-popup
    v-model:show="showPicker"
    destroy-on-close
    round
    position="bottom"
    safe-area-inset-top
    safe-area-inset-bottom
    class="h-[100vh]"
  >
    <CrmPageWrapper
      :title="
        t('datasource.pickResource', {
          name: props.dataSourceType ? t(typeLocaleMap[props.dataSourceType]) : '',
        })
      "
      hide-back
    >
      <div class="flex h-full flex-col overflow-hidden">
        <van-search
          v-model="keyword"
          class="crm-datasource-search"
          shape="round"
          :placeholder="
            t('datasource.searchPlaceholder', {
              name: props.dataSourceType ? t(typeLocaleMap[props.dataSourceType]) : '',
            })
          "
          @search="search"
        />
        <div class="flex-1 overflow-hidden px-[16px]">
          <CrmSelectList
            v-if="props.dataSourceType"
            ref="crmSelectListRef"
            v-model:value="pickerValue"
            v-model:selected-rows="pickerSelectedRows"
            :multiple="props.multiple"
            :keyword="keyword"
            :list-params="props.listParams"
            :load-list-api="sourceApi[props.dataSourceType]"
            :transform="selectListTransform"
            :no-page-nation="props.noPageNation"
          ></CrmSelectList>
        </div>
      </div>
      <template #footer>
        <div class="flex items-center gap-[16px]">
          <van-button
            type="default"
            class="crm-button-primary--secondary !rounded-[var(--border-radius-small)] !text-[16px]"
            block
            @click="onCancel"
          >
            {{ t('common.cancel') }}
          </van-button>
          <van-button
            type="primary"
            class="!rounded-[var(--border-radius-small)] !text-[16px]"
            block
            :disabled="!pickerSelectedRows.length"
            @click="onConfirm"
          >
            {{ t('common.confirm') }}
          </van-button>
        </div>
      </template>
    </CrmPageWrapper>
  </van-popup>
</template>

<script setup lang="ts">
  import { FieldRule } from 'vant';

  import { OperatorEnum } from '@lib/shared/enums/commonEnum';
  import { FieldDataSourceTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { getDataSourceFormKey, isCustomDataSourceType, transformData } from '@lib/shared/method/formCreate';
  import type { CommonList } from '@lib/shared/models/common';

  import CrmPageWrapper from '@/components/pure/crm-page-wrapper/index.vue';
  import CrmSelectList from '@/components/business/crm-select-list/index.vue';

  import {
    getBusinessTitleList,
    getCustomerOptions,
    getFieldContactList,
    getFieldContractList,
    getFieldContractPaymentPlanList,
    getFieldContractPaymentRecordList,
    getFieldCustomerList,
    getFieldInvoiceList,
    getFieldLeadList,
    getFieldOpportunityList,
    getFieldOrderList,
    getFieldPriceList,
    getFieldProductList,
    getFieldQuotationList,
    getUserOptions,
  } from '@/api/modules';
  import useFormCreateApi from '@/hooks/useFormCreateApi';

  import { dataSourceFilterFormKeyMap } from '@cordys/web/src/components/business/crm-form-create/config';
  import type { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  const props = defineProps<{
    dataSourceType?: FieldDataSourceTypeEnum;
    placeholder?: string;
    disabled?: boolean;
    rules?: FieldRule[];
    required?: boolean;
    id?: string;
    label?: string;
    multiple?: boolean;
    noPageNation?: boolean;
    disabledSelection?: (item: Record<string, any>) => boolean;
    class?: string;
    listParams?: Record<string, any>;
    initialRowId?: string | number;
  }>();
  const emit = defineEmits<{
    (
      e: 'change',
      value: string | number | (string | number)[],
      selectedRows: Record<string, any>[],
      fields: FormCreateField[]
    ): void;
  }>();

  const { t } = useI18n();

  const value = defineModel<string | number | (string | number)[]>('value', {
    default: '',
  });
  const selectedRows = defineModel<Record<string, any>[]>('selectedRows', {
    default: [],
  });

  const fieldValue = ref('');
  const pickerValue = ref<(string | number)[]>([]);
  const pickerSelectedRows = ref<Record<string, any>[]>([]);
  const crmSelectListRef = ref<InstanceType<typeof CrmSelectList>>();
  const showPicker = ref(false);
  const keyword = ref('');

  const typeLocaleMap = {
    [FieldDataSourceTypeEnum.CUSTOMER]: 'formCreate.customer',
    [FieldDataSourceTypeEnum.CONTACT]: 'formCreate.contact',
    [FieldDataSourceTypeEnum.BUSINESS]: 'formCreate.business',
    [FieldDataSourceTypeEnum.PRODUCT]: 'formCreate.product',
    [FieldDataSourceTypeEnum.LEAD]: 'formCreate.lead',
    [FieldDataSourceTypeEnum.CUSTOMER_OPTIONS]: '',
    [FieldDataSourceTypeEnum.USER_OPTIONS]: '',
    [FieldDataSourceTypeEnum.PRICE]: 'formCreate.price',
    [FieldDataSourceTypeEnum.CONTRACT]: '',
    [FieldDataSourceTypeEnum.QUOTATION]: 'formCreate.quotation',
    [FieldDataSourceTypeEnum.CONTRACT_PAYMENT]: '',
    [FieldDataSourceTypeEnum.CONTRACT_PAYMENT_RECORD]: '',
    [FieldDataSourceTypeEnum.BUSINESS_TITLE]: 'contract.businessTitle',
    [FieldDataSourceTypeEnum.ORDER]: 'formCreate.order',
    [FieldDataSourceTypeEnum.INVOICE]: 'formCreate.invoice',
  };

  const sourceApi: Record<FieldDataSourceTypeEnum, (data: any) => Promise<CommonList<any>>> = {
    [FieldDataSourceTypeEnum.BUSINESS]: getFieldOpportunityList,
    [FieldDataSourceTypeEnum.LEAD]: getFieldLeadList,
    [FieldDataSourceTypeEnum.CONTACT]: getFieldContactList,
    [FieldDataSourceTypeEnum.CUSTOMER]: getFieldCustomerList,
    [FieldDataSourceTypeEnum.PRODUCT]: getFieldProductList,
    [FieldDataSourceTypeEnum.CUSTOMER_OPTIONS]: getCustomerOptions,
    [FieldDataSourceTypeEnum.USER_OPTIONS]: getUserOptions,
    [FieldDataSourceTypeEnum.CONTRACT]: getFieldContractList,
    [FieldDataSourceTypeEnum.PRICE]: getFieldPriceList,
    [FieldDataSourceTypeEnum.QUOTATION]: getFieldQuotationList,
    [FieldDataSourceTypeEnum.CONTRACT_PAYMENT]: getFieldContractPaymentPlanList,
    [FieldDataSourceTypeEnum.CONTRACT_PAYMENT_RECORD]: getFieldContractPaymentRecordList,
    [FieldDataSourceTypeEnum.BUSINESS_TITLE]: getBusinessTitleList,
    [FieldDataSourceTypeEnum.ORDER]: getFieldOrderList,
    [FieldDataSourceTypeEnum.INVOICE]: getFieldInvoiceList,
  };

  const isCustomForm = computed(() => isCustomDataSourceType(props.dataSourceType));
  const isDatasourceFormConfig = computed(() => props.dataSourceType !== FieldDataSourceTypeEnum.BUSINESS_TITLE);
  const { fieldList, initFormConfig } = useFormCreateApi({
    formKey: getDataSourceFormKey(props.dataSourceType, dataSourceFilterFormKeyMap, FormDesignKeyEnum.CUSTOMER)!,
    customFormId: computed(() => (isCustomForm.value ? (props.dataSourceType as string | undefined) : undefined)),
    isDatasource: isDatasourceFormConfig.value,
  });

  watch(
    () => props.dataSourceType,
    () => {
      if (props.dataSourceType) {
        initFormConfig();
      }
    },
    {
      immediate: true,
    }
  );

  function onConfirm() {
    showPicker.value = false;
    selectedRows.value = pickerSelectedRows.value;
    fieldValue.value = pickerSelectedRows.value.map((item) => item.name).join('；');
    value.value = props.multiple ? pickerSelectedRows.value.map((item) => item.id) : pickerSelectedRows.value[0].id;
    nextTick(() => {
      emit('change', value.value, selectedRows.value, fieldList.value);
    });
  }

  function onCancel() {
    pickerValue.value = Array.isArray(value.value) ? value.value : [value.value];
    showPicker.value = false;
  }

  function selectListTransform(item: Record<string, any>, optionMap?: Record<string, any[]>) {
    const transformItem = transformData({
      item,
      originalData: { optionMap: optionMap || {} },
      fields: fieldList.value,
      needParseSubTable: true,
    });
    return {
      ...transformItem,
      disabled: props.disabledSelection ? props.disabledSelection(item) : false,
      checked: pickerSelectedRows.value.some((row) => row.id === item.id),
    };
  }

  // 详情带入的选项只有 ID 和名称，字段配置加载后按手动选择的方式补齐显示字段。
  watch([() => props.initialRowId, fieldList], async ([id, fields], _, onCleanup) => {
    const listApi = props.dataSourceType && sourceApi[props.dataSourceType];
    if (!id || !fields.length || !listApi) return;

    let cancelled = false;
    onCleanup(() => {
      cancelled = true;
    });
    try {
      const { list, optionMap } = await listApi({
        ...props.listParams,
        filters: [{ name: 'id', operator: OperatorEnum.EQUALS, value: id }],
        current: 1,
        pageSize: 1,
      });
      const row = list.find((item) => item.id === id);
      if (cancelled || !row || selectedRows.value[0]?.id !== id) return;

      const rows = [selectListTransform(row, optionMap)];
      if (!showPicker.value) selectedRows.value = rows;
      emit('change', value.value, rows, fields);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  });

  function search() {
    crmSelectListRef.value?.filterListByKeyword('name');
  }

  function handleClick() {
    if (!props.disabled) {
      showPicker.value = true;
    }
  }

  watch(
    () => selectedRows.value,
    (val) => {
      fieldValue.value = val
        .filter((e) => value.value.toString().includes(e.id))
        .map((item) => item.name)
        .join('；');
      pickerSelectedRows.value = val;
    },
    {
      immediate: true,
    }
  );

  watch(
    () => value.value,
    (val) => {
      pickerValue.value = Array.isArray(val) ? val : [val];
    },
    {
      immediate: true,
    }
  );
</script>

<style lang="less" scoped>
  .crm-datasource-search {
    :deep(.van-cell) {
      &:last-child::before {
        @apply !hidden;
      }
    }
  }
</style>
