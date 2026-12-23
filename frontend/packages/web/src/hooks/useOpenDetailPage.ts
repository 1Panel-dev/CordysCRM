import useOpenNewPage from '@/hooks/useOpenNewPage';

import { CustomerRouteEnum, LeadRouteEnum, OpportunityRouteEnum } from '@/enums/routeEnum';

export default function useOpenDetailPage() {
  const { openNewPage } = useOpenNewPage();
  function openNewPageLead(row: any) {
    openNewPage(LeadRouteEnum.LEAD_MANAGEMENT, {
      id: row.clueId,
      transitionType: undefined,
      name: row.clueName,
    });
  }
  function openNewPageLeadPool(row: any) {
    openNewPage(LeadRouteEnum.LEAD_MANAGEMENT_POOL, {
      id: row.clueId,
      name: row.clueName,
      poolId: row.poolId,
    });
  }

  function openNewPageOpportunity(row: any) {
    openNewPage(OpportunityRouteEnum.OPPORTUNITY, {
      id: row.opportunityId,
      opportunityName: row.opportunityName,
    });
  }

  function openNewPageCustomer(row: any) {
    openNewPage(CustomerRouteEnum.CUSTOMER_INDEX, {
      id: row.customerId,
    });
  }

  function openNewPageCustomerSea(row: any) {
    openNewPage(CustomerRouteEnum.CUSTOMER_OPEN_SEA, {
      id: row.customerId,
      poolId: row.poolId,
    });
  }

  function goDetail(item: any) {
    if (item.resourceType === 'CLUE') {
      if (item.poolId) {
        openNewPageLeadPool(item);
      } else {
        openNewPageLead(item);
      }
    } else if (item.resourceType === 'CUSTOMER') {
      if (item.poolId) {
        openNewPageCustomerSea(item);
      } else {
        openNewPageCustomer(item);
      }
    }
  }

  return {
    goDetail,
  };
}
