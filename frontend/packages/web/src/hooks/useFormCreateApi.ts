import { useMessage } from 'naive-ui';
import { cloneDeep, isEqual } from 'lodash-es';
import dayjs from 'dayjs';

import {
  FieldDataSourceTypeEnum,
  FieldRuleEnum,
  FieldTypeEnum,
  FormDesignKeyEnum,
  type FormLinkScenarioEnum,
} from '@lib/shared/enums/formDesignEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import { formatTimeValue, getCityPath, getIndustryPath, safeFractionConvert } from '@lib/shared/method';
import clearUnrelatedFollowIds from '@lib/shared/method/follow';
import {
  dataSourceTypes,
  departmentTypes,
  formatNumberValueToString,
  getNormalFieldValue,
  getRuleType,
  initFieldValue,
  linkAllAcceptTypes,
  memberTypes,
  multipleTypes,
  parseFormDetailValue,
  parseModuleFieldValue,
  singleTypes,
} from '@lib/shared/method/formCreate';
import { createRichTextFromPlainText } from '@lib/shared/method/richText';
import type { ModuleField } from '@lib/shared/models/common';
import type { CollaborationType } from '@lib/shared/models/customer';
import type { CustomFormDetail } from '@lib/shared/models/customForm';
import { richTextFieldLimits } from '@lib/shared/models/richText';
import type { FormConfig, FormDesignConfigDetailParams } from '@lib/shared/models/system/module';

import type { Description } from '@/components/pure/crm-description/index.vue';
import {
  createFormApi,
  getFormConfigApiMap,
  getFormDetailApiMap,
  rules,
  updateFormApi,
} from '@/components/business/crm-form-create/config';
import type { FormCreateField, FormCreateFieldRule, FormDetail } from '@/components/business/crm-form-create/types';
import { formatFormulaResultValue } from '@/components/business/crm-formula/utils';

import { checkRepeat, getDatasourceFieldConfig } from '@/api/modules';
import useUserStore from '@/store/modules/user';
import { hasAnyPermission } from '@/utils/permission';

export interface FormCreateApiProps {
  sourceId?: Ref<string | undefined>;
  formKey: Ref<FormDesignKeyEnum>;
  needInitDetail?: Ref<boolean>;
  initialSourceName?: Ref<string | undefined>; // 特殊字段初始化需要的资源名称
  otherSaveParams?: Ref<Record<string, any> | undefined>;
  linkFormInfo?: Ref<Record<string, any> | undefined>; // 关联表单信息
  linkFormKey?: Ref<FormDesignKeyEnum | undefined>; // 关联表单key
  linkScenario?: Ref<FormLinkScenarioEnum | undefined>; // 关联表单场景
  isContractTableDetail?: boolean;
  hiddenFieldIds?: string[]; // 需要隐藏的字段id列表
  editableFieldIds?: string[]; // 可编辑的字段id列表
  customFormId?: Ref<string | undefined>; // 自定义表单id
  isDatasource?: boolean; // 是否数据源表单配置
}

export default function useFormCreateApi(props: FormCreateApiProps) {
  const { t } = useI18n();
  const Message = useMessage();
  const userStore = useUserStore();

  const sourceName = ref(props.initialSourceName?.value); // 资源名称
  const collaborationType = ref<CollaborationType>(); // 协作类型-客户独有
  const specialInitialOptions = ref<Record<string, any>[]>([]); // 特殊字段的初始化选项列表
  const descriptions = ref<Description[]>([]); // 表单详情描述列表
  const fieldList = ref<FormCreateField[]>([]); // 表单字段列表
  const fieldShowControlMap = ref<Record<string, any>>({}); // 表单字段显示控制映射
  const loading = ref(false);
  const unsaved = ref(false);
  const formConfig = ref<FormConfig>({
    layout: 1,
    labelPos: 'top',
    inputWidth: 'custom',
    optBtnContent: [
      {
        text: t('common.save'),
        enable: true,
      },
      {
        text: t('common.saveAndContinue'),
        enable: false,
      },
      {
        text: t('common.cancel'),
        enable: true,
      },
    ],
    optBtnPos: 'flex-row',
    viewSize: 'large',
  }); // 表单属性配置
  const formDetail = ref<Record<string, any>>({});
  const formResetVersion = ref(0);
  const originFormDetail = ref<Record<string, any>>({});
  const moduleFormConfig = ref<FormDesignConfigDetailParams>();
  const customFormConfig = ref<CustomFormDetail>();

  // 详情
  const detail = ref<Record<string, any>>({});
  const linkFormFieldMap = ref<Record<string, any>>({}); // 关联表单字段信息映射
  const opportunityInternalFields = [
    {
      title: t('org.department'),
      key: 'departmentName',
    },
    {
      title: t('opportunity.stage'),
      key: 'stageName',
    },
    {
      title: t('customer.lastFollowUps'),
      key: 'followerName',
    },
    {
      title: t('customer.lastFollowUpDate'),
      key: 'followTime',
    },
    {
      title: t('customer.remainingVesting'),
      key: 'reservedDays',
    },
    {
      title: t('opportunity.actualEndTime'),
      key: 'actualEndTime',
    },
    {
      title: t('opportunity.failureReason'),
      key: 'failureReason',
    },
  ];
  const customerInternalFields = [
    {
      title: t('org.department'),
      key: 'departmentName',
    },
    {
      title: t('customer.collectionTime'),
      key: 'collectionTime',
    },
    {
      title: t('customer.recycleOpenSea'),
      key: 'recyclePoolName',
    },
    {
      title: t('customer.remainingVesting'),
      key: 'reservedDays',
    },
    {
      title: t('customer.lastFollowUps'),
      key: 'followerName',
    },
    {
      title: t('customer.lastFollowUpDate'),
      key: 'followTime',
    },
  ];

  const contactInternalFields = [
    {
      title: t('common.status'),
      key: 'enable',
    },
    {
      title: t('customer.disableReason'),
      key: 'disableReason',
    },
    {
      title: t('org.department'),
      key: 'departmentName',
    },
  ];

  const internalFieldMap: Partial<Record<FormDesignKeyEnum, any[]>> = {
    [FormDesignKeyEnum.CUSTOMER]: customerInternalFields,
    [FormDesignKeyEnum.CONTACT]: contactInternalFields,
    [FormDesignKeyEnum.CUSTOMER_CONTACT]: [
      {
        title: t('common.status'),
        key: 'enable',
      },
      {
        title: t('customer.disableReason'),
        key: 'disableReason',
      },
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.BUSINESS_CONTACT]: [
      {
        title: t('common.status'),
        key: 'enable',
      },
      {
        title: t('customer.disableReason'),
        key: 'disableReason',
      },
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.BUSINESS]: opportunityInternalFields,
    [FormDesignKeyEnum.LEAD]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
      {
        title: t('customer.collectionTime'),
        key: 'collectionTime',
      },
      {
        title: t('lead.recyclePool'),
        key: 'recyclePoolName',
      },
      {
        title: t('customer.remainingVesting'),
        key: 'reservedDays',
      },
      {
        title: t('customer.lastFollowUps'),
        key: 'followerName',
      },
      {
        title: t('customer.lastFollowUpDate'),
        key: 'followTime',
      },
    ],
    [FormDesignKeyEnum.PRODUCT]: [],
    [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: [
      {
        title: t('customer.recycleReason'),
        key: 'reasonName',
      },
    ],
    [FormDesignKeyEnum.LEAD_POOL]: [
      {
        title: t('customer.recycleReason'),
        key: 'reasonName',
      },
    ],
    [FormDesignKeyEnum.CUSTOMER_OPPORTUNITY]: opportunityInternalFields,
    [FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER]: customerInternalFields,
    [FormDesignKeyEnum.CONTRACT_SNAPSHOT]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CONTRACT_PAYMENT]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.ORDER_SNAPSHOT]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CUSTOM_FORM]: [
      {
        title: t('org.department'),
        key: 'departmentName',
      },
    ],
  };
  const staticFields = [
    {
      title: t('common.creator'),
      key: 'createUserName',
    },
    {
      title: t('common.createTime'),
      key: 'createTime',
    },
    {
      title: t('common.updateUserName'),
      key: 'updateUserName',
    },
    {
      title: t('common.updateTime'),
      key: 'updateTime',
    },
  ];
  // 用于快照保存表单配置
  const needModuleFormConfigParamsType = [
    FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
    FormDesignKeyEnum.OPPORTUNITY_QUOTATION_SNAPSHOT,
    FormDesignKeyEnum.CONTRACT,
    FormDesignKeyEnum.CONTRACT_SNAPSHOT,
    FormDesignKeyEnum.INVOICE,
    FormDesignKeyEnum.INVOICE_SNAPSHOT,
    FormDesignKeyEnum.ORDER,
    FormDesignKeyEnum.ORDER_SNAPSHOT,
  ];

  function initFormShowControl(value?: any) {
    function clearFieldValue(field: FormCreateField) {
      if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(field.type) || getRuleType(field) === 'array') {
        formDetail.value[field.id] = [];
      } else if (
        [FieldTypeEnum.DATE_TIME, FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.STATISTIC].includes(field.type) ||
        (field.type === FieldTypeEnum.FORMULA && field.formulaResultFormat === 'number')
      ) {
        formDetail.value[field.id] = null;
      } else {
        formDetail.value[field.id] = '';
      }
    }

    // 读取整个显隐控制映射
    Object.keys(fieldShowControlMap.value).forEach((fieldId) => {
      // 取出当前字段的所有规则
      const ruleIds = Object.keys(fieldShowControlMap.value[fieldId]);
      const field = fieldList.value.find((f) => f.id === fieldId);
      if (field) {
        const validRuleIds = ruleIds.filter((ruleId) => fieldList.value.some((f) => f.id === ruleId));
        if (!validRuleIds.length) return;

        const isVisible = validRuleIds.some((ruleId) => {
          const controlField = fieldList.value.find((f) => f.id === ruleId);
          return Boolean(
            controlField && fieldShowControlMap.value[fieldId][ruleId].includes(formDetail.value[controlField.id])
          );
        });
        field.show = isVisible;

        const displayFields = field.showFields?.length
          ? fieldList.value.filter((f) => f.resourceFieldId === field.id)
          : [];
        displayFields.forEach((displayField) => {
          displayField.show = isVisible;
        });

        if (!isVisible) {
          clearFieldValue(field);
          displayFields.forEach(clearFieldValue);
        }
      }
    });
  }

  /**
   * 字段联动
   * @param item 触发字段
   */
  function applyFieldLink(item: FormCreateField, callback?: () => void) {
    const currentFieldValue = formDetail.value[item.id];
    const linkField = fieldList.value.find((f) => f.id === item.linkProp?.targetField);
    if (item.linkProp?.linkOptions) {
      for (let i = 0; i < item.linkProp?.linkOptions.length; i++) {
        const option = item.linkProp?.linkOptions[i];
        if (isEqual(currentFieldValue, option.current)) {
          if (linkField) {
            if (option.method === 'HIDDEN') {
              linkField.linkRange = Array.isArray(option.target) ? option.target : [option.target];
            } else {
              linkField.linkRange = undefined;
              formDetail.value[linkField.id] = option.target;
            }
            return;
          }
        } else if (linkField) {
          linkField.linkRange = undefined;
        }
      }
      if (callback) {
        callback();
      }
    }
  }

  /**
   * 表单描述显示规则处理
   * @param form 表单数据
   */
  function formDescriptionShowControlRulesSet(form: Record<string, any>) {
    // 读取整个显隐控制映射
    Object.keys(fieldShowControlMap.value).forEach((fieldId) => {
      // 取出当前字段的所有规则
      const fieldRuleIds = Object.keys(fieldShowControlMap.value[fieldId]);
      const field = fieldList.value.find((f) => f.id === fieldId);
      if (field) {
        // 当前字段存在，则遍历它的全部控制规则
        for (let i = 0; i < fieldRuleIds.length; i++) {
          const ruleId = fieldRuleIds[i];
          let value = '';
          const controlField = fieldList.value.find((f) => f.id === ruleId);
          if (controlField?.businessKey) {
            value = form[controlField.businessKey];
          } else {
            const formField = form.moduleFields?.find(
              (moduleField: ModuleField) => moduleField.fieldId === controlField?.id
            );
            value = formField?.fieldValue || '';
          }
          // 处理显示规则
          if (fieldShowControlMap.value[fieldId][ruleId].includes(value)) {
            field.show = true;
            if (field.showFields?.length) {
              // 显示数据源字段也显示该数据源的显示字段
              fieldList.value.forEach((f) => {
                if (f.resourceFieldId === field.id) {
                  f.show = true;
                }
              });
            }
            break; // 满足显示规则就停止，因为只需要满足一个规则字段即显示
          } else {
            field.show = false;
            if (field.showFields?.length) {
              // 隐藏数据源字段也隐藏该数据源的显示字段
              fieldList.value.forEach((f) => {
                if (f.resourceFieldId === field.id) {
                  f.show = false;
                }
              });
            }
          }
        }
      }
    });
  }

  function formatInternalFieldValue(key: string, value: any) {
    if (key.includes('Time')) {
      return value ? dayjs(value).format('YYYY-MM-DD HH:mm:ss') : '-';
    }
    if (key === 'enable') {
      return value ? t('common.open') : t('common.close');
    }
    return value === undefined || value === null || value === '' ? '-' : value;
  }

  function parseFormulaDisplayValue(item: FormCreateField, form: FormDetail) {
    return formatFormulaResultValue(parseFormDetailValue(item, form), item, '-');
  }

  function makeDescriptionItem(item: FormCreateField, form: FormDetail) {
    if (!item.readable) return; // 这里不过滤 show = false字段，在描述组件内过滤
    if (item.businessKey === 'expectedEndTime' && !item.resourceFieldId) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.DATE_TIME,
        fieldInfo: {
          ...item,
          editable: item.editable && hasAnyPermission(['OPPORTUNITY_MANAGEMENT:UPDATE']),
        },
        tooltipPosition: 'top-end',
      });
    } else if (
      item.type === FieldTypeEnum.DATA_SOURCE &&
      item.dataSourceType === FieldDataSourceTypeEnum.CUSTOMER &&
      [
        FormDesignKeyEnum.LEAD,
        FormDesignKeyEnum.BUSINESS,
        FormDesignKeyEnum.CONTRACT_SNAPSHOT,
        FormDesignKeyEnum.INVOICE_SNAPSHOT,
        FormDesignKeyEnum.ORDER_SNAPSHOT,
      ].includes(props.formKey.value) &&
      !item.resourceFieldId
    ) {
      // 客户字段
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'dataSource',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (
      item.type === FieldTypeEnum.DATA_SOURCE &&
      item.dataSourceType === FieldDataSourceTypeEnum.BUSINESS_TITLE &&
      !item.resourceFieldId
    ) {
      // 工商抬头字段
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'dataSource',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (
      item.type === FieldTypeEnum.DATA_SOURCE &&
      item.dataSourceType === FieldDataSourceTypeEnum.CONTRACT &&
      [
        FormDesignKeyEnum.CONTRACT_PAYMENT,
        FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD,
        FormDesignKeyEnum.INVOICE_SNAPSHOT,
        FormDesignKeyEnum.ORDER_SNAPSHOT,
      ].includes(props.formKey.value) &&
      !item.resourceFieldId
    ) {
      // 合同
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'dataSource',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (
      props.isContractTableDetail &&
      [FieldTypeEnum.DATA_SOURCE].includes(item.type) &&
      props.formKey.value === FormDesignKeyEnum.CONTRACT_SNAPSHOT &&
      [FieldDataSourceTypeEnum.BUSINESS, FieldDataSourceTypeEnum.QUOTATION].includes(
        item.dataSourceType as FieldDataSourceTypeEnum
      ) &&
      !item.resourceFieldId
    ) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'dataSource',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (
      props.isContractTableDetail &&
      item.type === FieldTypeEnum.DATA_SOURCE_MULTIPLE &&
      props.formKey.value === FormDesignKeyEnum.CONTRACT_SNAPSHOT &&
      [
        FieldDataSourceTypeEnum.BUSINESS,
        FieldDataSourceTypeEnum.CUSTOMER,
        FieldDataSourceTypeEnum.BUSINESS_TITLE,
        FieldDataSourceTypeEnum.QUOTATION,
      ].includes(item.dataSourceType as FieldDataSourceTypeEnum) &&
      !item.resourceFieldId
    ) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'dataSourceMultiple',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (
      [
        FieldTypeEnum.DATA_SOURCE,
        FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        FieldTypeEnum.DEPARTMENT,
        FieldTypeEnum.DEPARTMENT_MULTIPLE,
        FieldTypeEnum.MEMBER,
        FieldTypeEnum.MEMBER_MULTIPLE,
        FieldTypeEnum.RADIO,
        FieldTypeEnum.CHECKBOX,
      ].includes(item.type)
    ) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if ([FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(item.type)) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.SELECT,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.DATE_TIME) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        fieldInfo: item,
        slotName: FieldTypeEnum.DATE_TIME,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.INPUT_NUMBER) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        fieldInfo: item,
        slotName: FieldTypeEnum.INPUT_NUMBER,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.FORMULA) {
      descriptions.value.push({
        label: item.name,
        value: parseFormulaDisplayValue(item, form),
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if ([FieldTypeEnum.TEXTAREA, FieldTypeEnum.RICH_TEXT].includes(item.type)) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: item.type,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.ATTACHMENT) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.ATTACHMENT,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.DIVIDER) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: 'divider',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.PICTURE) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        valueSlotName: 'image',
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.LINK) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.LINK,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.INPUT) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.INPUT,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else if (item.type === FieldTypeEnum.STATISTIC) {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        slotName: FieldTypeEnum.STATISTIC,
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    } else {
      descriptions.value.push({
        label: item.name,
        value: parseFormDetailValue(item, form),
        fieldInfo: item,
        tooltipPosition: 'top-end',
      });
    }
    if (item.businessKey === 'name') {
      sourceName.value = parseFormDetailValue(item, form);
    }
  }

  async function initFormDescription(formData?: FormDetail) {
    try {
      loading.value = true;
      let form = cloneDeep(formData || ({} as FormDetail));
      if (!formData) {
        const asyncApi = getFormDetailApiMap[props.formKey.value];
        if (!asyncApi || !props.sourceId?.value) return;
        form = await asyncApi(
          props.sourceId?.value,
          props.otherSaveParams?.value?.approvalTaskId,
          props.otherSaveParams?.value?.commentMentionId
        );
      }
      descriptions.value = [];
      detail.value = form;
      collaborationType.value = form.collaborationType;
      formDescriptionShowControlRulesSet(form);
      fieldList.value.forEach((item) => {
        if (props.hiddenFieldIds?.includes(item.id)) {
          return;
        }
        if (props.editableFieldIds?.includes(item.id)) {
          item.editable = true;
        }
        const value = item.businessKey
          ? form[item.businessKey]
          : form.moduleFields?.find((mf) => mf.fieldId === item.id)?.fieldValue;
        if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type) && item.subFields?.length) {
          if (!item.readable || !value || value?.length === 0) return;
          descriptions.value.push({
            label: item.name,
            value,
            slotName: item.type,
            fieldInfo: item,
            optionMap: form.optionMap,
          });
        } else {
          makeDescriptionItem(item, form);
        }
      });
      [...(internalFieldMap[props.formKey.value] || []), ...staticFields].forEach((field) => {
        descriptions.value.push({
          label: field.title,
          value: formatInternalFieldValue(field.key, form[field.key]),
          fieldInfo: {
            ...field,
            name: field.title,
            type: FieldTypeEnum.INPUT,
          },
          tooltipPosition: 'top-end',
        });
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  function makeLinkFormFields(field: FormCreateField) {
    if (!formDetail.value[field.id]) return;
    switch (true) {
      case dataSourceTypes.includes(field.type):
        // 数据源字段填充
        linkFormFieldMap.value[field.id] = {
          ...field,
          value: field.initialOptions?.filter((e) => formDetail.value[field.id].includes(e.id)),
        };
        break;
      case multipleTypes.includes(field.type):
        // 多选字段填充
        if (field.type === FieldTypeEnum.INPUT_MULTIPLE) {
          linkFormFieldMap.value[field.id] = {
            ...field,
            value: formDetail.value[field.id],
          };
        } else {
          linkFormFieldMap.value[field.id] = {
            ...field,
            value:
              formDetail.value[field.id]?.map((id: string) => field.options?.find((e) => e.value === id)?.label) || [],
          };
        }
        break;
      case singleTypes.includes(field.type):
        // 单选字段填充
        linkFormFieldMap.value[field.id] = {
          ...field,
          value: field.options?.find((e) => e.value === formDetail.value[field.id])?.label,
        };
        break;
      default:
        linkFormFieldMap.value[field.id] = {
          ...field,
          value: formDetail.value[field.id],
        };
        break;
    }
  }

  function fillLinkFormFieldValue(field: FormCreateField, scenario: FormLinkScenarioEnum) {
    if (props.linkFormKey?.value) {
      const linkFieldId = formConfig.value.linkProp?.[props.linkFormKey.value]
        ?.find((e) => e.key === scenario)
        ?.linkFields?.find((e) => e.current === field.id && e.enable)?.link;
      if (linkFieldId) {
        const linkField = props.linkFormInfo?.value?.[linkFieldId];
        if (linkField) {
          switch (true) {
            case dataSourceTypes.includes(field.type):
              // 数据源填充，且替换initialOptions
              field.initialOptions = linkField.initialOptions || [];
              formDetail.value[field.id] = linkField.value?.map((e: Record<string, any>) => e.id);
              break;
            case multipleTypes.includes(field.type):
              // 多选填充
              if (field.type === FieldTypeEnum.INPUT_MULTIPLE) {
                // 标签直接填充
                formDetail.value[field.id] = Array.isArray(linkField.value)
                  ? linkField.value.slice(0, 10)
                  : [linkField.value];
              } else {
                // 其他多选类型需匹配名称相等的选项值
                formDetail.value[field.id] =
                  field.options?.filter((e) => linkField.value.includes(e.label)).map((e) => e.value) || [];
              }
              break;
            case singleTypes.includes(field.type):
              // 单选填充需要匹配名称相同的选项值
              formDetail.value[field.id] = field.options?.find((e) => e.label === linkField.value)?.value || '';
              break;
            case linkAllAcceptTypes.includes(field.type):
              // 文本输入类型可填充任何字段类型值
              const limitLength = field.type === FieldTypeEnum.INPUT ? 255 : 3000;
              if (dataSourceTypes.includes(linkField.type)) {
                // 联动的字段是数据源则填充选项名
                formDetail.value[field.id] = linkField.value
                  .map((e: Record<string, any>) => e.name)
                  .join(',')
                  .slice(0, limitLength);
              } else if (multipleTypes.includes(linkField.type)) {
                // 联动的字段是多选则拼接选项名
                formDetail.value[field.id] = linkField.value.join(',').slice(0, limitLength);
              } else if (linkField.type === FieldTypeEnum.DATE_TIME) {
                // 联动的字段是日期时间则转换
                formDetail.value[field.id] = formatTimeValue(linkField.value, linkField.dateType);
              } else if (linkField.type === FieldTypeEnum.LOCATION) {
                // 联动的字段是省市区则填充城市路径
                const addressArr: string[] = linkField.value.split('-') || [];
                formDetail.value[field.id] = addressArr.length
                  ? [getCityPath(addressArr[0]), addressArr.filter((e, i) => i > 0).join('-')]
                      .filter((e) => e)
                      .join('-')
                  : '-';
              } else if (linkField.type === FieldTypeEnum.INDUSTRY) {
                formDetail.value[field.id] = linkField.value ? getIndustryPath(linkField.value as string) : '-';
              } else if (linkField.type === FieldTypeEnum.TEXTAREA && field.type === FieldTypeEnum.INPUT) {
                formDetail.value[field.id] = linkField.value.slice(0, limitLength);
              } else if ([...memberTypes, ...departmentTypes].includes(linkField.type)) {
                formDetail.value[field.id] = linkField.initialOptions
                  .map((e: any) => e.name)
                  .join(',')
                  .slice(0, limitLength);
              } else if (FieldTypeEnum.FORMULA === linkField.type) {
                formDetail.value[field.id] = formatFormulaResultValue(linkField.value, linkField);
              } else if (FieldTypeEnum.INPUT_NUMBER === linkField.type) {
                formDetail.value[field.id] = formatNumberValueToString(linkField.value, linkField);
              } else {
                formDetail.value[field.id] = linkField.value;
              }
              break;
            case [...memberTypes, ...departmentTypes].includes(field.type):
              if ([FieldTypeEnum.MEMBER_MULTIPLE, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(field.type)) {
                formDetail.value[field.id] = Array.isArray(linkField.value) ? linkField.value : [linkField.value];
              } else {
                formDetail.value[field.id] = linkField.value;
              }
              field.initialOptions = linkField.initialOptions || [];
              field.defaultValue = formDetail.value[field.id];
              break;
            default:
              formDetail.value[field.id] = linkField.value;
              field.initialOptions = linkField.initialOptions || [];
              break;
          }
        }
      }
    }
  }

  function transformFormDetailValue(item: FormCreateField, res: FormDetail) {
    if (item.resourceFieldId) {
      // 数据源引用字段直接解析值
      formDetail.value[item.id] = parseFormDetailValue(item, res);
    } else if (item.businessKey) {
      // 业务标准字段读取最外层
      formDetail.value[item.id] = initFieldValue(item, res[item.businessKey]);
      const options = res.optionMap?.[item.businessKey];
      if (
        [
          FieldTypeEnum.MEMBER,
          FieldTypeEnum.MEMBER_MULTIPLE,
          FieldTypeEnum.DEPARTMENT,
          FieldTypeEnum.DEPARTMENT_MULTIPLE,
          FieldTypeEnum.DATA_SOURCE,
          FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        ].includes(item.type)
      ) {
        // 处理成员和数据源类型的字段
        item.initialOptions = options
          ?.filter((e) => formDetail.value[item.id]?.includes(e.id))
          .map((e) => ({
            ...e,
            name: e.name || t('common.optionNotExist'),
          }));
      }
    } else {
      // 其他的字段读取moduleFields
      const field = res.moduleFields?.find((moduleField: ModuleField) => moduleField.fieldId === item.id);
      formDetail.value[item.id] = initFieldValue(item, field?.fieldValue);
      const options = res.optionMap?.[item.id];
      if (
        [
          FieldTypeEnum.MEMBER,
          FieldTypeEnum.MEMBER_MULTIPLE,
          FieldTypeEnum.DEPARTMENT,
          FieldTypeEnum.DEPARTMENT_MULTIPLE,
          FieldTypeEnum.DATA_SOURCE,
          FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        ].includes(item.type)
      ) {
        // 数据源选择器按实际 ID 回显，空值显示占位符，失效 ID 由标签显示缺失提示。
        if (!options?.length && !dataSourceTypes.includes(item.type)) {
          // 处理匹配不到 optionMap 的成员/部门字段
          if (typeof field?.fieldValue === 'string' || typeof field?.fieldValue === 'number') {
            // 单选
            formDetail.value[item.id] = [t('common.optionNotExist')];
            item.initialOptions = [
              {
                id: field.fieldValue,
                name: t('common.optionNotExist'),
              },
            ];
          } else {
            // 多选
            formDetail.value[item.id] = field?.fieldValue?.map(() => t('common.optionNotExist'));
            item.initialOptions = field?.fieldValue.map((e) => ({
              id: e,
              name: t('common.optionNotExist'),
            }));
          }
        } else {
          item.initialOptions = options
            ?.filter((e) => formDetail.value[item.id]?.includes(e.id))
            .map((e) => ({
              ...e,
              name: e.name || t('common.optionNotExist'),
            }));
        }
      }
    }
  }

  function makeSubFieldInitialOptions(subField: FormCreateField, parentFieldId: string, res: FormDetail) {
    if (subField.businessKey) {
      const options = res.optionMap?.[subField.businessKey];
      if (
        [
          FieldTypeEnum.DATA_SOURCE,
          FieldTypeEnum.MEMBER,
          FieldTypeEnum.MEMBER_MULTIPLE,
          FieldTypeEnum.DEPARTMENT,
          FieldTypeEnum.DEPARTMENT_MULTIPLE,
        ].includes(subField.type)
      ) {
        // 处理成员和数据源类型的字段
        subField.initialOptions = [
          ...(subField.initialOptions || []),
          ...(options
            ?.filter((e) =>
              formDetail.value[parentFieldId]?.some((item: Record<string, any>) =>
                item[subField.businessKey!]?.includes(e.id)
              )
            )
            .map((e) => ({
              ...e,
              name: e.name || t('common.optionNotExist'),
            })) || []),
        ];
      }
    } else {
      const options = res.optionMap?.[subField.id];
      if (
        [
          FieldTypeEnum.DATA_SOURCE,
          FieldTypeEnum.MEMBER,
          FieldTypeEnum.MEMBER_MULTIPLE,
          FieldTypeEnum.DEPARTMENT,
          FieldTypeEnum.DEPARTMENT_MULTIPLE,
        ].includes(subField.type)
      ) {
        // 处理成员和数据源类型的字段
        subField.initialOptions = [
          ...(subField.initialOptions || []),
          ...(options
            ?.filter((e) =>
              formDetail.value[parentFieldId]?.some((item: Record<string, any>) => item[subField.id]?.includes(e.id))
            )
            .map((e) => ({
              ...e,
              name: e.name || t('common.optionNotExist'),
            })) || []),
        ];
      }
    }
  }

  /**
   * 初始化表单详情
   * @param needInitFormDescription 是否需要初始化表单描述列表
   * @param needMakeLinkFormFields 是否需要初始化表单联动字段信息映射
   */
  async function initFormDetail(needInitFormDescription = false, needMakeLinkFormFields = false) {
    try {
      const asyncApi = getFormDetailApiMap[props.formKey.value];
      if (!asyncApi || !props.sourceId?.value) return;
      const res = await asyncApi(
        props.sourceId?.value,
        props.otherSaveParams?.value?.approvalTaskId,
        props.otherSaveParams?.value?.commentMentionId
      );
      detail.value = res;
      formDetail.value = {};
      if (needInitFormDescription) {
        await initFormDescription(res);
      }
      collaborationType.value = res.collaborationType;
      sourceName.value = res.name;
      fieldList.value.forEach((item) => {
        if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type) && item.subFields?.length) {
          // 子表字段处理
          if (item.businessKey) {
            // 业务标准字段读取最外层
            formDetail.value[item.id] = res[item.businessKey];
          } else {
            // 其他的字段读取moduleFields
            const field = res.moduleFields?.find((moduleField: ModuleField) => moduleField.fieldId === item.id);
            if (field) {
              formDetail.value[item.id] = field.fieldValue;
            }
          }
          item.subFields.forEach((subField) => {
            makeSubFieldInitialOptions(subField, item.id, res);
            formDetail.value[item.id]?.forEach((subItem: Record<string, any>) => {
              const isPriceField = subField.dataSourceType === FieldDataSourceTypeEnum.PRICE && subItem.price_sub;
              if (isPriceField) {
                // 处理子表格里的价格表字段，填充行号到数据源字段选中值中以供回显
                subItem[subField.businessKey || subField.id] = [
                  subItem[subField.businessKey || subField.id],
                  subItem.price_sub,
                ];
                // 同时在initialOptions里填充行号子项以区分父子
                subField.initialOptions?.push({
                  id: subItem.price_sub,
                  parentId: subItem[subField.businessKey || subField.id],
                });
              }
              if (subField.resourceFieldId) {
                subItem[subField.id] = parseModuleFieldValue(
                  subField,
                  subItem[subField.id],
                  res.optionMap?.[subField.id]
                );
              } else {
                subItem[subField.businessKey || subField.id] = initFieldValue(
                  subField,
                  subItem[subField.businessKey || subField.id]
                );
              }
            });
          });
          return;
        }
        transformFormDetailValue(item, res);
        // transformFormDetailValue里已经处理了item.resourceFieldId的时间格式
        if (item.type === FieldTypeEnum.DATE_TIME && !item.resourceFieldId) {
          // 处理时间类型的字段
          formDetail.value[item.id] = formDetail.value[item.id] ? Number(formDetail.value[item.id]) : null;
        } else if (item.type === FieldTypeEnum.ATTACHMENT) {
          item.initialOptions = res.attachmentMap?.[item.businessKey || item.id] || [];
          formDetail.value[item.id] = item.initialOptions.map((file) => file.id);
        }
        if (needMakeLinkFormFields) {
          makeLinkFormFields(item);
        }
      });
      originFormDetail.value = cloneDeep(formDetail.value);
      nextTick(() => {
        unsaved.value = false;
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  /**
   * 处理业务表单的特殊字段在特定场景下的初始化默认值
   */
  function specialFormFieldInit(field: FormCreateField) {
    if (props.formKey.value === FormDesignKeyEnum.BUSINESS && props.sourceId?.value) {
      // 客户详情下创建商机，自动带入客户信息
      if (field.businessKey === 'customerId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if (props.formKey.value === FormDesignKeyEnum.ORDER && props.sourceId?.value) {
      // 合同详情下创建订单，自动带入合同信息
      if (field.businessKey === 'contractId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER, FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER].includes(
        props.formKey.value
      ) &&
      props.sourceId?.value
    ) {
      // 客户跟进计划和记录，需要赋予类型字段默认为客户，客户字段默认值为当前客户
      if (field.businessKey === 'type') {
        return {
          defaultValue: 'CUSTOMER',
          initialOptions: field.initialOptions,
        };
      }
      if (field.businessKey === 'customerId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_LEAD, FormDesignKeyEnum.FOLLOW_RECORD_LEAD].includes(props.formKey.value) &&
      props.sourceId?.value
    ) {
      // 线索跟进计划和记录，需要赋予类型字段默认为客户，线索字段默认值为当前线索
      if (field.businessKey === 'type') {
        return {
          defaultValue: 'CLUE',
          initialOptions: field.initialOptions,
        };
      }
      if (field.businessKey === 'clueId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS, FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS].includes(
        props.formKey.value
      ) &&
      props.sourceId?.value
    ) {
      // 商机跟进计划和记录，需要赋予默认跟进类型、商机、商机对应客户
      if (field.businessKey === 'type') {
        return {
          defaultValue: 'CUSTOMER',
          initialOptions: field.initialOptions,
        };
      }

      const defaultParsedSource = props.initialSourceName?.value ? JSON.parse(props.initialSourceName.value) : {};
      if (Object.keys(defaultParsedSource).length) {
        if (field.businessKey === 'opportunityId') {
          specialInitialOptions.value = [
            {
              id: props.sourceId?.value,
              name: defaultParsedSource?.name ?? '',
            },
          ];
          return {
            defaultValue: initFieldValue(field, props.sourceId?.value || ''),
            initialOptions: specialInitialOptions.value,
          };
        }

        if (field.businessKey === 'customerId') {
          const defaultCustomerId = defaultParsedSource?.[field.businessKey] ?? '';
          specialInitialOptions.value = [
            {
              id: defaultCustomerId,
              name: defaultParsedSource?.customerName ?? '',
            },
          ];

          return {
            defaultValue: initFieldValue(field, defaultCustomerId || ''),
            initialOptions: specialInitialOptions.value,
          };
        }
      }
    }
    if (props.formKey.value === FormDesignKeyEnum.CONTACT && props.sourceId?.value) {
      // 联系人表单，赋予客户字段默认值为当前客户
      if (field.businessKey === 'customerId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if ([FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER].includes(props.formKey.value)) {
      // 线索转客户带入名称
      if (field.businessKey === 'name') {
        return {
          defaultValue: props.initialSourceName?.value,
          initialOptions: field.initialOptions,
        };
      }
    }

    if (props.formKey.value === FormDesignKeyEnum.OPPORTUNITY_QUOTATION && props.sourceId?.value) {
      if (field.businessKey === 'opportunityId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    // 从合同创建回款计划、回款记录或发票时，仅预填表单自身的内置合同字段。
    if (props.sourceId?.value && !field.resourceFieldId) {
      if (
        (props.formKey.value === FormDesignKeyEnum.INVOICE && field.internalKey === 'invoiceContract') ||
        (props.formKey.value === FormDesignKeyEnum.CONTRACT_PAYMENT &&
          field.internalKey === 'contractPaymentPlanContract') ||
        (props.formKey.value === FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD &&
          field.internalKey === 'contractPaymentRecordContract')
      ) {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName?.value,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(field.type)) {
      // 数据源类型的字段，默认值需要转为数组
      return {
        defaultValue: typeof field.defaultValue === 'string' ? [field.defaultValue] : field.defaultValue,
        initialOptions: field.initialOptions,
      };
    }
    return {
      defaultValue: field.defaultValue,
      initialOptions: field.initialOptions,
    };
  }

  function initFormFieldConfig(fields: FormCreateField[]) {
    fieldList.value = fields.map((item) => {
      const { defaultValue, initialOptions } = specialFormFieldInit(item);
      if (item.showControlRules?.length) {
        // 将字段的控制显隐规则存储到 fieldShowControlMap 中
        item.showControlRules?.forEach((rule) => {
          rule.fieldIds.forEach((fieldId) => {
            // 按字段 ID 存储规则，key 为字段 ID，value 为规则映射集合
            if (!fieldShowControlMap.value[fieldId]) {
              fieldShowControlMap.value[fieldId] = {};
            }
            // value 映射以控制显示隐藏的字段 id 为 key，字段值为 value 集合
            if (!fieldShowControlMap.value[fieldId][item.id]) {
              fieldShowControlMap.value[fieldId][item.id] = [];
            }
            /**
             * 最终结构为：
             * fieldShowControlMap.value = {
             *   [fieldId]: {
             *     [item.id]: [rule.value]
             *   }
             * }
             * 这样最外层存储每个字段的 key，value 为该字段的所有的控制规则集合
             */
            fieldShowControlMap.value[fieldId][item.id].push(rule.value);
          });
        });
      }
      return {
        ...item,
        defaultValue,
        initialOptions,
        fieldWidth: safeFractionConvert(item.fieldWidth),
      };
    });
  }

  async function initFormConfig() {
    try {
      loading.value = true;
      const isCustomFormApprovalDetail =
        props.formKey.value === FormDesignKeyEnum.CUSTOM_FORM &&
        Boolean(props.otherSaveParams?.value?.approvalTaskId || props.otherSaveParams?.value?.commentMentionId);
      const api =
        props.isDatasource || isCustomFormApprovalDetail
          ? getDatasourceFieldConfig
          : getFormConfigApiMap[props.formKey.value];
      if (props.formKey.value === FormDesignKeyEnum.CUSTOM_FORM) {
        const res = await api(
          props.customFormId?.value ?? '',
          props.otherSaveParams?.value?.approvalTaskId,
          props.otherSaveParams?.value?.commentMentionId
        );
        moduleFormConfig.value = cloneDeep(res);
        initFormFieldConfig(res.fields);
        formConfig.value = res.formProp;
        customFormConfig.value = res as CustomFormDetail;
      } else {
        const res = await api(
          props.isDatasource ? props.formKey.value : props.sourceId?.value ?? '',
          props.otherSaveParams?.value?.approvalTaskId,
          props.otherSaveParams?.value?.commentMentionId
        );
        moduleFormConfig.value = cloneDeep(res);
        initFormFieldConfig(res.fields);
        formConfig.value = res.formProp;
        customFormConfig.value = undefined;
      }
      nextTick(() => {
        unsaved.value = false;
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  function replaceRule(item: FormCreateField, parentFieldId?: string) {
    const fullRules: FormCreateFieldRule[] = [];
    (item.rules || []).forEach((rule) => {
      // 遍历规则集合，将全量的规则配置载入
      const staticRule = cloneDeep(rules.find((e) => e.key === rule.key));
      if (staticRule) {
        // 重复校验
        if (staticRule.key === FieldRuleEnum.UNIQUE) {
          if (parentFieldId) {
            staticRule.validator = async (_rule: any, value: string) => {
              if (!value || !value.length) {
                return Promise.resolve();
              }
              const subFieldValues = formDetail.value[parentFieldId]?.map(
                (subItem: Record<string, any>) => subItem[item.id]
              );
              const valueCount = subFieldValues.filter((v: string) => v === value).length;
              if (valueCount > 1) {
                return Promise.reject(
                  new Error(
                    item.name.length
                      ? t('crmFormCreate.repeatTip', { name: item.name })
                      : t('crmFormCreate.repeatTipWithoutName')
                  )
                );
              }
            };
          } else {
            staticRule.validator = async (_rule: any, value: string) => {
              if (!value || !value.length || formDetail.value[item.id] === originFormDetail.value[item.id]) {
                return Promise.resolve();
              }

              try {
                const info = await checkRepeat({
                  id: item.id,
                  value,
                  formKey: props.formKey.value,
                });
                if (info.repeat) {
                  return Promise.reject(
                    new Error(
                      info.name?.length
                        ? t('crmFormCreate.repeatTip', { name: info.name })
                        : t('crmFormCreate.repeatTipWithoutName')
                    )
                  );
                }
                return Promise.resolve();
              } catch (error) {
                // eslint-disable-next-line no-console
                console.log(error);
              }
            };
          }
        } else {
          staticRule.regex = rule.regex; // 正则表达式(目前没有)是配置到后台存储的，需要读取
          staticRule.message = t(staticRule.message as string, { value: t(item.name) });
          staticRule.type = getRuleType(item);
          if (
            [
              FieldTypeEnum.DATA_SOURCE,
              FieldTypeEnum.DATA_SOURCE_MULTIPLE,
              FieldTypeEnum.PICTURE,
              FieldTypeEnum.ATTACHMENT,
            ].includes(item.type)
          ) {
            staticRule.trigger = 'none';
          }
        }
        fullRules.push(staticRule);
      }
    });
    item.rules = fullRules;
  }

  function initFormCreateFieldDefaultValue(field: FormCreateField) {
    if (field.type === FieldTypeEnum.RICH_TEXT && !field.resourceFieldId) {
      return createRichTextFromPlainText(field.defaultValue);
    }
    let defaultValue = field.defaultValue || '';
    if (field.resourceFieldId && field.defaultValue) {
      defaultValue = parseModuleFieldValue(
        field,
        field.defaultValue,
        field.initialOptions || field.options?.map((opt) => ({ id: opt.value, name: opt.label }))
      );
      formDetail.value[field.id] = defaultValue;
      return defaultValue;
    }
    if (
      [FieldTypeEnum.DATE_TIME, FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.STATISTIC].includes(field.type) ||
      (field.type === FieldTypeEnum.FORMULA && field.formulaResultFormat === 'number')
    ) {
      defaultValue = Number.isNaN(Number(defaultValue)) || defaultValue === '' ? null : Number(defaultValue);
    } else if ([FieldTypeEnum.PICTURE, FieldTypeEnum.ATTACHMENT].includes(field.type)) {
      defaultValue = defaultValue || [];
    } else if ([FieldTypeEnum.MEMBER, FieldTypeEnum.MEMBER_MULTIPLE].includes(field.type) && field.hasCurrentUser) {
      if (field.type === FieldTypeEnum.MEMBER_MULTIPLE) {
        (field.defaultValue || []).push(field.resourceFieldId ? userStore.userInfo.name : userStore.userInfo.id);
      } else {
        field.defaultValue = field.resourceFieldId ? userStore.userInfo.name : userStore.userInfo.id;
      }
      field.initialOptions = [
        ...(field.initialOptions || []),
        {
          id: userStore.userInfo.id,
          name: userStore.userInfo.name,
        },
      ].reduce((acc: any[], cur) => {
        if (!acc.some((item) => item && item.id === cur.id)) acc.push(cur);
        return acc;
      }, []);
      return field.defaultValue;
    } else if (
      [FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(field.type) &&
      field.hasCurrentUserDept
    ) {
      if (field.type === FieldTypeEnum.DEPARTMENT_MULTIPLE) {
        (field.defaultValue || []).push(
          field.resourceFieldId ? userStore.userInfo.departmentName : userStore.userInfo.departmentId
        );
      } else {
        field.defaultValue = field.resourceFieldId
          ? userStore.userInfo.departmentName
          : userStore.userInfo.departmentId;
      }
      field.initialOptions = [
        ...(field.initialOptions || []),
        {
          id: userStore.userInfo.departmentId,
          name: userStore.userInfo.departmentName,
        },
      ].reduce((acc: any[], cur) => {
        if (!acc.some((item) => item && item.id === cur.id)) acc.push(cur);
        return acc;
      }, []);
      return field.defaultValue;
    } else if (getRuleType(field) === 'array') {
      defaultValue =
        [FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER].includes(field.type) &&
        typeof field.defaultValue === 'string'
          ? [defaultValue]
          : defaultValue || [];
    }
    return defaultValue;
  }

  function initForm(linkScenario?: FormLinkScenarioEnum) {
    fieldList.value.forEach((item) => {
      if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type)) {
        item.subFields?.forEach((subField) => {
          initFormCreateFieldDefaultValue(subField);
          replaceRule(subField, item.id);
        });
        if (!formDetail.value[item.id]) {
          formDetail.value[item.id] = [];
        }
        return;
      }
      if (props.needInitDetail?.value) {
        // 详情页编辑时，从详情获取值，不需要默认值
        item.defaultValue = undefined;
      }
      const defaultValue = initFormCreateFieldDefaultValue(item);
      if (['', null, undefined].includes(formDetail.value[item.id])) {
        formDetail.value[item.id] = defaultValue;
      }
      replaceRule(item);
      if (!props.needInitDetail?.value && Object.keys(props.linkFormInfo?.value || {}).length && linkScenario) {
        // 仅新增时填充关联表单字段；编辑时以记录详情回显为准
        fillLinkFormFieldValue(item, linkScenario);
      }
    });
    nextTick(() => {
      initFormShowControl();
      unsaved.value = false;
    });
  }

  function resetForm() {
    // 让富文本在保存并继续时重新建立撤销历史，即使新旧字段值相同。
    formResetVersion.value += 1;
    formDetail.value = {};
    fieldList.value.forEach((item) => {
      if (!item.resourceFieldId) {
        item.initialOptions = [];
      }
    });
    initFormFieldConfig(fieldList.value);
    initForm(props.linkScenario?.value);
  }

  async function saveForm(
    form: Record<string, any>,
    isContinue: boolean,
    callback?: (_isContinue: boolean, res: any) => void,
    noReset = false,
    isReview = false,
    extraParams: Record<string, any> = {}
  ) {
    try {
      loading.value = true;
      const params: Record<string, any> = {
        ...props.otherSaveParams?.value,
        ...extraParams,
        moduleFields: [],
        customFormId: customFormConfig.value?.id ?? props.customFormId?.value,
        id: props.sourceId?.value,
      };
      const fields = fieldList.value.filter((item) => !item.resourceFieldId);
      for (let i = 0; i < fields.length; i++) {
        const item = fields[i];
        if (item.subFields?.length) {
          const refResourceFieldIds: string[] = [];
          item.subFields.forEach((subField) => {
            if (subField.resourceFieldId) {
              refResourceFieldIds.push(subField.id);
            }
          });
          const parentFieldDetail = form[item.id];
          if (parentFieldDetail) {
            parentFieldDetail.forEach((subItem: Record<string, any>) => {
              refResourceFieldIds.forEach((id) => {
                delete subItem[id];
              });
            });
          }
        }
        if (item.businessKey) {
          // 存在业务字段，则按照业务字段的key存储
          params[item.businessKey] = form[item.id] ?? '';
        } else {
          const fieldValue = getNormalFieldValue(
            item,
            form[item.id] === t('common.optionNotExist') ? '' : form[item.id]
          );
          if (item.type === FieldTypeEnum.RICH_TEXT && fieldValue) {
            const bytes = new TextEncoder().encode(JSON.stringify(fieldValue)).byteLength;
            if (bytes > richTextFieldLimits.contentSizeBytes) {
              Message.warning(t('crmFormCreate.richText.contentTooLarge', { name: item.name }));
              return;
            }
          }
          params.moduleFields.push({ fieldId: item.id, fieldValue });
        }
      }

      if (needModuleFormConfigParamsType.includes(props.formKey.value)) {
        params.moduleFormConfigDTO = moduleFormConfig.value;
      }
      clearUnrelatedFollowIds(props.formKey.value, params);
      let res;
      if (props.sourceId?.value && props.needInitDetail?.value) {
        res = await updateFormApi[props.formKey.value](params);
        if (!isReview) {
          Message.success(t('common.updateSuccess'));
        }
      } else {
        res = await createFormApi[props.formKey.value](params);
        if (!isReview) {
          if (props.formKey.value === FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER) {
            Message.success(t('lead.transferredToCustomer'));
          } else {
            Message.success(t('common.createSuccess'));
          }
        }
      }
      if (callback) {
        callback(isContinue, res);
      }
      if (!noReset) {
        resetForm();
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  const formCreateTitle = computed(() => {
    if (props.formKey.value === FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER) {
      return t('lead.convertToCustomer');
    }
    const prefix = props.sourceId?.value && props.needInitDetail?.value ? t('common.edit') : t('common.newCreate');
    if (props.formKey.value === FormDesignKeyEnum.CUSTOM_FORM) {
      return `${prefix}${customFormConfig.value?.name}`;
    }
    return `${prefix}${t(`crmFormCreate.drawer.${props.formKey.value}`)}`;
  });

  return {
    descriptions,
    fieldList,
    loading,
    unsaved,
    formConfig,
    formDetail,
    formResetVersion,
    originFormDetail,
    formCreateTitle,
    collaborationType,
    sourceName,
    fieldShowControlMap,
    linkFormFieldMap,
    initFormDescription,
    initFormConfig,
    initFormDetail,
    saveForm,
    initForm,
    resetForm,
    initFormShowControl,
    makeLinkFormFields,
    applyFieldLink,
    formDescriptionShowControlRulesSet,
    moduleFormConfig,
    detail,
  };
}
