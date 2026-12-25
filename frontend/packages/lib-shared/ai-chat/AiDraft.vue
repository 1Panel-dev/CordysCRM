<template>
  <section class="ai-draft">
    <div class="toolbar">
      <span class="title">{{ editing ? t('aiChat.draftCopy') : t('aiChat.draft') }}</span>
      <template v-if="ready">
        <button type="button" @click="toggleEdit">
          {{ editing ? t('aiChat.viewOriginal') : t('aiChat.editDraftCopy') }}
        </button>
        <button
          v-if="downloadable"
          type="button"
          :disabled="!value.trim()"
          @click="downloadByteFile(value, `${t('aiChat.draft')}.txt`)"
        >
          {{ t('common.download') }}
        </button>
        <button class="copy" type="button" :disabled="!value.trim()" @click="emit('copyText', value)">
          {{ editing ? t('aiChat.copyDraftCopy') : t('aiChat.copyDraft') }}
        </button>
      </template>
      <span v-else-if="!generating">{{ t('aiChat.incompleteDraft') }}</span>
    </div>
    <template v-if="editing">
      <textarea
        ref="editor"
        v-model="copy"
        :aria-label="t('aiChat.draftCopy')"
        :rows="Math.min(14, Math.max(5, text.split('\n').length + 2))"
        @keydown.stop
      />
      <div class="hint">{{ t('aiChat.draftCopyHint') }}</div>
    </template>
    <div v-else class="body">{{ text }}</div>
  </section>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { downloadByteFile } from '@lib/shared/method';

  const props = defineProps<{ text: string; ready: boolean; generating?: boolean; downloadable?: boolean }>();
  const emit = defineEmits<{ copyText: [text: string] }>();
  const { t } = useI18n();
  const editor = ref<HTMLTextAreaElement>();
  const editing = ref(false);
  const copy = ref<string>();
  const value = computed(() => (editing.value ? copy.value ?? '' : props.text));
  watch(
    () => props.text,
    () => {
      editing.value = false;
      copy.value = undefined;
    }
  );

  // 副本只存在于当前组件，切回原文时保留本地修改，始终不改动会话消息。
  async function toggleEdit() {
    copy.value ??= props.text;
    editing.value = !editing.value;
    await nextTick();
    editor.value?.focus();
  }
</script>

<style lang="less" scoped>
  .ai-draft {
    min-width: 0;
    font-size: 14px;
    border: 1px solid var(--text-n8);
    border-radius: 10px;
    color: var(--text-n1);
    background: var(--text-n10);
    line-height: 1.7;
  }
  .toolbar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    padding: 6px 10px 6px 16px;
    font-size: 13px;
    border-bottom: 1px solid var(--text-n8);
    color: var(--text-n2);
    gap: 4px;
  }
  .title {
    margin-right: auto;
    font-weight: 600;
    color: var(--text-n1);
  }
  button {
    padding: 4px 6px;
    min-height: 34px;
    border: 0;
    border-radius: 5px;
    color: inherit;
    background: transparent;
    cursor: pointer;
    &.copy {
      color: var(--primary-8);
    }
    &:hover {
      background: var(--text-n9);
    }
    &:disabled {
      color: var(--text-n4);
      cursor: not-allowed;
    }
  }
  .body,
  textarea {
    padding: 12px 16px;
    overflow-wrap: anywhere;
    white-space: pre-wrap;
  }
  textarea {
    display: block;
    width: 100%;
    font: inherit;
    border: 0;
    color: inherit;
    background: transparent;
    resize: vertical;
  }
  button:focus-visible,
  textarea:focus {
    outline: 2px solid var(--primary-8);
    outline-offset: -2px;
  }
  .hint {
    padding: 6px 16px;
    font-size: 12px;
    color: var(--text-n2);
  }
</style>
