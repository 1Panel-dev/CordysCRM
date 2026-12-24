import { UnwrapRef } from 'vue';
import { cloneDeep } from 'lodash-es';
import dayjs from 'dayjs';

import type { TableKeyEnum } from '@lib/shared/enums/tableEnum';
import type { CommonList, FilterConditionItem, SortParams, TableQueryParams } from '@lib/shared/models/common';

import { FilterResult } from '@/components/pure/crm-advance-filter/type';

import useTableStore from '@/hooks/useTableStore';
import useAppStore from '@/store/modules/app';
import useViewStore from '@/store/modules/view';

import type { CrmTableDataItem, CrmTableProps, PaginationType } from './type';
import type { PaginationProps } from 'naive-ui';

type UseTableProps<T> = Partial<CrmTableProps<T>> & {
  // 每次分页请求都必须携带的上下文参数，不受搜索、筛选等交互参数覆盖。
  contextQueryParams?: TableQueryParams;
  // 查询条件变化时允许新请求取代旧请求，滚动追加和单行刷新仍串行处理。
  keepLatestQuery?: boolean;
};

const tableStore = useTableStore();
const appStore = useAppStore();
const viewStore = useViewStore();

export default function useTable<T>(
  loadListFunc?: (v?: TableQueryParams | any) => Promise<CommonList<CrmTableDataItem<T>> | CrmTableDataItem<T>>,
  props?: UseTableProps<T>,
  // 数据处理的回调函数
  dataTransform?: (
    item: CrmTableDataItem<T>,
    originalData?: CommonList<CrmTableDataItem<T>>
  ) => CrmTableDataItem<T> | any
) {
  const { contextQueryParams, keepLatestQuery, ...tableProps } = props || {};
  const defaultProps: CrmTableProps<T> = {
    bordered: false,
    loading: false, // 加载效果
    data: [], // 表格数据
    columns: [],
    tableRowKey: 'id', // 表格行的key
    showPagination: true, // 是否显示分页
    containerClass: '',
    ...tableProps,
    crmPagination: {
      page: 1,
      itemCount: 0,
      pageSize: appStore.pageSize,
      showSizePicker: appStore.showSizePicker,
      showQuickJumper: appStore.showQuickJumper,
      ...props?.crmPagination,
    },
  };

  const propsRes = ref<CrmTableProps<T>>(cloneDeep(defaultProps));

  const filterItem = ref<FilterConditionItem[]>([]); // 筛选

  const keyword = ref('');

  const code = ref(0); // 状态码

  // 高级筛选
  const advanceFilter = reactive<FilterResult>({ searchMode: 'AND', conditions: [] });

  // 如果表格设置了tableKey，设置缓存的分页大小
  if (propsRes.value.showPagination && propsRes.value.tableKey) {
    tableStore.getPageSize(propsRes.value.tableKey).then((res) => {
      if (propsRes.value.crmPagination && res) {
        propsRes.value.crmPagination.pageSize = res;
      }
    });
  }

  // 加载效果
  function setLoading(status: boolean) {
    propsRes.value.loading = status;
  }

  // 设置请求参数
  const loadListParams = ref<TableQueryParams>({});
  const sortItem = ref<SortParams>(); // 排序
  let latestRequest = 0;
  function setLoadListParams(params?: TableQueryParams) {
    if (keepLatestQuery && loadListParams.value.viewId !== params?.viewId) {
      // 等待新视图恢复排序期间，旧请求也不能再更新表格。
      latestRequest += 1;
      setLoading(false);
      propsRes.value.data = [];
      if (propsRes.value.crmPagination) propsRes.value.crmPagination.itemCount = 0;
      sortItem.value = undefined;
    }
    loadListParams.value = params || {};
    if (propsRes.value.crmPagination) {
      propsRes.value.crmPagination.page = 1;
    }
  }

  // 获取分页参数
  async function getPaginationParams() {
    const { page, pageSize } = propsRes.value.crmPagination as PaginationProps;
    if (propsRes.value.tableKey) {
      const cachedPageSize = await tableStore.getPageSize(propsRes.value.tableKey);
      return { current: page, pageSize: cachedPageSize || pageSize };
    }
    return { current: page, pageSize };
  }

  // 重置表头筛选
  function resetFilterParams() {
    filterItem.value = [];
  }

  // 设置 advanceFilter
  function setAdvanceFilter(v: FilterResult) {
    advanceFilter.searchMode = v.searchMode;
    advanceFilter.conditions = v.conditions;

    // 基础筛选都清空
    loadListParams.value.filter = {};
    loadListParams.value.keyword = '';
    keyword.value = '';
    resetFilterParams();
    if (propsRes.value.crmPagination) {
      propsRes.value.crmPagination.page = 1;
    }
  }

  /**
   * 分页设置
   * @param page 当前页
   * @param total 总页数
   */
  function setPagination(page: number, total?: number) {
    if (propsRes.value.crmPagination) {
      propsRes.value.crmPagination.page = page;
      if (total !== undefined) {
        propsRes.value.crmPagination.itemCount = total;
      }
    }
  }

  const listConditions = computed(() => ({
    combineSearch: advanceFilter,
    ...loadListParams.value,
    filters: filterItem.value,
    ...contextQueryParams,
  }));
  const tableQueryParams = ref<TableQueryParams>({}); // 表格请求参数集合

  const paginationType = ref<PaginationType>(); // 分页类型

  function resetSortAndFilter() {
    sortItem.value = undefined;
    filterItem.value = [];
    setPagination(1);
  }

  function processRecordItem(
    item: CrmTableDataItem<T>,
    originalData?: CommonList<CrmTableDataItem<T>>
  ): CrmTableDataItem<T> {
    if (item.updateTime) {
      item.updateTime = dayjs(item.updateTime).format('YYYY-MM-DD HH:mm:ss');
    }
    if (item.createTime) {
      item.createTime = dayjs(item.createTime).format('YYYY-MM-DD HH:mm:ss');
    }
    if (dataTransform) {
      item = dataTransform(item, originalData);
    }
    return item;
  }

  async function loadList(
    isPageChange = false,
    refreshId: string | number | undefined = undefined,
    _tableKey?: TableKeyEnum | string
  ) {
    if (!loadListFunc) return;
    const append = isPageChange && paginationType.value === 'scrollPagination';
    if (propsRes.value.loading && (!keepLatestQuery || append || refreshId !== undefined)) return;
    const request = ++latestRequest;
    setLoading(true);
    try {
      const type = await tableStore.getTablePaginationType(_tableKey || (propsRes.value.tableKey as TableKeyEnum));
      const pagination = propsRes.value.showPagination ? await getPaginationParams() : {};
      if (request !== latestRequest) return;
      paginationType.value = type;
      tableQueryParams.value = {
        ...pagination,
        sort: sortItem.value,
        ...listConditions.value,
      };
      let refreshPage = 0;
      if (refreshId !== undefined) {
        refreshPage = Math.max(
          Math.ceil((propsRes.value.data.findIndex((item) => item.id === refreshId) + 1) / appStore.pageSize),
          1
        );
      }
      const res = await loadListFunc({
        ...tableQueryParams.value,
        current: refreshId ? refreshPage : tableQueryParams.value.current,
      });
      if (request !== latestRequest) return;
      if (props?.isReturnNativeResponse) {
        code.value = res.data.code;
      }
      const data = props?.isReturnNativeResponse ? res.data.data : res;

      if (!propsRes.value.showPagination && (Array.isArray(data.list) || Array.isArray(data))) {
        propsRes.value.data = (data.list || data).map((item: CrmTableDataItem<T>) =>
          processRecordItem(item, data)
        ) as unknown as UnwrapRef<CrmTableDataItem<T>[]>;
        setPagination(1, (data.list || data).length);
      } else {
        const tmpArr = data as CommonList<CrmTableDataItem<T>>;
        if (isPageChange && paginationType.value === 'scrollPagination') {
          tmpArr.list?.forEach((item: CrmTableDataItem<T>) => {
            if (
              !propsRes.value.data.some((e) => e[propsRes.value.tableRowKey!] === item[propsRes.value.tableRowKey!])
            ) {
              propsRes.value.data.push(processRecordItem(item, tmpArr));
            }
          }) as unknown as UnwrapRef<CrmTableDataItem<T>[]>;
          setPagination(tmpArr.current, tmpArr.total);
        } else if (refreshId) {
          const oldData = propsRes.value.data.find((item) => item.id === refreshId);
          const newData = tmpArr.list?.find((item: CrmTableDataItem<T>) => item.id === refreshId);
          if (oldData && newData) {
            Object.assign(oldData, processRecordItem(newData, tmpArr) as unknown as UnwrapRef<CrmTableDataItem<T>>);
          } else if (oldData && !newData) {
            // 如果新数据不存在，则从列表中移除旧数据
            propsRes.value.data = propsRes.value.data.filter((item) => item.id !== refreshId) as unknown as UnwrapRef<
              CrmTableDataItem<T>[]
            >;
            setPagination(tmpArr.current, tmpArr.total);
          }
        } else {
          propsRes.value.data = tmpArr.list?.map((item: CrmTableDataItem<T>) =>
            processRecordItem(item, tmpArr)
          ) as unknown as UnwrapRef<CrmTableDataItem<T>[]>;
          setPagination(tmpArr.current, tmpArr.total);
        }
      }
      if (paginationType.value === 'scrollPagination') {
        // 解决分页数据不足一页时不能触发滚动的问题
        nextTick(() => {
          if (
            request !== latestRequest ||
            (data.list || data).length === 0 ||
            (propsRes.value.crmPagination?.itemCount &&
              propsRes.value.crmPagination?.page &&
              propsRes.value.crmPagination?.pageSize &&
              propsRes.value.crmPagination.itemCount <=
                propsRes.value.crmPagination.page * propsRes.value.crmPagination.pageSize)
          ) {
            return;
          }
          if (propsRes.value.containerClass) {
            const tableScrollElement = document.querySelector(propsRes.value.containerClass)?.querySelector('.v-vl');
            const listElement = document.querySelector(propsRes.value.containerClass)?.querySelector('.v-vl-items');
            if (
              tableScrollElement &&
              listElement &&
              tableScrollElement.clientHeight >= listElement.clientHeight &&
              propsRes.value.crmPagination?.page
            ) {
              setPagination(propsRes.value.crmPagination.page + 1);
              loadList(true);
            }
          }
        });
      }
    } catch (error: any) {
      if (request !== latestRequest) return;
      propsRes.value.data = [];
      if (keepLatestQuery) setPagination(1, 0);
      // eslint-disable-next-line no-console
      console.error(error);
      if (props?.isReturnNativeResponse) {
        code.value = error.code;
      }
      throw error;
    } finally {
      if (request === latestRequest) setLoading(false);
    }
  }

  // 事件触发组
  const propsEvent = ref({
    // 分页触发
    pageChange: async (page: number) => {
      if (keepLatestQuery && propsRes.value.loading && paginationType.value === 'scrollPagination') return;
      setPagination(page);
      await loadList(true);
    },
    // 修改每页显示条数触发
    pageSizeChange: async (pageSize: number) => {
      if (propsRes.value.crmPagination && typeof propsRes.value.crmPagination === 'object') {
        propsRes.value.crmPagination.pageSize = pageSize;
        // 如果表格设置了tableKey，缓存分页大小
        if (propsRes.value.tableKey) {
          await tableStore.setPageSize(propsRes.value.tableKey, pageSize);
        }
      }
      loadList();
    },
    // 排序触发
    sorterChange: async (sortObj: SortParams) => {
      if (propsRes.value.tableKey && loadListParams.value.viewId) {
        // 允许新查询替换旧查询的列表立即应用排序，避免等缓存写完后再影响其他视图。
        const saved = viewStore.setViewSort(propsRes.value.tableKey, loadListParams.value.viewId, sortObj);
        if (!keepLatestQuery) await saved;
      }
      sortItem.value = sortObj;
      setPagination(1);
      loadList();
    },
    // 筛选触发
    filterChange: (filters: FilterConditionItem[]) => {
      filterItem.value = filters.map((item) => ({
        ...item,
        multipleValue: item.multipleValue ?? filterItem.value.find((i) => i.name === item.name)?.multipleValue ?? false,
      }));
      setPagination(1);
      loadList();
    },
  });

  return {
    propsRes,
    propsEvent,
    tableQueryParams,
    listConditions,
    setLoading,
    setLoadListParams,
    resetSortAndFilter,
    loadList,
    setPagination,
    advanceFilter,
    setAdvanceFilter,
    code,
    filterItem,
  };
}
