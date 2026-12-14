<template>
  <n-tooltip :to="inline ? false : undefined" :delay="350" placement="top">
    <template #trigger>
      <span class="inline-flex">
        <n-button
          quaternary
          size="small"
          class="w-[28px] !px-0"
          :type="active ? 'primary' : 'default'"
          :aria-pressed="active"
          :aria-label="label"
          :disabled="disabled"
          @mousedown.prevent
          @click="emit('click')"
        >
          <CrmIcon v-if="typeof icon === 'string'" :type="icon" :size="icon.startsWith('iconicon_text_') ? 14 : 16" />
          <n-icon v-else-if="icon" :component="icon" :size="18" />
          <span
            v-else
            :class="symbolClass"
            class="min-w-[16px] text-center font-sans text-[15px] font-light leading-none decoration-[1px]"
            aria-hidden="true"
          >
            {{ symbol }}
          </span>
        </n-button>
      </span>
    </template>
    {{ label }}
  </n-tooltip>
</template>

<script setup lang="ts">
  import { NButton, NIcon, NTooltip } from 'naive-ui';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import type { Component } from 'vue';

  defineProps<{
    label: string;
    inline?: boolean;
    active?: boolean;
    disabled?: boolean;
    icon?: string | Component;
    symbol?: string;
    symbolClass?: string;
  }>();
  const emit = defineEmits<{ (e: 'click'): void }>();
</script>
