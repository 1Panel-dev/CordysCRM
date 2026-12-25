package cn.cordys.crm.product.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.opportunity.domain.OpportunityQuotationField;
import cn.cordys.crm.product.domain.ProductPrice;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductPriceDeleteReasonTest {

    @Test
    @SuppressWarnings("unchecked")
    void missingAndReferencedPricesAreDistinctAndNeitherIsDeleted() {
        var service = new ProductPriceService();
        BaseMapper<ProductPrice> prices = mock(BaseMapper.class);
        BaseMapper<OpportunityQuotationField> fields = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "productPriceMapper", prices);
        ReflectionTestUtils.setField(service, "opportunityFieldMapper", fields);
        ReflectionTestUtils.setField(service, "opportunityQuotationFieldBlobBaseMapper", mock(BaseMapper.class));
        when(prices.selectByPrimaryKey("linked")).thenReturn(new ProductPrice());
        when(fields.selectListByLambda(any())).thenReturn(List.of(new OpportunityQuotationField()));

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var missing = assertThrows(GenericException.class, () -> service.delete("missing"));
            assertEquals("RESOURCE_NOT_FOUND", missing.getReasonCode());
            var linked = assertThrows(GenericException.class, () -> service.delete("linked"));
            assertEquals("RESOURCE_REFERENCED", linked.getReasonCode());
            assertEquals("product.price.in.use.cannot.delete", linked.getMessage());
        }
        verify(prices, never()).deleteByPrimaryKey(any());
    }
}
