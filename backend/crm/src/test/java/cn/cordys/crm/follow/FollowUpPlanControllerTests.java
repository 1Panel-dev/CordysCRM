package cn.cordys.crm.follow;

import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.follow.dto.request.PlanHomePageRequest;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class FollowUpPlanControllerTests extends BaseTest {

    protected static final String MODULE_FORM = "module/form";
    private static final String BASE_PATH = "/follow/plan/";

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(0)
    void testModuleField() throws Exception {
        this.requestGetWithOkAndReturn(MODULE_FORM);
    }

    @Test
    @Transactional
    @Sql("/dml/init_follow_plan_owner_test.sql")
    void allPlansKeepsHistoryWhenOwnerNoLongerExists() throws Exception {
        PlanHomePageRequest request = new PlanHomePageRequest();
        request.setViewId("ALL");
        request.setStatus("ALL");
        request.setKeyword("plan-owner-fixture");
        request.setCurrent(1);
        request.setPageSize(2);

        requestPostWithOk(DEFAULT_PAGE, request)
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.list[0].owner").value("admin"))
                .andExpect(jsonPath("$.data.list[1].owner").value("former-owner"))
                .andExpect(jsonPath("$.data.optionMap.owner[0].name").isNotEmpty())
                .andExpect(jsonPath("$.data.optionMap.owner[1].id").value("former-owner"))
                .andExpect(jsonPath("$.data.optionMap.owner[1].name").value(""));
    }
}
