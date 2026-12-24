import dayjs from 'dayjs';

import { OperatorEnum } from '@lib/shared/enums/commonEnum';
import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import { getSessionStorageTempState } from '@lib/shared/method/local-storage';
import type { TransferParams } from '@lib/shared/models/customer/index';
import type { StageConfigItem } from '@lib/shared/models/opportunity';

import { ConditionsItem, FilterResult } from '@/components/pure/crm-advance-filter/type';

const { t } = useI18n();

export const defaultTransferForm: TransferParams = {
  ids: [],
  owner: null,
};

export const getOptHomeConditions = (
  dim: string,
  status: string,
  timeField: string,
  homeDetailKey: string,
  stages: StageConfigItem[] = []
): FilterResult | null => {
  const depIds = getSessionStorageTempState<Record<string, string[]>>('homeData', true)?.[homeDetailKey];

  const timeFiledKeyMap: Record<string, string> = {
    CREATE_TIME: 'createTime',
    EXPECTED_END_TIME: 'expectedEndTime',
    ACTUAL_END_TIME: 'actualEndTime',
  };
  const successStage = stages.find((i) => i.type === 'END' && i.rate === '100');
  const afootStageValues = stages.filter((i) => i.type === 'AFOOT').map((i) => i.id);
  // 构建过滤条件
  const conditions: ConditionsItem[] = [
    {
      value: dim,
      operator: OperatorEnum.DYNAMICS,
      name: timeFiledKeyMap[timeField],
      multipleValue: false,
      type: FieldTypeEnum.TIME_RANGE_PICKER,
    },
  ];

  // 添加阶段过滤条件
  if (successStage && (status === 'SUCCESS' || status === successStage.id)) {
    // 成功阶段
    conditions.push({
      value: [successStage.id],
      operator: OperatorEnum.IN,
      name: 'stage',
      multipleValue: true,
      type: FieldTypeEnum.SELECT_MULTIPLE,
    });
  } else if (status === 'AFOOT' && afootStageValues.length > 0) {
    // 进行中阶段
    conditions.push({
      value: afootStageValues,
      operator: OperatorEnum.IN,
      name: 'stage',
      multipleValue: true,
      type: FieldTypeEnum.SELECT_MULTIPLE,
    });
  } else if (status) {
    // 按阶段下钻时，缺少配置不能退化为查询全部商机。
    return null;
  }

  // 添加部门过滤条件
  if (depIds?.length) {
    conditions.push({
      value: depIds,
      operator: OperatorEnum.IN,
      name: 'departmentId',
      multipleValue: false,
      type: FieldTypeEnum.TREE_SELECT,
    });
  }

  return {
    searchMode: 'AND',
    conditions,
  };
};

export const quotationStatus = [
  {
    value: false,
    label: t('common.normal'),
  },
  {
    value: true,
    label: t('common.voided'),
  },
];

export const quotationDataActionMap = {
  edit: {
    label: t('common.edit'),
    key: 'edit',
    permission: ['OPPORTUNITY_QUOTATION:UPDATE'],
  },
  download: {
    label: t('common.download'),
    key: 'download',
    permission: ['OPPORTUNITY_QUOTATION:DOWNLOAD'],
  },
  voided: {
    label: t('common.voided'),
    key: 'voided',
    permission: ['OPPORTUNITY_QUOTATION:VOIDED'],
  },
  delete: {
    label: t('common.delete'),
    key: 'delete',
    permission: ['OPPORTUNITY_QUOTATION:DELETE'],
  },
};
