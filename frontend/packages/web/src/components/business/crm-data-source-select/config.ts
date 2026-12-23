import { FieldDataSourceTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import { CommonList } from '@lib/shared/models/common';

import {
  getCustomerOptions,
  getFieldBusinessTitleList,
  getFieldContactList,
  getFieldContractList,
  getFieldContractPaymentPlanList,
  getFieldContractPaymentRecordList,
  getFieldCustomerList,
  getFieldInvoiceList,
  getFieldLeadList,
  getFieldOpportunityList,
  getFieldOrderList,
  getFieldPriceList,
  getFieldProductList,
  getFieldQuotationList,
  getUserOptions,
} from '@/api/modules';

export const sourceApi: Record<FieldDataSourceTypeEnum, (data: any) => Promise<CommonList<any>>> = {
  [FieldDataSourceTypeEnum.BUSINESS]: getFieldOpportunityList,
  [FieldDataSourceTypeEnum.LEAD]: getFieldLeadList,
  [FieldDataSourceTypeEnum.CONTACT]: getFieldContactList,
  [FieldDataSourceTypeEnum.CUSTOMER]: getFieldCustomerList,
  [FieldDataSourceTypeEnum.PRODUCT]: getFieldProductList,
  [FieldDataSourceTypeEnum.CUSTOMER_OPTIONS]: getCustomerOptions,
  [FieldDataSourceTypeEnum.USER_OPTIONS]: getUserOptions,
  [FieldDataSourceTypeEnum.CONTRACT]: getFieldContractList,
  [FieldDataSourceTypeEnum.CONTRACT_PAYMENT]: getFieldContractPaymentPlanList,
  [FieldDataSourceTypeEnum.CONTRACT_PAYMENT_RECORD]: getFieldContractPaymentRecordList,
  [FieldDataSourceTypeEnum.PRICE]: getFieldPriceList,
  [FieldDataSourceTypeEnum.QUOTATION]: getFieldQuotationList,
  [FieldDataSourceTypeEnum.BUSINESS_TITLE]: getFieldBusinessTitleList,
  [FieldDataSourceTypeEnum.ORDER]: getFieldOrderList,
  [FieldDataSourceTypeEnum.INVOICE]: getFieldInvoiceList,
};
export const formKeyMap: Partial<Record<FieldDataSourceTypeEnum, FormDesignKeyEnum>> = {
  [FieldDataSourceTypeEnum.BUSINESS]: FormDesignKeyEnum.BUSINESS,
  [FieldDataSourceTypeEnum.LEAD]: FormDesignKeyEnum.LEAD,
  [FieldDataSourceTypeEnum.CONTACT]: FormDesignKeyEnum.CONTACT,
  [FieldDataSourceTypeEnum.CUSTOMER]: FormDesignKeyEnum.CUSTOMER,
  [FieldDataSourceTypeEnum.PRODUCT]: FormDesignKeyEnum.PRODUCT,
  [FieldDataSourceTypeEnum.CONTRACT]: FormDesignKeyEnum.CONTRACT,
  [FieldDataSourceTypeEnum.CONTRACT_PAYMENT]: FormDesignKeyEnum.CONTRACT_PAYMENT,
  [FieldDataSourceTypeEnum.CONTRACT_PAYMENT_RECORD]: FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD,
  [FieldDataSourceTypeEnum.PRICE]: FormDesignKeyEnum.PRICE,
  [FieldDataSourceTypeEnum.QUOTATION]: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
  [FieldDataSourceTypeEnum.BUSINESS_TITLE]: FormDesignKeyEnum.BUSINESS_TITLE,
  [FieldDataSourceTypeEnum.ORDER]: FormDesignKeyEnum.ORDER,
  [FieldDataSourceTypeEnum.CUSTOMER_OPTIONS]: FormDesignKeyEnum.CUSTOMER,
  [FieldDataSourceTypeEnum.INVOICE]: FormDesignKeyEnum.INVOICE,
};
