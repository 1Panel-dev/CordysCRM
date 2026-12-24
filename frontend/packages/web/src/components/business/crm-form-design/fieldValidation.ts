import { FieldRuleEnum, FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';

import { showRulesMap } from '../crm-form-create/config';
import type { FormCreateField } from '../crm-form-create/types';
import { safeParseFormula } from '../crm-formula-editor/utils';

export function supportsDefaultValue(type: FieldTypeEnum) {
  return ![
    FieldTypeEnum.DIVIDER,
    FieldTypeEnum.PICTURE,
    FieldTypeEnum.LOCATION,
    FieldTypeEnum.PHONE,
    FieldTypeEnum.INPUT_MULTIPLE,
    FieldTypeEnum.DATA_SOURCE,
    FieldTypeEnum.DATA_SOURCE_MULTIPLE,
    FieldTypeEnum.SERIAL_NUMBER,
    FieldTypeEnum.LINK,
    FieldTypeEnum.ATTACHMENT,
    FieldTypeEnum.FORMULA,
    FieldTypeEnum.SUB_PRICE,
    FieldTypeEnum.SUB_PRODUCT,
    FieldTypeEnum.STATISTIC,
  ].includes(type);
}

function hasValue(value: unknown): boolean {
  if (Array.isArray(value)) return value.some(hasValue);
  return value != null && (typeof value !== 'string' || value.trim().length > 0);
}

export function hasRequiredDefaultConflict(field: FormCreateField) {
  // 只校验设计器支持配置必填的字段，排除自动编号、公式等系统计算字段和关联展示字段。
  if (
    field.editable !== false ||
    field.show === false ||
    field.resourceFieldId ||
    !showRulesMap[field.type]?.includes(FieldRuleEnum.REQUIRED) ||
    !field.rules?.some((rule) => rule.key === FieldRuleEnum.REQUIRED)
  ) {
    return false;
  }

  if (field.type === FieldTypeEnum.DATE_TIME && field.dateDefaultType === 'current') return false;
  if ([FieldTypeEnum.MEMBER, FieldTypeEnum.MEMBER_MULTIPLE].includes(field.type) && field.hasCurrentUser) return false;
  if ([FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(field.type) && field.hasCurrentUserDept) {
    return false;
  }
  if (field.type === FieldTypeEnum.INPUT && field.defaultValueType === 'formula') {
    return !hasValue(safeParseFormula(field.formula)?.source);
  }
  return !hasValue(field.defaultValue);
}
