<template>
  <div class="crm-mention-list" @mousedown.prevent>
    <div class="border-b border-[var(--text-n8)] px-[12px] py-[8px]">
      <n-checkbox v-model:checked="includeDisabled">{{ t('common.showDisabledUsers') }}</n-checkbox>
    </div>
    <div v-if="loading || failed || !options.length" class="px-[12px] py-[8px] text-[var(--text-n4)]" role="status">
      <n-button v-if="failed" text @click="loadOptions">{{ t('common.retry') }}</n-button>
      <template v-else>{{ t(loading ? 'message.loadingDefaultTip' : 'common.noData') }}</template>
    </div>
    <n-virtual-list
      v-else
      ref="list"
      role="listbox"
      :aria-label="t('common.pleaseSelectMember')"
      key-field="id"
      :items="options"
      :item-size="32"
      :style="{ height: `${Math.min(options.length, 7) * 32}px` }"
    >
      <template #default="{ item, index }">
        <div
          :key="item.id"
          role="option"
          :aria-selected="activeIndex === index"
          class="flex h-[32px] cursor-pointer items-center gap-[8px] px-[12px] hover:bg-[var(--primary-7)]"
          :class="{ 'bg-[var(--primary-6)]': activeIndex === index }"
          @click="emit('select', item)"
        >
          <span class="min-w-0 flex-1 truncate">{{ item.name }}</span>
          <CrmTag v-if="item.enable === false" theme="light" size="small" tooltip-disabled>
            {{ t('common.disabled') }}
          </CrmTag>
        </div>
      </template>
    </n-virtual-list>
  </div>
</template>

<script setup lang="ts">
  import { NButton, NCheckbox, NVirtualList, type VirtualListInst } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmTag from '@/components/pure/crm-tag/index.vue';

  import type { MentionUser } from './types';
  import type { MentionUsersState } from './useMentionUsers';

  const props = defineProps<{
    query: string;
    loadUsers: (includeDisabled: boolean) => MentionUsersState;
  }>();
  const emit = defineEmits<{ (event: 'select', user: MentionUser): void }>();
  const includeDisabled = defineModel<boolean>('includeDisabled', { default: false });
  const { t } = useI18n();
  const list = ref<VirtualListInst>();
  const activeIndex = ref(0);
  const state = shallowRef(props.loadUsers(includeDisabled.value));
  const loading = computed(() => !state.value.users && state.value.loading);
  const failed = computed(() => !state.value.users && !state.value.loading);
  const options = computed(() => {
    const users = state.value.users ?? [];
    const keyword = props.query.trim().toLowerCase();
    return keyword ? users.filter((user) => user.name?.toLowerCase().includes(keyword)) : users;
  });

  function loadOptions() {
    state.value = props.loadUsers(includeDisabled.value);
  }

  watch(includeDisabled, loadOptions);
  watch(
    [options, () => props.query, includeDisabled],
    ([items, query, disabled], [previous, oldQuery, oldDisabled]) => {
      // 后台刷新时按成员 ID 保留键盘选中项，避免回车选错人。
      if (query === oldQuery && disabled === oldDisabled && previous.length) {
        const id = previous[activeIndex.value]?.id;
        const index = items.findIndex((item) => item.id === id);
        if (index >= 0) {
          if (index !== activeIndex.value) list.value?.scrollTo({ index });
          activeIndex.value = index;
          return;
        }
      }
      activeIndex.value = 0;
      list.value?.scrollTo({ top: 0 });
    }
  );

  function onKeyDown({ key }: KeyboardEvent) {
    const count = options.value.length;
    if (key === 'Enter') {
      if (count) emit('select', options.value[activeIndex.value]);
      return count > 0 || loading.value;
    }
    if (!count || (key !== 'ArrowDown' && key !== 'ArrowUp')) return false;
    activeIndex.value = (activeIndex.value + (key === 'ArrowDown' ? 1 : -1) + count) % count;
    list.value?.scrollTo({ index: activeIndex.value });
    return true;
  }

  defineExpose({ onKeyDown });
</script>

<style scoped>
  .crm-mention-list {
    /* Tiptap 挂载时会写入行内 width: max-content，需要覆盖以固定面板宽度。 */
    overflow: hidden;
    width: min(220px, 95vw) !important;
    max-width: 100%;
    border: 1px solid var(--text-n7);
    border-radius: var(--border-radius-small);
    color: var(--text-n2);
    background: var(--text-n10);
    box-shadow: 0 2px 8px var(--text-n7);
  }
</style>
