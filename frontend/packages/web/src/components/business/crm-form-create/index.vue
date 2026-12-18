<template>
  <div ref="formContainerRef" class="h-full">
    <SubmitValidationProgressModal
      v-model:show="progressModalVisible"
      :rules="validationRules"
      :status-list="ruleStatusList"
      :ignore-rule-indices="ignoreRuleIndices"
      @ignore="handleIgnoreSubmitRule"
    />
    <n-form
      ref="formRef"
      :model="formDetail"
      :label-placement="formConfig.labelPos"
      :require-mark-placement="formConfig.labelPos === 'left' ? 'left' : 'right'"
      label-width="auto"
      class="crm-form-create"
    >
      <n-scrollbar>
        <div class="flex h-full w-full flex-wrap content-start">
          <template v-for="item in renderFieldList" :key="item.id">
            <div
              v-if="item.show !== false && item.readable"
              class="crm-form-create-item"
              :style="{ width: item.type === FieldTypeEnum.ATTACHMENT ? '100%' : `${item.fieldWidth * 100}%` }"
            >
              <component
                :is="getItemComponent(item)"
                :id="item.id"
                :key="item.type === FieldTypeEnum.RICH_TEXT ? formResetVersion : undefined"
                v-model:value="formDetail[item.id]"
                :field-config="item.resourceFieldId ? { ...item, rules: [] } : item"
                v-bind="
                  item.type === FieldTypeEnum.RICH_TEXT && uploadFormId
                    ? {
                        uploadParams: {
                          formId: uploadFormId,
                          fieldId: item.id,
                          resourceId: needInitDetail ? sourceId : undefined,
                          approvalTaskId: otherSaveParams?.approvalTaskId,
                        },
                      }
                    : {}
                "
                :form-detail="formDetail"
                :origin-form-detail="originFormDetail"
                :source-id="props.sourceId"
                :path="item.id"
                :form-key="props.formKey"
                :need-init-detail="needInitDetail"
                :form-config="formConfig"
                :readonly="!item.editable"
                @change="(value: any, source: Record<string, any>[], dataSourceFormFields?: FormCreateField[], runtimeFormulaDataSource?: FormulaDataSourceMap) => handleFieldChange(value, source, item, dataSourceFormFields, runtimeFormulaDataSource)"
                @refresh="emit('refresh')"
              />
            </div>
          </template>
        </div>
      </n-scrollbar>
      <div v-if="!props.inlineApprovalEdit" class="crm-form-create-footer" :class="formConfig.optBtnPos">
        <n-button v-if="props.isEdit" type="primary" @click="handleSave(false)">
          {{ t('common.update') }}
        </n-button>
        <template v-else>
          <n-button v-if="formConfig.optBtnContent[0].enable" type="primary" @click="handleSave(false)">
            {{ formConfig.optBtnContent[0].text }}
          </n-button>
          <n-button v-if="formConfig.optBtnContent[1].enable" type="primary" ghost @click="handleSave(true)">
            {{ formConfig.optBtnContent[1].text }}
          </n-button>
        </template>
        <n-button v-if="reviewAction.visible" type="primary" ghost @click="handleReview">
          {{ reviewAction.text }}
        </n-button>
        <n-button v-if="formConfig.optBtnContent[2].enable" secondary @click="emit('cancel')">
          {{ formConfig.optBtnContent[2].text }}
        </n-button>
      </div>
    </n-form>
  </div>
</template>

<script setup lang="ts">
  import { FormInst, NButton, NForm, NScrollbar, useMessage } from 'naive-ui';
  import { cloneDeep } from 'lodash-es';
  import dayjs from 'dayjs';

  import {
    FieldDataSourceTypeEnum,
    FieldTypeEnum,
    FormDesignKeyEnum,
    FormLinkScenarioEnum,
  } from '@lib/shared/enums/formDesignEnum';
  import { ApprovalFieldPermissionModeEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { getCityPath, getGenerateId, getIndustryPath } from '@lib/shared/method';
  import {
    dataSourceTypes,
    getDisplayFieldText,
    getFieldItemId,
    isCustomDataSourceType,
    linkAllAcceptTypes,
    mergeUniqueOptions,
    multipleTypes,
    singleTypes,
    specialBusinessKeyMap,
    transformData,
    transformFieldValue,
  } from '@lib/shared/method/formCreate';
  import {
    FormSubmitValidationRule,
    FormSubmitValidationRuleStatus,
    FormViewSize,
  } from '@lib/shared/models/system/module';
  import type { ApprovalFieldPermission } from '@lib/shared/models/system/process';

  import CrmFormCreateComponents from '@/components/business/crm-form-create/components';
  import SubmitValidationProgressModal from '@/components/business/crm-form-create/components/submitValidationProgressModal.vue';
  import { type DataSourceSubFieldLinkField, FormCreateField } from '@/components/business/crm-form-create/types';

  import { getDatasourceRefDetailList } from '@/api/modules';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormReviewAction from '@/hooks/useFormReviewAction';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';

  import { formKeyMap } from '../crm-data-source-select/config';
  import { executeFormFormula } from '../crm-formula/formula-runtime/formula-executor';
  import { FormulaDataSourceMap } from '../crm-formula/formula-runtime/types';
  import { formatFormulaResultValue } from '../crm-formula/utils';
  import { safeParseFormula } from '../crm-formula-editor/utils';
  import { getFormConfigApiMap, multipleValueTypeList } from './config';

  const props = defineProps<{
    isEdit?: boolean;
    sourceId?: string;
    formKey: FormDesignKeyEnum;
    needInitDetail?: boolean; // 是否需要初始化详情
    initialSourceName?: string; // 初始化详情时的名称
    otherSaveParams?: Record<string, any>;
    linkFormInfo?: Record<string, any>; // 关联表单信息
    linkFormKey?: FormDesignKeyEnum;
    linkScenario?: FormLinkScenarioEnum; // 关联表单场景
    customFormId?: string;
    inlineApprovalEdit?: boolean;
    approvalFieldPermissions?: ApprovalFieldPermission[];
  }>();
  const emit = defineEmits<{
    (e: 'cancel'): void;
    (e: 'init', title: string, formViewSize?: FormViewSize): void;
    (e: 'ready'): void;
    (e: 'saved', isContinue: boolean, res: any, isUpdateReview?: boolean): void;
    (e: 'review', res: any): void;
    (e: 'refresh'): void;
  }>();

  const { t } = useI18n();
  const Message = useMessage();
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();

  const formLoading = defineModel<boolean>('loading', {
    default: false,
  });
  const formUnsaved = defineModel<boolean>('unsaved', {
    default: false,
  });

  const formRef = ref<FormInst>();
  const formContainerRef = ref<HTMLElement>();
  const {
    needInitDetail,
    formKey,
    sourceId,
    initialSourceName,
    otherSaveParams,
    linkFormInfo,
    linkFormKey,
    linkScenario,
    customFormId,
  } = toRefs(props);

  const {
    fieldList,
    formConfig,
    formDetail,
    formResetVersion,
    originFormDetail,
    unsaved,
    loading,
    formCreateTitle,
    initFormConfig,
    initFormDetail,
    saveForm,
    initForm,
    initFormShowControl,
    applyFieldLink,
    detail,
  } = useFormCreateApi({
    formKey,
    sourceId,
    needInitDetail,
    initialSourceName,
    otherSaveParams,
    linkFormInfo,
    linkFormKey,
    linkScenario,
    customFormId,
  });

  // 关联视图和快照视图共享同一份后端表单定义。
  const uploadFormKeys: Partial<Record<FormDesignKeyEnum, FormDesignKeyEnum>> = {
    [FormDesignKeyEnum.CUSTOMER_CONTACT]: FormDesignKeyEnum.CONTACT,
    [FormDesignKeyEnum.BUSINESS_CONTACT]: FormDesignKeyEnum.CONTACT,
    [FormDesignKeyEnum.CUSTOMER_OPPORTUNITY]: FormDesignKeyEnum.BUSINESS,
    [FormDesignKeyEnum.CLUE_TRANSITION_CUSTOMER]: FormDesignKeyEnum.CUSTOMER,
    [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: FormDesignKeyEnum.CUSTOMER,
    [FormDesignKeyEnum.CLUE_POOL]: FormDesignKeyEnum.CLUE,
    [FormDesignKeyEnum.FOLLOW_PLAN]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
    [FormDesignKeyEnum.FOLLOW_PLAN_CLUE]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
    [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
    [FormDesignKeyEnum.FOLLOW_RECORD]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
    [FormDesignKeyEnum.FOLLOW_RECORD_CLUE]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
    [FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
    [FormDesignKeyEnum.CONTRACT_SNAPSHOT]: FormDesignKeyEnum.CONTRACT,
    [FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT]: FormDesignKeyEnum.CONTRACT_PAYMENT,
    [FormDesignKeyEnum.INVOICE_SNAPSHOT]: FormDesignKeyEnum.INVOICE,
    [FormDesignKeyEnum.CONTRACT_INVOICE]: FormDesignKeyEnum.INVOICE,
    [FormDesignKeyEnum.OPPORTUNITY_QUOTATION_SNAPSHOT]: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
    [FormDesignKeyEnum.ORDER_SNAPSHOT]: FormDesignKeyEnum.ORDER,
    [FormDesignKeyEnum.CONTRACT_ORDER]: FormDesignKeyEnum.ORDER,
    [FormDesignKeyEnum.CUSTOMER_ORDER]: FormDesignKeyEnum.ORDER,
  };
  const uploadFormId = computed(() =>
    props.formKey === FormDesignKeyEnum.CUSTOM_FORM
      ? props.customFormId
      : uploadFormKeys[props.formKey] ?? props.formKey
  );

  const { reviewAction, shouldConfirmUpdateChange, initApprovalReviewConfig } = useFormReviewAction({
    formKey,
    approvalFormKey: customFormId,
    isEdit: computed(() => props.isEdit),
    approvalStatus: computed(() => detail.value?.approvalStatus),
    detail,
  });

  const renderFieldList = computed(() => {
    if (!props.inlineApprovalEdit || !props.approvalFieldPermissions) {
      return fieldList.value;
    }

    const permissionMap = new Map(props.approvalFieldPermissions.map((item) => [item.fieldId, item.permissionType]));
    return fieldList.value.map((field) => {
      const permission = permissionMap.get(field.id);
      const canEdit = permission === ApprovalFieldPermissionModeEnum.EDIT && field.editable !== false;

      return {
        ...field,
        readable: permission !== ApprovalFieldPermissionModeEnum.HIDDEN && field.readable !== false,
        editable: canEdit,
        rules: canEdit ? field.rules : [],
      };
    });
  });

  function getItemComponent(item: FormCreateField) {
    if (item.type === FieldTypeEnum.RICH_TEXT) {
      return CrmFormCreateComponents.advancedComponents.richText;
    }
    if (item.type === FieldTypeEnum.INPUT || item.resourceFieldId) {
      return CrmFormCreateComponents.basicComponents.singleText;
    }
    if (item.type === FieldTypeEnum.TEXTAREA) {
      return CrmFormCreateComponents.basicComponents.textarea;
    }
    if (item.type === FieldTypeEnum.INPUT_NUMBER) {
      return CrmFormCreateComponents.basicComponents.inputNumber;
    }
    if (item.type === FieldTypeEnum.DATE_TIME) {
      return CrmFormCreateComponents.basicComponents.dateTime;
    }
    if (item.type === FieldTypeEnum.RADIO) {
      return CrmFormCreateComponents.basicComponents.radio;
    }
    if (item.type === FieldTypeEnum.CHECKBOX) {
      return CrmFormCreateComponents.basicComponents.checkbox;
    }
    if ([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type)) {
      return CrmFormCreateComponents.basicComponents.select;
    }
    if ([FieldTypeEnum.MEMBER, FieldTypeEnum.MEMBER_MULTIPLE].includes(item.type)) {
      return CrmFormCreateComponents.basicComponents.memberSelect;
    }
    if ([FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(item.type)) {
      return CrmFormCreateComponents.basicComponents.memberSelect;
    }
    if (item.type === FieldTypeEnum.DIVIDER) {
      return CrmFormCreateComponents.basicComponents.divider;
    }
    if (item.type === FieldTypeEnum.INPUT_MULTIPLE) {
      return CrmFormCreateComponents.basicComponents.tagInput;
    }
    if (item.type === FieldTypeEnum.PICTURE) {
      return CrmFormCreateComponents.advancedComponents.upload;
    }
    if (item.type === FieldTypeEnum.LOCATION) {
      return CrmFormCreateComponents.advancedComponents.location;
    }
    if (item.type === FieldTypeEnum.PHONE) {
      return CrmFormCreateComponents.advancedComponents.phone;
    }
    if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type)) {
      return CrmFormCreateComponents.advancedComponents.dataSource;
    }
    if (item.type === FieldTypeEnum.SERIAL_NUMBER) {
      return CrmFormCreateComponents.advancedComponents.serialNumber;
    }
    if (item.type === FieldTypeEnum.LINK) {
      return CrmFormCreateComponents.advancedComponents.link;
    }
    if (item.type === FieldTypeEnum.ATTACHMENT) {
      return CrmFormCreateComponents.advancedComponents.file;
    }
    if (item.type === FieldTypeEnum.INDUSTRY) {
      return CrmFormCreateComponents.advancedComponents.industry;
    }
    if (item.type === FieldTypeEnum.FORMULA) {
      return CrmFormCreateComponents.advancedComponents.formula;
    }
    if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type)) {
      return CrmFormCreateComponents.advancedComponents.dataTable;
    }
    if (item.type === FieldTypeEnum.STATISTIC) {
      return CrmFormCreateComponents.advancedComponents.statistics;
    }
  }

  function applyDatasourceFieldLink(
    value: any,
    item: FormCreateField,
    currentSource?: Record<string, any>,
    dataSourceFormFields?: FormCreateField[]
  ) {
    item.linkFields?.forEach((linkField) => {
      if (linkField.enable === false) {
        return;
      }
      const targetField = fieldList.value.find((f) => f.id === linkField.current);
      // 如果联动字段是当前字段本身，则直接赋值；若是当前字段内的其他字段，则赋值对应的值
      if (targetField && (item.id === linkField.link || item.businessKey === linkField.link)) {
        // 暂时只有这一种联动
        if (linkField.method === 'fill') {
          // 处理多选/单选数据源
          if (targetField.dataSourceType !== item.dataSourceType) {
            // 不同数据源类型不填充
            return;
          }
          formDetail.value[targetField.id] = value;
          if (!targetField.initialOptions) {
            targetField.initialOptions = [
              {
                id: Array.isArray(value) ? value[0] : value,
                name: currentSource?.name,
              },
            ];
          } else {
            targetField.initialOptions.push({
              id: Array.isArray(value) ? value[0] : value,
              name: currentSource?.name,
            });
          }
        }
      } else {
        // 获取目标数据源表单的目标字段，用来读取业务 key 值
        const currentDatasourceFormField = dataSourceFormFields?.find((f) => f.id === linkField.link);
        if (targetField && currentDatasourceFormField) {
          if (linkField.method === 'fill') {
            // 暂时只有这一种联动
            if (targetField.dataSourceType !== currentDatasourceFormField.dataSourceType) {
              // 不同数据源类型不填充
              return;
            }
            const currentSourceValue = currentDatasourceFormField.businessKey
              ? currentSource?.[currentDatasourceFormField.businessKey]
              : currentSource?.moduleFields?.find((e: any) => e.fieldId === currentDatasourceFormField.id)?.fieldValue;
            if (currentSourceValue === undefined || currentSourceValue === null) {
              targetField.initialOptions = [];
              // 处理多选/单选值
              if (multipleValueTypeList.includes(targetField.type) || targetField.type === FieldTypeEnum.DATA_SOURCE) {
                formDetail.value[targetField.id] = [];
              } else {
                formDetail.value[targetField.id] = '';
              }
              if (targetField.showFields?.length) {
                // 无值清空显示字段
                const showFields = fieldList.value.filter((f) => targetField.showFields?.includes(getFieldItemId(f)));
                showFields.forEach((field) => {
                  formDetail.value[field.id] = '';
                });
              }
              return;
            }
            // 如果有业务 key，则取业务 key 的值（specialBusinessKeyMap读取特殊业务字段值），否则取字段值
            const currentSourceName = currentDatasourceFormField.businessKey
              ? currentSource?.[
                  specialBusinessKeyMap[currentDatasourceFormField.businessKey] ||
                    currentDatasourceFormField.businessKey
                ]
              : currentSource?.[linkField.link];
            // 处理多选/单选值
            if (multipleValueTypeList.includes(targetField.type) || targetField.type === FieldTypeEnum.DATA_SOURCE) {
              formDetail.value[targetField.id] = Array.isArray(currentSourceValue)
                ? currentSourceValue
                : [currentSourceValue];
            } else {
              formDetail.value[targetField.id] = currentSourceValue;
            }
            if (!targetField.initialOptions) {
              targetField.initialOptions = Array.isArray(currentSourceValue)
                ? currentSourceValue.map((e, i) => ({
                    name: currentSourceName[i],
                    id: e,
                  }))
                : [
                    {
                      name: Array.isArray(currentSourceName) ? currentSourceName[0] : currentSourceName,
                      id: currentSourceValue,
                    },
                  ];
            } else if (Array.isArray(currentSourceValue)) {
              // 多选
              targetField.initialOptions = currentSourceValue.map((e, i) => ({
                name: currentSourceName[i],
                id: e,
              }));
            } else {
              targetField.initialOptions = [
                {
                  name: Array.isArray(currentSourceName) ? currentSourceName[0] : currentSourceName,
                  id: currentSourceValue,
                },
              ];
            }
          }
        }
      }
    });
    nextTick(() => {
      formRef.value?.restoreValidation();
    });
  }

  async function initDatasourceLinkOptions(
    beFilledSubFields: Set<FormCreateField>,
    datasourceMap: Record<string, string[]>
  ) {
    try {
      const paramsList = Object.keys(datasourceMap).map((key) => ({
        sourceIds: Array.from(new Set(datasourceMap[key])),
        dataSourceType: key,
      }));
      const resList = await Promise.all(paramsList.map((params) => getDatasourceRefDetailList(params)));
      const datasourceFormConfigGroup = await Promise.all(
        paramsList.map((params) => {
          if (isCustomDataSourceType(params.dataSourceType)) {
            return getFormConfigApiMap[FormDesignKeyEnum.CUSTOM_FORM](params.dataSourceType);
          }
          return getFormConfigApiMap[
            formKeyMap[params.dataSourceType as FieldDataSourceTypeEnum] as FormDesignKeyEnum
          ]();
        })
      );
      beFilledSubFields.forEach((field) => {
        const currentRes = resList[paramsList.findIndex((params) => params.dataSourceType === field.dataSourceType)];
        const currentFormConfig =
          datasourceFormConfigGroup[paramsList.findIndex((params) => params.dataSourceType === field.dataSourceType)];
        const newOptions = field.initialOptions?.map((option) => {
          const currentOption = currentRes.find((res) => res.id === option.id);
          if (currentOption) {
            return {
              ...transformData({
                // transformData 会原地替换子表格中的选项 ID，保留原始详情供其他字段使用。
                item: cloneDeep(currentOption),
                originalData: currentOption,
                fields: currentFormConfig.fields || [],
                excludeFieldIds: [],
                needParseSubTable: true,
              }),
              ...option,
            };
          }
          return option;
        });
        field.initialOptions = newOptions;
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
      Message.warning(t('crmFormCreate.dataSourceLinkOptionsFailed'));
    }
  }

  function applySubFieldLink(
    subLinkFieldParents: DataSourceSubFieldLinkField[],
    currentSource?: Record<string, any>,
    dataSourceFormFields?: FormCreateField[]
  ) {
    const datasourceMap: Record<string, string[]> = {};
    const beFilledSubFields = new Set<FormCreateField>(); // 多行共用同一个子字段，只初始化一次
    subLinkFieldParents.forEach((linkField) => {
      if (linkField.enable === false) {
        return;
      }
      const currentParentField = fieldList.value.find((f) => f.id === linkField.current); // 被填充的字段
      const parentLinkField = dataSourceFormFields?.find((f) => f.id === linkField.link); // 填充字段
      if (currentParentField && parentLinkField && currentSource) {
        if (linkField.method === 'fill') {
          const linkFieldInfo = currentSource[parentLinkField.businessKey || parentLinkField.id];
          const result: Record<string, any>[] = [];
          linkFieldInfo?.forEach((subData: Record<string, any>) => {
            const line: Record<string, any> = {
              id: getGenerateId(),
            };
            linkField.childLinks?.forEach((childLink) => {
              if (childLink.enable === false) {
                return;
              }
              const currentChildField = currentParentField.subFields?.find((f) => f.id === childLink.current); // 被填充的子字段
              const childLinkField = parentLinkField.subFields?.find((f) => f.id === childLink.link); // 填充字段
              if (currentChildField && childLinkField) {
                const key = childLinkField.businessKey || childLinkField.id;
                const currentKey = currentChildField.businessKey || currentChildField.id;
                switch (true) {
                  case dataSourceTypes.includes(currentChildField.type):
                    if (subData[`${childLinkField.id}_original`] && currentChildField.dataSourceType) {
                      if (datasourceMap[currentChildField.dataSourceType] === undefined) {
                        datasourceMap[currentChildField.dataSourceType] = [];
                      }
                      datasourceMap[currentChildField.dataSourceType].push(subData[`${childLinkField.id}_original`]); // 先将数据源字段的值存起来，等循环结束后一起去重填充到initialOptions中，避免重复请求接口
                      currentChildField.initialOptions = mergeUniqueOptions(currentChildField.initialOptions || [], [
                        {
                          id: subData[`${childLinkField.id}_original`],
                          name: currentSource.optionMap[key]?.find(
                            (e: any) => e.id === subData[`${childLinkField.id}_original`]
                          )?.name,
                          isFormLinkFilled: true, // 用于区分是表单联动填充的选项还是其他途径的选项，主要用于数据源显示字段的回显
                        },
                      ]);
                      line[currentKey] = [subData[`${childLinkField.id}_original`]];
                      if (subData.price_sub && childLinkField.dataSourceType === FieldDataSourceTypeEnum.PRICE) {
                        line.price_sub = subData.price_sub; // 价格表子表格特殊处理，price_sub是行号
                        line[currentKey].push(subData.price_sub);
                        // 同时在initialOptions里填充行号子项以区分父子
                        currentChildField.initialOptions?.push({
                          id: subData.price_sub,
                          parentId: subData[`${childLinkField.id}_original`],
                          isFormLinkFilled: true, // 用于区分是表单联动填充的选项还是其他途径的选项，主要用于数据源显示字段的回显
                        });
                      }
                      currentChildField.fieldValue = subData[`${childLinkField.id}_original`];
                      beFilledSubFields.add(currentChildField);
                    }
                    break;
                  case multipleTypes.includes(currentChildField.type):
                    // 多选填充
                    if (childLinkField.type === FieldTypeEnum.INPUT_MULTIPLE) {
                      // 标签直接填充
                      line[currentKey] = Array.isArray(subData[key]) ? subData[key].slice(0, 10) : [subData[key]];
                    } else {
                      // 其他多选类型需匹配名称相等的选项值
                      line[currentKey] =
                        currentChildField.options?.filter((e) => subData[key].includes(e.label)).map((e) => e.value) ||
                        [];
                    }
                    break;
                  case singleTypes.includes(currentChildField.type):
                    // 单选填充需要匹配名称相同的选项值
                    line[currentKey] = currentChildField.options?.find((e) => e.label === subData[key])?.value || '';
                    break;
                  case linkAllAcceptTypes.includes(currentChildField.type):
                    // 文本输入类型可填充任何字段类型值
                    const limitLength = currentChildField.type === FieldTypeEnum.INPUT ? 255 : 3000;
                    if (dataSourceTypes.includes(childLinkField.type)) {
                      // 联动的字段是数据源则填充选项名
                      line[currentKey] = currentSource.optionMap[key]?.find(
                        (e: any) => e.id === subData[`${childLinkField.id}_original`]
                      )?.name;
                      line[currentKey] = line[currentKey]?.slice(0, limitLength);
                    } else if (multipleTypes.includes(childLinkField.type)) {
                      // 联动的字段是多选则拼接选项名
                      line[currentKey] = subData[key].join(',').slice(0, limitLength);
                    } else if (childLinkField.type === FieldTypeEnum.DATE_TIME) {
                      // 联动的字段是日期时间则转换
                      if (childLinkField.dateType === 'month') {
                        line[currentKey] = dayjs(subData[key]).format('YYYY-MM');
                      } else if (childLinkField.dateType === 'date') {
                        line[currentKey] = dayjs(subData[key]).format('YYYY-MM-DD');
                      } else {
                        line[currentKey] = dayjs(subData[key]).format('YYYY-MM-DD HH:mm:ss');
                      }
                    } else if (childLinkField.type === FieldTypeEnum.LOCATION) {
                      // 联动的字段是省市区则填充城市路径
                      const addressArr: string[] = subData[key].split('-') || [];
                      line[currentKey] = addressArr.length
                        ? `${getCityPath(addressArr[0])}-${addressArr.filter((e, i) => i > 0).join('-')}`
                        : '-';
                    } else if (childLinkField.type === FieldTypeEnum.INDUSTRY) {
                      line[currentKey] = subData[key] ? getIndustryPath(subData[key] as string) : '-';
                    } else if (
                      childLinkField.type === FieldTypeEnum.TEXTAREA &&
                      currentChildField.type === FieldTypeEnum.INPUT
                    ) {
                      line[currentKey] = subData[key].slice(0, limitLength);
                    } else if ([FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.FORMULA].includes(childLinkField.type)) {
                      line[currentKey] = subData[key]?.toString();
                    } else {
                      line[currentKey] = subData[key];
                    }
                    break;
                  case [FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.DATE_TIME, FieldTypeEnum.PHONE].includes(
                    currentChildField.type
                  ):
                    line[currentKey] = subData[`${childLinkField.id}_original`];
                    break;
                  case [FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(currentChildField.type):
                    line[currentKey] = subData[`${childLinkField.id}_original`];
                    currentChildField.initialOptions = mergeUniqueOptions(currentChildField.initialOptions || [], [
                      {
                        id: subData[`${childLinkField.id}_original`],
                        name: currentSource.optionMap[key]?.find(
                          (opt: any) => opt.id === subData[`${childLinkField.id}_original`]
                        )?.name,
                        isFormLinkFilled: true, // 用于区分是表单联动填充的选项还是其他途径的选项，主要用于数据源显示字段的回显
                      },
                    ]);
                    break;
                  case [FieldTypeEnum.MEMBER_MULTIPLE, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(
                    currentChildField.type
                  ):
                    line[currentKey] = Array.isArray(subData[`${childLinkField.id}_original`])
                      ? subData[`${childLinkField.id}_original`]
                      : [subData[`${childLinkField.id}_original`]];
                    currentChildField.initialOptions = mergeUniqueOptions(
                      currentChildField.initialOptions || [],
                      Array.from(subData[`${childLinkField.id}_original`] || []).map((e) => ({
                        id: e,
                        name: currentSource.optionMap[key]?.find((opt: any) => opt.id === e)?.name,
                        isFormLinkFilled: true, // 用于区分是表单联动填充的选项还是其他途径的选项，主要用于数据源显示字段的回显
                      }))
                    );
                    break;
                  default:
                    line[currentKey] = subData[key] === '-' ? '' : subData[key];
                    break;
                }
              }
            });
            result.push(line);
          });
          formDetail.value[currentParentField.id] = result;
        }
      }
    });
    if (Object.keys(datasourceMap).length > 0) {
      // 将数据源字段的值去重后填充到对应字段的initialOptions中
      initDatasourceLinkOptions(beFilledSubFields, datasourceMap);
    }
  }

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
            options = props.needInitDetail ? targetField?.initialOptions ?? [] : [];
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

  // 只记录日期控件的清空事件，避免表单初始化、显隐联动产生的空值清除已有日期。
  const clearedDateIds = new Set<string>();
  watch(originFormDetail, () => clearedDateIds.clear());

  function getDateClearParams() {
    if (!props.sourceId || !props.needInitDetail || !clearedDateIds.size) return {};
    const dateKeys: Partial<Record<FormDesignKeyEnum, string[]>> = {
      [FormDesignKeyEnum.CONTRACT]: ['startTime', 'endTime'],
      [FormDesignKeyEnum.CONTRACT_SNAPSHOT]: ['startTime', 'endTime'],
      [FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD]: ['recordEndTime'],
      [FormDesignKeyEnum.FOLLOW_PLAN]: ['estimatedTime'],
      [FormDesignKeyEnum.FOLLOW_RECORD]: ['followTime'],
    };
    const clearFields: string[] = [];
    fieldList.value.forEach((item) => {
      if (
        item.businessKey &&
        dateKeys[props.formKey]?.includes(item.businessKey) &&
        clearedDateIds.has(item.id) &&
        item.show !== false &&
        item.readable &&
        item.editable &&
        !item.resourceFieldId &&
        formDetail.value[item.id] === null
      ) {
        clearFields.push(item.businessKey);
      }
    });
    return clearFields.length ? { clearFields } : {};
  }

  function handleFieldChange(
    value: any,
    source: Record<string, any>[],
    item: FormCreateField,
    dataSourceFormFields?: FormCreateField[],
    runtimeFormulaDataSource?: FormulaDataSourceMap
  ) {
    if (item.type === FieldTypeEnum.DATE_TIME && item.businessKey) {
      if (value === null && originFormDetail.value[item.id] != null) {
        clearedDateIds.add(item.id);
      } else {
        clearedDateIds.delete(item.id);
      }
    }
    if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type) && runtimeFormulaDataSource) {
      Object.assign(formulaDataSource.value, runtimeFormulaDataSource);
      unsaved.value = true;
      return;
    }

    // 控制显示规则
    if (item.showControlRules?.length) {
      initFormShowControl(value);
      nextTick(() => {
        const labelNodes = Array.from(document.querySelectorAll('.n-form-item-label'));
        const noWidthLabelNodes = labelNodes.filter((e) => (e as HTMLElement).style.width === '');
        const hasWidthLabelNode = labelNodes.filter((e) => (e as HTMLElement).style.width !== '')[0];
        if (noWidthLabelNodes.length > 0) {
          noWidthLabelNodes.forEach((e) => {
            (e as HTMLElement).style.width = `${hasWidthLabelNode?.clientWidth}px`;
          });
        }
      });
    }
    // 字段联动
    if (item.linkProp?.targetField && item.linkProp?.linkOptions.length) {
      applyFieldLink(item, () => {
        nextTick(() => {
          formRef.value?.restoreValidation();
        });
      });
    }
    // 单选数据源字段联动
    if (item.linkFields?.length && value && value.length) {
      applyDatasourceFieldLink(
        value,
        item,
        source.find((s) => s.id === value[0]), // 当前选中的数据源对象，因为本身字段只能是单选数据源
        dataSourceFormFields
      );
    }
    // 单选数据源子表格数据联动
    if (item.childLinkFields?.length && value && value.length) {
      applySubFieldLink(
        item.childLinkFields,
        source.find((s) => s.id === value[0]), // 当前选中的数据源对象，因为本身字段只能是单选数据源
        dataSourceFormFields
      );
    }
    if (item.type === FieldTypeEnum.DATA_SOURCE && item.showFields?.length) {
      // 数据源显示字段联动
      const showFields = fieldList.value.filter((f) => f.resourceFieldId === item.id);
      showFields.forEach((field) => {
        const target = source.find((s) => s.id === value[0]);
        const fieldValue =
          field.businessKey && specialBusinessKeyMap[field.businessKey]
            ? target?.[specialBusinessKeyMap[field.businessKey]]
            : target?.[field.businessKey || getFieldItemId(field)];

        formDetail.value[field.id] =
          field.type === FieldTypeEnum.FORMULA
            ? formatFormulaResultValue(fieldValue, field)
            : getDisplayFieldText(field, fieldValue);
      });
    }

    // 计算组件的数据源标记source 用于获取数据源name
    if (
      formulaDataSource.value[item.id]?.parserName &&
      [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type)
    ) {
      formulaDataSource.value[item.id].options = source;
    }

    unsaved.value = true;
  }

  function transformSubFieldsValue(item: FormCreateField, result: Record<string, any>[]) {
    const currentFieldValues = result.map((res) => res[item.businessKey || item.id]);
    currentFieldValues.forEach((fieldValue, index) => {
      if (
        [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(item.type) &&
        Array.isArray(fieldValue)
      ) {
        // 处理数据源/成员/部门字段，单选传单个值
        result[index][item.businessKey || item.id] = result[index].price_sub
          ? fieldValue?.filter((e) => e !== result[index].price_sub)[0] // 价格表子表格特殊处理，price_sub是行号，这里不填充到fieldValue中
          : fieldValue?.[0];
      } else if (item.type === FieldTypeEnum.PHONE) {
        // 去空格
        result[index][item.businessKey || item.id] = fieldValue?.replace(/[\s\uFEFF\xA0]+/g, '');
      } else if (item.type === FieldTypeEnum.DATE_TIME && typeof fieldValue === 'string') {
        // 去空格
        result[index][item.businessKey || item.id] = dayjs(fieldValue).valueOf();
      } else if (item.type === FieldTypeEnum.INPUT_NUMBER) {
        // 数字字段需要重置一下小数位，确保每次保存按照最新配置的小数位保存
        result[index][item.businessKey || item.id] = Number(Number(fieldValue).toFixed(item.precision));
      }
    });
  }

  function scrollToFirstError(errors: any[]) {
    const firstErrorId = errors[0]?.[0]?.field;
    if (firstErrorId) {
      const fieldElement = document.getElementById(firstErrorId);
      if (fieldElement) {
        fieldElement.scrollIntoView({ behavior: 'smooth', block: 'center' });
        return;
      }

      nextTick(() => {
        const errorElement = formContainerRef.value?.querySelector('.n-form-item-blank--error');
        const errorFormItem = errorElement?.closest('.n-form-item');
        errorFormItem?.scrollIntoView({ behavior: 'smooth', block: 'center' });
      });
    }
  }

  function buildSavePayload() {
    const result = cloneDeep(formDetail.value);
    fieldList.value.forEach((item) => {
      if ([FieldTypeEnum.SUB_PRODUCT, FieldTypeEnum.SUB_PRICE].includes(item.type) && item.subFields?.length) {
        item.subFields.forEach((subField) => {
          transformSubFieldsValue(subField, result[item.id]);
        });
      } else {
        transformFieldValue(item, result, item.id);
      }
    });
    return result;
  }

  const progressModalVisible = ref(false);
  const ruleStatusList = ref<FormSubmitValidationRuleStatus[]>([]);
  const ignoreRuleIndices = ref<number[]>([]);
  const isSubmitValidationRunning = ref(false);
  let submitValidationCanceled = false;
  let resolveIgnoredRules: ((shouldSubmit: boolean) => void) | null = null;

  watch(
    progressModalVisible,
    (visible) => {
      if (visible || !isSubmitValidationRunning.value) return;

      submitValidationCanceled = true;
      ignoreRuleIndices.value = [];
      const resolve = resolveIgnoredRules;
      resolveIgnoredRules = null;
      resolve?.(false);
    },
    { flush: 'sync' }
  );

  const validationRules = computed(() => (formConfig.value.validationRules || []).filter((rule) => rule.enable));

  // 单条规则求值：严格 FALSE 返回 false；其他情况（非布尔/解析失败）一律放行
  function evaluateSubmitRule(rule: FormSubmitValidationRule): boolean {
    try {
      const result = executeFormFormula({
        formula: rule.formula,
        formDetail: formDetail.value,
        fields: fieldList.value,
        formulaDataSource: formulaDataSource.value,
        needInitDetail: props.needInitDetail,
        evaluationNow: evaluationNow.value,
        expectedType: 'boolean',
      });
      return result?.rawResult !== false;
    } catch (error) {
      // Fail-open: a broken rule must never block a legitimate submission.
      return true;
    }
  }

  function sleep(ms: number) {
    return new Promise<void>((resolve) => {
      setTimeout(resolve, ms);
    });
  }

  function handleIgnoreSubmitRule(index: number) {
    if (!ignoreRuleIndices.value.includes(index)) return;

    ruleStatusList.value[index] = 'ignored';
    ignoreRuleIndices.value = ignoreRuleIndices.value.filter((ruleIndex) => ruleIndex !== index);
    if (ignoreRuleIndices.value.length === 0) {
      const hasBlockingFailure = ruleStatusList.value.some(
        (status, ruleIndex) => status === 'fail' && !validationRules.value[ruleIndex]?.allowIgnore
      );
      if (hasBlockingFailure) return;

      const resolve = resolveIgnoredRules;
      resolveIgnoredRules = null;
      progressModalVisible.value = false;
      resolve?.(true);
    }
  }

  async function validateSubmitRules(): Promise<boolean> {
    if (isSubmitValidationRunning.value) return false;
    const rules = validationRules.value;
    if (rules.length === 0) {
      return true;
    }
    isSubmitValidationRunning.value = true;
    submitValidationCanceled = false;
    try {
      // 顶部弹出弹窗，逐条展示校验进度
      ruleStatusList.value = rules.map(() => 'pending' as FormSubmitValidationRuleStatus);
      ignoreRuleIndices.value = [];
      let failedIndex = -1;
      // 逐条串行求值并展示进度（顺序执行是设计要求）
      for (let i = 0; i < rules.length; i += 1) {
        // eslint-disable-next-line no-await-in-loop
        await sleep(100); // 逐条求值，让进度可见
        if (submitValidationCanceled) return false;
        const passed = evaluateSubmitRule(rules[i]);
        ruleStatusList.value[i] = passed ? 'pass' : 'fail';
        if (!passed && !rules[i].allowIgnore) {
          failedIndex = i;
          break;
        }
      }
      ignoreRuleIndices.value = ruleStatusList.value
        .map((status, index) => (status === 'fail' && rules[index].allowIgnore ? index : -1))
        .filter((index) => index >= 0);
      if (failedIndex >= 0) {
        // 拦截后，后续规则标记为未执行，弹窗保留供用户查看
        ruleStatusList.value = ruleStatusList.value.map((status, index) => (index > failedIndex ? 'skipped' : status));
        progressModalVisible.value = true;
        return false;
      }
      if (ignoreRuleIndices.value.length) {
        progressModalVisible.value = true;
        return await new Promise<boolean>((resolve) => {
          resolveIgnoredRules = resolve;
        });
      }
      progressModalVisible.value = false;
      return true;
    } finally {
      isSubmitValidationRunning.value = false;
    }
  }

  async function handleSave(isContinue = false, afterSave?: () => Promise<void>) {
    try {
      await formRef.value?.validate();
      // 获取变更说明后重新校验并读取最新字段值。
      const extraParams = await getUpdateReviewExtraParams(
        !props.inlineApprovalEdit && shouldConfirmUpdateChange.value
      );
      if (extraParams === false || !(await validateSubmitRules())) {
        return;
      }
      await formRef.value?.validate();
      saveForm(
        buildSavePayload(),
        isContinue,
        async (_isContinue, res) => {
          await afterSave?.();
          emit('saved', isContinue, res, Boolean(extraParams.comment));
        },
        false,
        false,
        { ...extraParams, ...getDateClearParams() }
      );
    } catch (errors) {
      if (Array.isArray(errors)) scrollToFirstError(errors);
    }
  }

  function handleSaveWithCallback(afterSave: () => Promise<void>) {
    handleSave(false, afterSave);
  }

  defineExpose({ handleSave, handleSaveWithCallback });

  async function handleReview() {
    try {
      await formRef.value?.validate();
      if (!(await validateSubmitRules())) {
        return;
      }
      await formRef.value?.validate();
      saveForm(
        buildSavePayload(),
        false,
        (_isContinue, res) => {
          emit('review', res);
        },
        false,
        true,
        getDateClearParams()
      );
    } catch (errors) {
      if (Array.isArray(errors)) scrollToFirstError(errors);
    }
  }

  watch(
    () => loading.value,
    (val) => {
      formLoading.value = val;
    }
  );

  watch(
    () => unsaved.value,
    (val) => {
      formUnsaved.value = val;
    }
  );

  onBeforeMount(async () => {
    const initApprovalReviewConfigPromise = initApprovalReviewConfig();
    await initFormConfig();
    emit('init', formCreateTitle.value, formConfig.value.viewSize);
    if (props.sourceId && props.needInitDetail) {
      await initFormDetail();
    }
    initForm(props.linkScenario);
    initFormulaDataSourceRemark();
    await initApprovalReviewConfigPromise;
    emit('ready');
  });
</script>

<style lang="less">
  .crm-form-create {
    @apply relative flex h-full flex-col;
    .crm-form-create-item {
      @apply relative self-start;

      padding: 0 16px;
      border-radius: var(--border-radius-small);
      .n-form-item-label {
        @apply w-full items-center;

        margin-bottom: 4px;
        padding-bottom: 0;
        .n-form-item-label__text {
          @apply overflow-hidden;
        }
      }
    }
    .crm-form-create-footer {
      @apply relative flex w-full;

      padding: 12px 16px;
      border-top: 1px solid var(--text-n8);
      gap: 8px;
    }
  }
</style>
