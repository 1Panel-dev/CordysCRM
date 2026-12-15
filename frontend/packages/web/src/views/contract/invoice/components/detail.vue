<template>
  <CrmDrawer
    v-model:show="visible"
    :title="detailInfo?.name"
    resizable
    no-padding
    :width="800"
    :footer="false"
    :view-size="formViewSize"
  >
    <template #titleLeft>
      <div class="text-[14px] font-normal">
        <CrmApprovalStatus
          v-if="showApprovalStatus"
          :status="detailInfo?.approvalStatus ?? ProcessStatusEnum.NONE"
          hide-if-no-status
        />
      </div>
    </template>
    <template v-if="!props.readonly" #titleRight>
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
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.INVOICE}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 80 : 0" no-content-padding>
        <div v-show="activeTab === 'invoice'" class="h-full">
          <CrmApprovalDetail
            v-if="visible"
            :comment-mention-id="props.commentMentionId"
            :form-key="FormDesignKeyEnum.INVOICE"
            :source-id="props.sourceId"
            :refresh-key="approvalDetailRefreshKey"
            :approval-status="detailInfo?.approvalStatus"
            :readonly="props.readonly"
            left-loading
            @save-approval="handleSaveApproval"
            @delete-approved="handleDeleteApproved"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="formDescriptionRef"
                :form-key="FormDesignKeyEnum.INVOICE"
                :description-form-key="FormDesignKeyEnum.INVOICE_SNAPSHOT"
                :source-id="props.sourceId"
                :refresh-key="refreshKey"
                refresh-form-config
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="props.readonly || !hasApprovalScopedPermission(detailInfo, ['CONTRACT_INVOICE:UPDATE'])"
                @init="handleInit"
                @open-contract-detail="emit('openContractDrawer', $event)"
                @open-customer-detail="emit('openCustomerDrawer', $event)"
                @refresh="emit('refresh')"
                @saved="handleSaved"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :approval-task-id="props.approvalTaskId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.INVOICE, params)"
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
      :form-key="FormDesignKeyEnum.INVOICE"
      :source-id="props.sourceId"
      need-init-detail
      @saved="handleFormCreateSaved"
      @review="handleFormReview"
    />
  </CrmDrawer>
</template>

<script lang="ts" setup>
  import { NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { ContractInvoiceItem } from '@lib/shared/models/contract';
  import { CollaborationType } from '@lib/shared/models/customer';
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
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';

  import { deleteInvoiced, getChangeLogList, getInvoicedFormConfig } from '@/api/modules';
  import { deleteInvoiceContentMap } from '@/config/contract';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';

  const props = defineProps<{
    sourceId: string;
    readonly?: boolean;
    approvalTaskId?: string;
    commentMentionId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'delete'): void;
    (e: 'openContractDrawer', params: { id: string }): void;
    (e: 'openCustomerDrawer', params: { customerId: string; inCustomerPool: boolean; poolId: string }): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([visible, () => props.sourceId]);

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();

  const detailInfo = ref();
  const detailTabConfig = ref<FormConfig>();
  const formViewSize = ref<FormViewSize>('large');

  function handleInit(type?: CollaborationType, name?: string, detail?: Record<string, any>, config?: FormConfig) {
    detailInfo.value = detail;
    formViewSize.value = config?.viewSize || 'large';
  }

  const activeTab = ref('invoice');
  const { availableDetailTabIds } = useFormDetailTabAvailability(detailTabConfig, FormDesignKeyEnum.INVOICE);
  const staticTabList = computed<TabContentItem[]>(() => [
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ]);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    detailTabConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'invoice', tab: t('module.invoice'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.INVOICE);
      if (table && props.readonly) table.props.readonly = true;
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

  const invoiceDetailDataActionMap = {
    edit: {
      key: 'edit',
      label: t('common.edit'),
      permission: ['CONTRACT_INVOICE:UPDATE'],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      danger: true,
      permission: ['CONTRACT_INVOICE:DELETE'],
    },
  };

  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
  } = useApprovalOperation<ContractInvoiceItem>({
    formType: FormDesignKeyEnum.INVOICE,
    dataActionMap: invoiceDetailDataActionMap,
    isDetail: true,
    identityResolver: {
      isApplicant: (row, currentUserId) => row.createUser === currentUserId,
    },
  });

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (!detailInfo.value) {
      return { groupList: [], moreList: [] };
    }

    const detailAction = resolveRowOperation(detailInfo.value);
    return {
      ...detailAction,
      groupList: detailAction.groupList.map((e) => {
        return {
          ...e,
          text: false,
          ghost: true,
          class: 'n-btn-outline-primary',
        };
      }),
    };
  });

  const refreshKey = ref(0);
  const approvalDetailRefreshKey = ref(0);
  function handleSaved() {
    refreshKey.value += 1;
    emit('refresh');
  }

  function handleFormCreateSaved(_res: any, isUpdateReview?: boolean) {
    if (isUpdateReview) {
      approvalDetailRefreshKey.value += 1;
    }
    handleSaved();
  }

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.INVOICE,
  });

  function handleDelete(row: ContractInvoiceItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: row.name }),
      content: deleteInvoiceContentMap[row.approvalStatus],
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteInvoiced(row.id);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          visible.value = false;
          emit('delete');
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const formCreateDrawerVisible = ref(false);
  function handleEdit() {
    formCreateDrawerVisible.value = true;
  }

  const formDescriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();
  async function handleSaveApproval(callback: () => Promise<any>, _hasFieldPermission: boolean) {
    await callback();
    emit('approvalSuccess');
    refreshKey.value += 1;
    emit('refresh');
  }

  function handleDeleteApproved() {
    visible.value = false;
    emit('refresh');
  }

  function handleRevoke() {
    revokeByResourceId(props.sourceId, {
      onSuccess: async () => {
        await initApprovalPermission();
        handleSaved();
      },
    });
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleSaved();
      },
    });
  }

  function handleReview() {
    reviewByResourceId(props.sourceId, {
      onSuccess: () => {
        handleSaved();
      },
    });
  }

  async function handleButtonClick(actionKey: string) {
    switch (actionKey) {
      case 'review':
        handleReview();
        break;
      case 'edit':
        handleEdit();
        break;
      case 'revoke':
        handleRevoke();
        break;
      case 'delete':
        handleDelete(detailInfo.value);
        break;
      default:
        break;
    }
  }

  async function initDetailTabConfig() {
    // TODO: 确认 INVOICE_SNAPSHOT 是否同步 detailTabs；若同步可移除此处额外的普通表单配置请求。
    try {
      const config = await getInvoicedFormConfig();
      detailTabConfig.value = config.formProp;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  watch(
    () => visible.value,
    (val) => {
      if (val) {
        initApprovalPermission();
        initDetailTabConfig();
      } else {
        detailInfo.value = {};
      }
    }
  );
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.INVOICE,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'invoice',
    refresh: () => formDescriptionRef.value?.initFormDescription(),
  });
</script>
