<template>
  <CrmDrawer
    v-model:show="visible"
    :width="drawerWidth"
    :footer="false"
    :closable="false"
    :close-on-esc="false"
    :loading="loading"
    header-class="crm-form-drawer-header"
    body-content-class="!p-0"
  >
    <template #header>
      <div class="flex items-center justify-between">
        {{ formCreateTitle }}
        <n-button class="p-[8px]" quaternary @click="handleBack">
          <CrmIcon type="iconicon_close" :size="18" />
        </n-button>
      </div>
    </template>
    <CrmFormCreate
      v-if="visible"
      ref="formCreateRef"
      v-model:loading="loading"
      v-model:unsaved="unsaved"
      :source-id="props.sourceId"
      :form-key="props.formKey"
      :need-init-detail="props.needInitDetail"
      :initial-source-name="props.initialSourceName"
      :other-save-params="props.otherSaveParams"
      :is-edit="needInitDetail"
      :link-form-info="props.linkFormInfo"
      :link-form-key="props.linkFormKey"
      :link-scenario="props.linkScenario"
      :customFormId="props.customFormId"
      class="!pt-[16px]"
      @cancel="handleBack"
      @saved="handleSaved"
      @review="handleReview"
      @init="handleFormInit"
      @refresh="handleStatisticRefreshed"
    />
  </CrmDrawer>
</template>

<script setup lang="ts">
  import { NButton } from 'naive-ui';

  import { FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { FormViewSize } from '@lib/shared/models/system/module';

  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import useModal from '@/hooks/useModal';

  const CrmFormCreate = defineAsyncComponent(() => import('@/components/business/crm-form-create/index.vue'));

  const props = defineProps<{
    sourceId?: string;
    formKey: FormDesignKeyEnum;
    needInitDetail?: boolean; // 是否需要初始化详情
    initialSourceName?: string; // 初始化详情时的名称
    otherSaveParams?: Record<string, any>;
    linkFormInfo?: Record<string, any>; // 关联表单信息
    linkFormKey?: FormDesignKeyEnum;
    linkScenario?: FormLinkScenarioEnum; // 关联表单场景
    customFormId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'saved', res: any, isUpdateReview?: boolean, isContinue?: boolean): void;
    (e: 'review', res: any): void;
  }>();

  const { t } = useI18n();
  const { openModal } = useModal();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const formCreateTitle = ref('');
  const formViewSize = ref<FormViewSize>('large');
  const loading = ref(false);
  const unsaved = ref(false);

  const drawerWidth = computed(() => {
    switch (formViewSize.value) {
      case 'small':
        return '50%';
      case 'medium':
        return '75%';
      case 'large':
      default:
        return '100%';
    }
  });

  function showUnsavedLeaveTip() {
    openModal({
      type: 'warning',
      title: t('common.unSaveLeaveTitle'),
      content: t('common.editUnsavedLeave'),
      positiveText: t('common.confirm'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        visible.value = false;
      },
    });
  }

  function handleFormInit(title: string, viewSize?: FormViewSize) {
    formCreateTitle.value = title;
    formViewSize.value = viewSize || 'large';
  }

  function handleBack() {
    if (!loading.value) {
      if (unsaved.value) {
        showUnsavedLeaveTip();
      } else {
        visible.value = false;
      }
    }
  }

  function handleSaved(isContinue: boolean, res: any, isUpdateReview?: boolean) {
    visible.value = isContinue;
    emit('saved', res, isUpdateReview, isContinue);
  }

  function handleStatisticRefreshed() {
    // 统计值已经由刷新接口持久化，复用既有保存回调以刷新各业务模块的列表或详情。
    emit('saved', { id: props.sourceId });
  }

  function handleReview(res: any) {
    emit('review', res);
    visible.value = false;
  }
</script>

<style lang="less">
  .crm-form-drawer-header {
    padding: 12px 16px !important;
    .n-drawer-header__main {
      max-width: 100%;
      .crm-form-drawer-title {
        --n-border: none !important;
        --n-border-hover: none !important;
        --n-border-focus: none !important;
        --n-box-shadow-focus: none !important;

        min-width: 80px;
        border-bottom: 2px solid var(--text-n8);
      }
    }
  }
</style>
