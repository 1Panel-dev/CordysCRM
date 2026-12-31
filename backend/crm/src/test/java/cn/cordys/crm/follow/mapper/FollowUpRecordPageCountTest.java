package cn.cordys.crm.follow.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.crm.TestApplication;
import cn.cordys.crm.follow.dto.request.RecordHomePageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpRecordListResponse;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("integration")
@SpringBootTest(classes = TestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Transactional
class FollowUpRecordPageCountTest {
    private static final String ORG = "record-count-test-org";
    private static final String OWNER = "record-count-test-owner";

    @Resource
    private JdbcTemplate jdbc;

    @Resource
    private ExtFollowUpRecordMapper mapper;

    @BeforeEach
    void seedRecords() {
        jdbc.update("""
                INSERT INTO clue (id, name, stage, organization_id, create_time, update_time, create_user,
                                  update_user, transition_type)
                VALUES ('count-clue-open', 'count test clue', 'NONE', ?, 1, 1, ?, ?, NULL),
                       ('count-clue-converted', 'count test clue', 'NONE', ?, 1, 1, ?, ?, 'CUSTOMER')
                """, ORG, OWNER, OWNER, ORG, OWNER, OWNER);
        insertRecord("count-record-other-org", "CLUE", "count-clue-open", "record-count-other-org", 500);
        insertRecord("count-record-converted", "CLUE", "count-clue-converted", ORG, 400);
        insertRecord("count-record-missing", "CLUE", "count-clue-missing", ORG, 300);
        insertRecord("count-record-open", "CLUE", "count-clue-open", ORG, 300);
        insertRecord("count-record-no-clue", "CUSTOMER", null, ORG, 200);
    }

    @Test
    void defaultCountMatchesBothPagesWithMissingAndUnconvertedLeads() {
        RecordHomePageRequest request = new RecordHomePageRequest();
        assertPage(request, 1, 3, List.of("count-record-missing", "count-record-open"));
        assertPage(request, 2, 3, List.of("count-record-no-clue"));
    }

    @Test
    void analyticsIdsMatchTheListForEveryPermissionScopeAndKeyword() {
        jdbc.update("""
                INSERT INTO sys_organization_user(id, organization_id, department_id, user_id,
                                                  create_time, update_time, create_user, update_user)
                VALUES ('count-member-1', ?, 'count-dept-a', ?, 1, 1, ?, ?),
                       ('count-member-2', ?, 'count-dept-b', 'count-other', 1, 1, ?, ?)
                """, ORG, OWNER, OWNER, OWNER, ORG, OWNER, OWNER);
        jdbc.update("UPDATE follow_up_record SET owner = 'count-other' WHERE id = 'count-record-missing'");
        var request = new RecordHomePageRequest();
        var all = new DeptDataPermissionDTO();
        all.setAll(true);
        assertVisibleIds(request, all, List.of("count-record-missing", "count-record-no-clue", "count-record-open"));
        var self = new DeptDataPermissionDTO();
        self.setSelf(true);
        assertVisibleIds(request, self, List.of("count-record-no-clue", "count-record-open"));
        var department = new DeptDataPermissionDTO();
        department.getDeptIds().add("count-dept-b");
        department.setViewId("DEPARTMENT");
        assertVisibleIds(request, department, List.of("count-record-missing"));
        department.setViewId("ALL");
        assertVisibleIds(request, department,
                List.of("count-record-missing", "count-record-no-clue", "count-record-open"));
        var invisible = new DeptDataPermissionDTO();
        invisible.setInvisible(true);
        assertVisibleIds(request, invisible, List.of());
        request.setKeyword("count test clue");
        assertVisibleIds(request, all, List.of("count-record-open"));
    }

    private void assertVisibleIds(RecordHomePageRequest request, DeptDataPermissionDTO permission,
            List<String> expected) {
        var original = mapper.selectTotalList(request, OWNER, ORG, permission).stream()
                .map(FollowUpRecordListResponse::getId).sorted().toList();
        assertEquals(expected, original);
        assertEquals(original, mapper.selectVisibleIds(request, OWNER, ORG, permission).stream().sorted().toList());
    }

    @Test
    void keywordCountMatchesTheFilteredList() {
        RecordHomePageRequest request = new RecordHomePageRequest();
        request.setKeyword("count test clue");
        assertPage(request, 1, 1, List.of("count-record-open"));
    }

    private void insertRecord(String id, String type, String leadId, String org, long followTime) {
        jdbc.update("""
                INSERT INTO follow_up_record (id, type, clue_id, content, organization_id, follow_time, follow_method,
                                              owner, create_time, update_time, create_user, update_user)
                VALUES (?, ?, ?, 'test', ?, ?, 'PHONE', ?, 1, 1, ?, ?)
                """, id, type, leadId, org, followTime, OWNER, OWNER, OWNER);
    }

    private void assertPage(RecordHomePageRequest request, int current, long total, List<String> ids) {
        DeptDataPermissionDTO permission = new DeptDataPermissionDTO();
        permission.setAll(true);
        try (Page<FollowUpRecordListResponse> page = PageHelper.startPage(current, 2)) {
            List<FollowUpRecordListResponse> rows = mapper.selectTotalList(request, OWNER, ORG, permission);
            assertEquals(total, page.getTotal());
            assertEquals(ids, rows.stream().map(FollowUpRecordListResponse::getId).toList());
        }
    }
}
