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
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.ProductSubField;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.metadata.CellExtra;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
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
        assertEquals("第" + errorRow + "行错误： 「购买明细」匹配到多行，请补充或核对「目录价🔗」或「型号🔗」;",
                listener.getErrList().getFirst().getErrMsg());
        assertEquals(1, listener.getSuccessCount());
        var links = saved.stream().filter(field -> "price_sub".equals(field.getFieldId())).toList();
        assertEquals(1, links.size());
        assertEquals("S2", links.getFirst().getFieldValue());
        assertEquals("1", links.getFirst().getRowId());
    }

    @Test
    void prefersUniqueProductThenAmountOverConflictingReferences() {
        var listener = importRows(
                Map.of(1, "销售目录", 2, "专业版", 3, "SKU-2", 4, "10"),
                Map.of(1, "销售目录", 2, "标准版", 3, "SKU-2", 4, "10", 5, "蓝"));
        assertEquals(List.of(), listener.getErrRows());
        assertEquals(List.of("S3", "S1"), saved.stream().filter(field -> "price_sub".equals(field.getFieldId()))
                .map(BaseResourceSubField::getFieldValue).toList());
    }

    @Test
    void picksOnlyTheUniqueBestDetailWithinTheProduct() {
        var listener = importRows(
                Map.of(1, "销售目录", 2, "标准版", 3, "SKU-2", 4, "999", 5, "红", 6, "大"),
                Map.of(1, "销售目录", 2, "标准版", 3, "SKU-2", 5, "红"));
        assertEquals(List.of(3), listener.getErrRows());
        assertEquals(List.of("S1"), saved.stream().filter(field -> "price_sub".equals(field.getFieldId()))
                .map(BaseResourceSubField::getFieldValue).toList());
    }

    @Test
    void reportsRenamedHeadersInsteadOfMatchingAnotherProductOrCatalog() {
        var listener = importRows(Map.of(1, "销售目录", 2, "不存在", 3, "SKU-2", 4, "10"), Map.of(2, "专业版"));
        assertEquals("第3行错误： 「购买明细」未找到匹配项，请核对「价目表、商品🔗」;", listener.getErrList().getFirst().getErrMsg());
        assertEquals("第4行错误： 「购买明细」请填写「价目表」;", listener.getErrList().getLast().getErrMsg());
        assertEquals(List.of(), saved);
    }

    @Test
    void supportsUniqueAmountOrSkuWithoutProduct() {
        var listener = importRows(Map.of(1, "销售目录", 4, "10"), Map.of(1, "销售目录", 3, "SKU-2"));
        assertEquals(List.of(), listener.getErrRows());
        assertEquals(List.of("S1", "S2"), saved.stream().filter(field -> "price_sub".equals(field.getFieldId()))
                .map(BaseResourceSubField::getFieldValue).toList());
    }

    @Test
    void asksForMissingProductOrRemainingColumnsWhenAmountIsShared() {
        var listener = importRows(Map.of(1, "销售目录"), Map.of(1, "销售目录", 2, "标准版", 4, "20"));
        assertEquals("第3行错误： 「购买明细」请填写「商品🔗」;", listener.getErrList().getFirst().getErrMsg());
        assertEquals("第4行错误： 「购买明细」匹配到多行，请补充或核对「型号🔗」或「颜色🔗」;",
                listener.getErrList().getLast().getErrMsg());
        assertEquals(List.of(), saved);
    }

    private CustomFieldImportEventListener<Contract> importRows(String productName, String first, String second) {
        return importRows(Map.of(1, "销售目录", 2, productName, 3, first),
                Map.of(1, "销售目录", 2, productName, 3, second));
    }

    private CustomFieldImportEventListener<Contract> importRows(Map<Integer, String> first, Map<Integer, String> second) {
        DatasourceField product = new DatasourceField();
        product.setId("price_ref_product");
        product.setName("商品");
        product.setInternalKey("priceProduct");
        product.setDataSourceType("PRODUCT");
        product.setResourceFieldId("price");
        product.setSubTableFieldId("details");

        InputNumberField amount = new InputNumberField();
        amount.setId("price_ref_amount-id");
        amount.setName("目录价");
        amount.setType("INPUT_NUMBER");
        amount.setInternalKey("priceProductAmount");
        amount.setBusinessKey("amount");
        amount.setResourceFieldId("price");
        amount.setSubTableFieldId("details");
        InputField sku = reference("sku-id", "型号");
        InputField color = reference("color", "颜色");
        InputField size = reference("size", "规格");

        DatasourceField price = new DatasourceField();
        price.setId("price");
        price.setName("价目表");
        price.setReadable(true);
        price.setType("DATA_SOURCE");
        price.setDataSourceType("PRICE");
        price.setShowFields(List.of("product", "sku-id", "amount-id", "color", "size"));
        price.setRefFields(List.of(product, sku, amount, color, size));

        ProductSubField table = new ProductSubField();
        table.setId("items");
        table.setName("购买明细");
        table.setType("SUB_PRODUCT");
        table.setReadable(true);
        table.setSubFields(List.of(price, product, sku, amount, color, size));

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
        when(prices.getPriceData("P", "amount", BigDecimal.TEN)).thenReturn(Set.of("S1"));
        when(prices.getPriceData("P", "amount", BigDecimal.valueOf(20))).thenReturn(Set.of("S1", "S2"));
        when(prices.getPriceData("P", "color", "红")).thenReturn(Set.of("S1"));
        when(prices.getPriceData("P", "color", "蓝")).thenReturn(Set.of("S2"));
        when(prices.getPriceData("P", "size", "大")).thenReturn(Set.of("S1"));

        var messages = ResourceBundle.getBundle("i18n.cordys-crm", Locale.SIMPLIFIED_CHINESE);
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = mockStatic(IDGenerator.class);
                var translator = mockStatic(Translator.class, call -> {
                    Object[] args = call.getArguments();
                    return MessageFormat.format(messages.getString((String) args[0]),
                            Arrays.copyOfRange(args, 1, args.length));
                })) {
            beans.when(() -> CommonBeanFactory.getBean(ProductPriceService.class)).thenReturn(prices);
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
            listener.invokeHeadMap(Map.of(1, "购买明细", 2, "购买明细", 3, "购买明细",
                    4, "购买明细", 5, "购买明细", 6, "购买明细"), context);
            listener.invokeHeadMap(Map.of(1, "价目表", 2, "商品🔗", 3, "型号🔗",
                    4, "目录价🔗", 5, "颜色🔗", 6, "规格🔗"), context);
            listener.invoke(first, context);
            listener.invoke(second, context);
            listener.doAfterAllAnalysed(context);
            return listener;
        }
    }

    private InputField reference(String id, String name) {
        InputField field = new InputField();
        field.setId("price_ref_" + id);
        field.setName(name);
        field.setType("INPUT");
        field.setResourceFieldId("price");
        field.setSubTableFieldId("details");
        return field;
    }
}
