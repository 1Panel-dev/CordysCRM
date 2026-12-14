package cn.cordys.crm.system.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExtOperationLogMapperTest {

    @Test
    void limitsLatestChangesWithinResourceAndOrganization() throws IOException {
        Configuration configuration = new Configuration();
        String resource = "ExtOperationLogMapper.xml";
        try (var xml = ExtOperationLogMapper.class.getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, configuration, resource, configuration.getSqlFragments()).parse();
        }
        // 只解析变更记录查询，避免校验同文件中依赖公共排序片段的其他语句。
        String id = ExtOperationLogMapper.class.getName() + ".listChangeLog";
        var statement = configuration.getMappedStatement(id, false);
        var query = statement.getBoundSql(Map.of("modules", List.of("customer", "pool"),
                "resourceId", "resource", "orgId", "org", "limit", 1000));

        assertThat(query.getSql().replaceAll("\\s+", " ").trim())
                .contains("t.organization_id = ?", "t.resource_id = ?", "t.module IN")
                .endsWith("ORDER BY t.create_time DESC, t.id DESC LIMIT ?");
        assertThat(query.getParameterMappings().getLast().getProperty()).isEqualTo("limit");
    }
}
