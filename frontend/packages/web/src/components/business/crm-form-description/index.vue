<template>
  <n-spin :show="loading" class="h-full" :description="props.loadingDescription">
    <CrmDescription
      :descriptions="realDescriptions"
      :value-align="props.valueAlign ?? 'end'"
      :class="[`value-align-${props.valueAlign ?? 'end'}`, props.class]"
      :column="props.column"
      :label-width="props.labelWidth"
      :one-line-label="props.oneLineLabel"
      :one-line-value="props.oneLineValue"
      :tooltip-position="props.tooltipPosition"
    >
      <template #divider="{ item }">
        <CrmFormCreateDivider v-if="item.fieldInfo" :field-config="item.fieldInfo" class="!m-0 w-full" />
      </template>
      <template #image="{ item }">
        <n-image-group v-if="item.value?.length">
          <n-space :class="`${props.valueAlign ?? '!justify-end'}`">
            <n-image
              v-for="img in item.value"
              :key="img"
              :src="`${PreviewPictureUrl}/${img}?userId=${userStore.userInfo.id}`"
              width="40"
              height="40"
            />
          </n-space>
        </n-image-group>
        <data v-else>-</data>
      </template>
      <template #[FieldTypeEnum.INPUT]="{ item }">
        <div class="field-line flex w-full items-center">
          <div
            class="mr-[16px] whitespace-nowrap text-[var(--text-n2)]"
            :style="{ width: props.labelWidth || '120px' }"
          >
            {{ item.label }}
          </div>
          <div>{{ item.value || '-' }}</div>
        </div>
      </template>
      <template #[FieldTypeEnum.TEXTAREA]="{ item }">
        <div class="field-line flex w-full items-start">
          <div
            class="mr-[16px] whitespace-nowrap text-[var(--text-n2)]"
            :style="{ width: props.labelWidth || '120px' }"
          >
            {{ item.label }}
          </div>
          <div v-if="item.value" class="break-all" v-html="item.value?.toString().replace(/\n/g, '<br />')"></div>
          <div v-else>-</div>
        </div>
      </template>
      <template #[FieldTypeEnum.RICH_TEXT]="{ item }">
        <div class="field-line flex w-full items-start">
          <div
            class="mr-[16px] shrink-0 whitespace-nowrap text-[var(--text-n2)]"
            :style="{ width: props.labelWidth || '120px' }"
          >
            {{ item.label }}
          </div>
          <RichText
            :value="item.value"
            :label="item.label"
            :approval-task-id="otherSaveParams?.approvalTaskId"
            readonly
          />
        </div>
      </template>
      <!-- 链接字段 -->
      <template #[FieldTypeEnum.LINK]="{ item }">
        <div class="field-line flex w-full items-center">
          <div
            class="mr-[16px] whitespace-nowrap text-[var(--text-n2)]"
            :style="{ width: props.labelWidth || '120px' }"
          >
            {{ item.label }}
          </div>
          <n-tooltip v-if="getFieldLink(item.value)" :delay="300">
            <template #trigger>
              <div class="one-line-text cursor-pointer text-[var(--primary-8)]" @click="openLink(item)">
                {{ item.value }}
              </div>
            </template>
            {{ item.value }}
          </n-tooltip>
          <div v-else class="break-all">{{ item.value || '-' }}</div>
        </div>
      </template>

      <template #dataSource="{ item }">
        <div class="field-line flex w-full items-center overflow-hidden">
          <div class="mr-[16px] shrink-0 text-[var(--text-n2)]" :style="{ width: props.labelWidth || '120px' }">
            {{ item.label }}
          </div>
          <CrmDataSourceLink
            :items="item.sourceItems"
            :multiple="item.fieldInfo?.type === FieldTypeEnum.DATA_SOURCE_MULTIPLE"
            :align="props.valueAlign ?? 'end'"
            :disabled="
              props.disableCustomerLink &&
              item.fieldInfo?.businessKey === 'customerId' &&
              !item.fieldInfo.resourceFieldId
            "
            description
          />
        </div>
      </template>

      <template #[FieldTypeEnum.DATE_TIME]="{ item }">
        <div class="field-line flex w-full items-center">
          <div class="mr-[16px] text-[var(--text-n2)]" :style="{ width: props.labelWidth || '120px' }">
            {{ item.label }}
          </div>
          <CrmDateTime
            v-if="isOpportunityEndDate(item.fieldInfo)"
            v-model:value="formDetail[item.fieldInfo?.id]"
            :field-config="{
              ...item.fieldInfo,
              showLabel: false,
            }"
            :path="item.fieldInfo?.id"
            :disabled="!canEditOpportunityEndDate(item.fieldInfo)"
            isDescriptionRender
            :feedback="feedbackMap[item.fieldInfo?.id]"
            needInitDetail
            @change="canEditOpportunityEndDate(item.fieldInfo) && handleFormChange()"
          />
          <div v-else>{{ item.value || '-' }}</div>
        </div>
      </template>
      <template #[FieldTypeEnum.SELECT]="{ item }">
        <div class="field-line flex w-full items-center">
          <div class="mr-[16px] text-nowrap text-[var(--text-n2)]" :style="{ width: props.labelWidth || '120px' }">
            {{ item.label }}
          </div>
          <CrmTagGroup
            v-if="Array.isArray(item.value) && item.value.length"
            :tags="item.value"
            :label-key="item.tagProps?.labelKey"
            :class="`justify-${props.valueAlign ?? 'end'}`"
          />
          <div v-else>{{ typeof item.value === 'string' ? item.value || '-' : '-' }}</div>
        </div>
      </template>
      <template #[FieldTypeEnum.INPUT_NUMBER]="{ item }">
        <div class="field-line flex w-full items-center">
          <div class="mr-[16px] text-[var(--text-n2)]" :style="{ width: props.labelWidth || '120px' }">
            {{ item.label }}
          </div>
          <div>{{ isNotEmpty(item.value) ? item.value : '-' }}</div>
        </div>
      </template>
      <template #[FieldTypeEnum.ATTACHMENT]="{ item }">
        <div class="field-line flex w-full items-start">
          <div class="mr-[16px] shrink-0 text-[var(--text-n2)]" :style="{ width: props.labelWidth || '120px' }">
            {{ item.label }}
          </div>
          <CrmFileList
            v-if="Array.isArray(item.value) && item.value.length"
            class="flex-1 overflow-hidden"
            :files="item.value as AttachmentInfo[]"
            :readonly="props.readonly"
            @delete-file="handleDeleteFile(item, $event)"
          />
          <div v-else>-</div>
        </div>
      </template>
      <template #[FieldTypeEnum.SUB_PRICE]="{ item }">
        <div class="field-line flex w-full flex-wrap items-center">
          <div class="w-full text-[var(--text-n2)]">
            {{ item.label }}
          </div>
          <CrmSubTable
            :parent-id="item.key || ''"
            :value="item.value as Record<string, any>[] || []"
            :sub-fields="item.fieldInfo?.subFields || []"
            :fixed-column="item.fieldInfo?.fixedColumn"
            :sum-columns="item.fieldInfo?.sumColumns"
            :optionMap="item.optionMap"
            readonly
            isFormDescription
            :disable-data-source-links="props.disableDataSourceLinks"
          />
        </div>
      </template>
      <template #[FieldTypeEnum.SUB_PRODUCT]="{ item }">
        <div class="field-line flex w-full flex-wrap items-center">
          <div class="w-full text-[var(--text-n2)]">
            {{ item.label }}
          </div>
          <CrmSubTable
            :parent-id="item.key || ''"
            :value="item.value as Record<string, any>[] || []"
            :sub-fields="item.fieldInfo?.subFields || []"
            :fixed-column="item.fieldInfo?.fixedColumn"
            :sum-columns="item.fieldInfo?.sumColumns"
            :optionMap="item.optionMap"
            readonly
            isFormDescription
            :disable-data-source-links="props.disableDataSourceLinks"
          />
        </div>
      </template>
      <template #[FieldTypeEnum.STATISTIC]="{ item }">
        <div class="field-line group flex w-full flex-wrap items-center">
          <div class="flex items-center pr-[16px] text-[var(--text-n2)]">
            {{ item.label }}
          </div>
          <div class="flex items-center gap-[8px]">
            {{ item.value === null || item.value === undefined ? '-' : item.value }}
            <CrmPopConfirm
              v-if="item.fieldInfo && !item.fieldInfo.resourceFieldId"
              v-model:show="popShow[item.fieldInfo?.id]"
              :title="t('crmFormCreate.reCalculation')"
              icon-type="warning"
              :content="t('crmFormCreate.reCalculationTip')"
              :positive-text="t('common.confirm')"
              trigger="click"
              :negative-text="t('common.cancel')"
              placement="bottom-end"
              @confirm="handleReCalculation(item.fieldInfo, item)"
            >
              <n-button
                type="warning"
                text
                circle
                size="tiny"
                class="!ml-[8px] !text-[var(--warning-yellow)] opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100"
                :aria-label="t('crmFormCreate.reCalculation')"
              >
                <template #icon><CrmIcon type="iconicon_arithmetic" :size="16" /></template>
              </n-button>
            </CrmPopConfirm>
          </div>
        </div>
      </template>
    </CrmDescription>
  </n-spin>
</template>

<script setup lang="ts">
  import { NButton, NImage, NImageGroup, NSpace, NSpin, NTooltip, useMessage } from 'naive-ui';

  import { PreviewPictureUrl } from '@lib/shared/api/requrls/system/module';
  import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ApprovalFieldPermissionModeEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { formatNumberValueToString, getFieldLink } from '@lib/shared/method/formCreate.js';
  import { isNotEmpty } from '@lib/shared/method/is.js';
  import { CollaborationType } from '@lib/shared/models/customer';
  import type { FormConfig } from '@lib/shared/models/system/module';
  import type { ApprovalFieldPermission } from '@lib/shared/models/system/process';

  import CrmDescription, { Description } from '@/components/pure/crm-description/index.vue';
  import CrmPopConfirm from '@/components/pure/crm-pop-confirm/index.vue';
  import CrmTagGroup from '@/components/pure/crm-tag-group/index.vue';
  import CrmDataSourceLink from '@/components/business/crm-data-source-link/index.vue';
  import CrmFileList from '@/components/business/crm-file-list/index.vue';
  import CrmDateTime from '@/components/business/crm-form-create/components/basic/dateTime.vue';
  import CrmFormCreateDivider from '@/components/business/crm-form-create/components/basic/divider.vue';
  import RichText from '@/components/business/crm-form-create/components/richText/index.vue';
  import { clearCustomFormConfigCache } from '@/components/business/crm-form-create/config';
  import type { AttachmentInfo, FormCreateField } from '@/components/business/crm-form-create/types';
  import type { FormulaDataSourceMap } from '@/components/business/crm-formula/formula-runtime/types.js';
  import { safeParseFormula } from '@/components/business/crm-formula-editor/utils.js';
  import CrmSubTable from '@/components/business/crm-sub-table/index.vue';

  import { refreshStatistic } from '@/api/modules/index.js';
  import useDataSourceDetail, { detailKey, parentDetailKey, sourceOriginKey } from '@/hooks/useDataSourceDetail';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useUserStore from '@/store/modules/user';

  const props = withDefaults(
    defineProps<{
      sourceId: string;
      formKey: FormDesignKeyEnum;
      refreshKey?: number;
      class?: string;
      hiddenFields?: string[];
      column?: number;
      valueAlign?: 'center' | 'start' | 'end';
      labelWidth?: string;
      tooltipPosition?:
        | 'top-start'
        | 'top'
        | 'top-end'
        | 'right-start'
        | 'right'
        | 'right-end'
        | 'bottom-start'
        | 'bottom'
        | 'bottom-end'
        | 'left-start'
        | 'left'
        | 'left-end'
        | undefined;
      readonly?: boolean;
      loadingDescription?: string;
      disableCustomerLink?: boolean;
      oneLineValue?: boolean; // value 是否单行显示
      oneLineLabel?: boolean; // label 是否单行显示
      disableDataSourceLinks?: boolean;
      fieldPermissions?: ApprovalFieldPermission[]; // 字段权限控制
      otherSaveParams?: Record<string, any>;
      customFormId?: string;
      refreshFormConfig?: boolean; // 用于更新后刷新表单(快照)配置
    }>(),
    {
      oneLineLabel: true,
      oneLineValue: true,
    }
  );
  const emit = defineEmits<{
    (
      e: 'init',
      collaborationType?: CollaborationType,
      sourceName?: string,
      detail?: Record<string, any>,
      config?: FormConfig
    ): void;
    (e: 'loadError'): void;
    (e: 'refresh', params: { id: string }): void;
  }>();

  const { t } = useI18n();
  const Message = useMessage();
  const userStore = useUserStore();

  // 快照表单也用所在详情的业务标识，确保与页签中点击名称时一致。
  const currentKey = inject(parentDetailKey, () => detailKey(props.customFormId || props.formKey, props.sourceId));
  const sourceScope = useDataSourceDetail()?.scope(currentKey());
  let disposed = false;
  onBeforeUnmount(() => {
    disposed = true;
  });
  const needInitDetail = computed(() => true);
  const hiddenFieldByPermission = computed(
    () =>
      props.fieldPermissions
        ?.filter((e) => e.permissionType === ApprovalFieldPermissionModeEnum.HIDDEN)
        .map((e) => e.fieldId) || []
  );
  const { formKey, sourceId, otherSaveParams, customFormId } = toRefs(props);
  const {
    fieldList,
    descriptions,
    loading,
    collaborationType,
    sourceName,
    detail,
    formDetail,
    moduleFormConfig,
    formConfig,
    initFormDetail,
    initFormConfig,
    initFormDescription,
    saveForm,
  } = useFormCreateApi({
    formKey,
    sourceId,
    needInitDetail,
    disableDataSourceLinks: props.disableDataSourceLinks,
    linkedDetail: !!sourceScope,
    otherSaveParams,
    customFormId,
  });

  const realDescriptions = computed(() => {
    return descriptions.value
      .filter(
        (item) =>
          item.fieldInfo &&
          !props.hiddenFields?.includes(item.fieldInfo?.id) &&
          !hiddenFieldByPermission.value?.includes(item.fieldInfo?.id) &&
          item.fieldInfo?.show !== false
      )
      .map((item) => {
        // 独占一行
        if (
          item.fieldInfo &&
          [
            FieldTypeEnum.TEXTAREA,
            FieldTypeEnum.RICH_TEXT,
            FieldTypeEnum.DIVIDER,
            FieldTypeEnum.ATTACHMENT,
            FieldTypeEnum.SUB_PRICE,
            FieldTypeEnum.SUB_PRODUCT,
          ].includes(item.fieldInfo?.type)
        ) {
          const extraClass = props.column && props.column > 1 ? '!w-full' : '';
          return {
            ...item,
            class: [item.class, extraClass].filter(Boolean).join(' '), // 合并 class
          };
        }
        return item;
      });
  });
  const isInit = ref(false);

  const feedbackMap = ref<Record<string, string>>({});

  function isOpportunityEndDate(field?: FormCreateField): field is FormCreateField {
    return (
      props.formKey === FormDesignKeyEnum.BUSINESS && field?.businessKey === 'expectedEndTime' && !field.resourceFieldId
    );
  }

  function canEditOpportunityEndDate(field?: FormCreateField) {
    if (props.readonly || !field?.editable) return false;
    // 审批权限
    const permission = props.fieldPermissions?.find((item) => item.fieldId === field.id);
    return !permission || permission.permissionType === ApprovalFieldPermissionModeEnum.EDIT;
  }

  function validateField(field: FormCreateField) {
    if (isOpportunityEndDate(field)) {
      // 商机结束日期字段仍需校验
      if (field.rules.some((rule) => rule.key === 'required')) {
        const currentValue = formDetail.value[field.id];
        if (
          currentValue === null ||
          currentValue === undefined ||
          (Array.isArray(currentValue) && currentValue.length === 0) ||
          (typeof currentValue === 'string' && currentValue.trim() === '')
        ) {
          Message.warning(t('common.notNull', { value: field.name }));
          feedbackMap.value[field.id] = t('common.notNull', { value: field.name });
          return false;
        }
        feedbackMap.value[field.id] = '';
        return true;
      }
    }
    feedbackMap.value[field.id] = '';
    return true;
  }

  function handleFormChange(callback?: () => void) {
    nextTick(async () => {
      try {
        if (!isInit.value) return;
        let hasErrorField = false;
        for (let i = 0; i < fieldList.value.length; i++) {
          const item = fieldList.value[i];
          if (
            [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(item.type) &&
            Array.isArray(formDetail.value[item.id])
          ) {
            // 处理数据源字段，单选传单个值
            formDetail.value[item.id] = formDetail.value[item.id]?.[0];
          }
          if (item.subFields?.length) {
            const parentFieldDetail = formDetail.value[item.id];
            if (parentFieldDetail) {
              parentFieldDetail.forEach((subItem: Record<string, any>) => {
                item.subFields?.forEach((subField) => {
                  if ([FieldTypeEnum.DATA_SOURCE].includes(subField.type) && Array.isArray(subItem[subField.id])) {
                    // 处理数据源字段，单选传单个值
                    subItem[subField.id] = subItem[subField.id]?.[0];
                  }
                });
              });
            }
          }
          if (item.show !== false && !validateField(item)) {
            hasErrorField = true;
            break;
          }
        }
        if (!hasErrorField) {
          await saveForm(formDetail.value, false, callback, true);
        }
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
      }
    });
  }

  // 打开链接
  function openLink(item: any) {
    const url = getFieldLink(item.value);
    if (!url) return;
    if (item.fieldInfo?.openMode === 'openInCurrent') {
      window.location.href = url;
    } else {
      window.open(url, '_blank', 'noopener,noreferrer');
    }
  }

  function handleDeleteFile(item: Description, id: string) {
    item.value = (item.value as AttachmentInfo[]).filter((file) => file.id !== id);
    const fieldId = item.fieldInfo?.id;
    if (!fieldId) return;
    formDetail.value[fieldId] = formDetail.value[fieldId].filter((attachmentId: string) => attachmentId !== id);
    handleFormChange();
  }

  const popShow = ref<Record<string, boolean>>({});
  async function handleReCalculation(field: FormCreateField, value: Description) {
    try {
      const res = await refreshStatistic(props.sourceId, field.id);
      if (res === null) {
        value.value = '-';
      } else {
        value.value = formatNumberValueToString(res, field);
      }
      popShow.value[field.id] = false;
      Message.success(t('common.refreshSuccess'));
      emit('refresh', { id: field.id });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function loadDescription(refreshConfig: boolean) {
    if (disposed) return false;
    if (refreshConfig) {
      if (isInit.value && props.formKey === FormDesignKeyEnum.CUSTOM_FORM && props.customFormId) {
        clearCustomFormConfigCache(props.customFormId);
      }
      const configured = await initFormConfig();
      if (disposed) return false;
      if (sourceScope && configured === false) {
        emit('loadError');
        return false;
      }
    }
    const loaded = await initFormDetail(true);
    if (disposed) return false;
    if (sourceScope && loaded === false) {
      emit('loadError');
      return false;
    }
    sourceScope?.loaded(detail.value);
    return true;
  }

  async function refreshFormDescription() {
    if (!(await loadDescription(!!props.refreshFormConfig))) return;
    emit('init', collaborationType.value, sourceName.value, detail.value, formConfig.value);
  }

  provide(sourceOriginKey, {
    get key() {
      return currentKey();
    },
    refreshDetail: refreshFormDescription,
  });

  watch(
    () => props.refreshKey,
    () => {
      if (!isInit.value) return;
      refreshFormDescription();
    }
  );

  const formulaDataSource = ref<FormulaDataSourceMap>({});

  const evaluationNow = ref<Date | null>(new Date());

  const formulaFormContext = computed(() => ({
    fields: fieldList.value,
    formulaDataSource: formulaDataSource.value,
    evaluationNow,
  }));

  provide('formFieldsProvider', readonly(formulaFormContext));

  function initFormulaDataSourceRemark() {
    formulaDataSource.value = {};
    const fieldMap = new Map(fieldList.value.map((item) => [item.id, item]));
    fieldList.value.forEach((item) => {
      if ([FieldTypeEnum.FORMULA, FieldTypeEnum.INPUT, FieldTypeEnum.SERIAL_NUMBER].includes(item.type)) {
        const { fields } = safeParseFormula(item.formula ?? '');
        fields?.forEach((e: any) => {
          let options = [];
          const targetField = fieldMap.get(e.fieldId);

          if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(e.fieldType)) {
            options = targetField?.initialOptions ?? [];
          } else if (e.fieldType === FieldTypeEnum.SELECT) {
            options = targetField?.options ?? [];
          } else {
            return;
          }

          formulaDataSource.value[e.fieldId] = {
            parserName: true,
            options,
          };
        });
      }
    });
  }

  onBeforeMount(async () => {
    if (!(await loadDescription(true))) return;
    descriptions.value.forEach((e) => {
      if (e.fieldInfo?.type === FieldTypeEnum.STATISTIC) {
        popShow.value[e.fieldInfo?.id || ''] = false;
      }
    });
    initFormulaDataSourceRemark();
    emit('init', collaborationType.value, sourceName.value, detail.value, formConfig.value);
    isInit.value = true;
  });

  defineExpose({
    initFormDescription,
    handleFormChange,
    moduleFormConfig,
    refreshFormDescription,
  });
</script>

<style lang="less">
  .crm-description {
    .crm-form-description-link-button {
      height: 20px !important;
      font-size: 14px !important;
    }
  }
</style>

<style lang="less" scoped>
  :deep(.n-form-item-feedback-wrapper) {
    display: none;
  }
  .value-align-start .field-line {
    justify-content: flex-start;
  }
  .value-align-center .field-line {
    justify-content: center;
  }
  .value-align-end .field-line {
    justify-content: space-between;
  }
</style>
