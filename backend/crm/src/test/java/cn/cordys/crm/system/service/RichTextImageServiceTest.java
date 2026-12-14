package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.constants.RichTextImageSource;
import cn.cordys.crm.system.dto.field.RichTextField;
import cn.cordys.crm.system.constants.RichTextImageStatus;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.CleanupCandidate;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Image;
import cn.cordys.file.engine.FileCenter;
import cn.cordys.file.engine.FileRepository;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Reference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RichTextImageServiceTest {
    private final ExtRichTextImageMapper extRichTextImageMapper = mock(ExtRichTextImageMapper.class);
    private final RichTextImageService service = new RichTextImageService();
    private final Reference current = new Reference("1", "org", "form", "record", RichTextImageSource.CURRENT, "record", "field");

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "extRichTextImageMapper", extRichTextImageMapper);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        when(extRichTextImageMapper.referenceSource("org", RichTextImageSource.CURRENT, "record")).thenReturn(List.of(current));
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void retainsImageWhenFieldIsReinsertedInTheSameTransaction() {
        service.afterFieldRowsDeleted("org", "record",
                () -> Map.of("field", List.of("""
                        {"type":"doc","content":[{"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}]}
                        """)));
        finishTransaction();

        verify(extRichTextImageMapper, never()).removeReference(current);
        verify(extRichTextImageMapper, never()).insertCleanupTask(eq("1"), anyLong());
    }

    @Test
    void removingCurrentReferenceRetainsImageWhenSnapshotStillReferencesIt() {
        when(extRichTextImageMapper.lockReferencedImageId("1")).thenReturn("1");
        service.afterFieldRowsDeleted("org", "record", Map::of);
        finishTransaction();

        verify(extRichTextImageMapper).removeReference(current);
        verify(extRichTextImageMapper, never()).insertCleanupTask(eq("1"), anyLong());
    }

    @Test
    void onlyQueuesLastReferenceAtCommit() {
        service.afterFieldRowsDeleted("org", "record", Map::of);

        verify(extRichTextImageMapper, never()).insertCleanupTask(eq("1"), anyLong());
        finishTransaction();

        verify(extRichTextImageMapper).removeReference(current);
        verify(extRichTextImageMapper).markPendingDelete("1", RichTextImageStatus.PENDING_DELETE);
        verify(extRichTextImageMapper).insertCleanupTask(eq("1"), anyLong());
    }

    @Test
    void businessSnapshotRetainsImageWhenCurrentFieldIsRemoved() {
        ModuleFormService forms = mock(ModuleFormService.class);
        ReflectionTestUtils.setField(service, "moduleFormService", forms);
        RichTextField field = new RichTextField();
        field.setId("field");
        field.setType("RICH_TEXT");
        field.setReadable(true);
        when(forms.getAllFields("form")).thenReturn(List.of(field));
        when(extRichTextImageMapper.find("1", true)).thenReturn(new Image("1", "org", "form", "field", "user",
                "record", "image/png", 100, RichTextImageStatus.BOUND, 0));
        service.syncBusinessSnapshot("org", "record", "snapshot", """
                {"moduleFields":[{"fieldId":"field","fieldValue":{"type":"doc","content":[
                  {"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}
                ]}}]}
                """, """
                {"fields":[{"id":"field","type":"RICH_TEXT","readable":true}]}
                """);

        Reference historical = new Reference("1", "org", "form", "record", RichTextImageSource.BUSINESS_SNAPSHOT,
                "snapshot", "field", true);
        verify(extRichTextImageMapper).addReference(historical);
        when(extRichTextImageMapper.lockReferencedImageId("1")).thenReturn("1", (String) null);
        service.afterFieldRowsDeleted("org", "record", Map::of);
        finishTransaction();
        verify(extRichTextImageMapper, never()).insertCleanupTask(eq("1"), anyLong());

        TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.initSynchronization();
        when(extRichTextImageMapper.referenceSource("org", RichTextImageSource.BUSINESS_SNAPSHOT, "snapshot"))
                .thenReturn(List.of(historical));
        service.removeBusinessSnapshot("org", "snapshot");
        finishTransaction();
        verify(extRichTextImageMapper).removeReference(historical);
        verify(extRichTextImageMapper).insertCleanupTask(eq("1"), anyLong());
    }

    @Test
    void historicalPreviewUsesSnapshotVisibilityAndCurrentResourcePermission() {
        AttachmentPermissionService permissions = mock(AttachmentPermissionService.class);
        ReflectionTestUtils.setField(service, "attachmentPermissionService", permissions);
        Reference historical = new Reference("1", "org", "form", "record", RichTextImageSource.BUSINESS_SNAPSHOT,
                "snapshot", "field", true);

        boolean allowed = ReflectionTestUtils.invokeMethod(service, "canRead", historical, "reader");
        assertThat(allowed).isTrue();
        doThrow(new GenericException("forbidden")).when(permissions).checkBusinessPermission("record", "other", "org");
        boolean denied = ReflectionTestUtils.invokeMethod(service, "canRead", historical, "other");
        assertThat(denied).isFalse();
    }

    @Test
    void databaseFailureRollsBackOneTaskAndContinuesAcrossPages() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        SimpleTransactionStatus failed = new SimpleTransactionStatus();
        SimpleTransactionStatus next = new SimpleTransactionStatus();
        SimpleTransactionStatus later = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(failed, next, later);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(transactions));
        CleanupCandidate first = new CleanupCandidate("1", 10);
        CleanupCandidate second = new CleanupCandidate("2", 10);
        CleanupCandidate third = new CleanupCandidate("3", 20);
        when(extRichTextImageMapper.due(anyLong(), eq(null))).thenReturn(List.of(first, second));
        when(extRichTextImageMapper.due(anyLong(), eq(second))).thenReturn(List.of(third));
        when(extRichTextImageMapper.find("1", true)).thenThrow(new IllegalStateException("database failure"));

        service.cleanup();

        verify(transactions).rollback(failed);
        verify(transactions).commit(next);
        verify(transactions).commit(later);
        verify(extRichTextImageMapper).find("2", true);
        verify(extRichTextImageMapper).find("3", true);
    }

    @Test
    void fileDeletionFailureSchedulesRetryFromFailureTime() throws Exception {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(transactions));
        when(extRichTextImageMapper.due(anyLong(), eq(null))).thenReturn(List.of(new CleanupCandidate("1", 10)));
        when(extRichTextImageMapper.find("1", true)).thenReturn(new Image("1", "org", "form", "field", "user",
                "record", "image/png", 100, RichTextImageStatus.PENDING_DELETE, 0));
        when(extRichTextImageMapper.lockTask(eq("1"), anyLong())).thenReturn(2);
        FileRepository repository = mock(FileRepository.class);
        doThrow(new IOException("storage failure")).when(repository).delete(any());
        long before = System.currentTimeMillis();
        try (var fileCenter = mockStatic(FileCenter.class)) {
            fileCenter.when(() -> FileCenter.getRepository("LOCAL")).thenReturn(repository);
            service.cleanup();
        }

        var nextRunAt = org.mockito.ArgumentCaptor.forClass(Long.class);
        verify(extRichTextImageMapper).retry(eq("1"), eq(3), nextRunAt.capture());
        assertThat(nextRunAt.getValue()).isBetween(before + Duration.ofMinutes(4).toMillis(),
                System.currentTimeMillis() + Duration.ofMinutes(4).toMillis());
        verify(extRichTextImageMapper, never()).deleteCleanupTask("1");
    }

    private void finishTransaction() {
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.beforeCommit(false));
    }
}
