import { FieldDataSourceTypeEnum, FieldTypeEnum, FormDesignKeyEnum } from '../enums/formDesignEnum';
import { useI18n } from '../hooks/useI18n';
import type { CommonList, FormOptionMap, ModuleField } from '../models/common';
import type { LeadTransitionCustomerRecordRes } from '../models/lead';
import type { RichTextFieldValue } from '../models/richText';
import { formatTimeValue, getCityPath, getIndustryPath } from './index';
import { readRichText } from './richText';
import type { FormCreateField, FormDetail } from '@cordys/web/src/components/business/crm-form-create/types';

export const linkAllAcceptTypes = [FieldTypeEnum.INPUT, FieldTypeEnum.TEXTAREA];
export const dataSourceTypes = [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE];
export const hiddenTypes = [
  FieldTypeEnum.DIVIDER,
  FieldTypeEnum.PICTURE,
  FieldTypeEnum.ATTACHMENT,
  FieldTypeEnum.LINK,
  FieldTypeEnum.SUB_PRICE,
  FieldTypeEnum.SUB_PRODUCT,
];
export const needSameTypes = [
  FieldTypeEnum.PHONE,
  FieldTypeEnum.LOCATION,
  FieldTypeEnum.DATE_TIME,
  FieldTypeEnum.INPUT_NUMBER,
  FieldTypeEnum.INDUSTRY,
  FieldTypeEnum.SUB_PRICE,
  FieldTypeEnum.SUB_PRODUCT,
];
export const multipleTypes = [FieldTypeEnum.CHECKBOX, FieldTypeEnum.SELECT_MULTIPLE, FieldTypeEnum.INPUT_MULTIPLE];
export const memberTypes = [FieldTypeEnum.MEMBER, FieldTypeEnum.MEMBER_MULTIPLE];
export const departmentTypes = [FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DEPARTMENT_MULTIPLE];
export const singleTypes = [FieldTypeEnum.RADIO, FieldTypeEnum.SELECT];
export const specialBusinessKeyMap: Record<string, string> = {
  customerId: 'customerName',
  contactId: 'contactName',
  clueId: 'clueName',
  businessId: 'businessName',
  contractId: 'contractName',
  owner: 'ownerName',
  opportunityId: 'opportunityName',
  paymentPlanId: 'paymentPlanName',
  businessTitleId: 'businessTitleName',
};
export const systemFieldKeyMap: Record<string, string> = {
  stage: 'stageName',
};

export function getRuleType(item: FormCreateField) {
  if (
    item.type === FieldTypeEnum.SELECT_MULTIPLE ||
    item.type === FieldTypeEnum.CHECKBOX ||
    item.type === FieldTypeEnum.INPUT_MULTIPLE ||
    item.type === FieldTypeEnum.MEMBER_MULTIPLE ||
    item.type === FieldTypeEnum.DEPARTMENT_MULTIPLE ||
    item.type === FieldTypeEnum.DATA_SOURCE ||
    item.type === FieldTypeEnum.DATA_SOURCE_MULTIPLE ||
    item.type === FieldTypeEnum.PICTURE ||
    item.type === FieldTypeEnum.ATTACHMENT
  ) {
    return 'array';
  }
  if (item.type === FieldTypeEnum.DATE_TIME) {
    return 'date';
  }
  if (item.type === FieldTypeEnum.INPUT_NUMBER) {
    return 'number';
  }
  if (item.type === FieldTypeEnum.FORMULA) {
    return item.formulaResultFormat === 'number' ? 'number' : 'string';
  }
  return 'string';
}

export function getNormalFieldValue(item: FormCreateField, value: any) {
  if (item.type === FieldTypeEnum.RICH_TEXT) {
    // 编辑器内的字符串和详情返回的对象统一按 Tiptap 文档对象提交，清空字段时显式传 null。
    const doc = readRichText(value);
    return doc ? { version: 1, doc } : null;
  }
  if (item.type === FieldTypeEnum.DATA_SOURCE && !value) {
    return '';
  }
  if (
    [
      FieldTypeEnum.SELECT_MULTIPLE,
      FieldTypeEnum.MEMBER_MULTIPLE,
      FieldTypeEnum.DEPARTMENT_MULTIPLE,
      FieldTypeEnum.DATA_SOURCE_MULTIPLE,
      FieldTypeEnum.INPUT_MULTIPLE,
    ].includes(item.type) &&
    !value
  ) {
    return [];
  }
  if (item.type === FieldTypeEnum.INPUT_MULTIPLE && !value) {
    return [];
  }
  if (item.multiple && !value) {
    return [];
  }
  return value;
}

/**
 * 格式化数字
 * @param value 数字
 * @param item
 */
export function formatNumberValue(value: string | number, item: FormCreateField) {
  if (value !== undefined && value !== null && value !== '') {
    if (item.type === FieldTypeEnum.STATISTIC && item.statisticType === 'COUNT') {
      return value.toString();
    }
    if (item.numberFormat === 'percent') {
      return item.precision ? `${Number(value).toFixed(item.precision)}%` : `${value}%`;
    }
    if (item.showThousandsSeparator) {
      return (item.precision ? Number(Number(value).toFixed(item.precision)) : Number(value)).toLocaleString('en-US');
    }
    return item.precision ? Number(value).toFixed(item.precision) : value.toString();
  }
  return '-';
}

/**
 * 格式化数字显示为字符串
 * @param value 数字
 * @param item
 */
export function formatNumberValueToString(value: number, item: FormCreateField) {
  if (value !== undefined && value !== null) {
    if (item.type === FieldTypeEnum.STATISTIC && item.statisticType === 'COUNT') {
      return value.toString();
    }
    if (item.numberFormat === 'percent') {
      return item.precision ? `${Number(value).toFixed(item.precision)}%` : `${value}%`;
    }
    if (item.showThousandsSeparator) {
      if (typeof value === 'string') {
        return value;
      }
      return item.precision
        ? `${value.toLocaleString('en-US').split('.')[0]}.${value.toFixed?.(item.precision).split('.')[1]}`
        : value.toLocaleString('en-US');
    }
    return item.precision ? Number(value).toFixed(item.precision) : value.toString();
  }
  return '-';
}

export function initFieldValue(
  field: FormCreateField,
  value?: string | number | (string | number)[] | RichTextFieldValue | null
) {
  if (field.type === FieldTypeEnum.RICH_TEXT && typeof value !== 'string') {
    // 详情返回文档对象，回填时与编辑器的字符串模型保持一致，直接提交也能通过必填校验。
    const doc = readRichText(value);
    return doc ? JSON.stringify({ version: 1, doc }) : '';
  }
  if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(field.type)) {
    if (Array.isArray(value)) return value.filter((id) => id !== '' && id != null);
    if (typeof value === 'number' || (typeof value === 'string' && value !== '')) return [value];
    return [];
  }
  if (value === undefined && field.type === FieldTypeEnum.INPUT_NUMBER) {
    return null;
  }
  if (value === null) {
    return undefined;
  }
  return value;
}

export function getFieldItemId(field: FormCreateField) {
  if (field.resourceFieldId) {
    return field.id.split('_ref_')[1]; // 处理数据源显示字段
  }
  return field.id;
}
/**
 *
 * @param field
 * @param fieldValue
 * @returns 获取系统字段的值展示
 */
export function getDisplayFieldText(field: FormCreateField, fieldValue: any) {
  const { t } = useI18n();
  const fieldKey = field.businessKey || getFieldItemId(field);

  if (fieldKey === 'invalid') {
    if (fieldValue === true || fieldValue === 'true') {
      return t('common.voided');
    }
    if (fieldValue === false || fieldValue === 'false') {
      return t('common.normal');
    }
  }

  if (Array.isArray(fieldValue)) {
    return fieldValue.join(',');
  }

  const currentOption = field.options?.find((option: any) => {
    if (option.value === fieldValue) {
      return true;
    }
    if (typeof option.value === 'boolean' && typeof fieldValue === 'string') {
      return String(option.value) === fieldValue;
    }
    return false;
  });

  return currentOption ? currentOption.label : fieldValue;
}

export function parseModuleFieldValue(item: FormCreateField, fieldValue: string | number | string[], options?: any[]) {
  if (fieldValue === undefined || fieldValue === null || fieldValue === '') {
    return '-';
  }
  const { t } = useI18n();
  let value: string | number | string[] = fieldValue;
  if (options) {
    // 若字段值是选项值，则取选项值的name
    if (Array.isArray(fieldValue)) {
      value = fieldValue.map((e) => {
        const option = options.find((opt) => opt.id === e);
        if (option) {
          return option.name || t('common.optionNotExist');
        }
        return t('common.optionNotExist');
      });
    } else {
      value = options.find((e) => e.id === fieldValue)?.name || t('common.optionNotExist');
    }
  } else if (
    [
      FieldTypeEnum.DATA_SOURCE,
      FieldTypeEnum.DATA_SOURCE_MULTIPLE,
      FieldTypeEnum.MEMBER,
      FieldTypeEnum.MEMBER_MULTIPLE,
      FieldTypeEnum.DEPARTMENT,
      FieldTypeEnum.DEPARTMENT_MULTIPLE,
    ].includes(item.type)
  ) {
    // 数据源/成员/部门类型字段，且没有匹配到 options，则显示不存在
    if (Array.isArray(fieldValue)) {
      value = fieldValue.map(() => t('common.optionNotExist'));
    } else {
      value = t('common.optionNotExist');
    }
  } else if (item.type === FieldTypeEnum.LOCATION) {
    const addressArr: string[] = (fieldValue as string)?.split('-')?.filter(Boolean) || [];
    if (!addressArr.length) {
      value = '-';
    } else {
      const country = addressArr[0];
      const rest = addressArr.filter((e, i) => i > 0).join('-');
      value = rest ? `${getCityPath(country, item.scope)}-${rest}` : getCityPath(country, item.scope);
    }
  } else if (item.type === FieldTypeEnum.INDUSTRY) {
    value = fieldValue ? getIndustryPath(fieldValue as string) : '-';
  } else if (item.type === FieldTypeEnum.INPUT_NUMBER || item.type === FieldTypeEnum.STATISTIC) {
    if (value === null && item.type === FieldTypeEnum.STATISTIC) {
      value = '-';
    } else {
      value = formatNumberValueToString(fieldValue as unknown as number, item);
      if (value.includes('NaN') || value.includes('%%')) {
        value = fieldValue.toString();
      }
    }
  } else if (item.type === FieldTypeEnum.DATE_TIME) {
    value = formatTimeValue(fieldValue as string, item.dateType);
  }
  if (Array.isArray(value) && item.resourceFieldId) {
    value = value.join(',');
  }
  return value;
}

export function parseFormDetailValue(item: FormCreateField, form: FormDetail, sourceName?: Ref<string>) {
  const { t } = useI18n();
  if (item.businessKey && !item.resourceFieldId) {
    // 引用数据源字段使用 id 读取数据，而不是 businessKey
    const options = form.optionMap?.[item.businessKey];
    // 业务标准字段读取最外层，读取form[item.businessKey]取到 id 值，然后去 options 里取 name
    let name: string | string[] = '';
    const value = form[item.businessKey];
    // 若字段值是选项值，则取选项值的name
    if (options) {
      if (Array.isArray(value)) {
        name = value.map((e) => {
          const option = options.find((opt) => opt.id === e);
          if (option) {
            return option.name || t('common.optionNotExist');
          }
          return t('common.optionNotExist');
        });
      } else if (value) {
        name = options.find((e) => e.id === value)?.name || t('common.optionNotExist');
      }
    } else if (
      [
        FieldTypeEnum.DATA_SOURCE,
        FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        FieldTypeEnum.MEMBER,
        FieldTypeEnum.MEMBER_MULTIPLE,
        FieldTypeEnum.DEPARTMENT,
        FieldTypeEnum.DEPARTMENT_MULTIPLE,
      ].includes(item.type)
    ) {
      // 数据源/成员/部门类型字段，且没有匹配到 options，则显示不存在
      if (Array.isArray(value)) {
        name = value.map(() => t('common.optionNotExist'));
      } else {
        name = value ? t('common.optionNotExist') : ''; // 存在值但是无选项
      }
    }
    if (item.type === FieldTypeEnum.DATE_TIME) {
      return formatTimeValue(name || form[item.businessKey], item.dateType);
    }
    if (item.type === FieldTypeEnum.INPUT_NUMBER || item.type === FieldTypeEnum.STATISTIC) {
      return formatNumberValueToString(name || form[item.businessKey], item);
    }
    if (item.type === FieldTypeEnum.ATTACHMENT) {
      return form.attachmentMap?.[item.businessKey] || [];
    }
    if (item.businessKey === 'name' && sourceName) {
      sourceName.value = name || form[item.businessKey];
    }
    return name || form[item.businessKey];
  }
  const options = form.optionMap?.[item.id];
  // 其他的字段读取moduleFields
  const field = form.moduleFields?.find((moduleField: ModuleField) => moduleField.fieldId === item.id);
  if (item.type === FieldTypeEnum.ATTACHMENT) {
    return form.attachmentMap?.[item.id] || [];
  }
  if (field) {
    return parseModuleFieldValue(item, field.fieldValue, options);
  }
}

/**
 * 表单配置表格回显数据
 */
export function transformData({
  item,
  fields,
  originalData,
  excludeFieldIds,
  needParseSubTable = false,
}: {
  fields: FormCreateField[];
  item: any;
  originalData?: CommonList<any> | LeadTransitionCustomerRecordRes | { optionMap?: FormOptionMap };
  excludeFieldIds?: string[];
  needParseSubTable?: boolean;
}) {
  const { t } = useI18n();
  const businessFieldAttr: Record<string, any> = {};
  const customFieldAttr: Record<string, any> = {};
  const addressFieldIds: string[] = [];
  const industryFieldIds: string[] = [];
  const dataSourceFieldIds: string[] = [];
  const memberFieldIds: string[] = [];
  const departmentFieldIds: string[] = [];
  const timeFieldIds: string[] = [];
  const numberFieldIds: string[] = [];
  const fieldOptionMap: FormOptionMap = {};

  fields.forEach((field) => {
    const resolvedFieldId = field.resourceFieldId ? field.id : field.businessKey || field.id;
    if (field.type === FieldTypeEnum.LOCATION) {
      addressFieldIds.push(resolvedFieldId);
    } else if (field.type === FieldTypeEnum.INDUSTRY) {
      industryFieldIds.push(resolvedFieldId);
    } else if (field.type === FieldTypeEnum.DATA_SOURCE || field.type === FieldTypeEnum.DATA_SOURCE_MULTIPLE) {
      dataSourceFieldIds.push(resolvedFieldId);
    } else if (field.type === FieldTypeEnum.MEMBER || field.type === FieldTypeEnum.MEMBER_MULTIPLE) {
      memberFieldIds.push(resolvedFieldId);
    } else if (field.type === FieldTypeEnum.DEPARTMENT || field.type === FieldTypeEnum.DEPARTMENT_MULTIPLE) {
      departmentFieldIds.push(resolvedFieldId);
    } else if ([FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.STATISTIC].includes(field.type)) {
      numberFieldIds.push(resolvedFieldId);
    } else if (field.type === FieldTypeEnum.DATE_TIME) {
      timeFieldIds.push(resolvedFieldId);
    } else if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(field.type) && needParseSubTable) {
      field.subFields?.forEach((subField) => {
        const subFieldData = (
          item[resolvedFieldId] || item.moduleFields?.find((mf: any) => mf.fieldId === resolvedFieldId)?.fieldValue
        )?.map((subItem: Record<string, any>) => {
          if (subField.resourceFieldId) {
            subItem[`${subField.id}_original`] = subItem[field.id]; // 备份原始值以供编辑时填充数据源
            subItem[subField.id] = parseModuleFieldValue(
              subField,
              subItem[subField.id],
              // 数据源显示字段不使用业务 key，直接使用字段 id 去取值
              originalData?.optionMap?.[subField.id]
            );
            fieldOptionMap[subField.id] = originalData?.optionMap?.[subField.id] || [];
          } else {
            subItem[`${subField.id}_original`] = subItem[subField.businessKey || subField.id]; // 备份原始值以供编辑时填充数据源
            // 优先使用业务 key 去取值，若没有业务 key 则使用字段 id
            const parseValue = parseModuleFieldValue(
              subField,
              subItem[subField.businessKey || subField.id],
              originalData?.optionMap?.[subField.businessKey || subField.id]
            );
            if (subField.businessKey) {
              subItem[subField.businessKey] = parseValue;
            }
            subItem[subField.id] = parseValue;
            fieldOptionMap[subField.businessKey || subField.id] =
              originalData?.optionMap?.[subField.businessKey || subField.id] || [];
          }
          return subItem;
        });
        item[resolvedFieldId] = subFieldData;
        if (resolvedFieldId === field.businessKey) {
          // 子表格字段可能会被设置为数据源的显示字段，而数据源显示字段都通过 id 读取，所以这里需要用 id 备份一份数据以供数据源显示字段场景读取
          item[field.id] = subFieldData;
        }
      });
    }
    if (field.businessKey && !field.resourceFieldId) {
      const fieldId = field.businessKey;
      const options = originalData?.optionMap?.[fieldId]?.map((e) => ({
        ...e,
        name: e.name || t('common.optionNotExist'),
      }));
      fieldOptionMap[fieldId] = options || [];
      if (addressFieldIds.includes(fieldId)) {
        // 地址类型字段，解析代码替换成省市区
        const addressArr: string[] = item[fieldId]?.split('-')?.filter(Boolean) || [];
        let value = '';
        if (!addressArr.length) {
          value = '-';
        } else {
          const country = addressArr[0];
          const rest = addressArr.filter((e, i) => i > 0).join('-');
          value = rest ? `${getCityPath(country)}-${rest}` : getCityPath(country);
        }
        businessFieldAttr[fieldId] = value;
      } else if (industryFieldIds.includes(fieldId)) {
        // 行业类型字段，解析代码替换成行业名称
        businessFieldAttr[fieldId] = item[fieldId] ? getIndustryPath(item[fieldId] as string) : '-';
      } else if (timeFieldIds.includes(fieldId)) {
        // 时间类型字段，格式化时间显示
        businessFieldAttr[fieldId] = formatTimeValue(item[fieldId], field.dateType);
      } else if (numberFieldIds.includes(fieldId)) {
        // 数字类型字段，格式化数字显示
        if ((item[fieldId] === null || item[fieldId] === undefined) && field.type === FieldTypeEnum.STATISTIC) {
          businessFieldAttr[fieldId] = '-';
        } else {
          businessFieldAttr[fieldId] = formatNumberValueToString(item[fieldId], field);
          if (typeof item[fieldId] === 'string' && (item[fieldId].includes('NaN') || item[fieldId].includes('%%'))) {
            businessFieldAttr[fieldId] = item[fieldId].toString();
          }
        }
      } else if (options && options.length > 0) {
        let name: string | string[] = '';
        if (item[fieldId] === '' || item[fieldId] === null) {
          name = '-';
        } else if (dataSourceFieldIds.includes(fieldId)) {
          // 处理数据源字段，需要赋值为数组
          if (typeof item[fieldId] === 'string' || typeof item[fieldId] === 'number') {
            // 单选
            name = options?.find((e) => e.id === item[fieldId])?.name || t('common.optionNotExist');
          } else {
            // 多选
            name = options?.filter((e) => item[fieldId]?.includes(e.id)).map((e) => e.name) || [
              t('common.optionNotExist'),
            ];
          }
        } else if (typeof item[fieldId] === 'string' || typeof item[fieldId] === 'number') {
          // 若值是单个字符串/数字
          name = options?.find((e) => e.id === item[fieldId])?.name || t('common.optionNotExist');
        } else {
          // 若值是数组
          name = options?.filter((e) => item[fieldId]?.includes(e.id)).map((e) => e.name) || [
            t('common.optionNotExist'),
          ];
          if (Array.isArray(name) && name.length === 0) {
            name = [t('common.optionNotExist')];
          }
        }
        if (!excludeFieldIds?.includes(field.businessKey)) {
          if (specialBusinessKeyMap[fieldId]) {
            // 处理特殊业务 key 映射关系
            businessFieldAttr[specialBusinessKeyMap[fieldId]] = name || t('common.optionNotExist');
          } else {
            businessFieldAttr[fieldId] = name || t('common.optionNotExist');
          }
        }
        if (fieldId === 'owner') {
          businessFieldAttr.ownerId = item.owner;
        }
      } else if (specialBusinessKeyMap[fieldId]) {
        // 处理特殊业务 key 映射关系
        businessFieldAttr[specialBusinessKeyMap[fieldId]] = item[specialBusinessKeyMap[fieldId]];
      }
      businessFieldAttr[field.id] = businessFieldAttr[fieldId] || item[fieldId];
    }
  });

  item.moduleFields?.forEach((field: ModuleField) => {
    const options = originalData?.optionMap?.[field.fieldId]?.map((e) => ({
      ...e,
      name: e.name || t('common.optionNotExist'),
    }));
    fieldOptionMap[field.fieldId] = options || [];
    if (addressFieldIds.includes(field.fieldId)) {
      // 地址类型字段，解析代码替换成省市区
      const addressArr: string[] = (field?.fieldValue as string)?.split('-')?.filter(Boolean) || [];
      let value = '';
      if (!addressArr.length) {
        value = '-';
      } else {
        const country = addressArr[0];
        const scope = fields.find((f) => f.id === field.fieldId)?.scope;
        const rest = addressArr.filter((e, i) => i > 0).join('-');
        value = rest ? `${getCityPath(country, scope)}-${rest}` : getCityPath(country, scope);
      }
      customFieldAttr[field.fieldId] = value;
    } else if (industryFieldIds.includes(field.fieldId)) {
      // 行业类型字段，解析代码替换成行业名称
      customFieldAttr[field.fieldId] = field.fieldValue ? getIndustryPath(field.fieldValue as string) : '-';
    } else if (timeFieldIds.includes(field.fieldId)) {
      // 时间类型字段，格式化时间显示
      customFieldAttr[field.fieldId] = formatTimeValue(
        field.fieldValue as string,
        fields.find((f) => f.id === field.fieldId)?.dateType
      );
    } else if (numberFieldIds.includes(field.fieldId)) {
      // 数字类型字段，格式化数字显示
      const fieldConfig = fields.find((f) => f.id === field.fieldId) as FormCreateField;
      if (field.fieldValue === null && fieldConfig.type === FieldTypeEnum.STATISTIC) {
        customFieldAttr[field.fieldId] = '-';
      } else {
        customFieldAttr[field.fieldId] = formatNumberValueToString(field.fieldValue as number, fieldConfig);
        if (
          typeof field.fieldValue === 'string' &&
          (field.fieldValue.includes('NaN') || field.fieldValue.includes('%%'))
        ) {
          customFieldAttr[field.fieldId] = field.fieldValue.toString();
        }
      }
    } else if (options && options.length > 0) {
      let name: string | string[] = '';
      if (dataSourceFieldIds.includes(field.fieldId)) {
        // 处理数据源字段，需要赋值为数组
        if (typeof field.fieldValue === 'string' || typeof field.fieldValue === 'number') {
          // 单选
          name = [options.find((e) => e.id === field.fieldValue)?.name || t('common.optionNotExist')];
        } else {
          // 多选
          name = field.fieldValue?.map((e) => options.find((o) => o.id === e)?.name || t('common.optionNotExist'));
        }
      } else if (
        typeof field.fieldValue === 'string' ||
        typeof field.fieldValue === 'number' ||
        typeof field.fieldValue === 'boolean'
      ) {
        // 若值是单个字符串/数字/布尔值
        name = options.find((e) => e.id === field.fieldValue)?.name || t('common.optionNotExist');
      } else {
        // 若值是数组
        name = field.fieldValue?.map((fv) => options.find((e) => e.id === fv)?.name || t('common.optionNotExist'));
        if (Array.isArray(name) && name.length === 0) {
          name = [t('common.optionNotExist')];
        }
      }
      customFieldAttr[field.fieldId] = name || [t('common.optionNotExist')];
    } else if (
      [...dataSourceFieldIds, ...memberFieldIds, ...departmentFieldIds].includes(field.fieldId) &&
      (!options || options.length === 0)
    ) {
      // 处理匹配不到 optionsMap 的数据源/成员/部门字段
      if (typeof field.fieldValue === 'string' || typeof field.fieldValue === 'number') {
        // 单选
        customFieldAttr[field.fieldId] = field.fieldValue !== '' ? [t('common.optionNotExist')] : ['-'];
      } else {
        // 避免这里返回 [['选项不存在']] 这样的嵌套数组
        customFieldAttr[field.fieldId] = field.fieldValue?.map((e) => (e !== '' ? t('common.optionNotExist') : '-'));
      }
    } else {
      // 其他类型字段，直接赋值
      customFieldAttr[field.fieldId] = field.fieldValue;
    }
  });
  // 根据 moduleFields 集合判断 fields 完整字段集合中是否有自定义字段无值，因为无值后台不会在 moduleFields 里返回该字段，需要手动置空
  fields.forEach((field) => {
    if (!field.resourceFieldId && !field.businessKey) {
      const fieldId = field.id;
      // 避免将 0 有效计算结果误判为空
      if (customFieldAttr[fieldId] === undefined || customFieldAttr[fieldId] === null) {
        customFieldAttr[fieldId] = undefined;
      }
      if (
        (customFieldAttr[fieldId] === undefined || customFieldAttr[fieldId] === null) &&
        field.type === FieldTypeEnum.STATISTIC
      ) {
        customFieldAttr[fieldId] = '-';
      }
    }
  });
  return {
    ...item,
    ...customFieldAttr,
    ...businessFieldAttr,
    optionMap: fieldOptionMap,
  };
}

/**
 * 表单子表单计算汇总数值转换
 */
export function normalizeNumber(val: unknown): number {
  if (val === null || val === undefined || val === '') return 0;
  if (typeof val === 'number') {
    return Number.isFinite(val) ? val : 0;
  }
  if (typeof val === 'string') {
    let str = val.trim();
    if (!str) return 0;
    // 是否是百分比
    const isPercent = str.endsWith('%');
    // 去掉百分号
    if (isPercent) {
      str = str.slice(0, -1);
    }
    // 去掉千分位
    str = str.replace(/,/g, '');
    const num = Number(str);
    return Number.isNaN(num) ? 0 : num;
  }

  return 0;
}

/**
 * 合并初始选项和追加选项，去重后返回新的初始选项数组
 * @param sumInitialOptions
 * @param appendOptions
 * @returns
 */
export function mergeUniqueOptions(sumInitialOptions: Record<string, any>[], appendOptions: Record<string, any>[]) {
  const optionMap = new Map<any, Record<string, any>>();
  [...sumInitialOptions, ...appendOptions].forEach((option) => {
    if (!option) {
      return;
    }
    const optionKey = option.id ?? option.value;
    if (optionKey !== undefined) {
      if (optionMap.has(optionKey)) {
        Object.assign(optionMap.get(optionKey) || {}, option);
      } else {
        optionMap.set(optionKey, option);
      }
    }
  });
  sumInitialOptions = Array.from(optionMap.values());
  return sumInitialOptions;
}

/**
 * 解析表单值类型，提供给后台接口存储
 * @param item 字段配置
 * @param result 表单详情
 * @param key 字段 key/id
 */
export function transformFieldValue(item: FormCreateField, result: Record<string, any>, key: string) {
  if (
    [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(item.type) &&
    Array.isArray(result[key])
  ) {
    // 处理数据源字段，单选传单个值
    result[key] = result[key]?.[0];
  } else if (item.type === FieldTypeEnum.PHONE) {
    // 去空格
    result[key] = result[key]?.replace(/[\s\uFEFF\xA0]+/g, '');
  } else if ([FieldTypeEnum.SELECT, FieldTypeEnum.RADIO].includes(item.type)) {
    // 处理单选/下拉选择字段，传value值
    const currentOption = item.options?.find((e) => e.value === result[key]);
    if (currentOption) {
      result[key] = currentOption.value;
    } else {
      result[key] = '';
    }
  } else if ([FieldTypeEnum.SELECT_MULTIPLE, FieldTypeEnum.CHECKBOX].includes(item.type)) {
    // 处理多选/复选字段，传value数组
    const currentOptions = item.options?.filter((e) => result[key]?.includes(e.value));
    if (currentOptions) {
      result[key] = currentOptions.map((e) => e.value);
    } else {
      result[key] = [];
    }
  } else if (item.type === FieldTypeEnum.INPUT_NUMBER) {
    // 数字字段需要重置一下小数位，确保每次保存按照最新配置的小数位保存
    result[key] =
      result[key] !== undefined && result[key] !== null ? Number(Number(result[key]).toFixed(item.precision)) : null;
  }
}

/**
 * 按公式结果类型格式化展示值。
 * 数值模式支持小数位和千分位，文本结果不强制转换为数字；
 * emptyText 用于列表、详情等展示场景的空值占位。
 */
export function formatFormulaResultValue(result: any, fieldConfig: FormCreateField, emptyText = '', longFloat = false) {
  if (result === undefined || result === null || result === '') {
    return emptyText;
  }

  if (fieldConfig.formulaResultFormat !== 'number') {
    return String(result);
  }

  if (typeof result === 'string') {
    const plainNumberPattern = /^-?(?:\d+|\d*\.\d+)$/;
    const thousandsNumberPattern = /^-?\d{1,3}(?:,\d{3})+(?:\.\d+)?$/;
    if (!plainNumberPattern.test(result) && !thousandsNumberPattern.test(result)) {
      return result;
    }
  }

  const num = Number(typeof result === 'string' ? result.replace(/,/g, '') : result);
  if (Number.isNaN(num)) return String(result);

  const precision = fieldConfig.decimalPlaces ? fieldConfig.precision : null;
  if (fieldConfig.showThousandsSeparator) {
    if (precision !== null && precision !== undefined && precision > 0) {
      const [integerPart, decimalPart] = num.toFixed(precision).split('.');
      return `${integerPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}.${decimalPart}`;
    }
    const [integerPart, decimalPart] = num.toFixed(13).split('.'); // 长浮点数处理，避免精度丢失
    const longFloatNum =
      Number(decimalPart) === 0
        ? Number(integerPart).toLocaleString('en-US')
        : `${Number(integerPart).toLocaleString('en-US')}.${decimalPart}`;
    return longFloat ? longFloatNum : num.toLocaleString('en-US');
  }

  return precision !== null && precision !== undefined && precision > 0 ? num.toFixed(precision) : num.toString();
}

/**
 * 数据源是否自定义表单
 * @param dataSourceType
 */
export function isCustomDataSourceType(dataSourceType?: FieldDataSourceTypeEnum | string) {
  if (!dataSourceType) {
    return false;
  }

  return !Object.values(FieldDataSourceTypeEnum).includes(dataSourceType as FieldDataSourceTypeEnum);
}
/**
 * 获取数据源表单 key
 * @param dataSourceType
 * @param map
 * @param fallback
 */
export function getDataSourceFormKey(
  dataSourceType: FieldDataSourceTypeEnum | string | undefined,
  map: Partial<Record<FieldDataSourceTypeEnum, FormDesignKeyEnum>>,
  fallback?: FormDesignKeyEnum
) {
  if (isCustomDataSourceType(dataSourceType)) {
    return FormDesignKeyEnum.CUSTOM_FORM;
  }

  if (!dataSourceType) {
    return fallback;
  }

  return map[dataSourceType as FieldDataSourceTypeEnum] || fallback;
}

/** 解析与浏览器一致的相对地址，只让链接字段打开普通网页。 */
export function getFieldLink(value: unknown): string | undefined {
  if (typeof value !== 'string' || !value.trim() || value === '-') return undefined;
  try {
    const url = new URL(value, document.baseURI);
    return ['http:', 'https:'].includes(url.protocol) ? url.href : undefined;
  } catch {
    return undefined;
  }
}
