package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.form.service.CustomFormDataService;
import cn.cordys.crm.system.constants.RichTextImageSource;
import cn.cordys.crm.system.dto.field.RichTextField;
import cn.cordys.crm.system.constants.RichTextImageStatus;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.CleanupCandidate;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Image;
import cn.cordys.file.engine.FileCenter;
import cn.cordys.file.engine.FileRepository;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Reference;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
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

    @ParameterizedTest
    @CsvSource({ "png, 1", "png, 0", "bmp, 1", "gif, 1" })
    void uploadChecksRecordPermissionAndRequiresActiveLease(String format, int updatedRows) throws IOException {
        ModuleForm form = prepareUploadForm("contract", "org");
        ResourcePermissionService permissions = mock(ResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "resourcePermissionService", permissions);
        ReflectionTestUtils.setField(service, "files", mock(FileCommonService.class));
        when(extRichTextImageMapper.finishUpload(eq("1"), anyLong(), anyLong(), eq(RichTextImageStatus.TEMP),
                eq(RichTextImageStatus.UPLOADING))).thenReturn(updatedRows);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), format, bytes);
        MockMultipartFile file =
                new MockMultipartFile("file", "test." + format, "application/octet-stream", bytes.toByteArray());

        try (var organization = mockStatic(OrganizationContext.class); var session = mockStatic(SessionUtils.class);
                var ids = mockStatic(IDGenerator.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org");
            session.when(SessionUtils::getUserId).thenReturn("user");
            ids.when(IDGenerator::nextStr).thenReturn("1");

            if (updatedRows == 1) {
                assertThat(service.upload(file, "CONTRACT", "field", "record").imageId()).isEqualTo("1");
            } else {
                assertThatThrownBy(() -> service.upload(file, "CONTRACT", "field", "record"))
                        .isInstanceOf(GenericException.class).hasMessage("Rich text image upload expired");
            }
        }

        verify(permissions).checkResourcePermission("CONTRACT:UPDATE", "record", "contract", "user", "org");
        verify(extRichTextImageMapper).insertImage(argThat(image -> form.getId().equals(image.formId())
                && "org".equals(image.organizationId()) && "record".equals(image.resourceId())
                && ("image/" + format).equals(image.mime())));
    }

    @Test
    void uploadUsesCustomFormBusinessIdForPermission() {
        prepareUploadForm("custom-form", "org");
        CustomFormDataService permissions = mock(CustomFormDataService.class);
        ReflectionTestUtils.setField(service, "customFormDataService", permissions);
        GenericException forbidden = new GenericException("denied");
        doThrow(forbidden).when(permissions).checkRichTextUploadPermission("custom-form", null, "user", "org");

        try (var organization = mockStatic(OrganizationContext.class); var session = mockStatic(SessionUtils.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org");
            session.when(SessionUtils::getUserId).thenReturn("user");

            assertThatThrownBy(() -> service.upload(new MockMultipartFile("file", new byte[0]), "custom-form",
                    "field", null)).isSameAs(forbidden);
        }
        verify(extRichTextImageMapper, never()).insertImage(any());
    }

    @Test
    void uploadRejectsBuiltInFormFromAnotherOrganization() {
        prepareUploadForm("contract", "org");
        try (var organization = mockStatic(OrganizationContext.class); var session = mockStatic(SessionUtils.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("another-org");
            session.when(SessionUtils::getUserId).thenReturn("user");

            assertThatThrownBy(() -> service.upload(new MockMultipartFile("file", new byte[0]), "contract",
                    "field", null)).isInstanceOf(GenericException.class);
        }
        verify(extRichTextImageMapper, never()).insertImage(any());
    }

    @SuppressWarnings("unchecked")
    private ModuleForm prepareUploadForm(String formKey, String orgId) {
        BaseMapper<ModuleForm> mapper = mock(BaseMapper.class);
        ModuleForm form = new ModuleForm();
        form.setId("form");
        form.setFormKey(formKey);
        form.setOrganizationId(orgId);
        when(mapper.selectOne(argThat(probe -> formKey.equals(probe.getFormKey())
                && orgId.equals(probe.getOrganizationId())))).thenReturn(form);
        when(mapper.selectByPrimaryKey(form.getId())).thenReturn(form);
        ReflectionTestUtils.setField(service, "moduleFormMapper", mapper);

        ModuleFormService forms = mock(ModuleFormService.class);
        RichTextField field = new RichTextField();
        field.setId("field");
        field.setType("RICH_TEXT");
        field.setEditable(true);
        when(forms.getAllFields(form.getId())).thenReturn(List.of(field));
        ReflectionTestUtils.setField(service, "moduleFormService", forms);
        return form;
    }

    @Test
    void savingPastedImageCopiesItOnlyWhenSourceRecordIsReadable() throws Exception {
        prepareUploadForm("customer", "org");
        ModuleFormService forms = (ModuleFormService) ReflectionTestUtils.getField(service, "moduleFormService");
        forms.getAllFields("form").getFirst().setReadable(true);
        AttachmentPermissionService permissions = mock(AttachmentPermissionService.class);
        ReflectionTestUtils.setField(service, "attachmentPermissionService", permissions);
        doThrow(new GenericException("denied")).when(permissions).checkBusinessPermission("record", "denied", "org");
        when(extRichTextImageMapper.lockRichTextField("form", "field",
                cn.cordys.crm.system.constants.FieldType.RICH_TEXT)).thenReturn("field");
        when(extRichTextImageMapper.find("1", true)).thenReturn(new Image("1", "org", "form", "field", "user",
                "record", "image/png", 1, RichTextImageStatus.BOUND, 0));
        when(extRichTextImageMapper.referenceImage("1")).thenReturn(List.of(current));
        String document = """
                {"type":"doc","content":[{"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}]}
                """;
        assertThatThrownBy(() -> service.saveField("customer", "org", "new-record", "denied", "field", document))
                .isInstanceOf(GenericException.class);
        verify(extRichTextImageMapper, never()).insertImage(any());

        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(manager));
        FileCommonService files = mock(FileCommonService.class);
        ReflectionTestUtils.setField(service, "files", files);
        when(files.getFileInputStream(any())).thenReturn(new ByteArrayInputStream(new byte[] {1}));
        when(extRichTextImageMapper.finishUpload(eq("2"), anyLong(), anyLong(), eq(RichTextImageStatus.TEMP),
                eq(RichTextImageStatus.UPLOADING))).thenReturn(1);
        try (var ids = mockStatic(IDGenerator.class); var fileCenter = mockStatic(FileCenter.class)) {
            ids.when(IDGenerator::nextStr).thenReturn("2");
            fileCenter.when(() -> FileCenter.getRepository("LOCAL")).thenReturn(mock(FileRepository.class));

            String saved = service.saveField("customer", "org", "new-record", "user", "field", document);
            assertThat(RichTextDocument.parse(saved).images()).containsExactly("2");
        }
        verify(extRichTextImageMapper).bind("2", "new-record", RichTextImageStatus.BOUND);
        verify(extRichTextImageMapper).addReference(new Reference("2", "org", "form", "new-record",
                RichTextImageSource.CURRENT, "new-record", "field"));
        verify(extRichTextImageMapper, never()).bind(eq("1"), any(), any());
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
                {"moduleFields":[{"fieldId":"field","fieldValue":{"version":1,"doc":{"type":"doc","content":[
                  {"type":"image","attrs":{"src":"/rich-text/image/preview/1"}}
                ]}}}]}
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
    void approvalSnapshotOnlyImageCannotBeRestoredByAnOrdinaryFieldSaveWithoutReadAccess() {
        prepareUploadForm("contract", "org");
        Reference snapshot = new Reference("1", "org", "form", "record", RichTextImageSource.SNAPSHOT,
                "snapshot", "field");
        Image image = new Image("1", "org", "form", "field", "user", "record", "image/png", 100,
                RichTextImageStatus.BOUND, 0);
        when(extRichTextImageMapper.referenceImage("1")).thenReturn(List.of(snapshot));
        Runnable bindImage = () -> ReflectionTestUtils.invokeMethod(service, "validateBinding", image,
                "org", "form", "record", "user", "field");

        assertThatThrownBy(bindImage::run).isInstanceOf(GenericException.class);
        HitApprovalAspect.executeSnapshotRevert(bindImage);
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
