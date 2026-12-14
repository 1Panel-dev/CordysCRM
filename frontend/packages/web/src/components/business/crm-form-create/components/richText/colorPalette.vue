<template>
  <n-tooltip :to="inline ? false : undefined" :delay="350" :disabled="showPalette" placement="top">
    <template #trigger>
      <span class="inline-flex">
        <n-popover
          v-model:show="showPalette"
          trigger="click"
          placement="bottom-start"
          :to="inline ? false : undefined"
          @update:show="onToggle"
        >
          <template #trigger>
            <n-button
              quaternary
              size="small"
              class="w-[28px] !px-0"
              :aria-label="label"
              :aria-expanded="showPalette"
              aria-haspopup="dialog"
              @mousedown.prevent
            >
              <n-icon :component="highlight ? ColorFillOutline : ColorPaletteOutline" :size="16" />
            </n-button>
          </template>
          <div class="w-[224px]" role="dialog" :aria-label="label">
            <n-button quaternary block @mousedown.prevent @click="selectColor(null)">
              <template #icon>
                <span
                  class="size-[16px] rounded-[var(--border-radius-mini)] border border-[var(--text-n7)]"
                  :class="highlight ? 'bg-[var(--text-n10)]' : 'bg-[var(--text-n0)]'"
                />
              </template>
              {{ t('crmFormCreate.richText.resetColor') }}
            </n-button>
            <div class="my-[8px] grid grid-cols-7 gap-[4px]">
              <n-button
                v-for="{ token, color } in colors"
                :key="token"
                quaternary
                class="!h-[24px] !px-0"
                :aria-label="color"
                :aria-pressed="color.toLowerCase() === activeColor"
                :title="color"
                @mousedown.prevent
                @click="selectColor(color)"
              >
                <span
                  class="size-[20px] rounded-[var(--border-radius-mini)] border border-[var(--text-n7)]"
                  :class="color.toLowerCase() === activeColor ? 'ring-2 ring-[var(--primary-8)]' : ''"
                  :style="{ backgroundColor: color }"
                />
              </n-button>
            </div>
            <n-color-picker
              v-model:value="customColor"
              :actions="['confirm']"
              :modes="['hex', 'rgb']"
              :render-label="renderPickerLabel"
              :to="false"
              placement="right-start"
              size="small"
              @confirm="selectColor"
            />
          </div>
        </n-popover>
      </span>
    </template>
    {{ label }}
  </n-tooltip>
</template>

<script setup lang="ts">
  import { NButton, NColorPicker, NIcon, NPopover, NTooltip } from 'naive-ui';
  import { ColorFillOutline, ColorPaletteOutline } from '@vicons/ionicons5';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  const props = defineProps<{
    label: string;
    value?: string | null;
    highlight?: boolean;
    inline?: boolean;
  }>();
  const emit = defineEmits<{ (e: 'change', color: string | null): void }>();
  const { t } = useI18n();

  const showPalette = ref(false);
  const customColor = ref<string | null>(null);
  const colors = ref<{ token: string; color: string }[]>([]);
  const colorRows = [
    ['text-n0', 'text-n1', 'text-n3', 'text-n4', 'text-n6', 'text-n8', 'text-n10'],
    ['error-0', 'error-red', 'error-1', 'error-2', 'error-3', 'error-4', 'error-5'],
    ['warning-0', 'warning-yellow', 'warning-1', 'warning-2', 'warning-3', 'warning-4', 'warning-5'],
    ['success-0', 'success-green', 'success-1', 'success-2', 'success-3', 'success-4', 'success-5'],
    ['info-0', 'info-blue', 'info-1', 'info-2', 'info-3', 'info-4', 'info-5'],
    ['primary-0', 'primary-8', 'primary-1', 'primary-2', 'primary-3', 'primary-4', 'primary-6'],
  ];

  function resolveColor(value?: string | null) {
    const variable = value?.match(/^var\((--[\w-]+)\)$/)?.[1];
    return variable ? getComputedStyle(document.documentElement).getPropertyValue(variable).trim() : value || '';
  }
  const activeColor = computed(() => resolveColor(props.value).toLowerCase());

  function onToggle(open: boolean) {
    if (!open) return;
    const theme = getComputedStyle(document.documentElement);
    // 文档保存实际色值，避免颜色随应用主题改变。
    colors.value = colorRows.flat().map((token) => ({
      token,
      color: theme.getPropertyValue(`--${token}`).trim(),
    }));
    customColor.value = activeColor.value || theme.getPropertyValue('--text-n0').trim();
  }

  function selectColor(color: string | null) {
    emit('change', color);
    showPalette.value = false;
  }

  function renderPickerLabel() {
    return t('crmFormCreate.richText.moreColors');
  }
</script>
