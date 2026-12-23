<template>
  <CrmDrawer v-model:show="show" resizable no-padding :footer="false" :title="sourceName" :view-size="formViewSize">
    <template #titleLeft>
      <CrmApprovalStatus
        v-if="showApprovalStatus"
        :status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
        hide-if-no-status
      />
    </template>
    <template #titleRight>
      <CrmOperationButton
        class="gap-[12px]"
        :group-list="detailActions.groupList"
        :more-list="detailActions.moreList"
        :not-show-divider="true"
        @pop-update="handleTransferPopUpdate"
        @select="handleSelect"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
        </template>
        <template #transferPopContent>
          <TransferForm ref="transferFormRef" v-model:form="transferForm" class="mt-[16px] w-[320px]" />
        </template>
      </CrmOperationButton>
    </template>
    <div class="h-full bg-[var(--text-n9)] p-[16px]">
      <CrmCard v-if="showDetailTabs" no-content-padding hide-footer auto-height class="mb-[16px]">
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="line">
          <template #suffix>
            <CrmTabSetting
              v-if="showDetailTabs"
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.LEAD}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 64 : 0" no-content-padding>
        <div v-show="activeTab === FormDesignKeyEnum.LEAD" class="h-full overflow-hidden">
          <CrmApprovalDetail
            v-if="show"
            :comment-mention-id="props.commentMentionId"
            :refresh-key="refreshKey"
            :form-key="FormDesignKeyEnum.LEAD"
            :source-id="sourceId"
            :approval-status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
            left-loading
            @saveApproval="handleSaveApproval"
            @delete-approved="closeAndRefresh()"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="descriptionRef"
                :form-key="FormDesignKeyEnum.LEAD"
                :source-id="sourceId"
                :refresh-key="refreshKey"
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="!hasApprovalScopedPermission(detailInfo, ['CLUE_MANAGEMENT:UPDATE'])"
                @init="handleDescriptionInit"
                @open-customer-detail="emit('openCustomerDrawer', $event)"
                @refresh="emit('refresh')"
                @saved="handleSaved"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <FollowDetail
          v-if="['followRecord', 'followPlan'].includes(activeTab)"
          :active-type="(activeTab as 'followRecord' | 'followPlan')"
          wrapper-class="h-full"
          virtual-scroll-height="calc(100vh - 254px)"
          :follow-api-key="FormDesignKeyEnum.LEAD"
          :initial-source-name="sourceName"
          :show-add="hasAnyPermission(['CLUE_MANAGEMENT:UPDATE'])"
          :source-id="sourceId"
          :show-action="showAction"
          :parentFormKey="FormDesignKeyEnum.LEAD"
        />
        <div v-else-if="activeTab === 'headRecord'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <CrmHeaderTable
              :form-key="FormDesignKeyEnum.LEAD_POOL"
              :source-id="sourceId"
              :load-list-api="getLeadHeaderList"
            />
          </Suspense>
        </div>
        <Suspense v-else-if="activeTab === 'transformRecord'">
          <transformRecord :resource-id="sourceId" />
        </Suspense>
        <CrmChangeRecord
          v-else-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="sourceId"
          :approval-task-id="props.approvalTaskId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.LEAD, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense><component :is="item.table.component" v-bind="item.table.props" hideBoard /></Suspense>
          </div>
        </template>
      </CrmCard>
    </div>
    <CrmFormCreateDrawer
      v-model:visible="formCreateDrawerVisible"
      :form-key="FormDesignKeyEnum.LEAD"
      :source-id="sourceId"
      need-init-detail
      @saved="handleSaved"
      @review="handleFormReview"
    />
  </CrmDrawer>
  <CrmMoveModal
    v-model:show="showMoveModal"
    :reason-key="ReasonTypeEnum.LEAD_POOL_RS"
    :source-id="sourceId"
    :name="sourceName"
    type="warning"
    @refresh="handleMovedSuccess"
  />
  <convertLeadModal
    v-model:show="showConvertLeadModal"
    :lead-id="sourceId"
    @success="emit('remove')"
    @finish="show = false"
  />
</template>

<script setup lang="ts">
  import { NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import type { CollaborationType, TransferParams } from '@lib/shared/models/customer';
  import type { LeadListItem } from '@lib/shared/models/lead';
  import type { FormConfig, FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import { useAiDetailContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import ApprovalFieldEditor from '@/components/business/crm-approval/components/approvalFieldEditor.vue';
  import CrmApprovalDetail from '@/components/business/crm-approval/components/crm-approval-detail.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import FollowDetail from '@/components/business/crm-follow-detail/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmHeaderTable from '@/components/business/crm-header-table/index.vue';
  import CrmMoveModal from '@/components/business/crm-move-modal/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import convertLeadModal from './convertLeadModal.vue';
  import transformRecord from './transformRecord.vue';

  import { batchTransferLead, deleteLead, getChangeLogList, getLeadHeaderList } from '@/api/modules';
  import { defaultTransferForm } from '@/config/opportunity';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import { hasAnyPermission } from '@/utils/permission';

  const props = defineProps<{
    detail?: Partial<LeadListItem>;
    approvalTaskId?: string;
    commentMentionId?: string;
  }>();

  const show = defineModel<boolean>('show', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([show, () => props.detail?.id]);

  const emit = defineEmits<{
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'saved', res: any): void;
    (e: 'remove'): void;
    (e: 'openCustomerDrawer', params: { customerId: string; inCustomerPool: boolean; poolId: string }): void;
  }>();

  const { openModal } = useModal();
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();
  const { t } = useI18n();
  const Message = useMessage();

  const sourceId = computed(() => props.detail?.id ?? '');
  const sourceName = ref('');
  const detailInfo = ref<Record<string, any>>({});
  const refreshKey = ref(0);
  const formConfig = ref<FormConfig>();
  const formCreateDrawerVisible = ref(false);

  const transferForm = ref<TransferParams>({
    ...defaultTransferForm,
  });
  const transferLoading = ref(false);

  function closeAndRefresh() {
    show.value = false;
    emit('refresh');
  }

  // 转移
  const transferFormRef = ref<InstanceType<typeof TransferForm>>();

  function resetTransferForm() {
    transferForm.value = { ...defaultTransferForm };
  }

  function handleTransferPopUpdate(key: string, visible: boolean) {
    if (key === 'transfer' && visible) {
      resetTransferForm();
    }
  }

  // 移入线索池
  const showMoveModal = ref(false);
  function handleMoveToLeadPool() {
    showMoveModal.value = true;
  }

  // 转换
  const showConvertLeadModal = ref(false);
  function handleConvert() {
    showConvertLeadModal.value = true;
  }

  const showAction = computed(() => hasAnyPermission(['CLUE_MANAGEMENT:UPDATE']));

  const isConverted = computed(() =>
    Boolean(props.detail?.transitionType && ['CUSTOMER'].includes(props.detail.transitionType))
  );

  const leadDataActionMap = computed<Record<string, ActionsItem>>(() => ({
    edit: {
      label: t('common.edit'),
      key: 'edit',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CLUE_MANAGEMENT:UPDATE'],
    },
    convert: {
      label: t('lead.convert'),
      key: 'convert',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CLUE_MANAGEMENT:UPDATE'],
    },
    moveIntoLeadPool: {
      label: t('lead.moveIntoLeadPool'),
      key: 'moveIntoLeadPool',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CLUE_MANAGEMENT:RECYCLE'],
    },
    transfer: {
      label: t('common.transfer'),
      key: 'transfer',
      permission: ['CLUE_MANAGEMENT:TRANSFER'],
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      popConfirmProps: {
        loading: transferLoading.value,
        title: t('common.transfer'),
        positiveText: t('common.confirm'),
        iconType: 'primary',
      },
      popSlotName: 'transferPopTitle',
      popSlotContent: 'transferPopContent',
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: ['CLUE_MANAGEMENT:DELETE'],
      danger: true,
    },
  }));

  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    updateExecute,
    deleteExecute,
    approvalPermissionReady,
    hasApprovalScopedPermission,
  } = useApprovalOperation<Record<string, any>>({
    formType: FormDesignKeyEnum.LEAD,
    dataActionMap: () => leadDataActionMap.value,
    isDetail: true,
    shouldUseRolePermissionOnly: () => isConverted.value,
    forceMoreActionKeys: ['transfer'],
  });

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.LEAD,
  });

  function handleTransfer() {
    transferFormRef.value?.formRef?.validate(async (error) => {
      if (!error) {
        try {
          const extraParams = await getUpdateReviewExtraParams(
            Boolean(detailInfo.value?.approved && updateExecute.value)
          );
          if (extraParams === false) {
            return;
          }

          transferLoading.value = true;
          await batchTransferLead({
            ...transferForm.value,
            ids: [sourceId.value],
            ...extraParams,
          });
          Message.success(t('common.transferSuccess'));
          resetTransferForm();
          closeAndRefresh();
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          transferLoading.value = false;
        }
      }
    });
  }

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (isConverted.value) {
      return {
        groupList: [],
        moreList: [],
      };
    }

    const detailAction = resolveRowOperation(detailInfo.value);

    return {
      ...detailAction,
      groupList: detailAction.groupList.map((e) => ({
        ...e,
        text: false,
        ghost: true,
        class: 'n-btn-outline-primary',
      })),
    };
  });

  // tab
  const activeTab = ref<string>(FormDesignKeyEnum.LEAD);
  const staticTabList: TabContentItem[] = [
    {
      name: 'followRecord',
      tab: t('crmFollowRecord.followRecord'),
      enable: true,
      permission: ['FOLLOW_RECORD:READ'],
      internalKey: 'CLUE_FOLLOW_RECORD',
    },
    {
      name: 'followPlan',
      tab: t('common.plan'),
      enable: true,
      permission: ['FOLLOW_PLAN:READ'],
      internalKey: 'CLUE_FOLLOW_PLAN',
    },
    {
      name: 'headRecord',
      tab: t('common.headRecord'),
      enable: true,
      internalKey: 'CLUE_OWNER_RECORD',
    },
    {
      name: 'transformRecord',
      tab: t('common.transformRecord'),
      enable: true,
      internalKey: 'CLUE_TRANSITION_RECORD',
    },
    {
      name: 'changeRecord',
      tab: t('common.changeRecord'),
      enable: true,
      internalKey: 'CHANGE_LOG',
    },
  ];
  const { availableDetailTabIds } = useFormDetailTabAvailability(formConfig, FormDesignKeyEnum.LEAD);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    formConfig,
    staticTabList,
    availableDetailTabIds,
    { name: FormDesignKeyEnum.LEAD, tab: t('crmFormDesign.clue'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.detail?.id, FormDesignKeyEnum.LEAD);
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

  watch(
    () => tabList.value,
    (list) => {
      if (!list.some((item) => item.name === activeTab.value)) {
        activeTab.value = list[0]?.name as string;
      }
    }
  );

  const descriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();

  function handleMovedSuccess() {
    show.value = false;
    // 移入线索池可能移除最后一条审批中数据；通知列表重新获取审批配置以更新状态列显隐。
    emit('approvalSuccess');
    emit('remove');
  }

  const formViewSize = ref<FormViewSize>('large');
  const setAiRecord = useAiDetailContext(
    'lead',
    show,
    () => sourceId.value,
    () => approvalPermissionReady.value && hasApprovalScopedPermission(detailInfo.value, ['CLUE_MANAGEMENT:READ'])
  );
  function handleSaved(res?: any, isUpdateReview?: boolean) {
    if (isUpdateReview) {
      refreshKey.value += 1;
    }
    refreshKey.value += 1;
    emit('saved', res);
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => handleSaved(res),
    });
  }

  function handleReview() {
    reviewByResourceId(sourceId.value, {
      onSuccess: handleSaved,
    });
  }

  function handleRevoke() {
    revokeByResourceId(sourceId.value, {
      onSuccess: async () => {
        await initApprovalPermission();
        emit('approvalSuccess');
        handleSaved();
      },
    });
  }

  // 删除
  function handleDelete() {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(sourceName.value) }),
      content: t('lead.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteLead(sourceId.value);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          emit('remove');
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      },
    });
  }

  function handleSelect(key: string) {
    switch (key) {
      case 'edit':
        formCreateDrawerVisible.value = true;
        break;
      case 'review':
        handleReview();
        break;
      case 'revoke':
        handleRevoke();
        break;
      case 'pop-transfer':
        handleTransfer();
        break;
      case 'delete':
        handleDelete();
        break;
      case 'convert':
        handleConvert();
        break;
      case 'moveIntoLeadPool':
        handleMoveToLeadPool();
        break;
      default:
        break;
    }
  }

  async function handleSaveApproval(callback: () => Promise<any>, _hasFieldPermission: boolean) {
    await callback();
    emit('approvalSuccess');
    handleSaved();
  }

  function handleDescriptionInit(
    _collaborationType?: CollaborationType,
    _sourceName?: string,
    detail?: Record<string, any>,
    config?: FormConfig
  ) {
    sourceName.value = _sourceName || '';
    detailInfo.value = detail ?? {};
    setAiRecord(detail);
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
  }

  watch(
    () => show.value,
    (val) => {
      if (val) {
        initApprovalPermission();
      } else {
        detailInfo.value = {};
      }
    },
    { immediate: true }
  );
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.LEAD,
    resourceId: () => props.detail?.id || '',
    active: () => activeTab.value === FormDesignKeyEnum.LEAD,
    refresh: () => descriptionRef.value?.refreshFormDescription(),
  });
</script>
