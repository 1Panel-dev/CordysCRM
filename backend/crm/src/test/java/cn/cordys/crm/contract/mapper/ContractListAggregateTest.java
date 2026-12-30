package cn.cordys.crm.contract.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.crm.TestApplication;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@SpringBootTest(classes = TestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Transactional
class ContractListAggregateTest {

    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private ExtContractMapper mapper;

    @Test
    void aggregatesLargestValidMainFieldValueOncePerContract() {
        for (String id : List.of("agg-a", "agg-b", "agg-c", "agg-d", "agg-e")) {
            jdbc.update("""
                    INSERT INTO contract (id, name, customer_id, owner, number, amount, stage, organization_id,
                                          create_time, update_time, create_user, update_user)
                    VALUES (?, ?, 'customer', 'owner', ?, 100, 'SIGNED', 'agg-org', 1, 1, 'owner', 'owner')
                    """, id, id, id);
        }
        jdbc.update("""
                INSERT INTO contract_field (id, resource_id, field_id, field_value, ref_sub_id, row_id) VALUES
                    ('agg-1', 'agg-a', 'due', '39,125.28', '', ''),
                    ('agg-2', 'agg-a', 'due', '39,000.00', NULL, NULL),
                    ('agg-3', 'agg-a', 'due', '9,999', NULL, NULL),
                    ('agg-4', 'agg-a', 'due', '99,999', 'sub', '1'),
                    ('agg-5', 'agg-b', 'due', '39125.28', NULL, NULL),
                    ('agg-6', 'agg-b', 'due', '39125.28', NULL, NULL),
                    ('agg-7', 'agg-c', 'due', '-1,000.00', NULL, NULL),
                    ('agg-8', 'agg-c', 'due', '-20.28', NULL, NULL),
                    ('agg-9', 'agg-d', 'due', '0', NULL, NULL),
                    ('agg-10', 'agg-e', 'due', '12,34', NULL, NULL),
                    ('agg-11', 'agg-e', 'due', '', NULL, NULL)
                """);

        var fields = List.of(new Column("due", null, EnumSet.allOf(Method.class)));
        var row = mapper.aggregateList(new ListStatisticRequest(), "agg-org", "owner",
                new DeptDataPermissionDTO(), fields);

        assertThat(row.get("amount")).isEqualByComparingTo("500");
        assertThat(row.get("v0_SUM")).isEqualByComparingTo("78230.28");
        assertThat(row.get("v0_AVG")).isEqualByComparingTo("19557.57");
        assertThat(row.get("v0_MIN")).isEqualByComparingTo("-20.28");
        assertThat(row.get("v0_MAX")).isEqualByComparingTo("39125.28");
    }
}
