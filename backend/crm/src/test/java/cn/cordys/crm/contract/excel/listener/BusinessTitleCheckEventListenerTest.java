package cn.cordys.crm.contract.excel.listener;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.excel.domain.UserExcelDataUs;
import cn.idev.excel.context.AnalysisContext;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class BusinessTitleCheckEventListenerTest {

    @Test
    void validatesOriginalUpdateHeadersBeforeMappingRecognizedColumns() {
        ImportRequest request = new ImportRequest();
        request.setImportType(ImportType.UPDATE.name());
        AnalysisContext context = mock(AnalysisContext.class);
        try (var beans = mockStatic(CommonBeanFactory.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var listener = new BusinessTitleCheckEventListener(UserExcelDataUs.class, Map.of(), "org",
                    List.of(List.of("Name")), request);
            assertThrows(GenericException.class, () -> listener.invokeHeadMap(Map.of(0, "Name"), context));
            assertThrows(GenericException.class, () -> listener.invokeHeadMap(Map.of(0, "ID"), context));
            Map<Integer, String> headers = new HashMap<>(Map.of(0, "ID", 1, "Name", 2, "City"));
            listener.invokeHeadMap(headers, context);
            assertEquals(Map.of(0, "ID", 1, "name", 2, "City"), headers);
        }
    }
}
