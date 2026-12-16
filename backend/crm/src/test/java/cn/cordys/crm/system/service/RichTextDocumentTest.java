package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RichTextDocumentTest {

    @Test
    void readsVersionedFieldAndRewritesInlineImagesInsideParagraphs() {
        String submitted = """
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"paragraph","attrs":{"textAlign":null,"indent":0,"lineHeight":null},"content":[
                    {"type":"text","text":"对对对"},
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/529511657337221120"}}
                  ]}
                ]}}
                """;
        var content = RichTextDocument.parse(JSON.parseObject(submitted));
        assertThat(content.images()).containsExactly("529511657337221120");
        assertThat(RichTextDocument.read(content.json())).isEqualTo(JSON.MAPPER.readTree(submitted));
        var copied = RichTextDocument.parse(content.rewriteImages(Map.of("529511657337221120", "2")));
        assertThat(copied.images()).containsExactly("2");
        assertThat(copied.document().path("version").intValue()).isEqualTo(1);
    }

    @Test
    void retainsManagedImagesAndDropsExternalAndInlineDataImages() {
        Object submitted = JSON.parseObject("""
                {"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"正文","marks":[{"type":"bold"}]}]},
                  {"type":"image","attrs":{"src":"/rich-text/image/preview/123","alt":"截图","srcset":"external 2x"}},
                  {"type":"image","attrs":{"src":"/rich-text/image/preview/123"}},
                  {"type":"image","attrs":{"src":"https://example.com/p.png"}},
                  {"type":"image","attrs":{"src":"data:image/png;base64,example"}}
                ]}
                """);
        RichTextDocument.Content content = RichTextDocument.parse(submitted);

        assertThat(content.images()).containsExactly("123");
        assertThat(content.json()).contains("正文", "bold", "截图")
                .doesNotContain("srcset", "https://", "data:image");
        assertThat(content.rewriteImages(Map.of("123", "456")))
                .contains("/rich-text/image/preview/456").doesNotContain("/rich-text/image/preview/123");
        assertThat(content.json()).contains("/rich-text/image/preview/123");
    }

    @Test
    void extractsImagesFromNestedNodesWithoutCountLimit() {
        var images = IntStream.rangeClosed(1, 21).mapToObj(id -> Map.of("type", "image",
                "attrs", Map.of("src", RichTextDocument.PREVIEW_PATH + id))).toList();
        var document = Map.of("type", "doc", "content", List.of(Map.of("type", "blockquote",
                "content", images)));

        assertThat(RichTextDocument.parse(document).images()).hasSize(21);
    }

    @Test
    void rejectsManagedImagesOnUnsupportedWritePaths() {
        assertThatThrownBy(() -> RichTextDocument.withoutManagedImages("""
                {"type":"doc","content":[{"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}]}
                """)).isInstanceOf(GenericException.class);
    }

    @Test
    void blankValueProducesAnEmptyDocumentForInPlaceUpdates() {
        var document = RichTextDocument.parse(" ").document().path("doc");

        assertThat(document.path("type").asString()).isEqualTo("doc");
        assertThat(document.path("content").get(0).path("type").asString()).isEqualTo("paragraph");
        assertThat(RichTextDocument.parse(null).json()).isNull();
    }

    @Test
    void rejectsNonDocumentValues() {
        assertThatThrownBy(() -> RichTextDocument.read("""
                {"version":2,"doc":{"type":"doc","content":[]}}
                """)).isInstanceOf(GenericException.class);
        assertThatThrownBy(() -> RichTextDocument.read("plain text")).isInstanceOf(GenericException.class);
        assertThatThrownBy(() -> RichTextDocument.parse(Map.of("type", "paragraph")))
                .isInstanceOf(GenericException.class);
    }

    @Test
    void removesEventAttributesAndUnsafeLinksWhileKeepingTextAndSafeLinks() {
        var content = RichTextDocument.parse("""
                {"type":"doc","content":[{"type":"paragraph","attrs":{"onclick":"ignored()"},"content":[
                  {"type":"text","text":"CRM","marks":[{"type":"bold"},
                    {"type":"link","attrs":{"href":"javascript:ignored()"}}]},
                  {"type":"text","text":" Docs","marks":[{"type":"link","attrs":{"href":"https://example.com"}}]}
                ]}]}
                """);

        assertThat(content.json()).contains("CRM", "bold", "https://example.com")
                .doesNotContain("onclick", "javascript:");
    }

    @Test
    void extractsPlainTextFromVersionedDocumentAndKeepsLinkText() {
        Object document = JSON.parseObject("""
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"heading","attrs":{"level":1},"content":[{"type":"text","text":"标题"}]},
                  {"type":"paragraph","content":[
                    {"type":"text","text":"第一段"},
                    {"type":"hardBreak"},
                    {"type":"text","text":"链接文字","marks":[{"type":"link","attrs":{"href":"https://example.com"}}]},
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/1","alt":"截图"}}
                  ]},
                  {"type":"paragraph","content":[
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/2"}},
                    {"type":"image","attrs":{"src":"/rich-text/image/preview/3","title":"附件"}}
                  ]},
                  {"type":"paragraph","content":[{"type":"text","text":"第二段"}]}
                ]}}
                """);

        assertThat(RichTextDocument.toPlainText(document))
                .isEqualTo("标题\n第一段\n链接文字截图\n/rich-text/image/preview/2附件\n第二段");
        assertThat(RichTextDocument.toPlainText(JSON.toJSONString(document)))
                .isEqualTo("标题\n第一段\n链接文字截图\n/rich-text/image/preview/2附件\n第二段");
    }

    @Test
    void extractsPlainTextFromLegacyAndImageOnlyValues() {
        assertThat(RichTextDocument.toPlainText("""
                {"type":"doc","content":[{"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}]}
                """)).isEqualTo("/rich-text/image/preview/1");
        assertThat(RichTextDocument.toPlainText("历史纯文本")).isEqualTo("历史纯文本");
        assertThat(RichTextDocument.toPlainText(" ")).isEmpty();
        assertThat(RichTextDocument.toPlainText(null)).isNull();
    }
}
