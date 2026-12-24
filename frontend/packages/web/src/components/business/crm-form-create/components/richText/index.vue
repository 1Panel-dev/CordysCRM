<template>
  <n-modal
    v-model:show="expanded"
    :auto-focus="false"
    @after-enter="editable && editor?.commands.focus()"
    @after-leave="editable && editor?.commands.focus()"
  >
    <div ref="fullscreenHost" class="crm-full-modal crm-rich-text-expanded" role="dialog" :aria-label="label" />
  </n-modal>
  <Teleport :to="fullscreenHost || 'body'" :disabled="!expanded || !fullscreenHost">
    <div
      class="w-full"
      :class="{
        'min-w-[32px]': collapsedToolbar,
        'min-w-0': !collapsedToolbar,
        'rounded-[var(--border-radius-small)] border border-[var(--text-n7)]': !expanded && !readonly,
        'crm-rich-text-disabled': disabled,
      }"
    >
      <div v-if="collapsedToolbar" class="border-b border-[var(--text-n7)]">
        <n-button
          block
          quaternary
          class="!px-0"
          :disabled="disabled && !hasContent"
          :title="t('crmFormCreate.richText.fullscreen')"
          :aria-label="`${label} ${t('crmFormCreate.richText.fullscreen')}`"
          aria-haspopup="dialog"
          @mousedown.prevent
          @click="expanded = true"
        >
          <CrmIcon type="iconicon_fullsreen" :size="16" />
        </n-button>
      </div>
      <div v-else-if="expanded && disabled" class="flex justify-end p-[8px]">
        <n-button quaternary @click="expanded = false">{{ t('crmFormCreate.richText.exitFullscreen') }}</n-button>
      </div>
      <div v-else-if="editor && !readonly" :inert="disabled">
        <RichTextToolbar
          :key="String(disabled)"
          :editor="editor"
          :expanded="expanded"
          @toggle-expand="expanded = !expanded"
          @select-image="fileInput?.click()"
        />
      </div>
      <input
        ref="fileInput"
        type="file"
        :accept="imageTypes.join(',')"
        :disabled="!editable"
        multiple
        hidden
        @change="onFileSelect"
      />
      <div
        class="relative"
        :class="{ 'py-[8px]': !readonly, 'px-[12px]': !readonly && !collapsedToolbar, 'px-[4px]': collapsedToolbar }"
      >
        <div
          v-if="!readonly && showPlaceholder"
          class="pointer-events-none absolute inset-y-[8px] overflow-hidden break-words"
          :class="collapsedToolbar ? 'inset-x-[4px]' : 'inset-x-[12px]'"
          :style="{ color: disabled ? themeVars.placeholderColorDisabled : themeVars.placeholderColor }"
          aria-hidden="true"
        >
          {{ placeholder || t('crmFormCreate.richText.placeholder') }}
        </div>
        <n-image-group :render-toolbar="renderImageToolbar">
          <EditorContent
            v-if="editor && (!readonly || hasContent)"
            :editor="editor"
            :class="{ 'crm-rich-text-input': !readonly }"
          />
          <span v-else-if="readonly">-</span>
        </n-image-group>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
  import {
    type ImageGroupRenderToolbar,
    NButton,
    NImageGroup,
    NModal,
    uploadDownload,
    useMessage,
    useThemeVars,
  } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { useRichTextContent } from '@lib/shared/hooks/useRichTextContent';
  import { readRichText } from '@lib/shared/method/richText';
  import { richTextFieldLimits, type RichTextImageUploadParams } from '@lib/shared/models/richText';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import ImageNode from './imageNode.vue';
  import RichTextToolbar from './toolbar.vue';

  import { uploadRichTextImage } from '@/api/modules';

  import { history } from '@tiptap/pm/history';
  import { EditorContent, useEditor, VueNodeViewRenderer } from '@tiptap/vue-3';

  const props = defineProps<{
    value?: unknown;
    uploadParams?: RichTextImageUploadParams;
    approvalTaskId?: string;
    readonly?: boolean;
    disabled?: boolean;
    collapsed?: boolean;
    label: string;
    placeholder?: string;
  }>();
  const emit = defineEmits<{ (e: 'change', value: string): void }>();

  const { t } = useI18n();
  const message = useMessage();
  const themeVars = useThemeVars();
  const editable = computed(() => !props.readonly && !props.disabled);

  const expanded = ref(false); // 是否是全屏
  const collapsedToolbar = computed(() => props.collapsed && !expanded.value);
  const fullscreenHost = ref<HTMLElement>();
  const fileInput = ref<HTMLInputElement>();
  const {
    showPlaceholder,
    hasContent,
    hasTextOrImage,
    pendingCount,
    failedCount,
    extensions,
    syncCounts,
    serialize,
    insertImages,
    finishUploadedImages,
    clearUploads,
    handleImagePaste,
    imageTypes,
  } = useRichTextContent({
    imageView: VueNodeViewRenderer(ImageNode),
    approvalTaskId: () => props.approvalTaskId ?? props.uploadParams?.approvalTaskId,
    upload: async (file) => {
      if (!props.uploadParams) throw new Error('Missing rich text upload parameters');
      return (await uploadRichTextImage(file, props.uploadParams)).data?.previewUrl;
    },
    invalidImage: (reason) =>
      message.warning(
        reason === 'type'
          ? t('crmFormCreate.advanced.typeNotValid')
          : t('crmFormCreate.advanced.overSize', { size: `${richTextFieldLimits.imageSizeMb}MB` })
      ),
  });

  function downloadPreviewImage(event: MouseEvent) {
    event.stopPropagation();
    // 图片组切换后，使用预览层当前的 Blob 地址，复用已鉴权的图片内容。
    const toolbarButton = event.currentTarget as HTMLButtonElement;
    const src = toolbarButton.closest('.n-image-preview-container')?.querySelector('img')?.src;
    if (src?.startsWith('blob:')) uploadDownload(src, props.label || t('crmFormCreate.richText.image'));
  }

  const renderImageToolbar: ImageGroupRenderToolbar = ({ nodes }) => [
    nodes.prev,
    nodes.next,
    nodes.rotateCounterclockwise,
    nodes.rotateClockwise,
    nodes.resizeToOriginalSize,
    nodes.zoomOut,
    nodes.zoomIn,
    h('button', { 'type': 'button', 'aria-label': t('common.download'), 'onClickCapture': downloadPreviewImage }, [
      nodes.download,
    ]),
    nodes.close,
  ];

  const editor = useEditor({
    content: readRichText(props.value),
    editable: editable.value,
    extensions,
    editorProps: {
      attributes: () => ({
        'class': 'crm-rich-text-content outline-none',
        'aria-label': props.label,
        'aria-multiline': 'true',
        'aria-readonly': String(!editable.value),
        'role': 'textbox',
      }),
      handlePaste(_view, event, slice) {
        return handleImagePaste(editor.value, event, slice);
      },
    },
    onCreate: ({ editor: instance }) => syncCounts(instance),
    onUpdate: ({ editor: instance }) => {
      // 补写预览路径会触发下一次更新，由那次更新统一同步表单值。
      if (finishUploadedImages(instance)) return;
      syncCounts(instance);
      const value = serialize(instance);
      if (value !== (props.value || '')) emit('change', value);
    },
  });

  watch(
    () => props.value,
    (value) => {
      const instance = editor.value;
      // 表单回传刚收到的 change 值时，保留当前选区和上传中的占位。
      if (!instance || (value || '') === serialize(instance)) return;
      clearUploads();
      // 外部载入的新值开启一段新的历史，例如保存并继续后的空白表单。
      instance.unregisterPlugin('history');
      instance.commands.setContent(readRichText(value) ?? '', { emitUpdate: false });
      instance.registerPlugin(history());
      syncCounts(instance);
    }
  );
  watch(editable, (canEdit) => {
    editor.value?.setEditable(canEdit, false);
    if (!canEdit) expanded.value = false;
  });

  function onFileSelect(event: Event) {
    const input = event.target as HTMLInputElement;
    if (editor.value) insertImages(editor.value, Array.from(input.files ?? []));
    input.value = '';
  }

  // 动态表单在提交时读取上传状态和必填校验所需的内容状态。
  defineExpose({ pendingCount, failedCount, hasTextOrImage });
</script>

<style lang="less" scoped>
  .crm-rich-text-disabled {
    color: v-bind('themeVars.textColorDisabled');
    background-color: v-bind('themeVars.inputColorDisabled');
    :deep(.n-button) {
      color: inherit;
      background-color: transparent;
      opacity: 1;
    }
    :deep([inert] .n-button:disabled) {
      background-color: transparent !important;
    }
    :deep(.crm-rich-text-content) {
      -webkit-text-fill-color: v-bind('themeVars.textColorDisabled');
    }
  }
  .crm-rich-text-expanded {
    overflow: auto;
    margin: 0;
    width: 100%;
    height: 100dvh;
    background: var(--text-n10);
  }
  .crm-rich-text-input :deep(.crm-rich-text-content) {
    min-height: 96px;
  }
  :deep(.crm-rich-text-content) {
    overflow-wrap: anywhere;
    &[contenteditable='true']:focus:has(.crm-image-caret-after) {
      caret-color: transparent;
      .crm-image-caret-after {
        position: relative;
        &::after {
          position: absolute;
          inset-inline-end: -1px;
          bottom: 0;
          width: 1px;
          height: 1em;
          background-color: currentcolor;
          pointer-events: none;
          content: '';
          animation: crm-image-caret-blink 1s step-end infinite;
          @media (prefers-reduced-motion: reduce) {
            animation: none;
          }
        }
      }
    }
    h1,
    h2,
    h3,
    h4,
    h5,
    h6 {
      margin-block: 0.5em 0.25em;
      font-weight: 600;
      line-height: 1.35;
    }
    h1 {
      font-size: 1.75em;
    }
    h2 {
      font-size: 1.5em;
    }
    h3 {
      font-size: 1.25em;
    }
    h4 {
      font-size: 1.125em;
    }
    h5 {
      font-size: 1em;
    }
    h6 {
      font-size: 0.875em;
    }
    ul {
      padding-inline-start: 1.5em;
      list-style-type: disc;
    }
    ol {
      padding-inline-start: 1.5em;
      list-style-type: decimal;
      ol > li::marker {
        content: counters(list-item, '.') '. ';
      }
    }
    ul[data-type='taskList'] {
      padding-inline-start: 0;
      list-style: none;
      > li {
        display: flex;
        align-items: baseline;
        gap: 8px;
        > label {
          flex: none;
        }
        > div {
          flex: 1;
          min-width: 0;
        }
      }
      ul[data-type='taskList'] {
        padding-inline-start: 1em;
      }
    }
    hr {
      margin-block: 12px;
      border-top: 1px solid var(--text-n7);
    }
    a {
      text-decoration: underline;
      color: var(--primary-8);
    }
  }
  @keyframes crm-image-caret-blink {
    50% {
      opacity: 0;
    }
  }
</style>
