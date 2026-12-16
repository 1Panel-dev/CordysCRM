package cn.cordys.crm.system.mapper;

import cn.cordys.crm.system.constants.RichTextImageSource;
import cn.cordys.crm.system.constants.RichTextImageStatus;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.CleanupCandidate;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RichTextImageMapperTest {
    private final Configuration configuration = new Configuration();

    RichTextImageMapperTest() throws IOException {
        String resource = "ExtRichTextImageMapper.xml";
        try (var xml = ExtRichTextImageMapper.class.getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void mapsStoredEnumValuesToRecordConstructorArguments() {
        assertThat(configuration.getMappedStatement(statement("find")).getResultMaps().getFirst()
                .getConstructorResultMappings())
                .anyMatch(arg -> "status".equals(arg.getColumn()) && arg.getJavaType() == RichTextImageStatus.class);
        assertThat(configuration.getMappedStatement(statement("referenceSource")).getResultMaps().getFirst()
                .getConstructorResultMappings())
                .anyMatch(arg -> "source_type".equals(arg.getColumn()) && arg.getJavaType() == RichTextImageSource.class);
    }

    @Test
    void rendersMariaDbCompatibleSharedLocksForFieldAndReferenceChecks() {
        var field = configuration.getMappedStatement(statement("lockRichTextField"));
        var reference = configuration.getMappedStatement(statement("lockReferencedImageId"));

        assertThat(field.getBoundSql(Map.of("fieldId", "field", "formId", "form", "type", "RICH_TEXT")).getSql())
                .endsWith("lock in share mode");
        assertThat(reference.getBoundSql(Map.of("imageId", "1")).getSql())
                .contains("limit 1").endsWith("lock in share mode");
    }

    @Test
    void rendersScopedCleanupQueryWithRowLock() {
        var statement = configuration.getMappedStatement(statement("lockFieldValueIds"));
        var query = statement.getBoundSql(Map.of("resourceTable", "custom_form_data", "orgId", "org",
                "customFormId", "form", "fieldId", "field"));

        assertThat(query.getSql()).contains("from `custom_form_data_field_blob`", "resource.custom_form_id = ?",
                "limit 500 for update")
                .doesNotContain("` blob", " blob\n", " blob ")
                .contains("fieldValue.id");
        assertThat(query.getParameterMappings()).extracting(mapping -> mapping.getProperty())
                .containsExactly("fieldId", "orgId", "customFormId");
    }

    @Test
    void expiredImagesPageByTimeAndIdWithinOneStatus() {
        var statement = configuration.getMappedStatement(statement("expired"));
        var query = statement.getBoundSql(Map.of("now", 200L, "status", RichTextImageStatus.TEMP,
                "after", new CleanupCandidate("42", 100L)));

        assertThat(query.getSql()).contains("status = ?", "expires_at <= ?", "expires_at > ?",
                "expires_at = ? and id > ?", "order by expires_at, id limit 100");
        assertThat(query.getParameterMappings()).extracting(mapping -> mapping.getProperty())
                .containsExactly("status", "now", "after.scheduledAt", "after.scheduledAt", "after.imageId");
    }

    @Test
    void dueTasksUseImageIdToAdvancePastTasksWithTheSameTime() {
        var statement = configuration.getMappedStatement(statement("due"));
        var first = statement.getBoundSql(Map.of("now", 200L));
        var next = statement.getBoundSql(Map.of("now", 200L, "after", new CleanupCandidate("42", 100L)));

        assertThat(first.getSql()).contains("order by next_run_at, image_id limit 100")
                .doesNotContain("image_id > ?");
        assertThat(next.getSql()).contains("next_run_at > ?", "next_run_at = ? and image_id > ?",
                "order by next_run_at, image_id limit 100");
    }

    private static String statement(String name) {
        return ExtRichTextImageMapper.class.getName() + "." + name;
    }
}
