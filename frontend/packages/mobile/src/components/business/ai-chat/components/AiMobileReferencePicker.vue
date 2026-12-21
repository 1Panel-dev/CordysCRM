<template>
  <van-popup v-model:show="show" round position="bottom" closeable teleport="body" safe-area-inset-bottom>
    <div class="picker-sheet flex flex-col pt-[16px]">
      <h3 class="mb-[8px] px-[44px] text-center text-[16px] font-semibold">
        {{ t('aiChat.reference') }}
      </h3>
      <van-empty v-if="!options.length" :description="t('api.errMsg403')" />
      <template v-else>
        <van-tabs :active="currentType" :ellipsis="false" @change="chooseType">
          <van-tab v-for="type in options" :key="type" :name="type" :title="t(`aiChat.entity.${type}`)" />
        </van-tabs>
        <van-search
          v-model="keyword"
          shape="round"
          :maxlength="255"
          :placeholder="t('aiChat.pickerSearch', { type: currentLabel })"
          @search="search()"
        />
        <div ref="results" class="min-h-[112px] flex-1 overflow-y-auto" :aria-busy="loading">
          <van-loading v-if="loading" class="mt-[32px] text-center" />
          <van-empty v-else-if="failed" image-size="76">
            <van-button size="small" @click="search(page)">{{ t('common.listLoadErrorTip') }}</van-button>
          </van-empty>
          <van-empty
            v-else-if="!items.length"
            image-size="76"
            :description="keyword.trim() ? t('aiChat.pickerNoMatch') : t('aiChat.pickerEmpty', { type: currentLabel })"
          >
            <van-button v-if="keyword.trim()" size="small" plain type="primary" @click="keyword = ''">
              {{ t('aiChat.pickerClearSearch') }}
            </van-button>
          </van-empty>
          <van-cell
            v-for="item in items"
            :key="item.id"
            center
            :clickable="!full || isSelected(item)"
            :aria-disabled="full && !isSelected(item)"
            role="checkbox"
            :aria-checked="isSelected(item)"
            :class="{ 'selected-row': isSelected(item), 'opacity-50': full && !isSelected(item) }"
            @click="toggle(item)"
            @keydown.space.prevent="toggle(item)"
            @keydown.enter.prevent="toggle(item)"
          >
            <template #title>
              <div class="break-all font-medium">{{ referenceLabel(item, items) }}</div>
            </template>
            <template v-if="createdAt.has(item.id)" #label>
              {{ t('aiChat.pickerCreated', { time: createdAt.get(item.id) }) }}
            </template>
            <template #right-icon>
              <van-checkbox
                :model-value="isSelected(item)"
                :disabled="full && !isSelected(item)"
                checked-color="var(--primary-8)"
                class="pointer-events-none ml-[12px] shrink-0"
                aria-hidden="true"
                tabindex="-1"
              />
            </template>
          </van-cell>
        </div>
        <van-pagination
          v-if="total > pageSize"
          :model-value="page"
          :total-items="total"
          :items-per-page="pageSize"
          mode="simple"
          @change="search"
        />
        <div class="shrink-0 border-t border-solid border-[var(--text-n8)] px-[16px] py-[12px]">
          <div
            v-if="selected.length"
            ref="chips"
            class="mb-[10px] flex max-h-[68px] flex-wrap gap-[6px] overflow-y-auto"
          >
            <van-tag
              v-for="item in selected"
              :key="referenceKey(item)"
              plain
              closeable
              size="large"
              type="primary"
              class="max-w-full"
              @close="toggle(item)"
            >
              <span class="min-w-0 whitespace-normal [overflow-wrap:anywhere]">
                {{ t('aiChat.entity.' + item.type) }} · {{ referenceLabel(item, selected) }}
              </span>
            </van-tag>
          </div>
          <div class="flex items-center justify-between gap-[12px]">
            <div class="text-[13px] text-[var(--text-n2)]" aria-live="polite">
              {{ t('aiChat.pickerCount', { count: selected.length, limit: referenceLimit }) }}
              <div v-if="full" class="text-[12px] text-[var(--warning-0)]">{{ t('aiChat.pickerFull') }}</div>
            </div>
            <van-button round type="primary" class="min-w-[112px] shrink-0" :disabled="!changed" @click="commit">
              {{ t('aiChat.pickerDone') }}
            </van-button>
          </div>
        </div>
      </template>
    </div>
  </van-popup>
</template>

<script setup lang="ts">
  import { useAiBusiness } from '@lib/shared/ai-chat';
  import {
    canReference,
    referenceKey,
    referenceLabel,
    referenceLimit,
    useAiReferenceSearch,
    useAiReferenceSelection,
  } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiEntityType } from '@lib/shared/models/ai';

  import {
    getClueList,
    getContractList,
    getCustomerContactList,
    getCustomerList,
    getFollowPLanPage,
    getFollowRecordPage,
    getOpportunityList,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useAppStore from '@/store/modules/app';
  import { hasPermission } from '@/utils/permission';

  const show = defineModel<boolean>('show', { required: true });
  const { t } = useI18n();
  const { context, references } = useAiBusiness();
  const appStore = useAppStore();
  const canRead = (type: AiEntityType) => canReference(type, hasPermission, appStore.moduleConfigList);
  const { selected, full, changed, isSelected, toggle, commit } = useAiReferenceSelection(show, references, canRead);
  const results = ref<HTMLElement>();
  const chips = ref<HTMLElement>();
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
      clue: getClueList,
      followRecord: getFollowRecordPage,
      followPlan: getFollowPLanPage,
    },
    canRead,
    (formType) => useApprovalOperation({ formType })
  );

  const currentLabel = computed(() => t(`aiChat.entity.${currentType.value}`));
  watch(items, () => {
    if (results.value) results.value.scrollTop = 0;
  });
  watch(
    () => selected.value.length,
    (count, previous) => {
      if (chips.value && count > previous) chips.value.scrollTop = chips.value.scrollHeight;
    },
    { flush: 'post' }
  );
</script>

<style scoped lang="less">
  .picker-sheet {
    height: 80vh;
    height: min(80dvh, 680px);
    @media (max-height: 480px) {
      overflow-y: auto;
      height: calc(100dvh - 16px);
    }
    .selected-row {
      color: var(--primary-0);
      background: var(--primary-7);
    }
  }
</style>
