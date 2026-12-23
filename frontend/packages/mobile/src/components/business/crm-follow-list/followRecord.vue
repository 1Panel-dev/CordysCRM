<template>
  <div class="flex h-full flex-col overflow-hidden bg-[var(--text-n9)]">
    <div class="top-bar">
      <van-button v-if="canCreate" plain icon="plus" type="primary" size="small" @click="goCreate"> </van-button>
      <van-search
        v-model="keyword"
        shape="round"
        :placeholder="t('common.pleaseInputKeyword')"
        class="crm-search"
        @search="loadList"
        @clear="loadList"
      />
    </div>
    <CrmList
      ref="crmListRef"
      :keyword="keyword"
      class="p-[16px]"
      :item-gap="16"
      :list-params="{
        sourceId: props.sourceId,
      }"
      :load-list-api="followRecordApiMap.list[props.type]"
      :transform="transformField"
    >
      <template #item="{ item }">
        <listItem
          :item="item"
          type="record"
          :form-key="props.type"
          :source-id="props.sourceId"
          :source-name="props.initialSourceName"
          :readonly="props.readonly"
          @click="goDetail(item)"
          @delete="handleDelete(item)"
          @edit="handleEdit(item)"
        />
      </template>
    </CrmList>
  </div>
</template>

<script setup lang="ts">
  import { showSuccessToast } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { FollowDetailItem } from '@lib/shared/models/customer';

  import CrmList from '@/components/pure/crm-list/index.vue';
  import listItem from './components/listItem.vue';

  import { followRecordApiMap, RecordEnumType } from '@/config/follow';
  import { hasAnyPermission } from '@/utils/permission';

  import useFollowApi from './useFollowApi';

  const props = defineProps<{
    type: RecordEnumType;
    readonly?: boolean;
    hideCreate?: boolean;
    sourceId: string;
    initialSourceName?: string;
  }>();
  const emit = defineEmits<{
    (e: 'dataChanged'): void;
  }>();

  const { t } = useI18n();
  const keyword = ref('');

  const crmListRef = ref<InstanceType<typeof CrmList>>();
  const canCreate = computed(() => !props.readonly && !props.hideCreate && hasAnyPermission(['FOLLOW_RECORD:ADD']));

  const { transformField, goCreate, handleEdit, goDetail } = useFollowApi({
    type: 'followRecord',
    formKey: props.type,
    sourceId: props.sourceId,
    get initialSourceName() {
      return props.initialSourceName;
    },
    readonly: props.readonly,
  });

  async function handleDelete(item: FollowDetailItem) {
    try {
      await followRecordApiMap.delete?.[props.type]?.(item.id);
      showSuccessToast(t('common.deleteSuccess'));
      crmListRef.value?.loadList(true);
      emit('dataChanged');
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  function loadList() {
    nextTick(() => {
      crmListRef.value?.loadList(true);
    });
  }

  onActivated(loadList);

  defineExpose({
    loadList,
  });
</script>

<style lang="less" scoped></style>
