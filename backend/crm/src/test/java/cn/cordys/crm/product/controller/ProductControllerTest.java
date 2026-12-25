package cn.cordys.crm.product.controller;

import cn.cordys.common.response.handler.RestControllerExceptionHandler;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.product.dto.request.ProductEditRequest;
import cn.cordys.crm.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.Map;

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

    @Test
    void objectAndFieldValidationErrorsKeepTheirMessages() throws Exception {
        var errors = new BeanPropertyBindingResult(new ProductEditRequest(), "product");
        errors.reject("invalid", "产品字段组合无效");
        errors.rejectValue("name", "invalid", "产品名称无效");
        var parameter = new MethodParameter(ProductController.class.getMethod("add", ProductEditRequest.class), 0);
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var response = new RestControllerExceptionHandler()
                    .handleValidationExceptions(new MethodArgumentNotValidException(parameter, errors));
            assertThat(response.getCode()).isEqualTo(100400);
            assertThat(response.getMessageDetail()).isEqualTo(Map.of("product", "产品字段组合无效", "name", "产品名称无效"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{\"name\":\"private-value\"", "{\"price\":\"private-value\"}"})
    void unreadableBodyDoesNotExposeInputOrParserDetails(String body) throws Exception {
        var legacy = performAdd(body, false)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(100500))
                .andExpect(jsonPath("$.message").value("http_result_unknown_exception"))
                .andExpect(jsonPath("$.messageDetail").doesNotExist())
                .andExpect(jsonPath("$.reasonCode").doesNotExist())
                .andExpect(jsonPath("$.writeReceipt").doesNotExist())
                .andReturn().getResponse();
        assertThat(legacy.getContentAsString()).doesNotContain("private-value", "Exception", "ProductEditRequest");
        var response = performAdd(body, true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(100400))
                .andExpect(jsonPath("$.message").value("http_result_validate"))
                .andExpect(jsonPath("$.messageDetail").doesNotExist())
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private-value", "Exception", "ProductEditRequest");
    }

    private void assertInvalid(String body, String field) throws Exception {
        for (boolean requestReceipt : new boolean[] { false, true }) {
            performAdd(body, requestReceipt).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(100400))
                    .andExpect(jsonPath("$.messageDetail." + field).isNotEmpty());
        }
    }

    private ResultActions performAdd(String body, boolean requestReceipt) throws Exception {
        ProductController controller = new ProductController();
        ProductService service = mock(ProductService.class);
        ReflectionTestUtils.setField(controller, "productService", service);
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new RestControllerExceptionHandler()).build();

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            var request = post("/product/add").contentType(MediaType.APPLICATION_JSON).content(body);
            if (requestReceipt) {
                request.header("X-Cordys-Write-Receipt", "1");
            }
            var result = mvc.perform(request)
                    .andExpect(jsonPath("$.trace").doesNotExist());
            verifyNoInteractions(service);
            return result;
        }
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
