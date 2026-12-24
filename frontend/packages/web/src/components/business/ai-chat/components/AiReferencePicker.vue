<template>
  <section
    ref="panel"
    class="reference-picker absolute left-0 z-10 flex flex-col gap-[10px] overflow-y-auto rounded-[16px] border border-solid border-[var(--text-n8)] bg-[var(--text-n10)] p-[14px]"
    :class="below ? 'top-[calc(100%+8px)]' : 'bottom-[calc(100%+8px)]'"
    :aria-label="t('aiChat.reference')"
    @keydown.esc.prevent.stop="show = false"
  >
    <n-empty v-if="!options.length" class="py-[24px]" :description="t('common.noPermission')" />
    <template v-else>
      <div class="flex items-center gap-[8px]">
        <n-input
          ref="input"
          v-model:value="keyword"
          :title="t('aiChat.pickerKeys')"
          round
          clearable
          :maxlength="255"
          :placeholder="t('aiChat.pickerSearch', { type: currentLabel })"
          :input-props="{
            'role': 'combobox',
            'aria-label': t('aiChat.pickerSearch', { type: currentLabel }),
            'aria-controls': listId,
            'aria-expanded': true,
            'aria-activedescendant': items.length ? listId + '-' + cursor : undefined,
          }"
          @keydown="handleKeydown"
        >
          <template #prefix>
            <CrmIcon type="iconicon_search-outline_outlined" :size="16" color="var(--text-n4)" />
          </template>
        </n-input>

        <n-button text :aria-label="t('common.cancel')" @click="show = false">
          <CrmIcon type="iconicon_close" :size="18" />
        </n-button>
      </div>
      <div
        class="picker-types flex shrink-0 gap-[4px] overflow-x-auto"
        role="group"
        :aria-label="t('aiChat.reference')"
      >
        <button
          v-for="option in options"
          :key="option"
          type="button"
          class="shrink-0 cursor-pointer rounded-[8px] px-[9px] py-[5px] text-[13px] font-medium"
          :class="
            option === currentType
              ? 'bg-[var(--primary-7)] text-[var(--primary-8)]'
              : 'text-[var(--text-n2)] hover:bg-[var(--text-n9)]'
          "
          :aria-pressed="option === currentType"
          @click="chooseType(option)"
        >
          {{ t('aiChat.entity.' + option) }}
        </button>
      </div>
      <n-spin :show="loading">
        <div
          :id="listId"
          ref="results"
          role="listbox"
          aria-multiselectable="true"
          :aria-label="currentLabel"
          :aria-busy="loading"
          class="flex flex-col overflow-y-auto"
          style="height: clamp(126px, 30vh, 252px)"
        >
          <n-empty v-if="failed" class="my-auto" :description="t('common.operationFailed')">
            <template #extra>
              <n-button size="small" @click="search(page)">{{ t('common.retry') }}</n-button>
            </template>
          </n-empty>
          <n-empty
            v-else-if="!loading && !items.length"
            class="my-auto"
            :description="keyword.trim() ? t('aiChat.pickerNoMatch') : t('aiChat.pickerEmpty', { type: currentLabel })"
          >
            <template v-if="keyword.trim()" #extra>
              <n-button text type="primary" @click="clearSearch">{{ t('aiChat.pickerClearSearch') }}</n-button>
            </template>
          </n-empty>
          <button
            v-for="(item, index) in items"
            :id="listId + '-' + index"
            :key="item.id"
            type="button"
            tabindex="-1"
            role="option"
            :aria-selected="isSelected(item)"
            :disabled="full && !isSelected(item)"
            class="picker-row flex h-[42px] shrink-0 items-center gap-[10px] rounded-[8px] px-[10px] text-left"
            :class="{ 'is-active': index === cursor }"
            @mousedown.prevent
            @mousemove="cursor = index"
            @click="select(item, index)"
          >
            <span class="picker-check flex h-[16px] w-[16px] shrink-0 items-center justify-center rounded-[4px]">
              <CrmIcon v-if="isSelected(item)" type="iconicon_check" :size="14" color="var(--text-n10)" />
            </span>
            <span class="min-w-0 flex-1 truncate font-medium" :title="item.name">{{
              referenceLabel(item, items)
            }}</span>
            <span v-if="createdAt.has(item.id)" class="shrink-0 text-[12px] text-[var(--text-n3)]">
              {{ t('aiChat.pickerCreated', { time: createdAt.get(item.id) }) }}
            </span>
          </button>
        </div>
      </n-spin>
      <div v-if="selected.length" ref="chips" class="flex max-h-[54px] shrink-0 flex-wrap gap-[6px] overflow-auto">
        <n-tag
          v-for="item in selected"
          :key="referenceKey(item)"
          size="small"
          :bordered="false"
          round
          closable
          :title="item.name"
          @close="toggle(item)"
        >
          <span class="block max-w-[180px] truncate">{{ referenceLabel(item, selected) }}</span>
        </n-tag>
      </div>
      <div class="flex flex-wrap items-center gap-[8px] border-t border-solid border-[var(--text-n8)] pt-[10px]">
        <div class="mr-auto text-[12px] text-[var(--text-n3)]" aria-live="polite">
          {{ t('aiChat.pickerCount', { count: selected.length, limit: referenceLimit }) }}
          <span v-if="full" class="text-[var(--warning-0)]">{{ t('aiChat.pickerFull') }}</span>
        </div>
        <span v-if="isFollowUp(currentType) && !loading && !failed" class="text-[12px] text-[var(--text-n2)]">
          {{ t('crmPagination.total', { count: total }) }}
        </span>
        <n-pagination
          v-if="total > pageSize"
          simple
          size="small"
          :page="page"
          :item-count="total"
          :page-size="pageSize"
          :disabled="loading"
          @update:page="search"
        />
        <n-button type="primary" size="small" round :disabled="!changed" @click="commit">{{
          t('aiChat.pickerDone')
        }}</n-button>
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
  import { useId } from 'vue';
  import { onClickOutside } from '@vueuse/core';
  import { type InputInst, NButton, NEmpty, NInput, NPagination, NSpin, NTag } from 'naive-ui';

  import { useAiBusiness } from '@lib/shared/ai-chat';
  import {
    isFollowUp,
    referenceKey,
    referenceLabel,
    referenceLimit,
    useAiReferenceSearch,
    useAiReferenceSelection,
  } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiReference } from '@lib/shared/models/ai';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import {
    getContractList,
    getCustomerContactList,
    getCustomerList,
    getFollowPLanPage,
    getFollowRecordPage,
    getLeadList,
    getOpportunityList,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';

  import { useAiFollowConditions } from '../composables/useAiFollowConditions';
  import { canReference } from '../composables/useAiPageContext';

  defineProps<{ below?: boolean }>();
  const panel = ref<HTMLElement>();
  const show = defineModel<boolean>('show', { required: true });
  onClickOutside(
    panel,
    () => {
      show.value = false;
    },
    { ignore: ['.ai-reference-trigger'] }
  );
  const { t } = useI18n();
  const { context, references } = useAiBusiness();
  const { selected, full, changed, isSelected, toggle, commit } = useAiReferenceSelection(
    show,
    references,
    canReference
  );
  const input = ref<InputInst>();
  const results = ref<HTMLElement>();
  const chips = ref<HTMLElement>();
  const cursor = ref(0);
  const listId = useId();

  const {
    keyword,
    currentType,
    options,
    items,
    createdAt,
    failed,
    loading,
    pageSize,
    page,
    total,
    search,
    chooseType,
  } = useAiReferenceSearch(
    show,
    context,
    {
      customer: getCustomerList,
      contact: getCustomerContactList,
      opportunity: getOpportunityList,
      contract: getContractList,
      lead: getLeadList,
      followRecord: getFollowRecordPage,
      followPlan: getFollowPLanPage,
    },
    canReference,
    (formType) => useApprovalOperation({ formType, dataActionMap: {} }),
    useAiFollowConditions()
  );

  const currentLabel = computed(() => t(`aiChat.entity.${currentType.value}`));
  onMounted(() => input.value?.focus());
  watch([currentType, page], () => input.value?.focus(), { flush: 'post' });
  watch(items, () => {
    cursor.value = 0;
    if (results.value) results.value.scrollTop = 0;
  });
  watch(
    () => selected.value.length,
    (count, previous) => {
      if (chips.value && count > previous) chips.value.scrollTop = chips.value.scrollHeight;
    },
    { flush: 'post' }
  );

  function clearSearch() {
    keyword.value = '';
    input.value?.focus();
  }

  function select(item: AiReference, index: number) {
    cursor.value = index;
    toggle(item);
    input.value?.focus();
  }

  function handleKeydown(event: KeyboardEvent) {
    if (event.isComposing || event.keyCode === 229) return;
    const { key } = event;
    if (!['ArrowDown', 'ArrowUp', 'Enter'].includes(key)) return;
    event.preventDefault();
    event.stopPropagation();
    if (key === 'Enter') {
      if (event.ctrlKey || event.metaKey) commit();
      else if (!event.repeat && items.value[cursor.value]) toggle(items.value[cursor.value]);
      return;
    }
    const count = items.value.length;
    if (!count) return;
    cursor.value = (cursor.value + (key === 'ArrowDown' ? 1 : -1) + count) % count;
    results.value?.children[cursor.value]?.scrollIntoView({ block: 'nearest' });
  }
</script>

<style scoped lang="less">
  .reference-picker {
    width: min(528px, 100%);
    max-height: calc(100dvh - 248px);
    box-shadow: 0 10px 36px color-mix(in srgb, var(--text-n1) 12%, transparent);
    overscroll-behavior: contain;
  }
  .picker-types {
    .crm-scroll-bar();
  }
  .picker-row {
    cursor: pointer;
    color: var(--text-n1);
    background: transparent;
    .picker-check {
      border: 1px solid var(--text-n6);
    }
    &[aria-selected='true'] {
      color: var(--primary-0);
      background: var(--primary-7);
      .picker-check {
        border-color: var(--primary-8);
        background: var(--primary-8);
      }
    }
    &.is-active {
      background: var(--text-n9);
    }
    &:disabled {
      cursor: not-allowed;
      opacity: 0.55;
    }
  }
</style>
