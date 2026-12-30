import { watch } from 'vue';
import { NImage, NImageGroup } from 'naive-ui';

import { PreviewPictureUrl } from '@lib/shared/api/requrls/system/module';
import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import { SpecialColumnEnum, TableKeyEnum } from '@lib/shared/enums/tableEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import { dataSourceTypes, formatNumberValueToString, transformData } from '@lib/shared/method/formCreate';
import type { ModuleField, TableStatisticQuery, TableStatisticResponse } from '@lib/shared/models/common';
import type { CustomFormDetail } from '@lib/shared/models/customForm';
import type { StageConfigItem } from '@lib/shared/models/opportunity';
import type { FormDesignConfigDetailParams, FormDetailTabPageQuery } from '@lib/shared/models/system/module';

import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
import { maxAggregateSourceValue } from '@/components/pure/crm-table/aggregate';
import type { AggregateFieldConfig, CrmDataTableColumn } from '@/components/pure/crm-table/type';
import useTable from '@/components/pure/crm-table/useTable';
import CrmDataSourceLink from '@/components/business/crm-data-source-link/index.vue';
import { type DataSourceItem, resolveSourceItems } from '@/components/business/crm-data-source-link/values';
import {
  getFormConfigApiMap,
  getFormListApiMap,
  multipleValueTypeList,
} from '@/components/business/crm-form-create/config';
import type { FormCreateField } from '@/components/business/crm-form-create/types';
import { formatFormulaResultValue } from '@/components/business/crm-formula/utils';

import { getFormDetailTabPage, getFormDetailTabStatistic } from '@/api/modules';
import { followPlanStatus } from '@/config/follow';
import { parentDetailKey } from '@/hooks/useDataSourceDetail';
import useFormCreateAdvanceFilter from '@/hooks/useFormCreateAdvanceFilter';
import { useRelatedDataListener } from '@/hooks/useRelatedDataRefresh';
import useUserStore from '@/store/modules/user';

import useFormCreateSystemColumns from './useFormCreateSystemColumns';
import useTableAggregate from './useTableAggregate';
import useTableStore from './useTableStore';

export type FormKey =
  | FormDesignKeyEnum.CUSTOMER
  | FormDesignKeyEnum.CONTACT
  | FormDesignKeyEnum.BUSINESS
  | FormDesignKeyEnum.LEAD
  | FormDesignKeyEnum.PRODUCT
  | FormDesignKeyEnum.CUSTOMER_OPEN_SEA
  | FormDesignKeyEnum.LEAD_POOL
  | FormDesignKeyEnum.CUSTOMER_CONTACT
  | FormDesignKeyEnum.BUSINESS_CONTACT
  | FormDesignKeyEnum.CUSTOMER_OPPORTUNITY
  | FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER
  | FormDesignKeyEnum.FOLLOW_RECORD
  | FormDesignKeyEnum.FOLLOW_PLAN
  | FormDesignKeyEnum.SEARCH_ADVANCED_LEAD
  | FormDesignKeyEnum.SEARCH_ADVANCED_CUSTOMER
  | FormDesignKeyEnum.SEARCH_ADVANCED_CONTACT
  | FormDesignKeyEnum.SEARCH_ADVANCED_PUBLIC
  | FormDesignKeyEnum.SEARCH_ADVANCED_LEAD_POOL
  | FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY
  | FormDesignKeyEnum.OPPORTUNITY_QUOTATION
  | FormDesignKeyEnum.CONTRACT
  | FormDesignKeyEnum.CONTRACT_PAYMENT
  | FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT
  | FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD
  | FormDesignKeyEnum.PRICE
  | FormDesignKeyEnum.INVOICE
  | FormDesignKeyEnum.CONTRACT_INVOICE
  | FormDesignKeyEnum.ORDER
  | FormDesignKeyEnum.CONTRACT_ORDER
  | FormDesignKeyEnum.CUSTOMER_ORDER
  | FormDesignKeyEnum.CUSTOM_FORM;

export interface FormCreateTableProps {
  formKey: FormKey;
  listApi?: (data: any) => Promise<any>;
  containerClass: string; // 容器元素类名
  disabledSelection?: (row: any) => boolean;
  operationColumn?: CrmDataTableColumn;
  specialRender?: Record<string, (row: any) => void>;
  showPagination?: boolean;
  keepLatestQuery?: boolean;
  excludeFieldIds?: string[]; // 规避某些字段的文字替换
  permission?: string[]; // 表格勾选的权限
  readonly?: boolean;
  radio?: boolean; // 是否单选
  hiddenTotal?: Ref<boolean>;
  opportunityStage?: StageConfigItem[]; // 商机阶段筛选项
  orderStage?: StageConfigItem[];
  contractStage?: StageConfigItem[];
  hiddenAllScreen?: boolean;
  hiddenRefresh?: boolean;
  enableApproval?: Ref<boolean>;
  showApprovalStatus?: Ref<boolean>;
  customFormId?: Ref<string | undefined>; // 自定义表单id
  tableKey?: TableKeyEnum | string; // 覆盖默认列缓存 key，用于隔离嵌入式表格的列配置
  hideOperationColumn?: boolean; // 不生成操作列，不影响 readonly 在既有列表中的行为
  disableCustomerLink?: boolean; // 客户详情的合同页签只展示内置客户名称
  detailTabResourceId?: string; // 详情关联标签所在详情记录的 ID，传入后改用专用分页接口。
  detailTabPageFormId?: string; // 当前详情表单 ID，用于确定详情标签分页接口路径。
  detailTabQuery?: FormDetailTabPageQuery; // 详情关联标签的关联表单、关联字段查询条件。
}

export default async function useFormCreateTable(props: FormCreateTableProps) {
  const parentKey = inject(parentDetailKey, undefined);
  const { t } = useI18n();
  const userStore = useUserStore();
  const { getFilterListConfig, customFieldsFilterConfig } = useFormCreateAdvanceFilter();
  // 首次 await 前绑定组件作用域，切换页面后不再响应关联更新。
  const relatedDataDirty = ref(false);
  useRelatedDataListener((formId) => {
    const currentFormId = props.formKey === FormDesignKeyEnum.CUSTOM_FORM ? props.customFormId?.value : props.formKey;
    if (formId === currentFormId) relatedDataDirty.value = true;
  });

  const { internalColumnMap, staticColumns, reasonOptions, noSorterType } = await useFormCreateSystemColumns(props);
  const loading = ref(false);
  const showPagination = props.showPagination ?? true;
  const columns = ref<CrmDataTableColumn[]>([]);
  const fieldList = ref<FormCreateField[]>([]);
  const tableKeyMap = {
    [FormDesignKeyEnum.CUSTOMER]: TableKeyEnum.CUSTOMER,
    [FormDesignKeyEnum.CONTACT]: TableKeyEnum.CUSTOMER_CONTRACT,
    [FormDesignKeyEnum.CUSTOMER_CONTACT]: TableKeyEnum.CUSTOMER_CONTRACT,
    [FormDesignKeyEnum.BUSINESS_CONTACT]: TableKeyEnum.BUSINESS_CONTRACT,
    [FormDesignKeyEnum.BUSINESS]: TableKeyEnum.BUSINESS,
    [FormDesignKeyEnum.LEAD]: TableKeyEnum.LEAD,
    [FormDesignKeyEnum.LEAD_POOL]: TableKeyEnum.LEAD_POOL,
    [FormDesignKeyEnum.PRODUCT]: TableKeyEnum.PRODUCT,
    [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: TableKeyEnum.CUSTOMER_OPEN_SEA,
    [FormDesignKeyEnum.CUSTOMER_OPPORTUNITY]: TableKeyEnum.BUSINESS,
    [FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER]: undefined,
    [FormDesignKeyEnum.FOLLOW_PLAN]: TableKeyEnum.FOLLOW_PLAN,
    [FormDesignKeyEnum.FOLLOW_RECORD]: TableKeyEnum.FOLLOW_RECORD,
    [FormDesignKeyEnum.SEARCH_ADVANCED_LEAD]: TableKeyEnum.SEARCH_ADVANCED_LEAD,
    [FormDesignKeyEnum.SEARCH_ADVANCED_CUSTOMER]: TableKeyEnum.SEARCH_ADVANCED_CUSTOMER,
    [FormDesignKeyEnum.SEARCH_ADVANCED_CONTACT]: TableKeyEnum.SEARCH_ADVANCED_CONTACT,
    [FormDesignKeyEnum.SEARCH_ADVANCED_PUBLIC]: TableKeyEnum.SEARCH_ADVANCED_PUBLIC,
    [FormDesignKeyEnum.SEARCH_ADVANCED_LEAD_POOL]: TableKeyEnum.SEARCH_ADVANCED_LEAD_POOL,
    [FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY]: TableKeyEnum.SEARCH_ADVANCED_OPPORTUNITY,
    [FormDesignKeyEnum.OPPORTUNITY_QUOTATION]: TableKeyEnum.OPPORTUNITY_QUOTATION,
    [FormDesignKeyEnum.CONTRACT]: TableKeyEnum.CONTRACT,
    [FormDesignKeyEnum.CONTRACT_PAYMENT]: TableKeyEnum.CONTRACT_PAYMENT,
    [FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT]: TableKeyEnum.CONTRACT_PAYMENT,
    [FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD]: TableKeyEnum.CONTRACT_PAYMENT_RECORD,
    [FormDesignKeyEnum.PRICE]: TableKeyEnum.PRICE,
    [FormDesignKeyEnum.INVOICE]: TableKeyEnum.INVOICE,
    [FormDesignKeyEnum.CONTRACT_INVOICE]: TableKeyEnum.CONTRACT_INVOICE,
    [FormDesignKeyEnum.ORDER]: TableKeyEnum.ORDER,
    [FormDesignKeyEnum.CONTRACT_ORDER]: TableKeyEnum.CONTRACT_ORDER,
    [FormDesignKeyEnum.CUSTOMER_ORDER]: TableKeyEnum.ORDER,
    [FormDesignKeyEnum.CUSTOM_FORM]: TableKeyEnum.CUSTOM_FORM,
  };
  const noPaginationKey = [FormDesignKeyEnum.CUSTOMER_CONTACT];
  let defaultAggregateFields: AggregateFieldConfig[] = [];
  if (
    [
      FormDesignKeyEnum.BUSINESS,
      FormDesignKeyEnum.CUSTOMER_OPPORTUNITY,
      FormDesignKeyEnum.CONTRACT,
      FormDesignKeyEnum.ORDER,
      FormDesignKeyEnum.CUSTOMER_ORDER,
      FormDesignKeyEnum.CONTRACT_ORDER,
    ].includes(props.formKey as FormDesignKeyEnum)
  ) {
    defaultAggregateFields.push({ fieldId: 'amount', methods: ['SUM', 'AVG'] });
  } else if (props.formKey === FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD) {
    defaultAggregateFields.push({ fieldId: 'recordAmount', methods: ['SUM', 'AVG'] });
  }
  // 合同详情未单独设置汇总时沿用主列表配置，列设置仍按关联标签隔离。
  if (
    props.detailTabPageFormId === FormDesignKeyEnum.CONTRACT &&
    (props.formKey === FormDesignKeyEnum.CONTRACT_PAYMENT ||
      props.formKey === FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD ||
      props.formKey === FormDesignKeyEnum.INVOICE)
  ) {
    defaultAggregateFields = await useTableStore().getAggregateFields(
      tableKeyMap[props.formKey],
      defaultAggregateFields
    );
  }
  // 存储地址类型字段集合
  const addressFieldIds = ref<string[]>([]);
  // 存储行业类型字段集合
  const industryFieldIds = ref<string[]>([]);
  // 业务字段集合
  const businessFieldIds = ref<string[]>([]);
  // 保留原始关联 ID，独立于列展示值和导出字段。
  const sourceItemsKey = Symbol('sourceItems');
  // 排除线索转客户的选择列表和高级搜索相关列表
  const enableSourceLinks =
    props.formKey !== FormDesignKeyEnum.LEAD_TRANSITION_CUSTOMER && !props.formKey.startsWith('searchAdvanced');
  const sourceFields = computed(() =>
    fieldList.value.filter((field) => field.readable && dataSourceTypes.includes(field.type))
  );
  const aggregateSourceFields = computed(() =>
    fieldList.value.filter(
      (field) =>
        field.readable &&
        [FieldTypeEnum.INPUT_NUMBER, FieldTypeEnum.STATISTIC, FieldTypeEnum.FORMULA].includes(field.type)
    )
  );
  const aggregateFieldIds = computed(() => new Set(aggregateSourceFields.value.map((field) => field.id)));

  // 列表只提供所属详情的标识，返回时不主动刷新列表。
  const listOrigin = {
    get key() {
      return parentKey?.();
    },
  };

  function renderSource(row: any, key: string, multiple = false) {
    const items = row[sourceItemsKey]?.[key] as DataSourceItem[] | undefined;
    if (!items) return '-';
    return h(CrmDataSourceLink, {
      items,
      multiple,
      disabled: props.disableCustomerLink && key === 'customerId',
      origin: listOrigin,
    });
  }

  const remoteFilterBusinessKey = ['products'];

  function getFollowColumn(fields: FormCreateField[]): CrmDataTableColumn[] {
    if (props.formKey === FormDesignKeyEnum.FOLLOW_PLAN || props.formKey === FormDesignKeyEnum.FOLLOW_RECORD) {
      const customerField = fields.find((item) => !item.resourceFieldId && item.businessKey === 'customerId');
      const leadField = fields.find((item) => !item.resourceFieldId && item.businessKey === 'clueId');

      const baseColumns: CrmDataTableColumn[] = [
        {
          title: `${customerField?.name}/${leadField?.name}`,
          width: 200,
          key: 'name',
          render: (row: any) => {
            const field = row.resourceType === 'CLUE' ? leadField : customerField;
            if (!field?.readable || !field.businessKey) return '-';
            return renderSource(row, field.businessKey);
          },
          fixed: 'left',
          sortOrder: false,
          sorter: true,
          fieldId: (customerField ?? leadField)?.id,
          filedType: (customerField ?? leadField)?.type,
          columnSelectorDisabled: true,
        },
      ];

      // FOLLOW_PLAN 才有状态列
      if (props.formKey === FormDesignKeyEnum.FOLLOW_PLAN) {
        baseColumns.push({
          title: t('common.status'),
          width: 120,
          key: 'status',
          filter: true,
          filterOptions: followPlanStatus.value,
          render: props.specialRender?.status,
        });
      }

      return baseColumns;
    }

    return [];
  }

  async function initFormConfig(_readOnly?: boolean, operationColumn?: CrmDataTableColumn) {
    try {
      const sorter = noPaginationKey.includes(props.formKey) ? 'default' : true;
      loading.value = true;
      let res: FormDesignConfigDetailParams | CustomFormDetail = {} as any;
      if (props.formKey === FormDesignKeyEnum.CUSTOM_FORM) {
        res = await getFormConfigApiMap[props.formKey](props.customFormId?.value);
      } else {
        res = await getFormConfigApiMap[props.formKey]();
      }
      fieldList.value = res.fields;

      const isFollowModule = [FormDesignKeyEnum.FOLLOW_PLAN, FormDesignKeyEnum.FOLLOW_RECORD].includes(props.formKey);
      columns.value = res.fields
        .filter(
          (e) =>
            e.type !== FieldTypeEnum.DIVIDER &&
            e.type !== FieldTypeEnum.TEXTAREA &&
            e.type !== FieldTypeEnum.RICH_TEXT &&
            e.type !== FieldTypeEnum.ATTACHMENT &&
            e.type !== FieldTypeEnum.SUB_PRICE &&
            e.type !== FieldTypeEnum.SUB_PRODUCT &&
            !(
              e.businessKey === 'owner' &&
              [FormDesignKeyEnum.LEAD_POOL, FormDesignKeyEnum.CUSTOMER_OPEN_SEA].includes(props.formKey)
            ) &&
            e.readable &&
            !(isFollowModule && !e.resourceFieldId && ['clueId', 'customerId'].includes(e.businessKey as string))
        )
        .map((field) => {
          let key = field.businessKey || field.id;
          if (field.resourceFieldId) {
            // 数据源引用字段用 id作为 key
            key = field.id;
          }
          if (field.type === FieldTypeEnum.PICTURE) {
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              filedType: FieldTypeEnum.PICTURE,
              resourceFieldId: field.resourceFieldId,
              render: (row: any) =>
                h(
                  'div',
                  {
                    class: 'flex items-center',
                  },
                  [
                    h(
                      NImageGroup,
                      {},
                      {
                        default: () =>
                          row[key]?.length
                            ? (row[key] || []).map((_key: string) =>
                                h(NImage, {
                                  class: 'h-[40px] w-[40px] mr-[4px]',
                                  src: `${PreviewPictureUrl}/${_key}?userId=${userStore.userInfo.id}`,
                                })
                              )
                            : '-',
                      }
                    ),
                  ]
                ),
            };
          }
          if (field.type === FieldTypeEnum.LOCATION) {
            addressFieldIds.value.push(field.businessKey || field.id);
          } else if (field.type === FieldTypeEnum.INDUSTRY) {
            industryFieldIds.value.push(field.businessKey || field.id);
          }
          if (field.businessKey && !props.excludeFieldIds?.includes(field.businessKey)) {
            businessFieldIds.value.push(field.businessKey);
          }
          if (
            [FieldTypeEnum.RADIO, FieldTypeEnum.CHECKBOX, FieldTypeEnum.SELECT, FieldTypeEnum.SELECT_MULTIPLE].includes(
              field.type
            )
          ) {
            // 带筛选的列
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              ellipsis: ![FieldTypeEnum.CHECKBOX, FieldTypeEnum.SELECT_MULTIPLE].includes(field.type)
                ? {
                    tooltip: true,
                  }
                : undefined,
              isTag: field.type === FieldTypeEnum.CHECKBOX || field.type === FieldTypeEnum.SELECT_MULTIPLE,
              filterOptions: field.options || field.initialOptions?.map((e: any) => ({ label: e.name, value: e.id })),
              filter: !field.resourceFieldId,
              sortOrder: false,
              sorter: !noSorterType.includes(field.type) && !field.resourceFieldId,
              filterMultipleValue: multipleValueTypeList.includes(field.type),
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          if (
            field.businessKey === 'name' &&
            ![FormDesignKeyEnum.CUSTOMER_CONTACT, FormDesignKeyEnum.BUSINESS_CONTACT].includes(props.formKey) &&
            !field.resourceFieldId
          ) {
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              fixed: 'left',
              columnSelectorDisabled: true,
              filedType: field.type,
              render: props.specialRender?.[field.businessKey],
              resourceFieldId: field.resourceFieldId,
            };
          }
          if (
            !field.resourceFieldId &&
            (field.businessKey === 'businessTitleId' ||
              field.businessKey === 'customerId' ||
              ([
                FormDesignKeyEnum.INVOICE,
                FormDesignKeyEnum.CONTRACT_INVOICE,
                FormDesignKeyEnum.ORDER,
                FormDesignKeyEnum.CUSTOMER_ORDER,
                FormDesignKeyEnum.CONTRACT_ORDER,
              ].includes(props.formKey) &&
                field.businessKey === 'contractId') ||
              field.businessKey === 'paymentPlanId')
          ) {
            // 商机和联系人高级搜索只展示客户名称，普通列表由数据源链接统一渲染。
            const showCustomerName =
              field.businessKey === 'customerId' &&
              [FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY, FormDesignKeyEnum.SEARCH_ADVANCED_CONTACT].includes(
                props.formKey
              );
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              filedType: field.type,
              render: showCustomerName ? (row: any) => h(CrmNameTooltip, { text: row.customerName }) : undefined,
              resourceFieldId: field.resourceFieldId,
            };
          }

          if (
            (isFollowModule || props.formKey === FormDesignKeyEnum.OPPORTUNITY_QUOTATION) &&
            field.businessKey === 'opportunityId'
          ) {
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              filedType: field.type,
              ellipsis: {
                tooltip: true,
              },
              resourceFieldId: field.resourceFieldId,
            };
          }

          if (field.businessKey === 'owner' && !field.resourceFieldId) {
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              sortOrder: false,
              sorter,
              ellipsis: {
                tooltip: true,
              },
              filedType: field.type,
              render: (row: any) => row.ownerName || '-',
              resourceFieldId: field.resourceFieldId,
            };
          }

          if (field.businessKey === 'contactId') {
            return {
              title: field.name,
              width: 200,
              key,
              fieldId: field.id,
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              ellipsis: {
                tooltip: true,
              },
              filedType: field.type,
              render: (row: any) => row.contactName || '-',
              resourceFieldId: field.resourceFieldId,
            };
          }

          if (
            field.businessKey &&
            remoteFilterBusinessKey.includes(field.businessKey) &&
            props.formKey === FormDesignKeyEnum.BUSINESS
          ) {
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              isTag: true,
              filter: !field.resourceFieldId,
              filterOptions: [],
              remoteFilterApiKey: field.businessKey,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }

          if (
            [
              FieldTypeEnum.DATA_SOURCE_MULTIPLE,
              FieldTypeEnum.MEMBER_MULTIPLE,
              FieldTypeEnum.DEPARTMENT_MULTIPLE,
            ].includes(field.type) ||
            field.type === FieldTypeEnum.INPUT_MULTIPLE
          ) {
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              isTag: true,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          if (field.type === FieldTypeEnum.DATE_TIME) {
            return {
              title: field.name,
              width: 180,
              key,
              fieldId: field.id,
              ellipsis: {
                tooltip: true,
              },
              render: (row: any) => row[key] ?? '-',
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          if (field.type === FieldTypeEnum.INPUT_NUMBER) {
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              ellipsis: {
                tooltip: true,
              },
              render: (row: any) => row[key],
              sortOrder: false,
              sorter: sorter && !field.resourceFieldId,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          if (field.type === FieldTypeEnum.FORMULA) {
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              render: (row: any) => formatFormulaResultValue(row[key], field, '-'),
              sortOrder: false,
              ellipsis: {
                tooltip: true,
              },
              sorter: sorter && !field.resourceFieldId,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          if ([FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(field.type)) {
            return {
              title: field.name,
              width: 150,
              key,
              fieldId: field.id,
              ellipsis: {
                tooltip: true,
              },
              sortOrder: false,
              sorter: !noSorterType.includes(field.type) && !field.resourceFieldId,
              filedType: field.type,
              resourceFieldId: field.resourceFieldId,
            };
          }
          return {
            title: field.name,
            width: 150,
            key,
            fieldId: field.id,
            ellipsis: {
              tooltip: true,
            },
            sortOrder: false,
            sorter: !noSorterType.includes(field.type) && !field.resourceFieldId ? sorter : false,
            filedType: field.type,
            resourceFieldId: field.resourceFieldId,
            render: (row: any) => (row[key] === null && field.type === FieldTypeEnum.STATISTIC ? '-' : row[key]),
          };
        });

      // 只接管数据源的展示，沿用各业务列已有的排序、远程筛选、固定列和宽度配置。
      if (enableSourceLinks) {
        columns.value.forEach((column) => {
          const { key, filedType } = column;
          if (typeof key !== 'string' || !filedType || !dataSourceTypes.includes(filedType)) return;
          // CrmTable 的默认标签渲染会覆盖列的 render，多选标签和省略提示统一交给链接组件处理。
          column.isTag = false;
          if ('ellipsis' in column) column.ellipsis = false;
          column.render = (row) => renderSource(row, key, filedType === FieldTypeEnum.DATA_SOURCE_MULTIPLE);
        });
      }

      // 处理跟进记录和跟进计划的 content
      const contentFieldName = isFollowModule
        ? res.fields.find((field) => field.businessKey === 'content')?.name
        : undefined;
      const systemColumns = (internalColumnMap[props.formKey] || []).map((column) =>
        column.key === 'content' && contentFieldName ? { ...column, title: contentFieldName } : column
      );

      columns.value = [...getFollowColumn(res.fields), ...columns.value, ...systemColumns, ...staticColumns];
      const isFollowList = [FormDesignKeyEnum.FOLLOW_PLAN, FormDesignKeyEnum.FOLLOW_RECORD].includes(props.formKey);
      if (!_readOnly && !props.readonly && (!isFollowList || !!props.permission?.length)) {
        columns.value.unshift({
          type: 'selection',
          fixed: 'left',
          width: 46,
          multiple: !props.radio,
          disabled(row) {
            return !!props.disabledSelection?.(row);
          },
          ...(props.formKey === FormDesignKeyEnum.LEAD
            ? {
                selectTooltip: {
                  showTooltip(row) {
                    return props.disabledSelection ? props.disabledSelection(row) : false;
                  },
                  tooltipText: t('lead.disabledTooltipText'),
                },
              }
            : {}),
        });
      }
      columns.value.unshift({
        fixed: 'left',
        title: t('crmTable.order'),
        width: 50,
        key: SpecialColumnEnum.ORDER,
        resizable: false,
        columnSelectorDisabled: true,
        render: (row: any, rowIndex: number) => rowIndex + 1,
      });
      const actionColumn = operationColumn || props.operationColumn;
      if (!_readOnly && !props.readonly && !props.hideOperationColumn && actionColumn) {
        columns.value.push(actionColumn);
      }
      customFieldsFilterConfig.value = getFilterListConfig(res);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  await initFormConfig();

  const { detailTabResourceId, detailTabPageFormId } = props;
  const listApi = (() => {
    if (!detailTabResourceId) {
      return props.listApi || getFormListApiMap[props.formKey];
    }

    if (!detailTabPageFormId) {
      throw new Error('detail tab requires detailTabPageFormId');
    }

    return (data: any) => getFormDetailTabPage(detailTabPageFormId, detailTabResourceId, data);
  })();

  function transformTableRow(
    item: Record<string, any>,
    originalData?: Parameters<typeof transformData>[0]['originalData']
  ) {
    const moduleFields: ModuleField[] = item.moduleFields ?? [];
    const moduleValues = new Map<string, ModuleField['fieldValue']>();
    moduleFields.forEach(({ fieldId, fieldValue }) => {
      // 仅汇总字段取最大有效值，数据源字段保留原始关联 ID。
      const value = aggregateFieldIds.value.has(fieldId)
        ? maxAggregateSourceValue(moduleValues.get(fieldId), fieldValue)
        : fieldValue;
      moduleValues.set(fieldId, value);
    });
    const sourceItems: Record<string, DataSourceItem[]> = {};
    if (enableSourceLinks) {
      sourceFields.value.forEach((field) => {
        // 引用字段可能沿用原字段的 businessKey，必须按自身 ID 取值，避免跳到当前行的同名业务字段。
        const businessKey = !field.resourceFieldId && field.businessKey;
        const key = businessKey || field.id;
        const value = businessKey ? item[key] : moduleValues.get(key);
        sourceItems[key] = resolveSourceItems(field, value, originalData?.optionMap?.[key], item);
      });
    }
    // 保留格式化前的数值，避免按已选行汇总时使用展示精度。
    const aggregateSourceValues = Object.fromEntries(
      aggregateSourceFields.value.map((field) => {
        const key = field.resourceFieldId ? field.id : field.businessKey || field.id;
        const value = field.businessKey && !field.resourceFieldId ? item[key] : moduleValues.get(key) ?? item[key];
        return [key, value];
      })
    );
    return {
      ...transformData({
        item,
        originalData,
        fields: fieldList.value,
        excludeFieldIds: props.excludeFieldIds,
      }),
      aggregateSourceValues,
      [sourceItemsKey]: sourceItems,
    };
  }

  const useTableRes = useTable(
    listApi,
    {
      tableKey:
        props.tableKey ||
        (props.formKey === FormDesignKeyEnum.CUSTOM_FORM ? props.customFormId?.value : tableKeyMap[props.formKey]),
      showSetting: !!props.tableKey || !!tableKeyMap[props.formKey],
      showPagination,
      columns: columns.value,
      permission: props.permission,
      // virtualScrollX: props.formKey !== FormDesignKeyEnum.PRODUCT, // TODO:横向滚动有问题
      containerClass: props.containerClass,
      hiddenTotal: props.hiddenTotal,
      hiddenAllScreen: props.hiddenAllScreen,
      hiddenRefresh: props.hiddenRefresh,
      aggregateFields: fieldList.value,
      defaultAggregateFields,
      hiddenColumnKeys: props.showApprovalStatus?.value ? [] : ['approvalStatus'],
      contextQueryParams: props.detailTabQuery,
      keepLatestQuery: props.keepLatestQuery,
    },
    transformTableRow
  );

  function useListAggregate(
    fetchListStatistic: (query: TableStatisticQuery) => Promise<TableStatisticResponse>,
    canAggregate?: Ref<boolean>,
    amountFieldId = ''
  ) {
    const { tableQueryParams, listConditions } = useTableRes;
    const aggregate = useTableAggregate(amountFieldId, async (aggregateFields) => {
      if (canAggregate?.value === false || !tableQueryParams.value.current) return undefined;
      const query = { ...listConditions.value, aggregateFields };
      if (!detailTabResourceId) return fetchListStatistic(query);
      if (!detailTabPageFormId || !props.detailTabQuery) return undefined;
      return getFormDetailTabStatistic(detailTabPageFormId, detailTabResourceId, { ...query, ...props.detailTabQuery });
    });
    watch(tableQueryParams, ({ current }) => {
      if (current === 1) aggregate.getStatistic();
    });
    return aggregate;
  }

  // 让汇总设置能用最新的字段名和类型来判断哪些字段可选
  watch(fieldList, (fields) => {
    useTableRes.propsRes.value.aggregateFields = fields;
  });

  watch([relatedDataDirty, () => useTableRes.propsRes.value.loading], ([dirty, tableLoading]) => {
    if (dirty && !tableLoading) {
      relatedDataDirty.value = false;
      useTableRes.loadList();
    }
  });

  watch(
    () => props.showApprovalStatus?.value,
    (value, oldValue) => {
      if (value === oldValue) {
        return;
      }
      useTableRes.propsRes.value.hiddenColumnKeys = value ? [] : ['approvalStatus'];
    }
  );

  return {
    loading,
    useTableRes,
    useListAggregate,
    customFieldsFilterConfig,
    reasonOptions,
    fieldList,
    initFormConfig,
    transformTableRow,
    columns,
  };
}
