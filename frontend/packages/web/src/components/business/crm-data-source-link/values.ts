import { FieldDataSourceTypeEnum as Source, FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
import { specialBusinessKeyMap } from '@lib/shared/method/formCreate';

import type { FormCreateField } from '@/components/business/crm-form-create/types';

export interface DataSourceItem {
  id: string;
  name: string;
  type: string;
  poolId?: string;
  inSharedPool?: boolean;
}

interface SourceOption {
  id: string | number;
  name?: string;
  inSharedPool?: boolean | null;
  poolId?: string | null;
}

// 业务字段、引用字段和子表格的存储键不同。按原始 ID 顺序关联选项，不能按名称反查。
export function resolveSourceItems(
  field: FormCreateField,
  value: unknown,
  options?: SourceOption[],
  record?: Record<string, any>
): DataSourceItem[] {
  const type = field.dataSourceType || '';
  const key = !field.resourceFieldId && field.businessKey;
  const ids = Array.isArray(value) ? value : [value];
  // 子表格中的单选价格表可能保存为 [价格表 ID, 明细行 ID]，只有第一项能打开价格表详情。
  const selected = field.type === FieldTypeEnum.DATA_SOURCE ? ids.slice(0, 1) : ids;
  const nameKey = key && specialBusinessKeyMap[key];
  const fallbackName = nameKey && record?.[nameKey];
  // 行上的池信息仅属于内置关联客户/线索，不能套用在其他自定义字段上。
  const primary = (type === Source.CUSTOMER && key === 'customerId') || (type === Source.LEAD && key === 'clueId');
  const rowPool =
    primary && (record?.resourceType === type || (!record?.resourceType && record?.inCustomerPool != null))
      ? { inSharedPool: record.inCustomerPool, poolId: record.poolId }
      : undefined;
  const result: DataSourceItem[] = [];
  selected.forEach((id) => {
    if ((typeof id !== 'string' && typeof id !== 'number') || id === '') return;
    const option = options?.find((item) => String(item.id) === String(id));
    // 选项存在但名称为空时保留失效状态，避免用行上的旧名称把失效选项渲染为链接。
    const name = option ? option.name : selected.length === 1 && fallbackName;
    // 多选时每条记录的归属可能不同。优先使用选项自身的池信息，避免混用行上的旧池 ID。
    const pool = option?.inSharedPool != null || option?.poolId ? option : rowPool;
    result.push({
      type,
      id: String(id),
      name: typeof name === 'string' ? name : '',
      poolId: pool?.inSharedPool !== false && pool?.poolId ? String(pool.poolId) : undefined,
      inSharedPool: pool?.inSharedPool ?? undefined,
    });
  });
  if (!result.length && typeof fallbackName === 'string' && fallbackName) {
    result.push({ id: '', type, name: fallbackName });
  }
  return result;
}
