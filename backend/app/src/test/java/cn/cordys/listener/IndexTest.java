package cn.cordys.listener;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IndexTest {

    @ParameterizedTest
    @ValueSource(strings = {"/mobile", "/mobile/"})
    void mobileEntryForwardsToTheSamePage(String path) throws Exception {
        MockMvcBuilders.standaloneSetup(new Index()).build()
                .perform(get(path))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/mobile/index.html"));
    }
}
