package cn.cordys.common.response.handler;

import cn.cordys.common.util.Translator;
import org.apache.shiro.UnavailableSecurityManagerException;
import org.apache.shiro.authz.UnauthorizedException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RestControllerExceptionHandlerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FailureController())
            .setControllerAdvice(new ResultResponseBodyAdvice(), new RestControllerExceptionHandler()).build();

    @Test
    void missingImageReturnsNotFoundWithoutResourcePath() throws Exception {
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            mvc.perform(get("/assets/private-id.png").accept(MediaType.IMAGE_PNG))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value(100404))
                    .andExpect(jsonPath("$.message").value("http_result_not_found"))
                    .andExpect(content().string(not(containsString("private-id"))));
        }
    }

    @Test
    void shiroFailuresKeepAuthenticationAndPermissionResponsesSeparate() throws Exception {
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            mvc.perform(get("/unavailable"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401))
                    .andExpect(jsonPath("$.message").value("http_result_unauthorized"))
                    .andExpect(content().string(not(containsString("internal-context"))));
            mvc.perform(get("/forbidden"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        }
    }

    @RestController
    static class FailureController {

        @GetMapping("/assets/private-id.png")
        void missingImage() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "assets/private-id.png", "/assets/private-id.png");
        }

        @GetMapping("/unavailable")
        void unavailable() {
            throw new UnavailableSecurityManagerException("internal-context");
        }

        @GetMapping("/forbidden")
        void forbidden() {
            throw new UnauthorizedException("denied");
        }
    }
}
