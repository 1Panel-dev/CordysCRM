import { FormDesignKeyEnum } from '../enums/formDesignEnum';
import type { SaveCustomerFollowRecordParams } from '../models/customer';

const followFormKeys = new Set<FormDesignKeyEnum>([
  FormDesignKeyEnum.FOLLOW_RECORD,
  FormDesignKeyEnum.FOLLOW_RECORD_LEAD,
  FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
  FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS,
  FormDesignKeyEnum.FOLLOW_PLAN,
  FormDesignKeyEnum.FOLLOW_PLAN_LEAD,
  FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
  FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS,
]);

// 切换跟进类型后，隐藏字段可能仍有值。只清理提交参数，编辑时用空字符串解除旧关联。
export default function clearUnrelatedFollowIds(
  formKey: FormDesignKeyEnum,
  params: Partial<SaveCustomerFollowRecordParams>
) {
  if (!followFormKeys.has(formKey)) return;

  if (params.type === 'CUSTOMER') {
    params.clueId = '';
  } else if (params.type === 'CLUE') {
    params.customerId = '';
    params.opportunityId = '';
    params.contactId = '';
  }
}
