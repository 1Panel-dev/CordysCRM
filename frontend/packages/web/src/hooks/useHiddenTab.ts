import { TabPaneProps } from 'naive-ui';

import { CustomerSearchTypeEnum } from '@lib/shared/enums/customerEnum';
import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import { OpportunitySearchTypeEnum } from '@lib/shared/enums/opportunityEnum';
import { useI18n } from '@lib/shared/hooks/useI18n';
import type { CustomerTabHidden } from '@lib/shared/models/customer';

import {
  getContractTab,
  getCustomerContactTab,
  getCustomerTab,
  getCustomFormDataTab,
  getFollowPlanTab,
  getFollowRecordTab,
  getInvoicedTab,
  getLeadTab,
  getOptTab,
  getOrderTab,
  getPaymentPlanTab,
  getPaymentRecordTab,
  getQuotationTab,
} from '@/api/modules';

export type TabType =
  | FormDesignKeyEnum.CUSTOMER
  | FormDesignKeyEnum.BUSINESS
  | FormDesignKeyEnum.LEAD
  | FormDesignKeyEnum.LEAD_POOL
  | FormDesignKeyEnum.CUSTOMER_OPEN_SEA
  | FormDesignKeyEnum.CONTACT
  | FormDesignKeyEnum.FOLLOW_PLAN
  | FormDesignKeyEnum.FOLLOW_RECORD
  | FormDesignKeyEnum.CONTRACT
  | FormDesignKeyEnum.CONTRACT_PAYMENT
  | FormDesignKeyEnum.OPPORTUNITY_QUOTATION
  | FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD
  | FormDesignKeyEnum.INVOICE
  | FormDesignKeyEnum.ORDER
  | FormDesignKeyEnum.CUSTOM_FORM;
export default function useHiddenTab(type?: TabType, customFormId?: string) {
  const { t } = useI18n();

  const tabApiMap: Record<
    Exclude<TabType, FormDesignKeyEnum.LEAD_POOL | FormDesignKeyEnum.CUSTOMER_OPEN_SEA>,
    (customFormId?: string) => Promise<CustomerTabHidden>
  > = {
    [FormDesignKeyEnum.CUSTOMER]: getCustomerTab,
    [FormDesignKeyEnum.CONTACT]: getCustomerContactTab,
    [FormDesignKeyEnum.BUSINESS]: getOptTab,
    [FormDesignKeyEnum.LEAD]: getLeadTab,
    [FormDesignKeyEnum.FOLLOW_PLAN]: () => getFollowPlanTab(),
    [FormDesignKeyEnum.FOLLOW_RECORD]: () => getFollowRecordTab(),
    [FormDesignKeyEnum.CONTRACT]: getContractTab,
    [FormDesignKeyEnum.CONTRACT_PAYMENT]: getPaymentPlanTab,
    [FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD]: getPaymentRecordTab,
    [FormDesignKeyEnum.OPPORTUNITY_QUOTATION]: getQuotationTab,
    [FormDesignKeyEnum.INVOICE]: getInvoicedTab,
    [FormDesignKeyEnum.ORDER]: getOrderTab,
    [FormDesignKeyEnum.CUSTOM_FORM]: getCustomFormDataTab,
  };

  const allLeadTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('lead.allLeads'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('lead.myLeads'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('lead.departmentLeads'),
    },
    {
      name: CustomerSearchTypeEnum.LEAD_TRANSITION,
      tab: t('lead.convertedLeads'),
    },
  ];

  const allContactTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('customer.contacts.all'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('customer.contacts.mine'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('customer.contacts.department'),
    },
  ];

  const allCustomerTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('customer.all'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('customer.mine'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('customer.deptCustomer'),
    },
    {
      name: CustomerSearchTypeEnum.CUSTOMER_COLLABORATION,
      tab: t('customer.cooperationCustomer'),
    },
  ];

  const allCustomFormTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('customForm.allData'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('customForm.departmentData'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('customForm.myData'),
    },
  ];

  const allOpportunityTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('opportunity.allOpportunities'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('opportunity.myOpportunities'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('opportunity.departmentOpportunities'),
    },
    {
      name: OpportunitySearchTypeEnum.OPPORTUNITY_SUCCESS,
      tab: t('opportunity.convertedOpportunities'),
    },
    {
      name: OpportunitySearchTypeEnum.COLLABORATION_VISIBLE,
      tab: t('common.collaborationVisible'),
    },
  ];

  const allLeadPoolTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('lead.allLeads'),
    },
  ];

  const allAccountPoolTabList: TabPaneProps[] = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('customer.all'),
    },
  ];

  const allPlanTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('eventDrawer.plan.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('system.personal.plan'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('eventDrawer.plan.depart'),
    },
  ];

  const allRecordTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('eventDrawer.record.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('eventDrawer.record.my'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('eventDrawer.record.depart'),
    },
  ];

  const allContractTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('contract.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('contract.my'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('contract.depart'),
    },
    {
      name: OpportunitySearchTypeEnum.COLLABORATION_VISIBLE,
      tab: t('common.collaborationVisible'),
    },
  ];

  const allQuotationTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('opportunity.quotation.all'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('opportunity.quotation.department'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('opportunity.quotation.my'),
    },
  ];

  const allInvoiceTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('invoice.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('invoice.my'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('invoice.depart'),
    },
  ];

  const allOrderTabList: TabPaneProps[] = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('order.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('order.my'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('order.depart'),
    },
    {
      name: OpportunitySearchTypeEnum.COLLABORATION_VISIBLE,
      tab: t('common.collaborationVisible'),
    },
  ];

  const tabListMap: Record<TabType, TabPaneProps[]> = {
    [FormDesignKeyEnum.CUSTOMER]: allCustomerTabList,
    [FormDesignKeyEnum.CONTACT]: allContactTabList,
    [FormDesignKeyEnum.BUSINESS]: allOpportunityTabList,
    [FormDesignKeyEnum.LEAD]: allLeadTabList,
    [FormDesignKeyEnum.LEAD_POOL]: allLeadPoolTabList,
    [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: allAccountPoolTabList,
    [FormDesignKeyEnum.FOLLOW_PLAN]: allPlanTabList,
    [FormDesignKeyEnum.FOLLOW_RECORD]: allRecordTabList,
    [FormDesignKeyEnum.CONTRACT]: allContractTabList,
    [FormDesignKeyEnum.CONTRACT_PAYMENT]: allPlanTabList,
    [FormDesignKeyEnum.OPPORTUNITY_QUOTATION]: allQuotationTabList,
    [FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD]: allRecordTabList,
    [FormDesignKeyEnum.INVOICE]: allInvoiceTabList,
    [FormDesignKeyEnum.ORDER]: allOrderTabList,
    [FormDesignKeyEnum.CUSTOM_FORM]: allCustomFormTabList,
  };

  const tabList = ref<TabPaneProps[]>([]);

  function getVisibleTabs({ all, dept }: CustomerTabHidden) {
    if (!type) return [];
    return tabListMap[type].filter((e) => {
      if (e.name === 'ALL') return !!all;
      if (e.name === 'DEPARTMENT') return !!dept;
      return true;
    });
  }

  async function initTab() {
    try {
      if (!type) return;

      const typeValue = type as keyof typeof tabApiMap;
      const tabApi = tabApiMap[typeValue];
      if (tabApi) {
        tabList.value = getVisibleTabs(await tabApi(customFormId));
      } else {
        tabList.value = tabListMap[type];
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
      tabList.value = type ? tabListMap[type] : [];
    }
  }

  return {
    tabList,
    initTab,
    getVisibleTabs,
  };
}
