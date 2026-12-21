<template>
  <div class="h-full overflow-auto" :class="props.class">
    <van-pull-refresh v-model="refreshing" :disabled="props.disablePullRefresh" @refresh="handleRefresh">
      <van-empty v-if="!props.hideEmpty && list.length === 0 && !loading && !error" :description="t('common.noData')" />
      <van-list
        v-model:loading="loading"
        v-model:error="error"
        :error-text="error ? props.errorText || t('common.listLoadErrorTip') : undefined"
        :finished="finished"
        :finished-text="list.length === 0 ? '' : t('common.listFinishedTip')"
        class="flex flex-col"
        :class="`gap-[${itemGap}px]`"
        :immediate-check="props.immediateCheck"
        @load="loadList"
      >
        <template v-for="item in list" :key="item.id">
          <slot name="item" :item="item"></slot>
        </template>
      </van-list>
    </van-pull-refresh>
  </div>
</template>

<script setup lang="ts">
  import { closeToast, showLoadingToast, showSuccessToast } from 'vant';
  import { cloneDeep } from 'lodash-es';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { CommonList } from '@lib/shared/models/common';

  const props = withDefaults(
    defineProps<{
      keyword?: string;
      class?: string;
      listParams?: Record<string, any>;
      itemGap?: number;
      noPageNation?: boolean;
      errorText?: string;
      isReturnNativeResponse?: boolean;
      loadListApi?: (...args: any) => Promise<CommonList<Record<string, any>> | Record<string, any>>;
      transform?: (item: any, optionMap?: Record<string, any[]>) => Record<string, any>;
      closeInitLoad?: boolean; // 关闭首次加载
      hideEmpty?: boolean;
      notShowLoadingToast?: boolean;
      immediateCheck?: boolean; // 是否立即检查是否需要加载数据, 适用于列表高度不够时, 不会触发load事件
      disablePullRefresh?: boolean; // 禁用下拉刷新，交由外层滚动容器处理手势
    }>(),
    {
      immediateCheck: true,
    }
  );
  const emit = defineEmits<{
    (e: 'refresh'): void;
  }>();

  const { t } = useI18n();

  const loading = defineModel<boolean>('loading', {
    default: false,
  });
  const error = ref(false);
  const refreshing = ref(false);
  const finished = ref(false);
  const list = defineModel<any[]>('modelValue', {
    default: [],
  });
  const currentPage = ref(0);
  const loadedQuery = shallowRef<Record<string, unknown>>();
  let queryVersion = 0;

  const code = ref(0); // 状态码

  const originData = ref<any[]>([]);
  async function loadList(refresh = false) {
    if (props.closeInitLoad) return;
    if (refresh) {
      queryVersion += 1;
      loadedQuery.value = undefined;
      list.value = [];
    }
    const version = queryVersion;
    try {
      if (!props.loadListApi) {
        list.value = props.transform ? list.value.map((e: any) => props.transform!(e)) : list.value;
        originData.value = cloneDeep(list.value);
        finished.value = true;
        return;
      }

      loading.value = true;
      if (refresh) {
        currentPage.value = 1;
        finished.value = false;
      } else {
        currentPage.value += 1;
      }
      if (currentPage.value === 1 && !refreshing.value && !props.notShowLoadingToast) {
        showLoadingToast(t('common.loading'));
      }
      const query = { keyword: props.keyword, ...props.listParams };
      const res = await props.loadListApi({
        ...query,
        pageSize: 20,
        current: currentPage.value,
      });
      // 切换筛选条件后，旧请求不能覆盖新列表及其实际查询条件。
      if (version !== queryVersion) return;
      if (props?.isReturnNativeResponse) {
        code.value = res.data.code;
      }
      const data = props?.isReturnNativeResponse ? res.data.data : res;
      const resList = props.noPageNation && !data.list ? data : data.list || [];
      const dataList = props.transform
        ? resList.map((e: Record<string, any>) => props.transform!(e, data.optionMap))
        : resList;
      if (refresh) {
        list.value = dataList;
      } else {
        list.value = list.value.concat(dataList);
      }
      finished.value = props.noPageNation || data.total <= currentPage.value * 20;
      error.value = false;
      loadedQuery.value = query;
      nextTick(() => {
        originData.value = cloneDeep(list.value);
      });
    } catch (_error: any) {
      if (version !== queryVersion) return;
      // eslint-disable-next-line no-console
      console.log(_error);
      error.value = true;
      if (props?.isReturnNativeResponse) {
        code.value = _error.code;
      }
    } finally {
      if (version === queryVersion) {
        loading.value = false;
        refreshing.value = false;
        closeToast();
      }
    }
  }

  function filterListByKeyword(keywordKeys: string | string[]) {
    if (!props.keyword?.trim()?.length) {
      if (props.loadListApi) {
        loadList(true);
      } else {
        list.value = originData.value;
      }
      return;
    }
    if (props.loadListApi && !props.noPageNation) {
      loadList(true);
    } else {
      const lowerCaseVal = props.keyword.trim()?.toLowerCase();
      const keys = Array.isArray(keywordKeys) ? keywordKeys : [keywordKeys];
      list.value = originData.value.filter((item) => {
        return keys.some((key) => item[key]?.toString().toLowerCase().includes(lowerCaseVal));
      });
    }
  }

  async function handleRefresh() {
    refreshing.value = true;
    await loadList(true);
    showSuccessToast(t('common.refreshSuccess'));
    emit('refresh');
  }

  defineExpose({
    loadList,
    filterListByKeyword,
    loadedQuery,
    code,
  });
</script>

<style lang="less" scoped></style>
