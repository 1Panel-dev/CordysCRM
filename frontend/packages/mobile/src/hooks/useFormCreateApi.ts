import { showSuccessToast } from 'vant';
import { cloneDeep } from 'lodash-es';
import dayjs from 'dayjs';

import { FieldTypeEnum, FormDesignKeyEnum, type FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import { getCityPath, safeFractionConvert, sleep } from '@lib/shared/method';
import clearUnrelatedFollowIds from '@lib/shared/method/follow';
import {
  dataSourceTypes,
  departmentTypes,
  formatFormulaResultValue,
  formatNumberValueToString,
  getDisplayFieldText,
  getNormalFieldValue,
  linkAllAcceptTypes,
  memberTypes,
  multipleTypes,
  parseFormDetailValue,
  singleTypes,
} from '@lib/shared/method/formCreate';
import type { ModuleField } from '@lib/shared/models/common';
import type { CollaborationType } from '@lib/shared/models/customer';
import type { CustomFormDetail } from '@lib/shared/models/customForm';
import type { FormConfig } from '@lib/shared/models/system/module';

import type { CrmDescriptionItem } from '@/components/pure/crm-description/index.vue';

import { getDatasourceFieldConfig } from '@/api/modules';

import {
  createFormApi,
  getFormConfigApiMap,
  getFormDetailApiMap,
  updateFormApi,
} from '@cordys/web/src/components/business/crm-form-create/config';
import type { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

export interface FormCreateApiProps {
  sourceId?: Ref<string | undefined>;
  formKey: FormDesignKeyEnum;
  needInitDetail?: boolean;
  initialSourceName?: string; // 特殊字段初始化需要的资源名称
  otherSaveParams?: Record<string, any>;
  linkFormInfo?: Ref<Record<string, any> | undefined>; // 关联表单信息
  linkFormKey?: Ref<FormDesignKeyEnum | undefined>; // 关联表单key
  linkScenario?: Ref<FormLinkScenarioEnum | undefined>; // 关联表单场景
  customFormId?: Ref<string | undefined>;
  isDatasource?: boolean; // 是否数据源表单配置
}

// 同一表单可能有多个字段引用同一数据源，并发请求相同的配置接口会互相取消。
const pendingDatasourceConfigs = new Map<string, ReturnType<typeof getDatasourceFieldConfig>>();

function loadDatasourceConfig(...params: Parameters<typeof getDatasourceFieldConfig>) {
  const key = JSON.stringify(params);
  const pending = pendingDatasourceConfigs.get(key);
  if (pending) return pending;

  const request = getDatasourceFieldConfig(...params).finally(() => {
    pendingDatasourceConfigs.delete(key);
  });
  pendingDatasourceConfigs.set(key, request);
  return request;
}

export default function useFormCreateApi(props: FormCreateApiProps) {
  const { t } = useI18n();

  const sourceName = ref(props.initialSourceName); // 资源名称
  const collaborationType = ref<CollaborationType>(); // 协作类型-客户独有
  const specialInitialOptions = ref<Record<string, any>[]>([]); // 特殊字段的初始化选项列表
  const descriptions = ref<CrmDescriptionItem[]>([]); // 表单详情描述列表
  const fieldList = ref<FormCreateField[]>([]); // 表单字段列表
  const fieldShowControlMap = ref<Record<string, any>>({}); // 表单字段显示控制映射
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
  }); // 表单属性配置
  const loading = ref(false);
  const unsaved = ref(false);
  const formDetail = ref<Record<string, any>>({});
  const originFormDetail = ref<Record<string, any>>({});
  const customFormConfig = ref<CustomFormDetail>();
  const detail = ref<Record<string, any>>({}); // 详情
  const opportunityInternalFields = [
    {
      title: t('common.department'),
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
      title: t('common.department'),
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
      title: t('common.department'),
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
        title: t('common.department'),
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
        title: t('common.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.BUSINESS]: opportunityInternalFields,
    [FormDesignKeyEnum.LEAD]: [
      {
        title: t('common.department'),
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
        title: t('common.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CONTRACT_PAYMENT]: [
      {
        title: t('common.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT]: [
      {
        title: t('common.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.ORDER_SNAPSHOT]: [
      {
        title: t('common.department'),
        key: 'departmentName',
      },
    ],
    [FormDesignKeyEnum.CUSTOM_FORM]: [
      {
        title: t('common.department'),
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

  // 显示字段跟随所属数据源，等所有控制规则判断完成后再同步。
  function syncDisplayFieldVisibility(field: FormCreateField) {
    if (!field.showFields?.length) return;
    fieldList.value.forEach((item) => {
      if (item.resourceFieldId === field.id) {
        item.show = field.show;
      }
    });
  }

  function initFormShowControl() {
    // 读取整个显隐控制映射
    Object.keys(fieldShowControlMap.value).forEach((fieldId) => {
      // 取出当前字段的所有规则
      const ruleIds = Object.keys(fieldShowControlMap.value[fieldId]);
      const field = fieldList.value.find((f) => f.id === fieldId);
      if (field) {
        // 当前字段存在，则遍历它的全部控制规则
        for (let i = 0; i < ruleIds.length; i++) {
          const ruleId = ruleIds[i];
          const controlField = fieldList.value.find((f) => f.id === ruleId);
          if (controlField) {
            // 处理显示规则
            if (fieldShowControlMap.value[fieldId][ruleId].includes(formDetail.value[controlField?.id])) {
              field.show = true;
              break; // 满足显示规则就停止，因为只需要满足一个规则字段即显示
            } else {
              field.show = false;
            }
          }
        }
        syncDisplayFieldVisibility(field);
      }
    });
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
            break; // 满足显示规则就停止，因为只需要满足一个规则字段即显示
          } else {
            field.show = false;
          }
        }
        syncDisplayFieldVisibility(field);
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

  async function initFormDescription() {
    try {
      const asyncApi = getFormDetailApiMap[props.formKey];
      if (!asyncApi || !props.sourceId?.value) return;
      const form = await asyncApi(
        props.sourceId?.value,
        props.otherSaveParams?.approvalTaskId,
        props.otherSaveParams?.commentMentionId
      );
      descriptions.value = [];
      detail.value = form;
      collaborationType.value = form.collaborationType;
      sourceName.value = form.name;
      formDescriptionShowControlRulesSet(form);
      fieldList.value.forEach((item) => {
        if (item.show === false || !item.readable) return;
        if (item.type === FieldTypeEnum.RICH_TEXT && item.mobile === false) return;
        const value = item.businessKey
          ? form[item.businessKey]
          : form.moduleFields?.find((mf) => mf.fieldId === item.id)?.fieldValue;
        if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type) && item.subFields?.length) {
          if (!item.readable || !value || value?.length === 0) return;
          descriptions.value.push({
            label: item.name,
            value,
            fieldInfo: item,
            optionMap: form.optionMap,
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
          });
        } else if (item.type === FieldTypeEnum.DIVIDER) {
          descriptions.value.push({
            label: item.name,
            value: parseFormDetailValue(item, form),
            isTitle: true,
            fieldInfo: item,
          });
        } else if (item.type === FieldTypeEnum.PICTURE) {
          descriptions.value.push({
            label: item.name,
            value: parseFormDetailValue(item, form),
            isImage: true,
            fieldInfo: item,
          });
        } else if (item.type === FieldTypeEnum.LINK) {
          descriptions.value.push({
            label: item.name,
            value: parseFormDetailValue(item, form),
            isLink: true,
            fieldInfo: item,
          });
        } else if (item.type === FieldTypeEnum.ATTACHMENT) {
          descriptions.value.push({
            label: item.name,
            value: form.attachmentMap?.[item.id] || [],
            isAttachment: true,
            fieldInfo: item,
          });
        } else {
          descriptions.value.push({
            label: item.name,
            isTag: [FieldTypeEnum.INPUT_MULTIPLE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type),
            value:
              item.type === FieldTypeEnum.FORMULA
                ? formatFormulaResultValue(parseFormDetailValue(item, form), item, '-')
                : parseFormDetailValue(item, form),
            fieldInfo: item,
          });
        }
      });
      [...(internalFieldMap[props.formKey] || []), ...staticFields].forEach((field) => {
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

  function initFieldValue(field: FormCreateField, value: string | number | (string | number)[] | null | undefined) {
    if ([FieldTypeEnum.CHECKBOX, FieldTypeEnum.PICTURE].includes(field.type)) {
      return Array.isArray(value) ? value : [];
    }
    if (
      [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(field.type) &&
      typeof value === 'string'
    ) {
      return value ? [value] : [];
    }
    if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(field.type)) {
      return value || [];
    }
    return value;
  }

  async function initFormDetail() {
    try {
      loading.value = true;
      const asyncApi = getFormDetailApiMap[props.formKey];
      if (!asyncApi || !props.sourceId?.value) return;
      const res = await asyncApi(
        props.sourceId?.value,
        props.otherSaveParams?.approvalTaskId,
        props.otherSaveParams?.commentMentionId
      );
      detail.value = res;
      formDetail.value = {};
      collaborationType.value = res.collaborationType;
      sourceName.value = res.name;
      fieldList.value = fieldList.value.map((item) => {
        if (item.resourceFieldId) {
          // 数据源引用字段使用映射后的展示值；未返回值时清空，避免保留字段默认值。
          const fieldValue = parseFormDetailValue(item, res);
          formDetail.value[item.id] = getDisplayFieldText(item, fieldValue) ?? '';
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
          if (field) {
            formDetail.value[item.id] = initFieldValue(item, field.fieldValue);
          } else {
            formDetail.value[item.id] = initFieldValue(item, '');
          }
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
            // 处理成员和数据源类型的字段
            item.initialOptions = options
              ?.filter((e) => formDetail.value[item.id]?.includes(e.id))
              .map((e) => ({
                ...e,
                name: e.name || t('common.optionNotExist'),
              }));
          }
        }
        if (item.type === FieldTypeEnum.DATE_TIME) {
          // 处理时间类型的字段
          formDetail.value[item.id] = formDetail.value[item.id] ? Number(formDetail.value[item.id]) : '';
        } else if (item.type === FieldTypeEnum.ATTACHMENT) {
          item.initialOptions = res.attachmentMap?.[item.businessKey || item.id] || [];
          formDetail.value[item.id] = item.initialOptions.map((file) => file.id);
        } else if (item.type === FieldTypeEnum.STATISTIC) {
          formDetail.value[item.businessKey || item.id] = formatNumberValueToString(
            formDetail.value[item.businessKey || item.id],
            item
          );
        }
        return item;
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
    // 显示字段的值来自关联记录，切换显隐时不能套用源字段的默认值。
    if (field.resourceFieldId) {
      return { defaultValue: undefined, initialOptions: field.initialOptions };
    }
    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER, FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER].includes(props.formKey) &&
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
            name: sourceName.value || props.initialSourceName,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_LEAD, FormDesignKeyEnum.FOLLOW_RECORD_LEAD].includes(props.formKey) &&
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
            name: sourceName.value || props.initialSourceName,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }

    if (
      [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS, FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS].includes(props.formKey) &&
      props.sourceId?.value
    ) {
      // 商机跟进计划和记录，需要赋予默认跟进类型、商机、商机对应客户
      if (field.businessKey === 'type') {
        return {
          defaultValue: 'CUSTOMER',
          initialOptions: field.initialOptions,
        };
      }

      const defaultParsedSource = props.initialSourceName ? JSON.parse(props.initialSourceName) : {};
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
    if (props.formKey === FormDesignKeyEnum.CUSTOMER_CONTACT && props.sourceId?.value) {
      // 联系人表单，赋予客户字段默认值为当前客户
      if (field.businessKey === 'customerId') {
        specialInitialOptions.value = [
          {
            id: props.sourceId?.value,
            name: sourceName.value || props.initialSourceName,
          },
        ];
        return {
          defaultValue: initFieldValue(field, props.sourceId?.value || ''),
          initialOptions: specialInitialOptions.value,
        };
      }
    }
    if ([FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER].includes(props.formKey)) {
      // 线索转客户带入名称
      if (field.businessKey === 'name') {
        return {
          defaultValue: props.initialSourceName,
          initialOptions: field.initialOptions,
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
              formDetail.value[field.id] = linkField.value.map((e: Record<string, any>) => e.id);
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
              if (dataSourceTypes.includes(linkField.type)) {
                // 联动的字段是数据源则填充选项名
                formDetail.value[field.id] = linkField.value
                  .map((e: Record<string, any>) => e.name)
                  .join(',')
                  .slice(0, 255);
              } else if (multipleTypes.includes(linkField.type)) {
                // 联动的字段是多选则拼接选项名
                formDetail.value[field.id] = linkField.value.join(',').slice(0, 255);
              } else if (linkField.type === FieldTypeEnum.DATE_TIME) {
                // 联动的字段是日期时间则转换
                if (linkField.dateType === 'month') {
                  formDetail.value[field.id] = dayjs(linkField.value).format('YYYY-MM');
                } else if (linkField.dateType === 'date') {
                  formDetail.value[field.id] = dayjs(linkField.value).format('YYYY-MM-DD');
                } else {
                  formDetail.value[field.id] = dayjs(linkField.value).format('YYYY-MM-DD HH:mm:ss');
                }
              } else if (linkField.type === FieldTypeEnum.LOCATION) {
                // 联动的字段是省市区则填充城市路径
                const addressArr: string[] = linkField.value.split('-') || [];
                formDetail.value[field.id] = addressArr.length
                  ? `${getCityPath(addressArr[0])}-${addressArr.filter((e, i) => i > 0).join('-')}`
                  : '-';
              } else if (linkField.type === FieldTypeEnum.TEXTAREA && field.type === FieldTypeEnum.INPUT) {
                formDetail.value[field.id] = linkField.value.slice(0, 255);
              } else if ([...memberTypes, ...departmentTypes].includes(linkField.type)) {
                formDetail.value[field.id] = linkField.initialOptions
                  .map((e: any) => e.name)
                  .join(',')
                  .slice(0, 255);
              } else if (linkField.type === FieldTypeEnum.INPUT_NUMBER) {
                formDetail.value[field.id] = linkField.value?.toString();
              } else {
                formDetail.value[field.id] = linkField.value;
              }
              break;
            case [...memberTypes, ...departmentTypes].includes(field.type):
              formDetail.value[field.id] = Array.isArray(linkField.value) ? linkField.value : [linkField.value];
              field.initialOptions = linkField.initialOptions || [];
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
        props.formKey === FormDesignKeyEnum.CUSTOM_FORM &&
        Boolean(props.otherSaveParams?.approvalTaskId || props.otherSaveParams?.commentMentionId);
      const api =
        props.isDatasource || isCustomFormApprovalDetail ? loadDatasourceConfig : getFormConfigApiMap[props.formKey];
      if (props.formKey === FormDesignKeyEnum.CUSTOM_FORM) {
        const res = await api(
          props.customFormId?.value ?? '',
          props.otherSaveParams?.approvalTaskId,
          props.otherSaveParams?.commentMentionId
        );
        initFormFieldConfig(res.fields);
        formConfig.value = res.formProp;
        customFormConfig.value = res as CustomFormDetail;
      } else {
        const res = await api(
          props.isDatasource ? props.formKey : props.sourceId?.value ?? '',
          props.otherSaveParams?.approvalTaskId,
          props.otherSaveParams?.commentMentionId
        );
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

  async function saveForm(form: Record<string, any>, callback?: (res?: any) => void, isReview = false) {
    try {
      loading.value = true;
      const params: Record<string, any> = {
        ...props.otherSaveParams,
        moduleFields: [],
        id: props.sourceId?.value,
      };
      if (form.comment !== undefined) {
        params.comment = form.comment;
      }
      fieldList.value.forEach((item) => {
        if (item.resourceFieldId) {
          return;
        }
        if (item.businessKey) {
          // 存在业务字段，则按照业务字段的key存储
          params[item.businessKey] = getNormalFieldValue(item, form[item.id]);
        } else {
          params.moduleFields.push({
            fieldId: item.id,
            fieldValue: getNormalFieldValue(item, form[item.id]),
          });
        }
      });
      clearUnrelatedFollowIds(props.formKey, params);
      let res;
      if (props.sourceId?.value && props.needInitDetail) {
        res = await updateFormApi[props.formKey](params);
        if (!isReview) {
          showSuccessToast(t('common.updateSuccess'));
        }
      } else {
        res = await createFormApi[props.formKey](params);
        if (!isReview) {
          if (props.formKey === FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER) {
            showSuccessToast(t('lead.transferredToCustomer'));
          } else {
            showSuccessToast(t('common.createSuccess'));
          }
        }
      }
      if (callback) {
        await sleep(300);
        callback(res);
      }
      return res;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  async function removeAttachment(fieldId: string, fileId: string) {
    await initFormDetail();
    const description = descriptions.value.find((item) => item.fieldInfo?.id === fieldId);
    const displayedAttachmentIds = Array.isArray(description?.value)
      ? (description.value as Record<string, any>[]).map((file) => file.id)
      : [];
    const value = formDetail.value[fieldId];
    let attachmentIds = Array.isArray(value) ? value : displayedAttachmentIds;

    if (typeof value === 'string' && value) {
      try {
        const parsedValue = JSON.parse(value);
        attachmentIds = Array.isArray(parsedValue) ? parsedValue : [value];
      } catch {
        attachmentIds = [value];
      }
    }

    formDetail.value[fieldId] = attachmentIds.filter((id: string) => id !== fileId);
    fieldList.value.forEach((field) => {
      if (
        [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(field.type) &&
        Array.isArray(formDetail.value[field.id])
      ) {
        const [fieldValue] = formDetail.value[field.id];
        formDetail.value[field.id] = fieldValue;
      }
      if (field.subFields?.length && Array.isArray(formDetail.value[field.id])) {
        formDetail.value[field.id].forEach((subItem: Record<string, any>) => {
          field.subFields?.forEach((subField) => {
            if (subField.type === FieldTypeEnum.DATA_SOURCE && Array.isArray(subItem[subField.id])) {
              const [subFieldValue] = subItem[subField.id];
              subItem[subField.id] = subFieldValue;
            }
          });
        });
      }
    });
    if (description && Array.isArray(description.value)) {
      description.value = (description.value as Record<string, any>[]).filter((file) => file.id !== fileId);
    }
    await saveForm(formDetail.value, undefined, true);
  }

  const formCreateTitle = computed(() => {
    if (props.formKey === FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER) {
      return t('common.convertToCustomer');
    }
    const prefix = props.sourceId?.value && props.needInitDetail ? t('common.edit') : t('common.create');
    return `${prefix}${t(`common.${props.formKey}`)}`;
  });

  return {
    descriptions,
    fieldList,
    loading,
    unsaved,
    formConfig,
    formDetail,
    originFormDetail,
    formCreateTitle,
    collaborationType,
    sourceName,
    initFormDescription,
    initFormConfig,
    initFormDetail,
    saveForm,
    initFormShowControl,
    fillLinkFormFieldValue,
    removeAttachment,
    detail,
  };
}
