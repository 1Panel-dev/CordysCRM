package cn.cordys.crm.system.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.service.CustomerLogService;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.dto.field.RichTextField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BaseModuleLogServiceRichTextTest {

    @Test
    void richTextFieldChangeDisplaysPlainTextAndImageLinkText() throws Exception {
        Object oldDocument = JSON.parseObject("""
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"paragraph","content":[
                    {"type":"text","text":"旧内容"},
                    {"type":"text","text":"详情","marks":[{"type":"link","attrs":{"href":"https://example.com"}}]},
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}
                  ]}
                ]}}
                """);
        Object newDocument = JSON.parseObject("""
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"paragraph","content":[
                    {"type":"text","text":"新内容"},
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/2","alt":"截图"}}
                  ]}
                ]}}
                """);
        String oldLog = JSON.toJSONString(Map.of("id", "customer-1", "rich-text", oldDocument));
        String newLog = JSON.toJSONString(Map.of("id", "customer-1", "rich-text", newDocument));

        List<JsonDifferenceDTO> differences = new SysOperationLogService().getJsonDifferences(oldLog, newLog);
        assertThat(differences).singleElement().satisfies(diff -> {
            assertThat(diff.getColumn()).isEqualTo("rich-text");
            assertThat(diff.getOldValue()).isInstanceOf(Map.class);
            assertThat(diff.getNewValue()).isInstanceOf(Map.class);
        });

        RichTextField field = new RichTextField();
        field.setId("rich-text");
        field.setType(FieldType.RICH_TEXT.name());
        field.setName("富文本");
        ModuleFormConfigDTO formConfig = new ModuleFormConfigDTO();
        formConfig.setFields(List.of(field));
        ModuleFormCacheService formCacheService = mock(ModuleFormCacheService.class);
        when(formCacheService.getBusinessFormConfig(FormKey.CUSTOMER.getKey(), "org-id")).thenReturn(formConfig);
        ModuleFormService formService = mock(ModuleFormService.class);
        when(formService.getOptionMap(eq(formConfig), anyList())).thenReturn(Map.of());
        CustomerLogService logService = new CustomerLogService();

        try (var beans = mockStatic(CommonBeanFactory.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            beans.when(() -> CommonBeanFactory.getBean(ModuleFormCacheService.class)).thenReturn(formCacheService);
            beans.when(() -> CommonBeanFactory.getBean(ModuleFormService.class)).thenReturn(formService);

            JsonDifferenceDTO result = logService.handleLogField(differences, "org-id").getFirst();
            assertThat(result.getColumnName()).isEqualTo("富文本");
            assertThat(result.getOldValueName()).isEqualTo("旧内容详情/rich-text/image/preview/1");
            assertThat(result.getNewValueName()).isEqualTo("新内容截图");
        }
    }
}
