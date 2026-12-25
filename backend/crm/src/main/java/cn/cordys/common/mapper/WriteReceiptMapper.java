package cn.cordys.common.mapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 仅按固定主表、当前组织和本次目标读取回执需要的标记，不加载业务字段。
 */
public interface WriteReceiptMapper {

    @Getter
    @RequiredArgsConstructor
    enum Module {
        ACCOUNT("account", "customer", true),
        LEAD("lead", "clue", true),
        CONTACT("account/contact", "customer_contact", false),
        OPPORTUNITY("opportunity", "opportunity", true),
        FOLLOW_RECORD("follow/record", "follow_up_record", false),
        FOLLOW_PLAN("follow/plan", "follow_up_plan", false),
        PRODUCT("product", "product", false),
        PRICE("price", "product_price", false),
        QUOTATION("opportunity/quotation", "opportunity_quotation", true),
        CONTRACT("contract", "contract", true),
        INVOICE("invoice", "contract_invoice", true),
        CONTRACT_PAYMENT_PLAN("contract/payment-plan", "contract_payment_plan", false),
        CONTRACT_PAYMENT_RECORD("contract/payment-record", "contract_payment_record", false),
        ORDER("order", "sales_order", true),
        POOL_ACCOUNT("pool/account", "customer", true),
        POOL_LEAD("pool/lead", "clue", true),
        CUSTOM_FORM_DATA("custom-form/data", "custom_form_data", true);

        private final String path;
        private final String table;
        private final boolean approval;
    }

    record State(String id, String createUser, Long createTime, String updateUser, Long updateTime,
            String approvalStatus, String owner) {
    }

    List<State> selectStates(@Param("module") Module module, @Param("orgId") String orgId,
            @Param("ids") List<String> ids, @Param("withOwner") boolean withOwner);
}
