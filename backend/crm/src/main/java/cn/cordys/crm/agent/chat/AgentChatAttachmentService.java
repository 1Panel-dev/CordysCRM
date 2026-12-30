package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.agent.chat.AgentAttachmentFiles.TempFile;
import cn.cordys.crm.agent.dto.AgentMessageContentPart;
import cn.cordys.crm.agent.dto.AgentRunAttachment;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.FileCommonService;
import cn.cordys.file.engine.DefaultRepositoryDir;
import cn.cordys.file.engine.StorageType;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 对话附件服务：上传时落盘并返回附件 ID，执行时按 ID 读文件转 Base64。
 */
@Service
public class AgentChatAttachmentService {

    private final AgentAttachmentFiles storage;

    @Resource
    private AttachmentService attachmentService;

    @Resource
    private FileCommonService fileCommonService;

    @Resource
    private BaseMapper<Attachment> attachmentMapper;

    public AgentChatAttachmentService() {
        this(Path.of(DefaultRepositoryDir.getDefaultDir()));
    }

    AgentChatAttachmentService(Path repository) {
        this.storage = new AgentAttachmentFiles(repository);
    }

    /**
     * 复用普通临时附件的目录和上传者归属记录，上传后即可使用图片预览接口。
     */
    public List<String> upload(List<MultipartFile> files) {
        if (CollectionUtils.isEmpty(files)) {
            throw new GenericException("上传文件不能为空");
        }
        List<String> ids = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                throw new GenericException("上传文件不能为空");
            }
            String name = AgentAttachmentFiles.sanitizeFileName(file.getOriginalFilename());
            ids.add(attachmentService.uploadTemp(file, name));
        }
        return ids;
    }

    public List<AgentRunAttachment> resolveForRun(
            List<String> attachmentIds, String orgId, String conversationId, String userId) {
        if (CollectionUtils.isEmpty(attachmentIds)) {
            return List.of();
        }
        Owner owner = new Owner(orgId, conversationId, userId);
        return attachmentIds.stream().map(id -> readAttachment(id, owner)).toList();
    }

    private AgentRunAttachment readAttachment(String id, Owner owner) {
        Attachment stored = findStoredAttachment(id, owner);
        if (stored == null) {
            try {
                var temp = temporaryFile(id, owner);
                return AgentAttachmentContent.forRun(temp.name(), AgentAttachmentFiles.readTempBytes(temp.path()));
            } catch (GenericException e) {
                // 转存事务可能在读取临时文件时提交。重查仍须核对原用户、组织和会话。
                stored = findStoredAttachment(id, owner);
                if (stored == null) {
                    throw e;
                }
            }
        }
        byte[] bytes = AgentAttachmentFiles.readStoredBytes(stored, fileCommonService);
        return AgentAttachmentContent.forRun(stored.getName(), bytes);
    }

    private TempFile temporaryFile(String id, Owner owner) {
        return storage.requireTempFile(id, owner.orgId(), owner.userId(), attachmentService, fileCommonService);
    }

    /**
     * 先核验会话权限，再在登记事务外准备文件。调用方须用 try-with-resources 覆盖登记调用。
     * 相同附件在图片和文件中重复引用时只复制一次，已转正的附件只核对归属。
     */
    public PreparedAttachments prepareForRegistration(List<String> attachmentIds, List<String> picIds,
            String orgId, String conversationId, String userId) {
        var owner = new Owner(orgId, conversationId, userId);
        var ids = new LinkedHashSet<>(CollectionUtils.emptyIfNull(attachmentIds));
        ids.addAll(CollectionUtils.emptyIfNull(picIds));
        if (!ids.isEmpty() && TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("请在登记事务外准备附件");
        }
        var prepared = new PreparedAttachments(owner);
        boolean ready = false;
        try {
            for (String id : ids) {
                prepareAttachment(id, prepared);
            }
            ready = true;
            return prepared;
        } finally {
            if (!ready) {
                prepared.close();
            }
        }
    }

    private void prepareAttachment(String id, PreparedAttachments prepared) {
        Owner owner = prepared.owner;
        if (findStoredAttachment(id, owner) == null) {
            try {
                var temp = temporaryFile(id, owner);
                Path target = storage.copyToFormal(id, temp, owner.orgId(), owner.conversationId());
                prepared.copies.add(new Copy(id, temp, target));
                return;
            } catch (GenericException e) {
                if (findStoredAttachment(id, owner) == null) {
                    throw e;
                }
            }
        }
        prepared.existing.add(id);
    }

    /**
     * 仅在锁定会话且请求登记成功后调用。附件表和原请求同事务，提交前保留临时文件。
     */
    public void registerPrepared(PreparedAttachments prepared, String orgId, String conversationId,
            String userId, long now) {
        Owner owner = new Owner(orgId, conversationId, userId);
        prepared.checkOwner(owner);
        prepared.existing.forEach(id -> requireRegistered(id, owner));
        prepared.bindToTransaction();
        for (Copy copy : prepared.copies) {
            insertAttachment(copy.id(), copy.temp(), orgId, conversationId, userId, now);
        }
    }

    /**
     * 归档时每个引用只查一次元数据，并按三项归属校验，禁止复用其他会话的文件。
     */
    List<AgentMessageContentPart> historyContent(ChatRecordCollector collector, String orgId) {
        var owner = new Owner(orgId, collector.getConversationId(), collector.getUserId());
        return AgentAttachmentContent.history(collector.getUserMessage(), collector.getAttachmentIds(),
                collector.getPicIds(), collector.getContext(), id -> requireRegistered(id, owner));
    }

    private Attachment requireRegistered(String id, Owner owner) {
        var stored = findStoredAttachment(id, owner);
        if (stored == null) {
            throw new GenericException("附件不存在或已被删除");
        }
        return stored;
    }

    private Attachment findStoredAttachment(String id, Owner owner) {
        if (StringUtils.isBlank(id)) {
            throw new GenericException("附件ID不能为空");
        }
        Attachment stored = attachmentMapper.selectByPrimaryKey(id);
        if (stored == null) {
            return null;
        }
        // 正式附件只允许原上传用户在原会话内复用，避免通过附件 ID 跨会话读取。
        owner.verify(stored, id);
        return stored;
    }

    private void insertAttachment(String id, TempFile temp, String orgId, String conversationId,
            String userId, long now) {
        Attachment attachment = new Attachment();
        attachment.setId(id);
        attachment.setName(temp.name());
        attachment.setType(AgentAttachmentContent.extension(temp.name()));
        attachment.setSize(temp.size());
        attachment.setStorage(StorageType.LOCAL.name());
        attachment.setOrganizationId(orgId);
        attachment.setResourceId(conversationId);
        attachment.setCreateTime(now);
        attachment.setCreateUser(userId);
        attachment.setUpdateTime(now);
        attachment.setUpdateUser(userId);
        if (!Integer.valueOf(1).equals(attachmentMapper.insert(attachment))) {
            throw new GenericException("登记附件失败");
        }
    }

    private record Owner(String orgId, String conversationId, String userId) {
        private void verify(Attachment stored, String id) {
            if (!Strings.CS.equals(stored.getId(), id)
                    || !Strings.CS.equals(stored.getOrganizationId(), orgId)
                    || !Strings.CS.equals(stored.getResourceId(), conversationId)
                    || !Strings.CS.equals(stored.getCreateUser(), userId)) {
                throw new GenericException("附件不存在或已被删除");
            }
        }
    }

    private record Copy(String id, TempFile temp, Path target) {
    }

    /**
     * 登记前由调用方持有，交给事务回调后 close 不再删除文件。
     */
    public static final class PreparedAttachments implements AutoCloseable {
        private final Owner owner;
        private final List<String> existing = new ArrayList<>();
        private final List<Copy> copies = new ArrayList<>();
        private boolean closed;

        private PreparedAttachments(Owner owner) {
            this.owner = owner;
        }

        private void checkOwner(Owner expected) {
            if (closed || !owner.equals(expected)) {
                throw new GenericException("附件与当前请求不匹配");
            }
        }

        private void bindToTransaction() {
            if (copies.isEmpty()) {
                return;
            }
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !TransactionSynchronizationManager.isSynchronizationActive()) {
                throw new IllegalStateException("附件登记需要事务");
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    // 提交结果不确定时保留两份文件，防止删除可能已被引用的正式文件。
                    if (status == STATUS_COMMITTED) {
                        copies.forEach(copy -> AgentAttachmentFiles.removeFile(copy.temp().path()));
                    } else if (status == STATUS_ROLLED_BACK) {
                        copies.forEach(copy -> AgentAttachmentFiles.removeFile(copy.target()));
                    }
                }
            });
            closed = true;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                copies.forEach(copy -> AgentAttachmentFiles.removeFile(copy.target()));
            }
        }
    }
}
