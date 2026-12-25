<template>
  <div class="ai-mobile-composer shrink-0 px-[12px]" :style="{ marginBottom: keyboardInset + 'px' }">
    <div v-if="isEditing" class="mb-[8px] rounded-[8px] bg-[var(--primary-7)] px-[12px] py-[8px] text-[var(--text-n2)]">
      <div class="flex items-center justify-between">
        <span>{{ t('aiChat.editingMessage') }}</span>
        <CrmIcon
          name="iconicon_close"
          width="16px"
          height="16px"
          color="var(--text-n3)"
          @click="runtime.cancelEditMessage"
        />
      </div>
    </div>

    <template v-if="!isEditing">
      <div v-if="pageContext || references.length" class="mb-[8px] flex max-h-[96px] flex-wrap gap-[6px] overflow-auto">
        <van-button v-if="omitPage && pageContext" size="mini" @click="omitPage = false">{{
          t('aiChat.restorePage')
        }}</van-button>
        <AiMobilePageTag v-else-if="pageContext" :context="pageContext" closeable @close="omitPage = true" />
        <van-tag
          v-for="(item, index) in references"
          :key="item.type + ':' + item.id"
          plain
          closeable
          size="large"
          @close="removeReference(index)"
        >
          <span class="min-w-0 whitespace-normal [overflow-wrap:anywhere]">
            {{ t('aiChat.entity.' + item.type) }} · {{ referenceLabel(item, references) }}
          </span>
        </van-tag>
        <div
          v-if="detail"
          class="w-full whitespace-pre-wrap text-[12px] text-[var(--text-n2)] [overflow-wrap:anywhere]"
        >
          {{ detail }}
        </div>
      </div>
      <div v-if="showQuickPrompts && !suggestion && !composing" class="mb-[8px] flex gap-[6px] overflow-x-auto">
        <van-button
          v-for="key in suggestions"
          :key="key"
          class="shrink-0 whitespace-nowrap !border-[var(--primary-5)] !text-[var(--primary-0)]"
          round
          size="small"
          :aria-label="t('aiChat.' + key)"
          @click="applyPrompt(key)"
        >
          {{ t('aiChat.short.' + key) }}
        </van-button>
      </div>
      <AiMobileReferencePicker v-if="showPicker" v-model:show="showPicker" />
    </template>
    <div
      class="overflow-hidden rounded-[20px] border border-solid border-[var(--text-n7)] bg-[var(--text-n10)] focus-within:border-[var(--primary-8)]"
    >
      <div v-if="!isEditing && attachments.length" class="border-b border-[var(--text-n8)] p-[12px]">
        <AiMobileAttachmentList
          :attachments="attachments"
          removable
          show-add
          @add="showAttachmentPopover = true"
          @remove="removeAttachment"
        />
      </div>
      <button
        v-if="showSuggestion"
        type="button"
        class="w-full px-[16px] pb-[6px] pt-[12px] text-left text-[15px] leading-[22px] text-[var(--text-n3)] active:text-[var(--primary-0)]"
        @mousedown.prevent
        @click="acceptSuggestion"
      >
        <span class="sr-only">{{ t('aiChat.acceptSuggestion') }}</span>
        <span class="line-clamp-2 [overflow-wrap:anywhere]">{{ suggestion }}</span>
      </button>
      <div class="flex items-end gap-[4px] p-[8px]">
        <input
          ref="imageInputRef"
          type="file"
          :accept="agentChatImageAccept"
          multiple
          class="hidden"
          @change="handleFileInputChange"
        />
        <input
          ref="fileInputRef"
          type="file"
          :accept="agentChatAttachmentAccept"
          multiple
          class="hidden"
          @change="handleFileInputChange"
        />
        <van-popover
          v-if="!isEditing"
          v-model:show="showAttachmentPopover"
          placement="top-start"
          :show-arrow="false"
          :actions="attachmentActions"
          @select="handleAttachmentSelect"
        >
          <template #reference>
            <button
              type="button"
              class="flex h-[36px] w-[32px] items-center justify-center"
              :aria-label="t('aiChat.attach')"
            >
              <CrmIcon name="iconicon_link1" width="22px" height="22px" color="var(--text-n2)" />
            </button>
          </template>
        </van-popover>
        <button
          v-if="!isEditing"
          type="button"
          class="h-[36px] w-[32px] shrink-0 text-[20px] font-medium text-[var(--text-n2)]"
          :aria-label="t('aiChat.reference')"
          @click="showPicker = true"
          >@</button
        >
        <van-field
          ref="composerFieldRef"
          v-model="composerValue"
          :autosize="{ maxHeight: keyboardInset ? 96 : 140 }"
          type="textarea"
          enterkeyhint="send"
          rows="1"
          :border="false"
          :label="inputPlaceholder"
          label-class="sr-only"
          :placeholder="showSuggestion ? '' : inputPlaceholder"
          class="min-w-0 flex-1 !bg-transparent !px-[4px] !py-[6px] !text-[16px]"
          @compositionstart="composing = true"
          @compositionend="composing = false"
          @beforeinput="handleReferenceInput"
          @focus="handleFocus"
          @blur="handleBlur"
          @keydown.enter="handleEnter"
        />
        <van-button
          v-if="runtime.state.canStop.value"
          class="ai-mobile-composer__button"
          :aria-label="t('aiChat.stopAction')"
          round
          size="mini"
          @click="runtime.stop"
        >
          <span class="block h-[12px] w-[12px] rounded-[3px] bg-[var(--text-n10)]" />
        </van-button>
        <van-button
          v-else
          class="ai-mobile-composer__button"
          :disabled="!canSubmit"
          :aria-label="t('aiChat.sendAction')"
          round
          size="mini"
          @click="handleSubmit"
        >
          <CrmIcon name="iconicon_send" width="18px" height="18px" color="var(--text-n10)" />
        </van-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
  import { computed, nextTick, ref, watch } from 'vue';
  import { useEventListener } from '@vueuse/core';
  import { type FieldInstance, type PopoverAction, showFailToast } from 'vant';

  import type {
    AgentChatAttachmentValidationError,
    AiChatAttachment,
    AiChatModel,
    AiComposerSubmitPayload,
  } from '@lib/shared/ai-chat';
  import {
    agentChatAttachmentAccept,
    agentChatAttachmentLimits,
    agentChatImageMimeTypes,
    getAgentChatFileKind,
    useAiBusiness,
    useAiChatRuntime,
    validateAgentChatFiles,
  } from '@lib/shared/ai-chat';
  import useAiPromptSuggestion from '@lib/shared/ai-chat/composables/useAiPromptSuggestion';
  import { canReference, referenceLabel } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { PreviewPictureUrl } from '@lib/shared/api/requrls/system/module';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import AiMobileAttachmentList from './AiMobileAttachmentList.vue';
  import AiMobilePageTag from './AiMobilePageTag.vue';
  import AiMobileReferencePicker from './AiMobileReferencePicker.vue';

  import { uploadAgentChatFile } from '@/api/modules';
  import useAppStore from '@/store/modules/app';
  import { hasPermission } from '@/utils/permission';

  const props = withDefaults(
    defineProps<{
      placeholder?: string;
      submitMode?: 'runtime' | 'emit';
      model?: AiChatModel | null;
    }>(),
    {
      placeholder: '',
      submitMode: 'runtime',
      model: null,
    }
  );

  const emit = defineEmits<{
    (e: 'submit', payload: AiComposerSubmitPayload): void;
  }>();

  const { t } = useI18n();
  const runtime = useAiChatRuntime();

  const {
    pageContext,
    references,
    context,
    omitPage,
    pageDetail,
    suggestions,
    usePrompt,
    showQuickPrompts,
    removeReference,
  } = useAiBusiness(runtime);
  const detail = computed(() => pageDetail(context.value));
  const showPicker = ref(false);
  let restoreFocus = false;
  const composerFieldRef = ref<FieldInstance>();
  const textarea = ref<HTMLTextAreaElement>();
  const keyboardInset = ref(0);
  const imageInputRef = ref<HTMLInputElement | null>(null);
  const fileInputRef = ref<HTMLInputElement | null>(null);
  const showAttachmentPopover = ref(false);
  const agentChatImageAccept = agentChatImageMimeTypes.join(',');

  const isEditing = computed(() => Boolean(runtime.state.editingMessageId.value));
  const inputPlaceholder = computed(
    () =>
      props.placeholder || (isEditing.value ? t('aiChat.inputPlaceholder') : t('aiChat.promptPlaceholder', { at: '@' }))
  );
  const { suggestion, accept } = useAiPromptSuggestion(runtime);
  const composing = ref(false);
  const showSuggestion = computed(
    () =>
      props.submitMode === 'runtime' &&
      !composing.value &&
      !showPicker.value &&
      !showAttachmentPopover.value &&
      Boolean(suggestion.value)
  );
  const attachments = computed(() => runtime.state.attachments.value);
  const composerValue = computed({
    get: () => (isEditing.value ? runtime.state.editingContent.value : runtime.state.input.value),
    set: (value: string) => {
      if (isEditing.value) {
        runtime.setEditingContent(value);
      } else {
        runtime.setInput(value);
      }
    },
  });
  const hasUnavailableAttachment = computed(() =>
    attachments.value.some((attachment) => attachment.status === 'uploading' || attachment.status === 'error')
  );
  const canSubmit = computed(() =>
    isEditing.value
      ? runtime.state.canSubmitEdit.value
      : runtime.state.canSubmit.value && !hasUnavailableAttachment.value
  );
  const attachmentActions = computed<PopoverAction[]>(() => [
    { text: t('aiChat.uploadImage'), key: 'image' },
    { text: t('aiChat.uploadFile'), key: 'file' },
  ]);

  function createLocalAttachment(file: File, status: AiChatAttachment['status'] = 'uploading'): AiChatAttachment {
    const kind = getAgentChatFileKind(file);
    const previewUrl = kind === 'image' ? URL.createObjectURL(file) : undefined;

    return {
      id: `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
      name: file.name,
      mimeType: file.type,
      size: file.size,
      kind,
      status,
      url: previewUrl,
      metadata: {
        file,
        previewUrl,
      },
    };
  }

  function updateAttachment(attachmentId: string, attachment: AiChatAttachment): void {
    runtime.setAttachments(
      attachments.value.map((item) => {
        if (item.id !== attachmentId) {
          return item;
        }

        return attachment;
      })
    );
  }

  function showAttachmentValidationToast(error: AgentChatAttachmentValidationError): void {
    const messages: Record<AgentChatAttachmentValidationError, string> = {
      'duplicate': t('formCreate.upload.repeatFileTip'),
      'max-count': t('aiChat.attachmentMaxCount', { count: agentChatAttachmentLimits.maxCount }),
      'max-file-size': t('formCreate.advanced.overSize', { size: 10 }),
      'max-total-size': t('aiChat.attachmentMaxTotalSize', { size: 20 }),
      'unsupported-type': t('aiChat.attachmentUnsupportedType'),
    };

    showFailToast(messages[error]);
  }

  function toUploadedAttachment(file: File, id: string, previewUrl?: string): AiChatAttachment {
    const kind = getAgentChatFileKind(file);

    return {
      id,
      name: file.name,
      mimeType: file.type,
      size: file.size,
      kind,
      status: 'done',
      url: kind === 'image' ? previewUrl || `${PreviewPictureUrl}/${id}` : undefined,
      metadata: {
        fileId: id,
        previewUrl: kind === 'image' ? previewUrl : undefined,
      },
    };
  }

  async function addFiles(files: FileList | File[] | null | undefined) {
    const validationResults = await validateAgentChatFiles(Array.from(files ?? []), attachments.value);
    const validFiles = validationResults.filter((result) => result.valid).map((result) => result.file);
    const validationError = validationResults.find((result) => !result.valid)?.error;

    if (validationError) {
      showAttachmentValidationToast(validationError);
    }

    if (!validFiles.length) {
      return;
    }

    const localAttachments = validFiles.map((file) => createLocalAttachment(file));

    runtime.setAttachments([...attachments.value, ...localAttachments]);

    try {
      const res = await uploadAgentChatFile(validFiles);
      const uploadedAttachments = validFiles.map((file, index) =>
        toUploadedAttachment(file, res.data[index], localAttachments[index].metadata?.previewUrl as string | undefined)
      );

      if (uploadedAttachments.some((attachment) => !attachment.id)) {
        throw new Error('Upload response id is empty');
      }

      localAttachments.forEach((localAttachment, index) => {
        updateAttachment(localAttachment.id, uploadedAttachments[index]);
      });
    } catch {
      localAttachments.forEach((localAttachment) => {
        updateAttachment(localAttachment.id, {
          ...localAttachment,
          status: 'error',
        });
      });
    }
  }

  function revokePreviewUrl(attachment: AiChatAttachment | undefined): void {
    const previewUrl = attachment?.metadata?.previewUrl;

    if (typeof previewUrl === 'string') {
      URL.revokeObjectURL(previewUrl);
    }
  }

  function removeAttachment(attachmentId: string): void {
    const attachment = attachments.value.find((item) => item.id === attachmentId);

    revokePreviewUrl(attachment);
    runtime.removeAttachment(attachmentId);
  }

  function handleAttachmentSelect(action: PopoverAction): void {
    showAttachmentPopover.value = false;

    if (action.key === 'image') {
      imageInputRef.value?.click();
      return;
    }

    fileInputRef.value?.click();
  }

  function resetFileInput(input: HTMLInputElement | null): void {
    if (input) {
      input.value = '';
    }
  }

  async function handleFileInputChange(event: Event) {
    const input = event.target as HTMLInputElement;

    await addFiles(input.files);
    resetFileInput(input);
  }

  async function handleSubmit(): Promise<void> {
    if (!canSubmit.value) return;
    const content = composerValue.value.trim();
    const submitPayload: AiComposerSubmitPayload = {
      content,
      attachments: [...attachments.value],
      options: { model: props.model ?? undefined, context: context.value },
    };

    if (isEditing.value) {
      await runtime.submitEditMessage({ model: props.model ?? undefined });
    } else if (props.submitMode === 'emit') {
      emit('submit', submitPayload);
    } else {
      await runtime.submit(submitPayload);
    }
  }

  function handleEnter(event: KeyboardEvent) {
    if (event.shiftKey || composing.value || event.isComposing || event.keyCode === 229) return;
    event.preventDefault();
    if (!event.repeat) handleSubmit();
  }

  // 在浏览器修改文本之前拦截单次输入，保留光标两侧的草稿和邮箱中的 @。
  function handleReferenceInput(event: InputEvent) {
    if (isEditing.value || event.isComposing || !event.cancelable || event.inputType !== 'insertText') return;
    if (event.data !== '@' && event.data !== '＠') return;
    const { target } = event;
    if (!(target instanceof HTMLTextAreaElement)) return;
    if (/[a-zA-Z0-9._+-]$/.test(target.value.slice(0, target.selectionStart))) return;
    event.preventDefault();
    showPicker.value = true;
  }

  function updateKeyboardInset() {
    const viewport = window.visualViewport;
    if (!viewport || textarea.value !== document.activeElement) return;
    const overlap = window.innerHeight - viewport.height - viewport.offsetTop;
    keyboardInset.value = overlap > 80 ? Math.round(overlap) : 0;
  }

  function handleFocus(event: Event) {
    if (event.target instanceof HTMLTextAreaElement) textarea.value = event.target;
    updateKeyboardInset();
  }

  function handleBlur() {
    composing.value = false;
    keyboardInset.value = 0;
  }

  if (window.visualViewport) {
    useEventListener(window.visualViewport, 'resize', updateKeyboardInset);
    useEventListener(window.visualViewport, 'scroll', updateKeyboardInset);
  }

  function focusAtEnd() {
    // 移动端软键盘需要在用户操作回调内同步聚焦，待表单渲染后再定位光标。
    composerFieldRef.value?.focus();
    nextTick(() => {
      const input = textarea.value;
      if (!input || input !== document.activeElement) return;
      input.setSelectionRange(input.value.length, input.value.length);
      input.scrollTop = input.scrollHeight;
    });
  }

  function applyPrompt(key: string) {
    usePrompt(key);
    if (
      key === 'emptyCustomerLookup' &&
      !runtime.state.selectedMcps.value.length &&
      canReference('customer', hasPermission, useAppStore().moduleConfigList)
    ) {
      showPicker.value = true;
      return;
    }
    focusAtEnd();
  }

  function acceptSuggestion() {
    if (!showSuggestion.value) return;
    accept();
    focusAtEnd();
  }

  defineExpose({ applyPrompt });

  watch(
    references,
    () => {
      if (showPicker.value) restoreFocus = true;
    },
    { flush: 'sync' }
  );
  watch(
    showPicker,
    (visible) => {
      if (visible) {
        restoreFocus = textarea.value === document.activeElement;
        composerFieldRef.value?.blur();
      } else if (restoreFocus) {
        composerFieldRef.value?.focus();
      }
    },
    { flush: 'sync' }
  );
  watch(isEditing, (editing) => {
    if (editing) focusAtEnd();
  });
</script>

<style scoped lang="less">
  .ai-mobile-composer {
    padding-bottom: max(12px, env(safe-area-inset-bottom));
  }
  .ai-mobile-composer__button {
    flex: none;
    width: 36px;
    height: 36px;
    border: 0;
    color: var(--text-n10);
    background: var(--primary-8);
  }
  :deep(.van-popover__wrapper) {
    display: flex;
    align-items: center;
  }
</style>
