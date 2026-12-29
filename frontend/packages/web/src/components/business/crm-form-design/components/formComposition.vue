<template>
  <n-form
    :label-placement="props.formConfig.labelPos"
    :require-mark-placement="props.formConfig.labelPos === 'left' ? 'left' : 'right'"
    label-width="auto"
    class="crm-form-design--composition"
  >
    <n-scrollbar x-scrollable class="p-[24px]" content-style="minWidth: 1000px">
      <VueDraggable
        v-model="list"
        :animation="150"
        ghost-class="crm-form-design--composition-item-ghost"
        :group="{
          name: 'crmFormDesignRender',
          put(to, from) {
            return typeof from.options.group !== 'string' ? from.options.group?.name === 'crmFormDesign' : false;
          },
        }"
        class="crm-form-design--composition-drag-wrapper"
        @start="onStart"
      >
        <template v-for="item in list" :key="item.id">
          <div
            v-if="item.show !== false"
            :id="item.id"
            class="crm-form-design--composition-item"
            :class="activeItem?.id === item.id ? 'crm-form-design--composition-item--active' : ''"
            :style="{ width: `${item.fieldWidth * 100}%` }"
            @click="() => handleItemClick(item)"
          >
            <CrmIcon
              v-if="hasRequiredDefaultConflict(item)"
              type="iconicon_error_circle"
              :size="16"
              color="var(--error-red)"
              class="!absolute left-0 top-0"
              :aria-label="t('crmFormDesign.requiredDefaultConflict', { name: item.name })"
            />
            <div
              v-if="
                ![FieldTypeEnum.SERIAL_NUMBER, FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(
                  item.type
                ) ||
                !item.businessKey ||
                (item.type === FieldTypeEnum.SERIAL_NUMBER && item.resourceFieldId)
              "
              class="crm-form-design--composition-item-tools"
            >
              <n-tooltip
                v-if="![FieldTypeEnum.SERIAL_NUMBER].includes(item.type) && !item.resourceFieldId"
                :delay="300"
                :show-arrow="false"
                class="crm-form-design--composition-item-tools-tip"
              >
                <template #trigger>
                  <CrmIcon
                    type="iconicon_file_copy"
                    :size="16"
                    class="cursor-pointer hover:text-[var(--primary-8)]"
                    @click.stop="copyItem(item)"
                  />
                </template>
                {{ t('common.copy') }}
              </n-tooltip>

              <n-tooltip
                v-if="!item.businessKey || item.resourceFieldId"
                :delay="300"
                :show-arrow="false"
                class="crm-form-design--composition-item-tools-tip"
              >
                <template #trigger>
                  <CrmIcon
                    type="iconicon_delete"
                    :size="16"
                    class="cursor-pointer hover:text-[var(--error-red)]"
                    @click.stop="deleteItem(item)"
                  />
                </template>
                {{ t('common.delete') }}
              </n-tooltip>
            </div>
            <div v-if="props.formConfig.labelPos === 'left'" class="h-[30px]"></div>
            <component
              :is="getItemComponent(item.type)"
              v-model:field="activeItem"
              :field-config="item"
              :path="item.id"
              :form-config="props.formConfig"
              :disabled="!item.editable"
              isDesignRender
            />
            <div
              v-if="![FieldTypeEnum.SUB_PRODUCT, FieldTypeEnum.SUB_PRICE].includes(item.type)"
              class="crm-form-design--composition-item-mask"
            ></div>
          </div>
        </template>
        <div
          v-if="list.length === 0"
          class="absolute col-span-4 flex h-full w-full items-center justify-center border border-dashed text-[var(--text-n4)]"
          draggable="false"
        >
          {{ t('crmFormDesign.emptyTip') }}
        </div>
      </VueDraggable>
    </n-scrollbar>
    <!-- <div class="crm-form-design--composition-footer" :class="props.formConfig.optBtnPos">
      <n-button v-if="formConfig.optBtnContent[0].enable" type="primary">
        {{ formConfig.optBtnContent[0].text }}
      </n-button>
      <n-button v-if="formConfig.optBtnContent[1].enable" type="primary" ghost>
        {{ formConfig.optBtnContent[1].text }}
      </n-button>
      <n-button v-if="formConfig.optBtnContent[2].enable" secondary>
        {{ formConfig.optBtnContent[2].text }}
      </n-button>
      <div class="crm-form-design--composition-footer-mask"></div>
    </div> -->
  </n-form>
</template>

<script setup lang="ts">
  import { NForm, NScrollbar, NTooltip } from 'naive-ui';
  import { cloneDeep } from 'lodash-es';
  import { VueDraggable } from 'vue-draggable-plus';

  import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { getGenerateId } from '@lib/shared/method';
  import { getFieldItemId } from '@lib/shared/method/formCreate.js';
  import { FormConfig } from '@lib/shared/models/system/module';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmFormCreateComponents from '@/components/business/crm-form-create/components';
  import { FormCreateField } from '@/components/business/crm-form-create/types';
  import { remapFormulaFieldIds } from '@/components/business/crm-formula-editor/parseSource/remapFormulaFieldIds';
  import dataTable from './dataTable.vue';

  import { resolveFieldId } from '../../crm-formula-editor/utils';
  import { hasRequiredDefaultConflict } from '../fieldValidation';

  const props = defineProps<{
    formConfig: FormConfig;
  }>();

  const { t } = useI18n();

  const list = defineModel<FormCreateField[]>('list', {
    required: true,
  });
  const activeItem = defineModel<FormCreateField | null>('field', {
    default: null,
  });

  function onStart(e: any) {
    activeItem.value = e.data as FormCreateField;
  }

  function handleItemClick(item: FormCreateField) {
    activeItem.value = item;
  }

  function getItemComponent(type: FieldTypeEnum) {
    if (type === FieldTypeEnum.INPUT) {
      return CrmFormCreateComponents.basicComponents.singleText;
    }
    if (type === FieldTypeEnum.TEXTAREA) {
      return CrmFormCreateComponents.basicComponents.textarea;
    }
    if (type === FieldTypeEnum.RICH_TEXT) {
      return CrmFormCreateComponents.advancedComponents.richText;
    }
    if (type === FieldTypeEnum.INPUT_NUMBER) {
      return CrmFormCreateComponents.basicComponents.inputNumber;
    }
    if (type === FieldTypeEnum.DATE_TIME) {
      return CrmFormCreateComponents.basicComponents.dateTime;
    }
    if (type === FieldTypeEnum.RADIO) {
      return CrmFormCreateComponents.basicComponents.radio;
    }
    if (type === FieldTypeEnum.CHECKBOX) {
      return CrmFormCreateComponents.basicComponents.checkbox;
    }
    if ([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(type)) {
      return CrmFormCreateComponents.basicComponents.select;
    }
    if (
      [
        FieldTypeEnum.MEMBER,
        FieldTypeEnum.MEMBER_MULTIPLE,
        FieldTypeEnum.DEPARTMENT,
        FieldTypeEnum.DEPARTMENT_MULTIPLE,
      ].includes(type)
    ) {
      return CrmFormCreateComponents.basicComponents.memberSelect;
    }
    if (type === FieldTypeEnum.DIVIDER) {
      return CrmFormCreateComponents.basicComponents.divider;
    }
    if (type === FieldTypeEnum.INPUT_MULTIPLE) {
      return CrmFormCreateComponents.basicComponents.tagInput;
    }
    if (type === FieldTypeEnum.PICTURE) {
      return CrmFormCreateComponents.advancedComponents.upload;
    }
    if (type === FieldTypeEnum.LOCATION) {
      return CrmFormCreateComponents.advancedComponents.location;
    }
    if (type === FieldTypeEnum.PHONE) {
      return CrmFormCreateComponents.advancedComponents.phone;
    }
    if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(type)) {
      return CrmFormCreateComponents.advancedComponents.dataSource;
    }
    if (type === FieldTypeEnum.SERIAL_NUMBER) {
      return CrmFormCreateComponents.advancedComponents.serialNumber;
    }
    if (type === FieldTypeEnum.LINK) {
      return CrmFormCreateComponents.advancedComponents.link;
    }
    if (type === FieldTypeEnum.ATTACHMENT) {
      return CrmFormCreateComponents.advancedComponents.file;
    }
    if (type === FieldTypeEnum.INDUSTRY) {
      return CrmFormCreateComponents.advancedComponents.industry;
    }
    if (type === FieldTypeEnum.FORMULA) {
      return CrmFormCreateComponents.advancedComponents.formula;
    }
    if ([FieldTypeEnum.SUB_PRODUCT, FieldTypeEnum.SUB_PRICE].includes(type)) {
      return dataTable;
    }
    if (type === FieldTypeEnum.STATISTIC) {
      return CrmFormCreateComponents.advancedComponents.statistics;
    }
  }

  function addItem(item: FormCreateField) {
    const res: FormCreateField = {
      ...cloneDeep(item),
      id: getGenerateId(),
      name: t(item.name),
      isNew: true,
    };
    if (
      [FieldTypeEnum.CHECKBOX, FieldTypeEnum.RADIO, FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(
        item.type
      )
    ) {
      res.options = [
        {
          label: t('crmFormDesign.option', { i: 1 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
        {
          label: t('crmFormDesign.option', { i: 2 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
        {
          label: t('crmFormDesign.option', { i: 3 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
      ];
      res.customOptions = [...res.options];
    }
    list.value.push(res);
    activeItem.value = res;
    nextTick(() => {
      const el = document.getElementById(res.id);
      if (el) {
        el.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      }
    });
  }

  // 旧版内置金额及其副本可能带有必填、唯一规则，计算字段无法在设计器中取消这些校验。
  function clearCopiedFormulaRules(field: FormCreateField) {
    if (field.type === FieldTypeEnum.FORMULA) {
      field.rules = [];
    }
    field.subFields?.forEach(clearCopiedFormulaRules);
    field.refFields?.forEach(clearCopiedFormulaRules);
  }

  function copyItem(item: FormCreateField) {
    const res: FormCreateField = {
      ...cloneDeep(item),
      id: getGenerateId(),
      internalKey: undefined,
      businessKey: undefined,
      disabledProps: [],
      isNew: true,
    };
    clearCopiedFormulaRules(res);
    const dataSourceHasShowFieldItems: FormCreateField[] = [];
    const subFieldIdMap: Record<string, string> = {};
    const isCopySubTable = [FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type);
    const oldSubFields = isCopySubTable ? cloneDeep(res.subFields || []) : [];

    if (
      [FieldTypeEnum.CHECKBOX, FieldTypeEnum.RADIO, FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(
        item.type
      ) &&
      item.options?.length === 0
    ) {
      res.options = [
        {
          label: t('crmFormDesign.option', { i: 1 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
        {
          label: t('crmFormDesign.option', { i: 2 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
        {
          label: t('crmFormDesign.option', { i: 3 }),
          value: getGenerateId(),
          ...([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type) ? { disabled: false } : {}),
        },
      ];
      res.customOptions = [...res.options];
    } else if (isCopySubTable) {
      res.subFields = res.subFields?.map((e) => {
        const nextId = e.resourceFieldId ? e.id : getGenerateId();

        const newItem = {
          ...cloneDeep(e),
          id: nextId,
          internalKey: undefined,
          businessKey: undefined,
          disabledProps: [],
          isNew: true,
        };
        if (res.sumColumns?.includes(e.id)) {
          res.sumColumns = res.sumColumns?.filter((id) => id !== e.id).concat(newItem.id); // 如果原来有配置合计字段，复制后替换成新的字段 id
        }
        if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(e.type) && e.showFields?.length) {
          dataSourceHasShowFieldItems.push(newItem);
        }
        return newItem;
      });
    }

    // 子表格重置一下数据源显示字段父级 id
    dataSourceHasShowFieldItems.forEach((d) => {
      d.showFields?.forEach((dId) => {
        const newDatasourceShowField = res.subFields?.find((e) => e.id.includes(dId));
        if (newDatasourceShowField) {
          if (res.sumColumns?.includes(newDatasourceShowField.id)) {
            res.sumColumns = res.sumColumns
              ?.filter((id) => id !== newDatasourceShowField.id)
              .concat(`${d.id}_ref_${getFieldItemId(newDatasourceShowField)}`); // 如果原来有配置合计字段，复制后替换成新的字段 id
          }
          newDatasourceShowField.id = `${d.id}_ref_${getFieldItemId(newDatasourceShowField)}`;
          newDatasourceShowField.resourceFieldId = d.id;
        }
      });
    });

    if (isCopySubTable) {
      oldSubFields.forEach((oldSubField, index) => {
        const nextSubField = res.subFields?.[index];
        if (!nextSubField) {
          return;
        }
        subFieldIdMap[resolveFieldId(oldSubField, true)] = resolveFieldId(nextSubField, true);
      });

      res.subFields = res.subFields?.map((subField) => {
        if (subField.type !== FieldTypeEnum.FORMULA || !subField.formula) {
          return subField;
        }

        return {
          ...subField,
          formula: remapFormulaFieldIds(subField.formula, subFieldIdMap, res.subFields || []),
        };
      });
    }

    list.value.push(res);
    activeItem.value = res;
    nextTick(() => {
      const el = document.getElementById(res.id);
      if (el) {
        el.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      }
    });
  }

  function deleteItem(item: FormCreateField) {
    let newList = list.value.filter((e) => e.id !== item.id);
    if (activeItem.value?.id === item.id) {
      activeItem.value = null;
    }
    if (item.type === FieldTypeEnum.DATA_SOURCE && item.showFields?.length) {
      // 删除字段时，同时删除数据源字段关联的显示字段
      newList = newList.filter(
        (e) =>
          !item.showFields?.some((id) => {
            return id === e.id || id === getFieldItemId(e); // 数据源显示字段 id 是拼接_ref_的
          })
      );
    }
    if (item.resourceFieldId) {
      // 删除引用的数据源字段时，同时删除数据源配置的字段 id
      const relatedField = list.value.find((e) => e.id === item.resourceFieldId);
      if (relatedField && relatedField.showFields) {
        relatedField.showFields = relatedField.showFields.filter((id) => id !== getFieldItemId(item)); // 数据源显示字段 id 是拼接_ref_的
      }
    }
    if (
      [FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type) &&
      item.subFields?.some((e) => e.id === activeItem.value?.id)
    ) {
      activeItem.value = null;
    }
    list.value = newList;
  }

  defineExpose({
    addItem,
  });
</script>

<style lang="less">
  .crm-form-design--composition {
    @apply relative flex h-full flex-col;
    .crm-form-design--composition-drag-wrapper {
      @apply flex h-full w-full flex-wrap content-start;

      border-radius: var(--border-radius-small);
      .crm-form-design--composition-item {
        @apply relative cursor-move self-start;

        padding: 16px;
        border: 1px solid transparent;
        border-radius: var(--border-radius-small);
        transition: width 0.3s;
        &:hover {
          background-color: var(--text-n9);
          .crm-form-design--composition-item-tools {
            @apply visible;
          }
        }
        .crm-form-design--composition-item-tools {
          @apply invisible absolute z-20 flex items-center;

          top: 16px;
          right: 16px;
          padding: 3px 4px;
          border: 1px solid var(--text-n7);
          border-radius: var(--border-radius-small);
          background-color: var(--text-n10);
          gap: 8px;
        }
        .n-form-item-label {
          @apply cursor-move items-center;

          margin-bottom: 4px;
          padding-bottom: 0;
          .n-form-item-label__text {
            @apply overflow-hidden;
          }
        }
        .n-form-item-feedback-wrapper {
          @apply hidden;
        }
        .crm-form-design--composition-item-mask {
          @apply absolute bottom-0 left-0 right-0 top-0 z-10 cursor-move bg-transparent;
        }
      }
      .crm-form-design--composition-item--active {
        border: 1px solid var(--primary-8);
        background-color: var(--primary-7);
        .crm-form-design--composition-item-tools {
          @apply visible;
        }
      }
      .crm-form-design--composition-item-ghost {
        @apply flex items-center;

        padding: 16px;
        width: 100%;
        border: 1px solid var(--primary-8);
        border-radius: var(--border-radius-small);
        background-color: var(--primary-7);
        gap: 8px;
        line-height: 22px;
      }
    }
    // .crm-form-design--composition-footer {
    //   @apply relative flex w-full;

    //   padding: 12px 0;
    //   border-top: 1px solid var(--text-n8);
    //   gap: 8px;
    //   .crm-form-design--composition-footer-mask {
    //     @apply absolute bottom-0 left-0 right-0 top-0 z-10 bg-transparent;
    //   }
    // }
  }
  .crm-form-design--composition-item-tools-tip {
    padding: 0 4px !important;
    font-size: 12px;
    line-height: 20px;
  }
</style>
