<template>
  <div ref="itemRef" class="custom-form-menu-item flex items-center gap-[4px]">
    <span v-if="!collapsed" class="custom-form-drag shrink-0 cursor-move">
      <CrmIcon type="iconicon_move" class="text-[var(--text-n4)]" />
    </span>
    <n-ellipsis class="min-w-0 flex-1" :tooltip="{ delay: 300, placement: 'top' }">{{ form.name }}</n-ellipsis>
    <div v-if="form.isAdmin" class="form-actions" :class="{ 'form-actions-open': moreVisible }" @click.stop>
      <CrmMoreAction :options="actions" trigger="click" @select="handleAction" @update-show="moreVisible = $event" />
    </div>
  </div>
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { NEllipsis, useMessage } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import type { CustomFormItem } from '@lib/shared/models/customForm';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmMoreAction from '@/components/pure/crm-more-action/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';

  import { deleteCustomForm, disableCustomForm, enableCustomForm } from '@/api/modules';
  import useModal from '@/hooks/useModal';

  import useCustomFormMenu from '../useCustomFormMenu';

  const props = defineProps<{ form: CustomFormItem; collapsed: boolean }>();
  const { t } = useI18n();
  const route = useRoute();
  const Message = useMessage();
  const { openModal } = useModal();
  const { activeForm, loadFormList, selectForm, openConfig, forms } = useCustomFormMenu();
  const moreVisible = ref(false);
  const itemRef = ref<HTMLElement>();

  watchPostEffect(() => {
    if (!props.collapsed && activeForm.value?.id === props.form.id) {
      itemRef.value?.closest('[role="menuitem"]')?.scrollIntoView({ block: 'nearest' });
    }
  });

  const actions = computed<ActionsItem[]>(() => [
    props.form.enable ? { label: t('common.close'), key: 'disable' } : { label: t('common.enable'), key: 'enable' },
    { label: t('common.edit'), key: 'edit' },
    { label: t('org.addMember'), key: 'addMember' },
    { type: 'divider' },
    { label: t('common.delete'), key: 'delete', danger: true },
  ]);

  function handleDelete(form: CustomFormItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(form.name) }),
      content: t('customForm.deleteFormTip'),
      positiveText: t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        await deleteCustomForm(form.id);
        Message.success(t('common.deleteSuccess'));
        const currentPath = route.fullPath;
        const deletedCurrent = activeForm.value?.id === form.id;
        const loaded = await loadFormList();
        if (loaded && deletedCurrent && currentPath === route.fullPath && !activeForm.value) {
          await selectForm(forms.value[0]?.id, true);
        }
      },
    });
  }

  async function handleAction({ key }: ActionsItem) {
    const { form } = props;
    if (!form.isAdmin) return;
    switch (key) {
      case 'edit':
      case 'addMember':
        await openConfig(form.id, key === 'edit' ? 'design' : 'memberPermission');
        break;
      case 'delete':
        handleDelete(form);
        break;
      case 'disable':
        openModal({
          type: 'error',
          title: t('common.confirmClose'),
          content: t('customForm.closeFormTip'),
          positiveText: t('common.confirmClose'),
          negativeText: t('common.cancel'),
          onPositiveClick: async () => {
            await disableCustomForm(form.id);
            Message.success(t('common.closeSuccess'));
            await loadFormList();
          },
        });
        break;
      case 'enable':
        try {
          await enableCustomForm(form.id);
          Message.success(t('common.enableSuccess'));
          await loadFormList();
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
        break;
      default:
        break;
    }
  }
</script>

<style scoped lang="less">
  .custom-form-menu-item {
    .custom-form-drag {
      visibility: hidden;
    }
    .form-actions {
      display: none;
      line-height: 1;
      &.form-actions-open {
        display: flex;
      }
    }
    &:hover {
      .custom-form-drag {
        visibility: visible;
      }
      .form-actions {
        display: flex;
      }
    }
  }
  :global(.n-dropdown .custom-form-menu-item) {
    width: 220px;
  }
</style>
