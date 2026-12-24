package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.resolver.field.TextResolver;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.product.service.ProductPriceService;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.InputMultipleField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.ProductSubField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.idev.excel.context.AnalysisContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class CustomFieldImportEventListenerTest {

    @Test
    void matchesPriceRowsBySourceFieldIdWhenCustomFieldsHaveNoBusinessKey() {
        var product = reference(new DatasourceField(), "101", "产品", "DATA_SOURCE");
        product.setDataSourceType("PRODUCT");
        product.setInternalKey("priceProduct");
        var amount = reference(new InputNumberField(), "102", "定价", "INPUT_NUMBER");
        amount.setBusinessKey("amount");
        var sku = reference(new InputField(), "103", "产品 SKU", "INPUT");
        var tags = reference(new InputMultipleField(), "104", "标签", "INPUT_MULTIPLE");
        var price = new DatasourceField();
        price.setId("price");
        price.setName("价格表");
        price.setType("DATA_SOURCE");
        price.setDataSourceType("PRICE");
        price.setReadable(true);
        price.setShowFields(List.of("101", "102", "103", "104"));
        price.setRefFields(List.of(product, amount, sku, tags));
        var table = new ProductSubField();
        table.setId("items");
        table.setName("明细");
        table.setType("SUB_PRODUCT");
        table.setReadable(true);
        table.setSubFields(List.of(price, product, amount, sku, tags));

        var prices = mock(ProductPriceService.class);
        when(prices.getBizIdsByResource("P", "产品A")).thenReturn(Set.of("S1", "S2", "S4"));
        when(prices.getPriceData("P", "amount", new BigDecimal("10000"))).thenReturn(Set.of("S1", "S4"));
        when(prices.getPriceData("P", "103", "4")).thenReturn(Set.of("S4"));
        when(prices.getPriceBlobData("P", "104", "[\"红色\",\"轻型\"]")).thenReturn(Set.of("S1"));
        var saved = new ArrayList<BaseResourceSubField>();
        try (var beans = mockStatic(CommonBeanFactory.class); var generator = TestUidGenerators.mockIds(beans);
                var resolvers = mockStatic(ModuleFieldResolverFactory.class, CALLS_REAL_METHODS)) {
            beans.when(() -> CommonBeanFactory.getBean(ProductPriceService.class)).thenReturn(prices);
            generator.when(IDGenerator::nextStr).thenReturn("id");
            // 价格表直接传入已解析的 ID，明细引用字段仍使用各自的解析器。
            resolvers.when(() -> ModuleFieldResolverFactory.getFieldResolver(price)).thenReturn(new TextResolver());
            var listener = new CustomFieldImportEventListener<>(List.of(table), CustomFormData.class, "org", "user",
                    "custom_form_data_field", "custom_form_data_field_blob",
                    (data, fields, blobs) -> saved.addAll(fields), 20, Map.of(), Map.of(), ImportType.ADD.name());
            var context = mock(AnalysisContext.class, RETURNS_DEEP_STUBS);
            when(context.readWorkbookHolder().getHeadRowNumber()).thenReturn(2);
            when(context.readRowHolder().getRowIndex()).thenReturn(0, 1, 2, 2, 3, 3);
            listener.invokeHeadMap(Map.of(0, "明细", 1, "明细", 2, "明细", 3, "明细", 4, "明细"), context);
            listener.invokeHeadMap(Map.of(0, "价格表", 1, "产品🔗", 2, "定价🔗", 3, "产品 SKU🔗", 4, "标签🔗"), context);
            listener.invoke(Map.of(0, "P", 1, "产品A", 2, "10000", 3, "4"), context);
            listener.invoke(Map.of(0, "P", 1, "产品A", 2, "10000", 4, "红色,轻型"), context);
            listener.doAfterAllAnalysed(context);
        }
        assertEquals(List.of("S4", "S1"), saved.stream().filter(field -> "price_sub".equals(field.getFieldId()))
                .map(BaseResourceSubField::getFieldValue).toList());
    }

    private static <T extends BaseField> T reference(T field, String id, String name, String type) {
        field.setId("price_ref_" + id);
        field.setName(name);
        field.setType(type);
        field.setResourceFieldId("price");
        field.setSubTableFieldId("details");
        return field;
    }
}
