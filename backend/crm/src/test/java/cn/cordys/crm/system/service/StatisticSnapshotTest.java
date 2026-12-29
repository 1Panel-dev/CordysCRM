package cn.cordys.crm.system.service;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.contract.domain.ContractField;
import cn.cordys.crm.contract.service.ContractFieldService;
import cn.cordys.crm.opportunity.service.OpportunityQuotationFieldService;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtStatisticMapper;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticRefreshContext;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatisticSnapshotTest {

    private final ExtStatisticMapper mapper = mock(ExtStatisticMapper.class);
    private final StatisticFieldService service = new StatisticFieldService();
    private final StatisticRefreshContext context = new StatisticRefreshContext();
    private final StatisticField field = new StatisticField();
    private String snapshot;

    StatisticSnapshotTest() {
        field.setId("total");
        field.setType("STATISTIC");
        ReflectionTestUtils.setField(context, "field", field);
        ReflectionTestUtils.setField(service, "extStatisticMapper", mapper);
    }

    private void givenSnapshot(String table, String prefix, String json) {
        ReflectionTestUtils.setField(context, "hostDataTable", table);
        snapshot = json;
        when(mapper.selectSnapshotValueForUpdate(table, prefix, "doc")).thenAnswer(call -> snapshot);
        doAnswer(call -> {
            snapshot = call.getArgument(3);
            return null;
        }).when(mapper).updateSnapshotValue(eq(table), eq(prefix), eq("doc"), anyString());
    }

    @ParameterizedTest
    @CsvSource({"contract,contract", "sales_order,order", "contract_invoice,invoice"})
    void refreshUpdatesOnlyStatisticInSnapshot(String table, String prefix) {
        givenSnapshot(table, prefix, """
                {"amount":123.45,"moduleFields":[{"fieldId":"other","fieldValue":[1,2]},
                {"fieldId":"total","fieldValue":"3"}]}
                """);
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans)) {
            ids.when(IDGenerator::nextStr).thenReturn("row");
            service.writeStatisticValue(context, "doc", new BigDecimal("7.500"));
            verify(mapper).insertFieldValue(table + "_field", "row", "doc", "total", "7.5");
            assertEquals(JSON.parseObject("""
                    {"amount":123.45,"moduleFields":[{"fieldId":"other","fieldValue":[1,2]},
                    {"fieldId":"total","fieldValue":"7.5"}]}
                    """), JSON.parseObject(snapshot));
        }
    }

    @Test
    void countZeroClearsOldValueAndPreservesOtherFields() {
        givenSnapshot("contract", "contract", """
                {"moduleFields":[{"fieldId":"total","fieldValue":"5"},{"fieldId":"other","fieldValue":"keep"}]}
                """);
        ReflectionTestUtils.setField(context, "statisticType", "COUNT");
        assertNull(service.writeStatisticValue(context, "doc", BigDecimal.ZERO));
        verify(mapper).deleteFieldValue("contract_field", "total", "doc");
        assertEquals(JSON.parseObject("""
                {"moduleFields":[{"fieldId":"other","fieldValue":"keep"}]}
                """), JSON.parseObject(snapshot));
    }

    @Test
    void zeroModeFillsMissingFieldOnlyOnce() {
        givenSnapshot("sales_order", "order", """
                {"moduleFields":null}
                """);
        ReflectionTestUtils.setField(context, "emptyResultMode", "ZERO");
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans)) {
            ids.when(IDGenerator::nextStr).thenReturn("row1", "row2");
            assertEquals(BigDecimal.ZERO, service.writeStatisticValue(context, "doc", null));
            service.writeStatisticValue(context, "doc", null);
            verify(mapper).updateSnapshotValue("sales_order", "order", "doc", snapshot);
            assertEquals(JSON.parseObject("""
                    {"moduleFields":[{"fieldId":"total","fieldValue":"0"}]}
                    """), JSON.parseObject(snapshot));
        }
    }

    @Test
    void absentSnapshotAndOtherFormsDoNotWriteSnapshots() {
        ReflectionTestUtils.setField(context, "hostDataTable", "contract_invoice");
        service.writeStatisticValue(context, "doc", null);
        verify(mapper).selectSnapshotValueForUpdate("contract_invoice", "invoice", "doc");
        ReflectionTestUtils.setField(context, "hostDataTable", "customer");
        service.writeStatisticValue(context, "doc", null);
        verify(mapper, never()).selectSnapshotValueForUpdate(eq("customer"), anyString(), anyString());
        verify(mapper, never()).updateSnapshotValue(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void initialSnapshotIncludesCalculatedValueWhenRequestHasNoFields() {
        ContractFieldService fields = new ContractFieldService();
        BaseMapper<ContractField> fieldMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(fields, "contractFieldMapper", fieldMapper);
        ContractField total = new ContractField();
        total.setFieldId("total");
        total.setFieldValue("0");
        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of(total));
        ModuleFormConfigDTO form = new ModuleFormConfigDTO();
        form.setFields(new ArrayList<>(List.of(field)));
        assertEquals(List.of(new BaseModuleFieldValue("total", "0")),
                new ModuleFormService().resolveSnapshotFields(List.of(), form, fields, "doc"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rebuildingClearsStaleValuesOnlyForSupportedDocuments() {
        ContractFieldService fields = new ContractFieldService();
        BaseMapper<ContractField> fieldMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(fields, "contractFieldMapper", fieldMapper);
        List<BaseModuleFieldValue> old = List.of(new BaseModuleFieldValue("total", "3"));
        assertEquals(List.of(), fields.resolveSnapshotStatistics("doc", List.of(field), old));
        assertEquals(old, new OpportunityQuotationFieldService().resolveSnapshotStatistics("doc", List.of(field), old));
    }
}
