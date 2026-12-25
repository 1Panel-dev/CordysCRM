package cn.cordys.crm.contract.service;

import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.handler.RestControllerExceptionHandler;
import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordAddRequest;
import cn.cordys.crm.contract.mapper.ExtContractInvoiceMapper;
import cn.cordys.crm.contract.mapper.ExtContractPaymentRecordMapper;
import cn.cordys.crm.customer.constants.CustomerResultCode;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContractDeleteReasonTest {

    @ParameterizedTest
    @CsvSource({
            "true,CONTRACT_HAS_PAYMENT,contract.has.payment.record",
            "false,CONTRACT_HAS_INVOICE,contract.has.invoice.cannot.delete"
    })
    @SuppressWarnings("unchecked")
    void relatedRecordsBlockDeletionWithStableReason(boolean payment, String reason, String key) {
        ContractService service = new ContractService();
        BaseMapper<Contract> contracts = mock(BaseMapper.class);
        var payments = mock(ExtContractPaymentRecordMapper.class);
        var invoices = mock(ExtContractInvoiceMapper.class);
        ReflectionTestUtils.setField(service, "contractMapper", contracts);
        ReflectionTestUtils.setField(service, "extContractPaymentRecordMapper", payments);
        ReflectionTestUtils.setField(service, "extContractInvoiceMapper", invoices);
        when(contracts.selectByPrimaryKey("contract")).thenReturn(new Contract());
        when(payments.hasContractPaymentRecord("contract")).thenReturn(payment);
        when(invoices.hasContractInvoice("contract")).thenReturn(!payment);
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var error = assertThrows(GenericException.class, () -> service.delete("contract", "user", "org"));
            var response = new RestControllerExceptionHandler().handlerGenericException(error);
            assertThat(response.getStatusCode().value()).isEqualTo(500);
            ResultHolder result = response.getBody();
            assertThat(result.getCode()).isEqualTo(100500);
            assertThat(result.getMessage()).isEqualTo(key);
            assertThat(result.getMessageDetail()).isNull();
            assertThat(result.getReasonCode()).isEqualTo(reason);
            assertThat(JSON.toJSONString(result)).contains("\"reasonCode\":\"" + reason + "\"");
            verify(contracts, never()).deleteByPrimaryKey("contract");
        }
    }

    @Test
    void nonPositivePaymentKeepsTheExistingAmountMessage() {
        var request = new ContractPaymentRecordAddRequest();
        request.setRecordAmount(BigDecimal.ZERO);
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var error = assertThrows(GenericException.class,
                    () -> new ContractPaymentRecordService().add(request, "user", "org"));
            assertThat(error.getReasonCode()).isEqualTo("INVALID_AMOUNT");
            translator.verify(() -> Translator.getWithArgs("record.amount.illegal"));
        }
    }

    @Test
    void successAndUnclassifiedErrorsKeepTheirOriginalShape() {
        var handler = new RestControllerExceptionHandler();
        assertThat(JSON.toJSONString(ResultHolder.success(null))).doesNotContain("reasonCode");
        var unknown = handler.handlerGenericException(new GenericException("contract.has.payment.record"));
        assertThat(JSON.toJSONString(unknown.getBody())).doesNotContain("reasonCode");
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var existing = handler.handlerGenericException(new GenericException(CustomerResultCode.CUSTOMER_RESOURCE_REF));
            assertThat(existing.getBody().getCode()).isEqualTo(102003);
            assertThat(JSON.toJSONString(existing.getBody())).doesNotContain("reasonCode");
            var duplicate = OperationFailure.DUPLICATE_VALUE.exception("common.field_value.repeat", "客户编号");
            assertThat(duplicate.getReasonCode()).isEqualTo("DUPLICATE_VALUE");
            assertThat(duplicate.getMessage()).isEqualTo("common.field_value.repeat");
            translator.verify(() -> Translator.getWithArgs("common.field_value.repeat", "客户编号"));
        }
    }
}
