<template>
  <section class="w-full">
    <div
      v-if="focusLabel"
      class="mx-auto mb-[12px] flex w-fit max-w-full items-center gap-[6px] rounded-full bg-[var(--primary-7)] px-[12px] py-[4px] text-[13px] font-medium text-[var(--primary-8)]"
    >
      <span class="h-[6px] w-[6px] shrink-0 rounded-full bg-[var(--primary-8)]" />
      <span class="truncate" :title="focusLabel">{{ focusLabel }}</span>
    </div>
    <h2 class="text-center text-[26px] font-semibold leading-[36px] text-[var(--text-n1)]">{{
      t('aiChat.welcome')
    }}</h2>
    <p v-if="suggestions.length" class="mb-[16px] mt-[6px] text-center text-[13px] text-[var(--text-n3)]">
      {{
        t(context?.page === 'dashboard' && !context.references?.length ? 'aiChat.dashboardHint' : 'aiChat.shortcutHint')
      }}
    </p>
    <div v-if="canSwitchGroup" class="mb-[16px] flex justify-center">
      <n-radio-group v-model:value="promptGroup" size="small">
        <n-radio-button value="sales">{{ t('aiChat.sales') }}</n-radio-button>
        <n-radio-button value="management">{{ t('aiChat.management') }}</n-radio-button>
      </n-radio-group>
    </div>
    <div class="suggestions grid gap-[12px]">
      <button
        v-for="(key, index) in suggestions"
        :key="key"
        type="button"
        class="suggestion flex min-w-0 cursor-pointer items-start gap-[12px] rounded-[12px] border border-solid border-[var(--text-n8)] bg-[var(--text-n10)] p-[16px] text-left hover:border-[var(--primary-8)] hover:bg-[var(--primary-7)]"
        @click="emit('prompt', key)"
      >
        <span
          class="mt-[1px] flex h-[34px] w-[34px] shrink-0 items-center justify-center rounded-[10px] bg-[var(--text-n9)]"
        >
          <CrmIcon :type="icons[index]" :size="19" color="var(--primary-8)" />
        </span>
        <span class="flex min-w-0 flex-col gap-[5px]">
          <span class="text-[15px] font-semibold text-[var(--text-n1)]">{{ t('aiChat.short.' + key) }}</span>
          <span class="text-[13px] leading-[20px] text-[var(--text-n3)]">{{ t('aiChat.' + key) }}</span>
        </span>
      </button>
    </div>
  </section>
</template>

<script setup lang="ts">
  import { NRadioButton, NRadioGroup } from 'naive-ui';

  import { useAiBusiness } from '@lib/shared/ai-chat';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  const { t } = useI18n();
  const emit = defineEmits<{ (e: 'prompt', key: string): void }>();
  const { suggestions, focusLabel, context, canSwitchGroup, promptGroup } = useAiBusiness();
  const icons = ['iconicon_flag', 'iconicon_order_form', 'iconicon_user_talk', 'iconicon_time'];
</script>

<style scoped lang="scss">
  .suggestions {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, max(232px, 40%)), 1fr));
  }
  .suggestion {
    transition: background-color 0.15s, border-color 0.15s;
    &:focus-visible {
      outline: 2px solid var(--primary-8);
      outline-offset: 2px;
    }
  }
</style>
