package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.FileCommonService;
import cn.cordys.file.engine.DefaultRepositoryDir;
import cn.cordys.file.engine.FileRequest;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.DirectFieldAccessor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentChatAttachmentServiceTest {

    @TempDir
    Path root;
    private AgentChatAttachmentService service;
    private final Map<String, Attachment> rows = new HashMap<>();
    private Path temp;
    private Path target;
    private int reads;

    @BeforeEach
    void setup() throws IOException {
        temp = root.resolve("tmp/file/a.txt");
        target = root.resolve("org/pic/chat/file/a.txt");
        Files.createDirectories(temp.getParent());
        Files.writeString(temp, "test");
        service = new AgentChatAttachmentService(root);
        var fields = new DirectFieldAccessor(service);
        fields.setPropertyValue("attachmentService", new AttachmentService() {
            @Override
            public String uploadTemp(MultipartFile file, String fileName) {
                assertEquals("photo.png", fileName);
                return "image";
            }

            @Override
            public void checkTemporaryPermission(String id, String orgId, String userId) {
                if (!List.of("image", "file").contains(id) || !"org".equals(orgId) || !"user".equals(userId)) {
                    throw new GenericException("forbidden");
                }
            }
        });
        fields.setPropertyValue("fileCommonService", new FileCommonService() {
            @Override
            public List<File> getFolderFiles(FileRequest request) {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                reads++;
                File[] files = Path.of(root.toString(), request.getFolder()).toFile().listFiles();
                return files == null ? List.of() : List.of(files);
            }

            @Override
            public InputStream getFileInputStream(FileRequest request) {
                assertEquals(DefaultRepositoryDir.getTransferFileDir("org", "chat", "image"), request.getFolder());
                try {
                    return Files.newInputStream(Path.of(root.toString(), request.getFolder(), request.getFileName()));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        });
        fields.setPropertyValue("attachmentMapper", Proxy.newProxyInstance(BaseMapper.class.getClassLoader(),
                new Class<?>[]{BaseMapper.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "selectByPrimaryKey" -> rows.get(args[0]);
                    case "insert" -> {
                        assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                        Attachment attachment = (Attachment) args[0];
                        yield rows.putIfAbsent(attachment.getId(), attachment) == null ? 1 : 0;
                    }
                    default -> throw new AssertionError(method);
                }));
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    private void begin() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
    }

    private void complete(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
        TransactionSynchronizationManager.clear();
    }

    private AgentChatAttachmentService.PreparedAttachments prepare() {
        return service.prepareForRegistration(List.of("file"), List.of("file"), "org", "chat", "user");
    }

    @Test
    void uploadAndRunUseSharedTemporaryFileAndPromotionKeepsItsIdUntilCommit() throws IOException {
        Path image = root.resolve("tmp/image/photo.png");
        Files.createDirectories(image.getParent());
        Files.writeString(image, "image data");
        var file = (MultipartFile) Proxy.newProxyInstance(MultipartFile.class.getClassLoader(),
                new Class<?>[]{MultipartFile.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isEmpty" -> false;
                    case "getOriginalFilename" -> "folder/photo.png";
                    default -> throw new AssertionError(method);
                });
        var ids = service.upload(List.of(file));
        var part = service.resolveForRun(ids, "org", "chat", "user").getFirst();
        assertEquals("image/png", part.getContentType());
        assertEquals("image data", new String(Base64.getDecoder().decode(part.getData())));

        try (var prepared = service.prepareForRegistration(null, ids, "org", "chat", "user")) {
            begin();
            service.registerPrepared(prepared, "org", "chat", "user", 1L);
            Attachment saved = rows.get(ids.getFirst());
            assertEquals(ids.getFirst(), saved.getId());
            assertEquals("chat", saved.getResourceId());
            assertEquals("user", saved.getCreateUser());
            assertTrue(Files.exists(image));
            complete(TransactionSynchronization.STATUS_COMMITTED);
        }
        assertFalse(Files.exists(image.getParent()));
        var resumed = service.resolveForRun(ids, "org", "chat", "user").getFirst();
        assertEquals(part.getData(), resumed.getData());
        assertEquals(2, reads);
        assertThrows(GenericException.class, () -> service.resolveForRun(ids, "org", "other-chat", "user"));
    }

    @Test
    void commitKeepsOneCopyAndAllowsOnlySameOwnerToReuseIt() throws IOException {
        try (var prepared = prepare()) {
            assertTrue(rows.isEmpty());
            assertEquals("test", Files.readString(target));
            assertThrows(GenericException.class, this::prepare);
            assertEquals("test", Files.readString(target));
            begin();
            service.registerPrepared(prepared, "org", "chat", "user", 1L);
        }
        assertTrue(Files.exists(temp));
        assertEquals(1, rows.size());
        assertEquals("a.txt", rows.get("file").getName());
        assertEquals(4L, rows.get("file").getSize().longValue());
        complete(TransactionSynchronization.STATUS_COMMITTED);
        assertFalse(Files.exists(temp.getParent()));
        assertEquals("test", Files.readString(target));
        try (var reused = prepare()) {
            begin();
            service.registerPrepared(reused, "org", "chat", "user", 2L);
            complete(TransactionSynchronization.STATUS_COMMITTED);
        }
        assertEquals(1L, rows.get("file").getCreateTime().longValue());
        var record = new ChatRecordCollector("request", "chat", "问题", "user", List.of("file"), null);
        assertEquals("text/plain", service.historyContent(record, "org").getLast().getContentType());
        var foreign = new ChatRecordCollector("request", "chat", "问题", "other", List.of("file"), null);
        var otherChat = new ChatRecordCollector("request", "other", "问题", "user", List.of("file"), null);
        assertThrows(GenericException.class, () -> service.historyContent(foreign, "org"));
        assertThrows(GenericException.class, () -> service.historyContent(otherChat, "org"));
        assertThrows(GenericException.class, () -> service.historyContent(record, "other"));
    }

    @Test
    void usesLastExtensionWithoutGuessingUnknownMediaTypes() {
        assertEquals("image/jpeg", AgentAttachmentContent.forRun("a.b.JpEg", new byte[0]).getContentType());
        assertEquals("application/octet-stream", AgentAttachmentContent.forRun("png", new byte[0]).getContentType());
        assertEquals("application/octet-stream", AgentAttachmentContent.forRun("a.pdf.exe", new byte[0]).getContentType());
    }

    @Test
    void rollbackOnlyRemovesOwnCopyAndUnknownCommitKeepsBoth() throws IOException {
        try (var prepared = prepare()) {
            begin();
            service.registerPrepared(prepared, "org", "chat", "user", 1L);
            rows.clear();
            complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        assertFalse(Files.exists(target.getParent()));
        assertEquals("test", Files.readString(temp));
        try (var prepared = prepare()) {
            begin();
            service.registerPrepared(prepared, "org", "chat", "user", 2L);
            complete(TransactionSynchronization.STATUS_UNKNOWN);
        }
        assertEquals("test", Files.readString(target));
        assertEquals("test", Files.readString(temp));
    }

    @Test
    void failureBeforeRegistrationLeavesExistingFilesAndSourceUntouched() throws IOException {
        assertThrows(GenericException.class, () ->
                service.prepareForRegistration(List.of("file", "missing"), null, "org", "chat", "user"));
        assertFalse(Files.exists(target));
        try (var prepared = prepare()) {
            assertThrows(GenericException.class, () -> service.registerPrepared(prepared, "org", "other", "user", 1L));
            assertThrows(IllegalStateException.class, () ->
                    service.registerPrepared(prepared, "org", "chat", "user", 1L));
        }
        assertFalse(Files.exists(target));
        Files.createDirectories(target.getParent());
        Files.writeString(target, "original");
        assertThrows(GenericException.class, this::prepare);
        assertTrue(rows.isEmpty());
        assertEquals("original", Files.readString(target));
        assertEquals("test", Files.readString(temp));
    }

    @Test
    void temporaryAttachmentCannotBeReadByAnotherUserOrRegisteredOutsideItsDirectory() {
        assertThrows(GenericException.class, () -> service.resolveForRun(List.of("file"), "org", "chat", "other"));
        assertThrows(GenericException.class, () ->
                service.prepareForRegistration(List.of("file"), null, "org", "chat", "other"));
        assertThrows(GenericException.class, () ->
                service.prepareForRegistration(null, List.of("file"), "other", "chat", "user"));
        assertEquals(0, reads);
        assertTrue(rows.isEmpty());
        assertTrue(Files.exists(temp));
        assertThrows(GenericException.class, () ->
                service.prepareForRegistration(List.of("../user/file"), null, "org", "chat", "other"));
        assertThrows(GenericException.class, () ->
                service.prepareForRegistration(List.of("file"), null, "org", "../other", "user"));
        assertFalse(Files.exists(target));
    }
}
