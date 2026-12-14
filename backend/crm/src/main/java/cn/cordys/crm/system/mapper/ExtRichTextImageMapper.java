package cn.cordys.crm.system.mapper;

import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.RichTextImageSource;
import cn.cordys.crm.system.constants.RichTextImageStatus;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtRichTextImageMapper {

    record Image(String id, String organizationId, String formId, String fieldId, String userId,
            String resourceId, String mime, long size, RichTextImageStatus status, long expiresAt) {
    }

    record Reference(String imageId, String organizationId, String formId, String resourceId,
            RichTextImageSource sourceType, String sourceId, String fieldId, boolean snapshotReadable) {
        public Reference(String imageId, String organizationId, String formId, String resourceId,
                RichTextImageSource sourceType, String sourceId, String fieldId) {
            this(imageId, organizationId, formId, resourceId, sourceType, sourceId, fieldId, false);
        }
    }

    record CleanupCandidate(String imageId, long scheduledAt) {
    }

    int insertImage(Image image);

    int finishUpload(@Param("id") String id,
            @Param("expiresAt") long expiresAt,
            @Param("now") long now,
            @Param("temporary") RichTextImageStatus temporary,
            @Param("uploading") RichTextImageStatus uploading);

    Image find(@Param("id") String id, @Param("lock") boolean lock);

    int bind(@Param("imageId") String imageId,
            @Param("resourceId") String resourceId,
            @Param("status") RichTextImageStatus status);

    List<Reference> referenceSource(@Param("orgId") String orgId,
            @Param("type") RichTextImageSource type,
            @Param("sourceId") String sourceId);

    List<Reference> referenceField(@Param("orgId") String orgId,
            @Param("formId") String formId,
            @Param("fieldId") String fieldId,
            @Param("type") RichTextImageSource type);

    String lockRichTextField(@Param("formId") String formId,
            @Param("fieldId") String fieldId,
            @Param("type") FieldType type);

    List<String> lockFieldValueIds(@Param("resourceTable") String resourceTable,
            @Param("orgId") String orgId,
            @Param("customFormId") String customFormId,
            @Param("fieldId") String fieldId);

    int deleteFieldValues(@Param("resourceTable") String resourceTable, @Param("ids") List<String> ids);

    List<Reference> referenceImage(@Param("imageId") String imageId);

    String lockReferencedImageId(@Param("imageId") String imageId);

    int addReference(Reference ref);

    int removeReference(Reference ref);

    int markPendingDelete(@Param("imageId") String imageId, @Param("status") RichTextImageStatus status);

    int insertCleanupTask(@Param("imageId") String imageId, @Param("now") long now);

    List<CleanupCandidate> expired(@Param("now") long now, @Param("status") RichTextImageStatus status,
            @Param("after") CleanupCandidate after);

    List<CleanupCandidate> due(@Param("now") long now, @Param("after") CleanupCandidate after);

    Integer lockTask(@Param("id") String id, @Param("now") long now);

    int retry(@Param("id") String id, @Param("attempts") int attempts, @Param("nextRun") long nextRun);

    int deleteCleanupTask(@Param("id") String id);

    int deletePendingImage(@Param("id") String id, @Param("status") RichTextImageStatus status);
}
