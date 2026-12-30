<template>
  <div class="flex max-h-[92px] min-w-0 max-w-full flex-wrap items-center gap-[6px] overflow-y-auto">
    <n-popover v-if="context.page" placement="top-start" :delay="220" :show-arrow="false">
      <template #trigger>
        <span class="context-chip bg-[var(--primary-7)] text-[var(--primary-8)]" tabindex="0">
          <CrmIcon :type="context.selected?.length ? 'iconicon_check' : 'iconicon_view_module'" :size="14" />
          <span class="truncate">{{ describePage(context) }}</span>
          <button v-if="removable" type="button" :aria-label="t('aiChat.removeScope')" @click="emit('removePage')">
            <CrmIcon type="iconicon_close" :size="13" />
          </button>
        </span>
      </template>
      <div class="max-w-[340px] break-words text-[13px]">
        <b>{{ t('aiChat.entity.' + context.page) }}</b>
        <div v-if="removable && context.page === 'dashboard' && !context.references?.length" class="mt-[4px]">
          {{ t('aiChat.dashboardHint') }}
        </div>
        <div v-if="context.record">{{ context.record.name }}</div>
        <div v-if="context.filters" class="mt-[4px]">{{ context.filters }}</div>
        <div v-if="context.selected?.length" class="mt-[6px] max-h-[180px] overflow-y-auto">
          <div v-for="item in context.selected" :key="item.id" class="leading-[22px]">{{
            referenceLabel(item, context.selected)
          }}</div>
        </div>
      </div>
    </n-popover>
    <span
      v-for="(item, index) in context.references"
      :key="referenceKey(item)"
      class="context-chip bg-[var(--text-n9)] text-[var(--text-n2)]"
      :title="item.name"
    >
      <span class="shrink-0 text-[var(--text-n3)]">@{{ t('aiChat.entity.' + item.type) }}</span>
      <span class="truncate">{{ referenceLabel(item, context.references ?? []) }}</span>
      <button
        v-if="removable"
        type="button"
        :aria-label="t('aiChat.removeRecord', { name: item.name })"
        @click="emit('removeReference', index)"
      >
        <CrmIcon type="iconicon_close" :size="13" />
      </button>
    </span>
  </div>
</template>

<script setup lang="ts">
  import { NPopover } from 'naive-ui';

  import { useAiBusiness } from '@lib/shared/ai-chat';
  import { referenceKey, referenceLabel } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiBusinessContext } from '@lib/shared/models/ai';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  defineProps<{ context: AiBusinessContext; removable?: boolean }>();
  const emit = defineEmits<{ removePage: []; removeReference: [index: number] }>();
  const { t } = useI18n();
  const { describePage } = useAiBusiness();
</script>

<style scoped lang="less">
  .context-chip {
    display: inline-flex;
    align-items: center;
    padding: 3px 9px;
    max-width: min(100%, 286px);
    font-size: 12px;
    border-radius: 8px;
    line-height: 20px;
    gap: 6px;
    button {
      display: grid;
      flex: none;
      margin-right: -4px;
      width: 20px;
      height: 20px;
      border-radius: 6px;
      color: inherit;
      cursor: pointer;
      place-items: center;
      &:hover {
        background: color-mix(in srgb, currentcolor 10%, transparent);
      }
    }
  }
</style>
