<template>
  <CrmDataSource
    :id="props.fieldConfig.id"
    v-model:value="value"
    v-model:selected-rows="selectedRows"
    :data-source-type="props.fieldConfig.dataSourceType as FieldDataSourceTypeEnum"
    :label="props.fieldConfig.showLabel ? props.fieldConfig.name : ''"
    :rules="props.fieldConfig.rules as FieldRule[]"
    :placeholder="props.fieldConfig.placeholder || t('common.pleaseSelect')"
    :disabled="!props.fieldConfig.editable || !!props.fieldConfig.resourceFieldId"
    :list-params="getParams()"
    :multiple="props.fieldConfig.type === FieldTypeEnum.DATA_SOURCE_MULTIPLE"
    :initial-row-id="initialRowId"
    @change="(value, selectedRows, fields) => emit('change', value, selectedRows, fields)"
  >
  </CrmDataSource>
</template>

<script setup lang="ts">
  import { FieldRule } from 'vant';

  import { OperatorEnum } from '@lib/shared/enums/commonEnum';
  import { FieldDataSourceTypeEnum, FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmDataSource from '@/components/business/crm-datasource/index.vue';

  import { multipleValueTypeList } from '@cordys/web/src/components/business/crm-form-create/config';
  import { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  const props = defineProps<{
    fieldConfig: FormCreateField;
    formDetail?: Record<string, any>;
    needInitDetail?: boolean; // 判断是否编辑情况
  }>();
  const emit = defineEmits<{
    (
      e: 'change',
      value: string | number | (string | number)[],
      selectedRows: Record<string, any>[],
      fields?: FormCreateField[]
    ): void;
  }>();

  const { t } = useI18n();

  const value = defineModel<string | number | (string | number)[]>('value', {
    default: '',
  });
  const selectedRows = ref<Record<string, any>[]>(props.fieldConfig.initialOptions || []);
  const initialRowId = computed(() => {
    const { type, showFields, initialOptions } = props.fieldConfig;
    if (props.needInitDetail || type !== FieldTypeEnum.DATA_SOURCE || !showFields?.length) return undefined;
    const id = Array.isArray(value.value) ? value.value[0] : value.value;
    return id === initialOptions?.[0]?.id ? id : undefined;
  });

  watch(
    () => props.fieldConfig.defaultValue,
    (val) => {
      if (!props.needInitDetail) {
        value.value = val || value.value;
        emit('change', value.value, props.fieldConfig.initialOptions || []);
      }
    },
    {
      immediate: true,
    }
  );

  watch(
    () => props.fieldConfig.initialOptions,
    (val) => {
      selectedRows.value = val as Record<string, any>[];
    },
    {
      immediate: true,
    }
  );

  function getParams() {
    const conditions = props.fieldConfig.combineSearch?.conditions
      .map((item) => ({
        value: item.rightFieldCustom ? item.rightFieldCustomValue : props.formDetail?.[item.rightFieldId || ''],
        operator: item.operator,
        name: item.leftFieldId ?? '',
        multipleValue: multipleValueTypeList.includes(item.leftFieldType),
      }))
      .filter(
        (e) => e.operator === OperatorEnum.EMPTY || (e.value !== undefined && e.value !== null && e.value !== '')
      );

    return {
      combineSearch: {
        searchMode: props.fieldConfig.combineSearch?.searchMode,
        conditions,
      },
    };
  }
</script>

<style lang="less" scoped></style>
