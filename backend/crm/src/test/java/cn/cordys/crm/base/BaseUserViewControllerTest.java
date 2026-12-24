package cn.cordys.crm.base;

import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.dto.request.PosRequest;
import cn.cordys.crm.system.domain.UserView;
import cn.cordys.crm.system.dto.request.UserViewAddRequest;
import cn.cordys.crm.system.dto.request.UserViewUpdateRequest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户视图接口的共同用例。每个业务模块独享测试实例，按顺序复用本模块创建的视图 ID。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class BaseUserViewControllerTest extends BaseTest {

    private static final String DETAIL = "detail/{0}";
    private static final String FIXED = "fixed/{0}";
    private static final String POS = "edit/pos";
    private static final String ENABLE = "enable/{0}";
    private String viewId;

    @Override
    protected abstract String getBasePath();

    @Test
    @Order(1)
    protected void testAdd() throws Exception {
        viewId = addView();
    }

    private String addView() throws Exception {
        UserViewAddRequest request = new UserViewAddRequest();
        request.setName("测试视图11");
        request.setSearchMode("AND");
        request.setConditions(buildConditions());
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        UserView resultData = getResultData(mvcResult, UserView.class);
        return resultData.getId();
    }

    private List<FilterCondition> buildConditions() {
        List<FilterCondition> conditions = new ArrayList<>();

        FilterCondition condition1 = new FilterCondition();
        condition1.setName("123123312312");
        condition1.setValue(null);
        condition1.setOperator("EMPTY");
        condition1.setMultipleValue(false);
        condition1.setType("LOCATION");

        FilterCondition condition2 = new FilterCondition();
        condition2.setName("1231233333");
        condition2.setValue("""
                [
                                "2"
                            ]""");
        condition2.setOperator("IN");
        condition2.setMultipleValue(false);
        condition2.setType("1231");

        conditions.add(condition1);
        conditions.add(condition2);
        return conditions;
    }

    @Test
    @Order(2)
    protected void testUpdate() throws Exception {
        UserViewUpdateRequest request = new UserViewUpdateRequest();
        request.setId(viewId);
        request.setName("更新試圖22");
        request.setConditions(buildConditions());
        this.requestPost(DEFAULT_UPDATE, request);

        request.setId("123123123");
        this.requestPost(DEFAULT_UPDATE, request);
    }

    @Test
    @Order(3)
    protected void testGetDetail() throws Exception {
        this.requestGet(DETAIL, viewId);
    }

    @Test
    @Order(4)
    protected void testList() throws Exception {
        this.requestGet(DEFAULT_LIST);
    }

    @Test
    @Order(5)
    protected void testFixed() throws Exception {
        this.requestGet(FIXED, viewId);
    }

    @Test
    @Order(5)
    protected void testSortPos() throws Exception {
        String moveId = viewId;
        viewId = addView();
        PosRequest request = new PosRequest();
        request.setOrgId(DEFAULT_ORGANIZATION_ID);
        request.setMoveId(moveId);
        request.setTargetId(viewId);
        request.setMoveMode("after");
        this.requestGet(POS, request);
    }

    @Test
    @Order(6)
    protected void testEnable() throws Exception {
        this.requestGet(ENABLE, viewId);
    }

    @Test
    @Order(10)
    protected void testDelete() throws Exception {
        this.requestGetWithOk(DEFAULT_DELETE, viewId);
    }
}
