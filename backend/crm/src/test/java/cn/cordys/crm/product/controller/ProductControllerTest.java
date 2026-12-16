package cn.cordys.crm.product.controller;

import cn.cordys.common.response.handler.RestControllerExceptionHandler;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductControllerTest {

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "null", "\" \""})
    void addRejectsBlankNameBeforeCallingService(String name) throws Exception {
        assertInvalid("{\"name\":" + name + ",\"price\":100,\"status\":\"SHELVE\"}", "name");
    }

    @Test
    void addRejectsMissingName() throws Exception {
        assertInvalid("{\"price\":100,\"status\":\"SHELVE\"}", "name");
    }

    @Test
    void addStillValidatesPrice() throws Exception {
        assertInvalid("{\"name\":\"Product\",\"price\":0,\"status\":\"SHELVE\"}", "price");
    }

    private void assertInvalid(String body, String field) throws Exception {
        ProductController controller = new ProductController();
        ProductService service = mock(ProductService.class);
        ReflectionTestUtils.setField(controller, "productService", service);
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RestControllerExceptionHandler()).build();

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            mvc.perform(post("/product/add").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(100400))
                    .andExpect(jsonPath("$.messageDetail." + field).isNotEmpty())
                    .andExpect(jsonPath("$.trace").doesNotExist());
        }
        verifyNoInteractions(service);
    }

    @Test
    void serverErrorHidesDatabaseDetails() {
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var response = new RestControllerExceptionHandler().handleException(new RuntimeException("SQL details"));
            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getBody().getMessage()).doesNotContain("SQL details");
            assertThat(response.getBody().getMessageDetail()).isNull();
        }
    }
}
