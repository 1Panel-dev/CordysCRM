package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.FileCommonService;
import cn.cordys.file.engine.DefaultRepositoryDir;
import cn.cordys.file.engine.FileRequest;
import cn.cordys.file.engine.FileValidate;
import cn.cordys.file.engine.StorageType;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * 附件文件的读取、独占复制与回收。临时文件按上传者核验，正式文件必须由调用方先核验登记归属。
 */
@Slf4j
final class AgentAttachmentFiles {

    private final Path repository;

    AgentAttachmentFiles(Path repository) {
        this.repository = repository;
    }

    static void removeFile(Path file) {
        removeIfPresent(file);
        // 仅删除空的附件目录，禁止递归清理其他请求后来写入的文件。
        removeIfPresent(file.getParent());
    }

    private static void removeIfPresent(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat.attachment] cleanup failed: {}");
        }
    }

    private static void validateSegment(String id) {
        if (StringUtils.isBlank(id) || StringUtils.containsAny(id, '/', '\\', '\0')
                || ".".equals(id) || "..".equals(id)) {
            throw new GenericException("附件目录无效");
        }
    }

    static String sanitizeFileName(String original) {
        if (StringUtils.isBlank(original)) {
            return "attachment";
        }
        String normalized = original.replace('\\', '/');
        int idx = normalized.lastIndexOf('/');
        String name = StringUtils.defaultIfBlank(normalized.substring(idx + 1), "attachment");
        validateSegment(name);
        return name;
    }

    static byte[] readTempBytes(Path file) {
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new GenericException("读取附件失败", e);
        }
    }

    static byte[] readStoredBytes(Attachment stored, FileCommonService fileCommonService) {
        FileRequest request = new FileRequest(
                DefaultRepositoryDir.getTransferFileDir(
                        stored.getOrganizationId(), stored.getResourceId(), stored.getId()),
                StringUtils.defaultIfBlank(stored.getStorage(), StorageType.LOCAL.name()), stored.getName());
        try (InputStream in = fileCommonService.getFileInputStream(request)) {
            if (in == null) {
                throw new GenericException("附件不存在或已被删除");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new GenericException("读取附件失败", e);
        }
    }

    TempFile requireTempFile(String id, String orgId, String userId, AttachmentService attachmentService,
            FileCommonService fileCommonService) {
        // 异步读取和登记均使用发起对话时的身份，先核验共享临时附件归属再访问目录。
        validateSegment(id);
        validateSegment(orgId);
        validateSegment(userId);
        attachmentService.checkTemporaryPermission(id, orgId, userId);
        FileRequest request = new FileRequest(DefaultRepositoryDir.getTempFileDir(id), StorageType.LOCAL.name(), null);
        Path folder = localFolder(request.getFolder());
        List<File> files = fileCommonService.getFolderFiles(request);
        if (files == null || files.size() != 1) {
            throw new GenericException("附件不存在或已被删除");
        }
        File file = files.getFirst();
        if (file == null || !folder.equals(file.toPath().normalize().getParent())
                || !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw new GenericException("附件不存在或已被删除");
        }
        return new TempFile(file.toPath(), file.length());
    }

    /**
     * 仓库通用复制会覆盖同名文件。这里按原 LOCAL 路径独占创建目标，只有创建者能回收自己的副本。
     */
    Path copyToFormal(String id, TempFile temp, String orgId, String conversationId) {
        validateSegment(conversationId);
        Path folder = localFolder(DefaultRepositoryDir.getTransferFileDir(orgId, conversationId, id));
        Path target = folder.resolve(temp.name());
        boolean createdFolder = false;
        boolean createdFile = false;
        try {
            Files.createDirectories(folder.getParent());
            Files.createDirectory(folder);
            createdFolder = true;
            try (var in = Files.newInputStream(temp.path(), LinkOption.NOFOLLOW_LINKS);
                 var out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                createdFile = true;
                temp.copyTo(in, out);
            }
            return target;
        } catch (IOException e) {
            if (createdFile) {
                removeFile(target);
            } else if (createdFolder) {
                removeIfPresent(folder);
            }
            throw new GenericException("转存附件失败", e);
        }
    }

    private Path localFolder(String folder) {
        FileValidate.validateFileName(folder);
        Path path = Path.of(repository.toString(), folder).normalize();
        if (!path.startsWith(repository)) {
            throw new GenericException("附件目录无效");
        }
        for (Path parent = path; !parent.equals(repository); parent = parent.getParent()) {
            if (Files.isSymbolicLink(parent)) {
                throw new GenericException("附件目录无效");
            }
        }
        return path;
    }

    record TempFile(Path path, long size) {
        void copyTo(InputStream input, OutputStream output) throws IOException {
            if (input.transferTo(output) != size) {
                throw new IOException("附件大小已变化");
            }
        }

        String name() {
            return path.getFileName().toString();
        }
    }
}
