<template>
  <CrmDrawer
    v-model:show="visible"
    resizable
    no-padding
    :width="800"
    :footer="false"
    :title="detailInfo?.name ?? ''"
    :view-size="formViewSize"
  >
    <template #titleLeft>
      <div class="text-[14px]b flex items-center gap-[8px] font-normal">
        <CrmApprovalStatus
          v-if="isShowApprovalStatus"
          :status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
          hide-if-no-status
        />
        <CrmTag theme="light" :type="detailInfo?.invalid ? 'default' : 'info'">
          {{ detailInfo?.invalid ? t('common.voided') : t('common.normal') }}
        </CrmTag>
      </div>
    </template>
    <template #titleRight>
      <CrmOperationButton
        class="gap-[12px]"
        :not-show-divider="true"
        :group-list="detailActions.groupList"
        :more-list="detailActions.moreList"
        @select="handleSelect"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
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
              :setting-key="`${FormDesignKeyEnum.OPPORTUNITY_QUOTATION}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 80 : 0" no-content-padding>
        <div v-show="activeTab === 'quotation'" class="h-full">
          <CrmApprovalDetail
            v-if="visible"
            :comment-mention-id="props.commentMentionId"
            :form-key="FormDesignKeyEnum.OPPORTUNITY_QUOTATION"
            :source-id="props.sourceId"
            :refresh-key="approvalDetailRefreshKey"
            :approval-status="detailInfo?.approvalStatus"
            left-loading
            @saveApproval="handleSaveApproval"
            @delete-approved="handleDeleteApproved"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="formDescriptionRef"
                :form-key="FormDesignKeyEnum.OPPORTUNITY_QUOTATION"
                :description-form-key="FormDesignKeyEnum.OPPORTUNITY_QUOTATION_SNAPSHOT"
                :source-id="props.sourceId"
                :refresh-key="refreshKey"
                refresh-form-config
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="!hasApprovalScopedPermission(detailInfo, ['OPPORTUNITY_QUOTATION:UPDATE'])"
                @init="handleInit"
                @refresh="emit('refresh')"
                @saved="handleSavedRefresh"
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
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.OPPORTUNITY_QUOTATION, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense><component :is="item.table.component" v-bind="item.table.props" hideBoard /></Suspense>
          </div>
        </template>
      </CrmCard>
    </div>
  </CrmDrawer>
  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="activeFormKey"
    :source-id="props.sourceId"
    :need-init-detail="needInitDetail"
    :initial-source-name="initialSourceName"
    :other-save-params="otherSaveParams"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import { CollaborationType } from '@lib/shared/models/customer';
  import type { FormConfig, FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import CrmTag from '@/components/pure/crm-tag/index.vue';
  import ApprovalFieldEditor from '@/components/business/crm-approval/components/approvalFieldEditor.vue';
  import CrmApprovalDetail from '@/components/business/crm-approval/components/crm-approval-detail.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';

  import { deleteQuotation, getChangeLogList, voidQuotation } from '@/api/modules';
  import { quotationDataActionMap } from '@/config/opportunity';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import useOpenNewPage from '@/hooks/useOpenNewPage';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';

  import { FullPageEnum } from '@/enums/routeEnum';

  const { openModal } = useModal();
  const { openNewPage } = useOpenNewPage();

  const { t } = useI18n();
  const Message = useMessage();

  const props = defineProps<{
    sourceId: string;
    approvalTaskId?: string;
    commentMentionId?: string;
  }>();

  const emit = defineEmits<{
    (e: 'edit', sourceId: string): void;
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'remove'): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([visible, () => props.sourceId]);

  const refreshKey = ref(0);
  const approvalDetailRefreshKey = ref(0);
  const title = ref('');
  const detailInfo = ref();
  const formConfig = ref<FormConfig>();
  const formViewSize = ref<FormViewSize>('large');

  function handleInit(type?: CollaborationType, name?: string, detail?: Record<string, any>, config?: FormConfig) {
    title.value = name || '';
    detailInfo.value = detail ?? {};
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
  }

  const activeTab = ref('quotation');
  // TODO: 确认 OPPORTUNITY_QUOTATION_SNAPSHOT 是否同步 detailTabs；若不同步需改为单独读取普通报价表单配置。
  const { availableDetailTabIds } = useFormDetailTabAvailability(formConfig, FormDesignKeyEnum.OPPORTUNITY_QUOTATION);
  const staticTabList = computed<TabContentItem[]>(() => [
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ]);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    formConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'quotation', tab: t('opportunity.quotation'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.OPPORTUNITY_QUOTATION);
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

  function handleDownload() {
    openNewPage(FullPageEnum.FULL_PAGE_EXPORT_QUOTATION, { id: props.sourceId });
  }

  function handleSavedRefresh() {
    refreshKey.value += 1;
    emit('refresh');
  }

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
  });

  function handleVoid() {
    openModal({
      type: 'error',
      title: t('opportunity.quotation.voidTitleTip', { name: characterLimit(detailInfo.value.name ?? '') }),
      content: t('opportunity.quotation.invalidContentTip'),
      positiveText: t('common.confirmVoid'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await voidQuotation(props.sourceId);
          Message.success(t('common.voidSuccess'));
          handleSavedRefresh();
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleSavedRefresh();
      },
    });
  }

  function handleReview() {
    reviewByResourceId(props.sourceId, {
      onSuccess: () => {
        handleSavedRefresh();
      },
    });
  }

  const formCreateDrawerVisible = ref(false);
  const initialSourceName = ref('');
  const needInitDetail = ref(false);
  const activeFormKey = ref(FormDesignKeyEnum.OPPORTUNITY_QUOTATION);
  const otherSaveParams = ref<Record<string, any>>({
    id: '',
  });

  function handleFormCreateSaved(_res?: any, isUpdateReview?: boolean) {
    if (isUpdateReview) {
      approvalDetailRefreshKey.value += 1;
    }
    refreshKey.value += 1;
    emit('refresh');
  }

  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
  } = useApprovalOperation<Record<string, any>>({
    formType: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
    dataActionMap: quotationDataActionMap,
    isDetail: true,
    identityResolver: {
      isApplicant: (row, currentUserId) => row.createUser === currentUserId,
    },
    shouldUseRolePermissionOnly: (row) => row.invalid,
    specialActionFilter: (row, actionKeys) => {
      if (row.invalid) {
        return actionKeys.filter((key) => key === 'delete');
      }
      return actionKeys;
    },
  });

  function handleRevoke() {
    revokeByResourceId(props.sourceId, {
      onSuccess: async () => {
        await initApprovalPermission();
        handleSavedRefresh();
      },
    });
  }

  function handleDelete() {
    openModal({
      type: 'error',
      title: t('opportunity.quotation.deleteTitleTip', { name: characterLimit(detailInfo.value.name ?? '') }),
      content: t('opportunity.quotation.deleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteQuotation(props.sourceId);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          visible.value = false;
          emit('remove');
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleSelect(key: string) {
    switch (key) {
      case 'edit':
        activeFormKey.value = FormDesignKeyEnum.OPPORTUNITY_QUOTATION;
        needInitDetail.value = true;
        otherSaveParams.value.id = props.sourceId;
        formCreateDrawerVisible.value = true;
        break;
      case 'review':
        handleReview();
        break;
      case 'voided':
        handleVoid();
        break;
      case 'revoke':
        handleRevoke();
        break;
      case 'download':
        handleDownload();
        break;
      case 'delete':
        handleDelete();
        break;
      default:
        break;
    }
  }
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
  const isShowApprovalStatus = computed(() => {
    return showApprovalStatus.value && !detailInfo.value?.invalid;
  });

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

  watch(
    () => visible.value,
    (val) => {
      if (val) {
        initApprovalPermission();
      } else {
        detailInfo.value = {};
      }
    }
  );
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'quotation',
    refresh: () => formDescriptionRef.value?.initFormDescription(),
  });
</script>

<style scoped></style>
