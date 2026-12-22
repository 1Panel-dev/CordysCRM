package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.product.domain.ProductPrice;
import cn.cordys.crm.product.service.ProductPriceService;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.ProductSubField;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.metadata.CellExtra;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class CustomFieldImportEventListenerTest {

    private final List<BaseResourceSubField> saved = new ArrayList<>();

    @ParameterizedTest
    @CsvSource({ "标准版, SKU-2, SKU-2, S2", "专业版, '', '', S3", "专业版, '', SKU-3, S3" })
    void importsRepeatedPriceRowsWithOptionalSku(String productName, String first, String second, String expectedId) {
        var listener = importRows(productName, first, second);
        var links = saved.stream().filter(field -> "price_sub".equals(field.getFieldId())).toList();
        assertEquals(1, listener.getSuccessCount());
        assertEquals(List.of("1", "2"), links.stream().map(BaseResourceSubField::getRowId).toList());
        assertEquals(List.of(expectedId, expectedId),
                links.stream().map(BaseResourceSubField::getFieldValue).toList());
        assertNotEquals(links.get(0).getBizId(), links.get(1).getBizId());
    }

    @Test
    void reportsAmbiguousAndUnmatchedRowsWithoutCreatingAnEmptyContract() {
        var listener = importRows("标准版", "", "SKU-404");
        assertEquals(List.of(2, 3), listener.getErrRows());
        assertEquals(0, listener.getSuccessCount());
        assertEquals(List.of(), saved);
    }

    @ParameterizedTest
    @CsvSource({ "SKU-2, SKU-404, 4", "SKU-404, SKU-2, 3" })
    void reportsTheExcelRowAndKeepsOnlyTheValidDetail(String first, String second, int errorRow) {
        var listener = importRows("标准版", first, second);
        assertEquals(1, listener.getErrList().size());
        assertEquals("第" + errorRow + "行错误： 价格表子行匹配有误;", listener.getErrList().getFirst().getErrMsg());
        assertEquals(1, listener.getSuccessCount());
        var links = saved.stream().filter(field -> "price_sub".equals(field.getFieldId())).toList();
        assertEquals(1, links.size());
        assertEquals("S2", links.getFirst().getFieldValue());
        assertEquals("1", links.getFirst().getRowId());
    }

    private CustomFieldImportEventListener<Contract> importRows(String productName, String first, String second) {
        DatasourceField product = new DatasourceField();
        product.setId("price_ref_product");
        product.setName("产品");
        product.setInternalKey("priceProduct");
        product.setDataSourceType("PRODUCT");
        product.setResourceFieldId("price");
        product.setSubTableFieldId("details");

        InputField sku = new InputField();
        sku.setId("price_ref_sku-id");
        sku.setName("产品SKU");
        sku.setType("INPUT");
        sku.setResourceFieldId("price");
        sku.setSubTableFieldId("details");

        DatasourceField price = new DatasourceField();
        price.setId("price");
        price.setName("价格表");
        price.setReadable(true);
        price.setType("DATA_SOURCE");
        price.setDataSourceType("PRICE");
        price.setShowFields(List.of("product", "sku-id"));
        price.setRefFields(List.of(product, sku));

        ProductSubField table = new ProductSubField();
        table.setId("items");
        table.setName("购买明细");
        table.setType("SUB_PRODUCT");
        table.setReadable(true);
        table.setSubFields(List.of(price, product, sku));

        ProductPriceService prices = mock(ProductPriceService.class);
        ProductPrice catalog = new ProductPrice();
        catalog.setId("P");
        catalog.setName("销售目录");
        catalog.setOrganizationId("org");
        when(prices.getProductPriceListByNames(List.of("销售目录"))).thenReturn(List.of(catalog));
        when(prices.getBizIdsByResource("P", "标准版")).thenReturn(Set.of("S1", "S2"));
        when(prices.getBizIdsByResource("P", "专业版")).thenReturn(Set.of("S3"));
        when(prices.getPriceData("P", "sku-id", "SKU-2")).thenReturn(Set.of("S2"));
        when(prices.getPriceData("P", "sku-id", "SKU-3")).thenReturn(Set.of("S3"));

        try (var beans = mockStatic(CommonBeanFactory.class); var ids = mockStatic(IDGenerator.class);
                var messages = mockStatic(Translator.class)) {
            beans.when(() -> CommonBeanFactory.getBean(ProductPriceService.class)).thenReturn(prices);
            messages.when(() -> Translator.get("import.price.detail.invalid")).thenReturn("价格表子行匹配有误");
            messages.when(() -> Translator.getWithArgs("row.error.tip", 3)).thenReturn("第3行错误：");
            messages.when(() -> Translator.getWithArgs("row.error.tip", 4)).thenReturn("第4行错误：");
            AtomicInteger sequence = new AtomicInteger();
            ids.when(IDGenerator::nextStr).thenAnswer(invocation -> String.valueOf(sequence.incrementAndGet()));

            // 主表合并两行，子表明细仍按物理行独立匹配。
            CellExtra merge = mock(CellExtra.class);
            when(merge.getFirstRowIndex()).thenReturn(2);
            when(merge.getLastRowIndex()).thenReturn(3);
            var listener = new CustomFieldImportEventListener<>(List.of(table), Contract.class, "org", "user",
                    "contract_field", "contract_field_blob", (contracts, fields, blobs) -> saved.addAll(fields),
                    20, Map.of(2, List.of(merge), 3, List.of(merge)), Map.of(), ImportType.ADD.name());
            AnalysisContext context = mock(AnalysisContext.class, RETURNS_DEEP_STUBS);
            when(context.readWorkbookHolder().getHeadRowNumber()).thenReturn(2);
            when(context.readRowHolder().getRowIndex()).thenReturn(0, 1, 2, 2, 3, 3);
            listener.invokeHeadMap(Map.of(1, "购买明细", 2, "购买明细", 3, "购买明细"), context);
            listener.invokeHeadMap(Map.of(1, "价格表", 2, "产品🔗", 3, "产品SKU🔗"), context);
            listener.invoke(Map.of(1, "销售目录", 2, productName, 3, first), context);
            listener.invoke(Map.of(1, "销售目录", 2, productName, 3, second), context);
            listener.doAfterAllAnalysed(context);
            return listener;
        }
    }
}
