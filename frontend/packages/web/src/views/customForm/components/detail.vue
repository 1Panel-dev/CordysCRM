<template>
  <CrmDrawer
    v-model:show="visible"
    resizable
    no-padding
    :width="800"
    :footer="false"
    :title="title"
    :view-size="formViewSize"
  >
    <template #titleLeft>
      <CrmApprovalStatus v-if="showApprovalStatus" :status="currentApprovalStatus" hide-if-no-status />
    </template>
    <template #titleRight>
      <CrmOperationButton
        class="gap-[12px]"
        :not-show-divider="true"
        :group-list="detailActions.groupList"
        :more-list="detailActions.moreList"
        @select="handleButtonClick"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
        </template>
      </CrmOperationButton>
    </template>
    <div class="h-full bg-[var(--text-n9)] px-[16px] pt-[16px]">
      <CrmCard v-if="showDetailTabs" no-content-padding hide-footer auto-height class="mb-[16px]">
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="line">
          <template #suffix>
            <CrmTabSetting
              v-if="showDetailTabs"
              :key="props.customFormId"
              :tab-list="enabledDetailTabList"
              :setting-key="`${props.customFormId}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 80 : 0" no-content-padding>
        <div v-show="activeTab === 'customForm'" class="h-full">
          <CrmApprovalDetail
            v-if="visible"
            :comment-mention-id="props.commentMentionId"
            :form-key="props.customFormId"
            :source-id="props.sourceId"
            :refresh-key="detailRefreshKey"
            :approval-task-id="props.approvalTaskId"
            :approval-status="currentApprovalStatus"
            left-loading
            @saveApproval="handleSaveApproval"
            @refresh="handleSavedRefresh"
            @delete-approved="handleDeleteApproved"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="formDescriptionRef"
                :form-key="FormDesignKeyEnum.CUSTOM_FORM"
                :source-id="props.sourceId"
                :column="3"
                :refresh-key="detailRefreshKey"
                refresh-form-config
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="!canUpdateDetail"
                :custom-form-id="props.customFormId"
                @init="handleInit"
                @refresh="emit('refresh')"
                @saved="handleSavedRefresh"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord' && isChangeRecordEnabled"
          :key="props.customFormId"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :approval-task-id="props.approvalTaskId"
          :approval-instance-id="props.approvalInstanceId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(props.customFormId, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense><component :is="item.table.component" v-bind="item.table.props" hideBoard /></Suspense>
          </div>
        </template>
      </CrmCard>
    </div>
  </CrmDrawer>
</template>

<script lang="ts" setup>
  import { NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import type { CollaborationType } from '@lib/shared/models/customer';
  import type { FormConfig, FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import ApprovalFieldEditor from '@/components/business/crm-approval/components/approvalFieldEditor.vue';
  import CrmApprovalDetail from '@/components/business/crm-approval/components/crm-approval-detail.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';

  import { deleteCustomFormData, getChangeLogList } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';

  const props = defineProps<{
    sourceId: string;
    refreshId?: number;
    customFormId: string;
    approvalTaskId?: string;
    approvalInstanceId?: string;
    commentMentionId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'edit', sourceId: string): void;
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'delete'): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([
    visible,
    () => props.sourceId,
    () => props.customFormId,
  ]);

  const { t } = useI18n();
  const { openModal } = useModal();
  const Message = useMessage();
  const title = ref('');
  const formConfig = ref<FormConfig>();
  const formViewSize = ref<FormViewSize>('large');
  const detailInfo = ref<Record<string, any>>();
  const isCurrentDetail = (detail?: Record<string, any>) => !detail?.id || detail.id === props.sourceId;
  const currentDetailInfo = computed(() => (isCurrentDetail(detailInfo.value) ? detailInfo.value : undefined));
  const currentApprovalStatus = computed(() => currentDetailInfo.value?.approvalStatus ?? ProcessStatusEnum.NONE);
  const refreshKey = ref(0);
  const detailRefreshKey = computed(() => (props.refreshId ?? 0) + refreshKey.value * 1000000);
  const approvalFormKey = computed(() => props.customFormId || '');
  const CUSTOM_FORM_DATA_PERMISSIONS = {
    update: 'CUSTOM_FORM_DATA:UPDATE',
    delete: 'CUSTOM_FORM_DATA:DELETE',
  } as const;
  const customFormActionMap: Record<string, ActionsItem> = {
    edit: {
      label: t('common.edit'),
      key: 'edit',
      permission: [CUSTOM_FORM_DATA_PERMISSIONS.update],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: [CUSTOM_FORM_DATA_PERMISSIONS.delete],
      danger: true,
    },
  };
  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
  } = useApprovalOperation<Record<string, any>>({
    formType: approvalFormKey,
    dataActionMap: customFormActionMap,
    isDetail: true,
    specialActionFilter: (row, actionKeys) => {
      if (row.isAdmin) {
        return actionKeys;
      }

      return actionKeys.filter((key) => !['edit', 'delete'].includes(key));
    },
    ignoreRolePermissionCheck: true,
  });
  const { reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: approvalFormKey,
  });

  function clearCustomFormDataActionPermission(actions: ActionsItem[]) {
    return actions.map((action) => ({
      ...action,
      permission: [],
    }));
  }

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (!currentDetailInfo.value) {
      return { groupList: [], moreList: [] };
    }

    const detailAction = resolveRowOperation(currentDetailInfo.value);
    return {
      ...detailAction,
      groupList: clearCustomFormDataActionPermission(detailAction.groupList).map((e) => ({
        ...e,
        text: false,
        ghost: true,
        class: 'n-btn-outline-primary',
      })),
      moreList: clearCustomFormDataActionPermission(detailAction.moreList),
    };
  });

  function handleInit(type?: CollaborationType, name?: string, detail?: Record<string, any>, config?: FormConfig) {
    if (!isCurrentDetail(detail)) {
      return;
    }

    title.value = name || '';
    detailInfo.value = detail;
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
  }

  const canUpdateDetail = computed(() =>
    currentDetailInfo.value
      ? Boolean(currentDetailInfo.value.isAdmin) &&
        hasApprovalScopedPermission(currentDetailInfo.value, [CUSTOM_FORM_DATA_PERMISSIONS.update])
      : false
  );

  const formDescriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();
  async function handleSavedRefresh() {
    await initApprovalPermission();
    refreshKey.value += 1;
    emit('refresh');
  }

  async function handleSaveApproval(callback: () => Promise<any>, _hasFieldPermission: boolean) {
    await callback();
    emit('approvalSuccess');
    handleSavedRefresh();
  }

  function handleDeleteApproved() {
    visible.value = false;
    emit('refresh');
  }

  const activeTab = ref('customForm');
  const { availableDetailTabIds } = useFormDetailTabAvailability(
    formConfig,
    computed(() => props.customFormId)
  );
  const staticTabList = computed<TabContentItem[]>(() => [
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ]);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    formConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'customForm', tab: t('module.customForm'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const isChangeRecordEnabled = computed(() => enabledDetailTabList.value.some((tab) => tab.name === 'changeRecord'));
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, props.customFormId);
      return table ? [{ tab, table }] : [];
    })
  );
  const settingTabList = ref<TabContentItem[]>([]);
  const tabList = computed<TabContentItem[]>(() =>
    settingTabList.value.length ? settingTabList.value : enabledDetailTabList.value
  );

  function initTabList(list: TabContentItem[]) {
    settingTabList.value = list;
  }

  watch([() => props.sourceId, () => props.customFormId], () => {
    activeTab.value = 'customForm';
  });

  watch(
    [() => visible.value, () => props.sourceId, () => props.customFormId, () => props.refreshId],
    ([isVisible], [wasVisible]) => {
      if (isVisible && wasVisible) {
        refreshKey.value += 1;
      }
    }
  );

  watch(
    () => tabList.value,
    (list) => {
      if (!list.some((item) => item.name === activeTab.value)) {
        activeTab.value = list[0]?.name as string;
      }
    }
  );

  // 删除
  function handleDelete() {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(title.value) }),
      content: t('common.deleteConfirmContent'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteCustomFormData(props.sourceId);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          emit('delete');
          visible.value = false;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleButtonClick(key: string) {
    switch (key) {
      case 'edit':
        emit('edit', props.sourceId);
        break;
      case 'delete':
        handleDelete();
        break;
      case 'review':
        reviewByResourceId(props.sourceId, {
          onSuccess: handleSavedRefresh,
        });
        break;
      case 'revoke':
        revokeByResourceId(props.sourceId, {
          onSuccess: async () => {
            await initApprovalPermission();
            handleSavedRefresh();
          },
        });
        break;
      default:
        break;
    }
  }

  watch(
    [() => visible.value, () => props.customFormId, () => props.sourceId],
    ([isVisible]) => {
      if (isVisible) {
        initApprovalPermission();
      }
    },
    { immediate: true }
  );
  useRelatedDetailRefresh({
    formId: () => props.customFormId,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'customForm',
    refresh: () => formDescriptionRef.value?.initFormDescription(),
  });
</script>
