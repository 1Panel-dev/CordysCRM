<template>
  <section v-if="suggestionCards.length" class="shortcuts" :aria-label="t('aiChat.shortcuts')">
    <div v-if="canSwitchGroup" class="mb-[18px] flex justify-center">
      <n-radio-group v-model:value="promptGroup" size="small">
        <n-radio-button value="sales">{{ t('aiChat.sales') }}</n-radio-button>
        <n-radio-button value="management">{{ t('aiChat.management') }}</n-radio-button>
      </n-radio-group>
    </div>
    <div class="suggestions">
      <button
        v-for="card in suggestionCards"
        :key="card.key"
        type="button"
        class="suggestion"
        @click="emit('prompt', card.key)"
      >
        <span class="suggestion-icon" aria-hidden="true">
          <CrmIcon :type="card.icon" :size="20" />
        </span>
        <span class="flex min-w-0 flex-col gap-[4px]">
          <span class="text-[14px] font-semibold leading-[22px] text-[var(--text-n1)]">
            {{ card.title }}
          </span>
          <span class="text-[13px] leading-[20px] text-[var(--text-n2)]">
            {{ card.caption }}
          </span>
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
  const { suggestionCards, canSwitchGroup, promptGroup } = useAiBusiness();
</script>

<style scoped lang="scss">
  .shortcuts {
    container-type: inline-size;
  }
  .suggestions {
    display: grid;
    gap: 14px;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    grid-auto-rows: 1fr;
  }
  .suggestion {
    display: flex;
    align-items: center;
    padding: 18px;
    min-width: 0;
    min-height: 88px;
    border: 1px solid var(--text-n8);
    border-radius: 14px;
    text-align: left;
    background: var(--text-n10);
    cursor: pointer;
    gap: 14px;
    overflow-wrap: anywhere;
    transition: background-color 0.15s, border-color 0.15s;
    &:hover,
    &:focus-visible {
      border-color: var(--primary-3);
      background: var(--primary-7);
    }
    &:focus-visible {
      outline: 2px solid var(--primary-0);
      outline-offset: 2px;
    }
    &:active {
      background: var(--primary-6);
    }
  }
  .suggestion-icon {
    display: grid;
    flex: none;
    width: 38px;
    height: 38px;
    border-radius: 12px;
    color: var(--primary-0);
    background: var(--primary-7);
    place-items: center;
  }
  @container (max-width: 495px) {
    .suggestions {
      margin: 0 auto;
      max-width: 360px;
      gap: 10px;
      grid-template-columns: minmax(0, 1fr);
      grid-auto-rows: auto;
    }
    .suggestion {
      padding: 12px 14px;
      min-height: 72px;
      gap: 12px;
    }
  }
</style>
