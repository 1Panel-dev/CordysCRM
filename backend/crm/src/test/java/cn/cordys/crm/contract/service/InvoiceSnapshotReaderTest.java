package cn.cordys.crm.contract.service;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.contract.domain.ContractInvoiceSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class InvoiceSnapshotReaderTest {

    private static final String FORM = """
            {"fields":[
              {"id":"c","internalKey":"invoiceContract","type":"DATA_SOURCE","businessKey":"contractId",
               "disabledProps":["rules.required"]},
              {"id":"a","internalKey":"invoiceAmount","type":"INPUT_NUMBER","businessKey":"amount"},
              {"id":"c_amount","internalKey":"contractTotalAmount","type":"INPUT_NUMBER",
               "resourceFieldId":"c","businessKey":"amount"}
            ]}
            """;

    @Test
    void readsLegacyFormAndOriginalOptionsWithoutChangingSnapshot() {
        var snapshot = new ContractInvoiceSnapshot();
        snapshot.setInvoiceProp(FORM);
        snapshot.setInvoiceValue("""
                {"contractId":"old","amount":1234.5678901234,"contractName":"原合同",
                 "optionMap":{"contractId":[{"id":"old","name":"历史合同"}]}}
                """);

        var fields = InvoiceSnapshotReader.form(snapshot).getFields();
        assertNull(fields.getFirst().getBusinessKey());
        assertNull(fields.getFirst().getDisabledProps());
        assertNull(fields.get(1).getBusinessKey());
        assertEquals("amount", fields.getLast().getBusinessKey());
        var detail = InvoiceSnapshotReader.detail(snapshot);
        assertEquals(List.of(new BaseModuleFieldValue("c", "old"),
                new BaseModuleFieldValue("a", new BigDecimal("1234.5678901234"))), detail.getModuleFields());
        assertFalse(detail.getOptionMap().containsKey("contractId"));
        assertEquals("历史合同", detail.getOptionMap().get("c").getFirst().getName());
        assertEquals(FORM, snapshot.getInvoiceProp());

        // 审批状态写回只更新值快照，旧属性快照仍要能配合新值读取。
        snapshot.setInvoiceValue(JSON.toJSONString(detail));
        assertEquals(detail.getModuleFields(), InvoiceSnapshotReader.detail(snapshot).getModuleFields());
    }

    @Test
    void keepsExistingValuesAndConvertsLegacyApprovalRevert() {
        var request = InvoiceSnapshotReader.revert("""
                {"id":"id","contractId":"old","amount":0.00,"moduleFormConfigDTO":%s,
                 "moduleFields":[{"fieldId":"c","fieldValue":"new"}]}
                """.formatted(FORM));
        assertEquals(List.of(new BaseModuleFieldValue("c", "new"),
                new BaseModuleFieldValue("a", new BigDecimal("0.00"))), request.getModuleFields());
        assertNull(request.getModuleFormConfigDTO().getFields().getFirst().getBusinessKey());
    }
}
