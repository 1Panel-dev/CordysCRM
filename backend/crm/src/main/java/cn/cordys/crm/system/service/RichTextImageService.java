package cn.cordys.crm.system.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.form.service.CustomFormDataService;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.RichTextImageSource;
import cn.cordys.crm.system.constants.RichTextImageStatus;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.CleanupCandidate;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Image;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper.Reference;
import cn.cordys.file.engine.FileCenter;
import cn.cordys.file.engine.FileRequest;
import cn.cordys.file.engine.StorageType;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.quartz.anno.QuartzScheduled;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 管理富文本编辑器中图片的上传、预览、引用和回收。
 *
 * <p>正文仍通过业务表单保存。图片文件由 {@link FileCommonService} 和本地文件仓库读写。
 * {@link ExtRichTextImageMapper} 分别维护 {@code rich_text_image} 图片元数据、
 * {@code rich_text_image_ref} 正文和快照引用，以及 {@code rich_text_image_cleanup} 清理任务。
 *
 * <ol>
 *   <li>预上传与预览。前端插图前调用 {@code POST /rich-text/image/upload}，以
 *       {@code multipart/form-data} 传入 {@code file}、{@code formId} 和 {@code fieldId}。
 *       {@code formId} 可传内置表单标识、自定义表单 ID 或表单主键，统一按当前组织解析为表单主键。
 *       编辑已有记录时同时传 {@code resourceId}，审批待办内编辑还可传 {@code approvalTaskId}。
 *       控制器调用 {@code upload} 校验上传权限和图片内容，写文件前登记 {@code UPLOADING}，
 *       写入成功后切换为 {@code TEMP}，返回 {@code imageId}、{@code previewUrl} 和 {@code expiresAt}。
 *       前端把 {@code previewUrl} 写入正文图片节点的 {@code attrs.src}。该地址对应
 *       {@code GET /rich-text/image/preview/{id}}，临时图片仅上传者可看，正式图片按有效引用鉴权。</li>
 *   <li>正文保存与绑定。前端沿用业务记录的新增或编辑接口提交 Tiptap JSON 文档。
 *       {@link cn.cordys.common.service.BaseResourceFieldService} 在保存事务中调用 {@code saveField}，
 *       由 {@link RichTextDocument} 校验 JSON 文档并提取系统图片 ID，再校验归属、将临时图片转为
 *       {@code BOUND} 并更新当前字段引用。从正文移除图片时，随正文保存即可解除相应引用。</li>
 *   <li>删除、快照与复制。{@code BaseResourceFieldService.deleteByResourceId} 和
 *       {@code deleteByResourceIds} 删除字段行后，经 {@code afterFieldRowsDeleted} 在提交前按最终正文
 *       核对引用，兼容编辑时先删后建。{@link ModuleFormService} 删除字段或表单定义时调用
 *       {@code removeField} 清理字段值和当前引用。审批服务通过 {@code copySnapshotReferences} 和
 *       {@code removeSnapshot} 管理审批快照引用。合同、发票、订单和报价单通过
 *       {@code syncBusinessSnapshot} 和 {@code removeBusinessSnapshot} 管理业务快照引用，
 *       图片预览依据快照记录的字段可见性及当前资源读取权限。跨资源复制通过 {@code copyField} 生成新图片 ID
 *       并改写目标正文，目标保存时再绑定。复制的临时元数据独立提交，供业务事务失败后过期回收。</li>
 *   <li>异步清理。解除最后一处引用时，{@code remove} 在持有图片行锁的事务内调用
 *       {@code enqueue}，将图片标为 {@code PENDING_DELETE} 并写入清理任务。
 *       {@link #scanExpiredUploads()} 每小时整点将过期临时图片和上传中断留下的图片加入队列。
 *       {@link #cleanup()} 每小时第 5 分钟处理到期任务。{@code cleanupFile} 复核图片状态和引用，
 *       再调用本地文件仓库删除文件。成功后移除元数据和任务，失败则保留任务并退避重试。</li>
 * </ol>
 */
@Service
@Slf4j
public class RichTextImageService {
    // 上传租约用于回收中断上传残留的文件，临时图片有效期从上传完成后开始计算。
    private static final long UPLOAD_LEASE = Duration.ofHours(1).toMillis();

    @Resource
    private ExtRichTextImageMapper extRichTextImageMapper;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;
    @Resource
    @Lazy
    private ModuleFormService moduleFormService;
    // 权限服务依赖审批流程和表单配置，图片上传和预览时才需要调用它。
    @Resource
    @Lazy
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    @Lazy
    private AttachmentPermissionService attachmentPermissionService;
    @Resource
    @Lazy
    private CustomFormDataService customFormDataService;
    @Resource
    private FileCommonService files;
    @Resource
    private TransactionTemplate transactionTemplate;

    @Value("${cordys.rich-text.image.temp-hours:24}")
    private long tempHours;

    public record UploadResponse(String imageId, String previewUrl, long expiresAt) {
    }

    public UploadResponse upload(MultipartFile file, String formId, String fieldId, String resourceId) {
        String orgId = OrganizationContext.getOrganizationId();
        String userId = SessionUtils.getUserId();
        resourceId = StringUtils.trimToNull(resourceId);
        if (StringUtils.isAnyBlank(orgId, userId, formId, fieldId)) {
            throw forbidden();
        }
        ModuleForm form = resolveUploadForm(formId, orgId);
        BaseField field = requireField(form.getId(), fieldId);
        if (!Boolean.TRUE.equals(field.getEditable())) {
            throw forbidden();
        }
        checkUploadPermission(form, resourceId, userId, orgId);
        String mime = imageMime(file);
        String id = IDGenerator.nextStr();
        // 先登记元数据。即使文件写入中断，清理任务仍能按图片 ID 找到残留文件。
        extRichTextImageMapper.insertImage(new Image(id, orgId, form.getId(), fieldId, userId, resourceId,
                mime, file.getSize(), RichTextImageStatus.UPLOADING, System.currentTimeMillis() + UPLOAD_LEASE));
        files.upload(file, fileRequest(id));
        long now = System.currentTimeMillis();
        long expiresAt = now + Duration.ofHours(tempHours).toMillis();
        finishUpload(id, expiresAt, now, "Rich text image upload expired");
        return new UploadResponse(id, RichTextDocument.PREVIEW_PATH + id, expiresAt);
    }

    /**
     * 根据上传内容识别允许的格式并检查图片尺寸，预览时使用识别出的 MIME 类型。
     */
    static String imageMime(MultipartFile file) {
        if (file.isEmpty()) {
            throw new GenericException("Empty rich text image");
        }
        try (InputStream stream = file.getInputStream(); var imageStream = ImageIO.createImageInputStream(stream)) {
            if (imageStream != null) {
                var readers = ImageIO.getImageReaders(imageStream);
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        reader.setInput(imageStream);
                        String mime = switch (reader.getFormatName().toLowerCase(java.util.Locale.ROOT)) {
                            case "jpeg", "jpg" -> "image/jpeg";
                            case "png" -> "image/png";
                            case "gif" -> "image/gif";
                            case "webp" -> "image/webp";
                            case "bmp" -> "image/bmp";
                            case "ico" -> {
                                // ICO 的宽高仅来自目录，还需检查首幅内嵌位图或 PNG 的图片头。
                                if (!reader.getImageTypes(0).hasNext()) {
                                    throw new GenericException(Translator.get("rich_text.image.invalid"));
                                }
                                yield "image/vnd.microsoft.icon";
                            }
                            default -> throw new GenericException("Unsupported rich text image format");
                        };
                        // 上传阶段仅读取图片头和尺寸，避免完整解码分配整张图片的像素内存。
                        if (reader.getWidth(0) > 0 && reader.getHeight(0) > 0) {
                            return mime;
                        }
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new GenericException(Translator.get("rich_text.image.invalid"), e);
        }
        throw new GenericException(Translator.get("rich_text.image.invalid"));
    }

    public ResponseEntity<org.springframework.core.io.Resource> preview(String id) {
        String orgId = OrganizationContext.getOrganizationId();
        String userId = SessionUtils.getUserId();
        if (StringUtils.isAnyBlank(id, orgId, userId)) {
            throw forbidden();
        }
        Image image = extRichTextImageMapper.find(id, false);
        if (image == null || !image.organizationId().equals(orgId)) {
            throw forbidden();
        }
        // 临时图片仅供上传者预览。正式图片的访问权限取决于仍有效的正文或快照引用。
        boolean allowed = switch (image.status()) {
            case TEMP -> image.userId().equals(userId) && image.expiresAt() > System.currentTimeMillis();
            case BOUND -> extRichTextImageMapper.referenceImage(id).stream()
                    .filter(ref -> matchesImage(ref, image)).anyMatch(ref -> canRead(ref, userId));
            default -> false;
        };
        if (!allowed) {
            throw forbidden();
        }
        InputStream stream = files.getFileInputStream(fileRequest(id));
        if (stream == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentLength(image.size()).contentType(MediaType.parseMediaType(image.mime()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff").body(new InputStreamResource(stream));
    }

    /**
     * 在调用方的保存事务内同步当前字段的图片引用，返回应随业务字段持久化的净化正文。
     */
    public String saveField(String formKey, String orgId, String resourceId, String userId, String fieldId,
            String document) {
        RichTextDocument.Content content = RichTextDocument.parse(document);
        List<Reference> old = extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.CURRENT, resourceId).stream()
                .filter(ref -> ref.fieldId().equals(fieldId)).toList();
        if (old.isEmpty() && content.images().isEmpty()) {
            return content.json();
        }
        requireTransaction();
        ModuleForm form = findForm(formKey, orgId);
        if (!content.images().isEmpty()
                && extRichTextImageMapper.lockRichTextField(form.getId(), fieldId, FieldType.RICH_TEXT) == null) {
            throw forbidden();
        }
        // 按图片 ID 顺序锁定新增和旧引用对应的图片，减少并发保存时的锁顺序冲突。
        Set<String> ids = new TreeSet<>(content.images());
        old.forEach(ref -> ids.add(ref.imageId()));
        Map<String, String> replacements = new HashMap<>();
        for (String id : ids) {
            Image image = extRichTextImageMapper.find(id, true);
            if (content.images().contains(id)) {
                String targetId = id;
                if (image != null && image.status() == RichTextImageStatus.BOUND
                        && !Strings.CS.equals(resourceId, image.resourceId())) {
                    if (StringUtils.isAnyBlank(userId, resourceId) || !orgId.equals(image.organizationId())
                            || !hasReadableCurrentReference(image, userId)) {
                        throw forbidden();
                    }
                    targetId = copyImage(image, orgId, form.getId(), fieldId, userId);
                    replacements.put(id, targetId);
                    extRichTextImageMapper.bind(targetId, resourceId, RichTextImageStatus.BOUND);
                } else {
                    validateBinding(image, orgId, form.getId(), resourceId, userId, fieldId);
                    if (image.status() == RichTextImageStatus.TEMP) {
                        extRichTextImageMapper.bind(targetId, resourceId, RichTextImageStatus.BOUND);
                    }
                }
                extRichTextImageMapper.addReference(new Reference(targetId, orgId, form.getId(), resourceId,
                        RichTextImageSource.CURRENT, resourceId, fieldId));
            } else {
                List<Reference> removed = old.stream().filter(ref -> ref.imageId().equals(id)).toList();
                // 等本次业务写入有机会登记新引用后，再判断从正文移除的图片是否可以回收。
                beforeCommit(() -> remove(removed));
            }
        }
        return replacements.isEmpty() ? content.json() : content.rewriteImages(replacements);
    }

    /**
     * 临时图需匹配上传人和目标字段。已绑定图限同一记录复用，业务快照中的图片还须通过历史读取权限校验。
     */
    private void validateBinding(Image image, String orgId, String formId, String resourceId, String userId,
            String fieldId) {
        if (StringUtils.isAnyBlank(userId, resourceId) || image == null
                || !image.organizationId().equals(orgId) || !image.formId().equals(formId)) {
            throw new GenericException("Invalid rich text image for field " + fieldId);
        }
        if (image.status() == RichTextImageStatus.TEMP && image.expiresAt() > System.currentTimeMillis()
                && image.userId().equals(userId) && image.fieldId().equals(fieldId)
                && (image.resourceId() == null || image.resourceId().equals(resourceId))) {
            return;
        }
        if (image.status() == RichTextImageStatus.BOUND && resourceId.equals(image.resourceId())
                && extRichTextImageMapper.referenceImage(image.id()).stream()
                        .filter(ref -> matchesImage(ref, image))
                        .anyMatch(ref -> canReuseBoundReference(ref, fieldId, userId))) {
            return;
        }
        throw new GenericException("Unavailable rich text image for field " + fieldId);
    }

    private boolean canReuseBoundReference(Reference ref, String fieldId, String userId) {
        // 普通保存可保留当前字段的原图。只有服务端回退可直接恢复审批快照中的同字段原图。
        boolean existingField = ref.sourceType() == RichTextImageSource.CURRENT
                || (ref.sourceType() == RichTextImageSource.SNAPSHOT && HitApprovalAspect.isRevertingSnapshot());
        return (existingField && ref.fieldId().equals(fieldId)) || canRead(ref, userId);
    }

    private boolean matchesImage(Reference ref, Image image) {
        return image.organizationId().equals(ref.organizationId()) && image.formId().equals(ref.formId())
                && Strings.CS.equals(image.resourceId(), ref.resourceId());
    }

    public void afterFieldRowsDeleted(String orgId, String resourceId,
            Supplier<Map<String, List<String>>> remainingFields) {
        if (extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.CURRENT, resourceId).isEmpty()) {
            return;
        }
        // 常规编辑会先删除字段行，提交前再根据最终正文决定哪些图片仍有引用。
        beforeCommit(() -> {
            Map<String, List<String>> remaining = remainingFields.get();
            remove(extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.CURRENT, resourceId).stream()
                    .filter(ref -> remaining.getOrDefault(ref.fieldId(), List.of()).stream()
                            .noneMatch(document -> RichTextDocument.parse(document).images()
                                    .contains(ref.imageId())))
                    .toList());
        });
    }

    public void removeField(String orgId, ModuleForm form, String fieldId) {
        remove(extRichTextImageMapper.referenceField(orgId, form.getId(), fieldId, RichTextImageSource.CURRENT));
        // 表名来自内置映射，自定义表单共用数据表，按表单 ID 限定。
        String formKey = form.getFormKey();
        String resourceTable = StatisticFieldService.dataTable(formKey);
        String customFormId = FormKey.allKeys().contains(formKey) ? null : formKey;
        List<String> fieldValueIds = extRichTextImageMapper.lockFieldValueIds(resourceTable, orgId, customFormId, fieldId);
        while (!fieldValueIds.isEmpty()) {
            extRichTextImageMapper.deleteFieldValues(resourceTable, fieldValueIds);
            fieldValueIds = extRichTextImageMapper.lockFieldValueIds(resourceTable, orgId, customFormId, fieldId);
        }
    }

    public void copySnapshotReferences(String orgId, String resourceId, String snapshotId, String snapshotData) {
        List<Reference> current = extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.CURRENT, resourceId);
        if (current.isEmpty()) {
            return;
        }
        Map<String, Set<String>> snapshotImages = snapshotImageIds(snapshotData);
        // 取实际快照正文与当前引用的交集，避免为快照未包含的图片延长保留期。
        List<Reference> retained = current.stream()
                .filter(ref -> snapshotImages.getOrDefault(ref.fieldId(), Set.of()).contains(ref.imageId())).toList();
        requireTransaction();
        for (String id : retained.stream().map(Reference::imageId).distinct().sorted().toList()) {
            Image image = extRichTextImageMapper.find(id, true);
            if (image != null && image.status() == RichTextImageStatus.BOUND) {
                retained.stream().filter(ref -> ref.imageId().equals(id)).forEach(ref -> extRichTextImageMapper.addReference(
                        new Reference(id, orgId, ref.formId(), resourceId,
                                RichTextImageSource.SNAPSHOT, snapshotId, ref.fieldId())));
            }
        }
    }

    /**
     * 同步业务快照正文中的图片引用。新引用必须来自同一记录的已登记字段，
     * 已保留的历史图片允许随快照原地更新继续展示。
     */
    public void syncBusinessSnapshot(String orgId, String resourceId, String snapshotId, String snapshotData,
            String snapshotForm) {
        List<Reference> previous = extRichTextImageMapper.referenceSource(
                orgId, RichTextImageSource.BUSINESS_SNAPSHOT, snapshotId);
        Map<String, Set<String>> snapshotImages = snapshotImageIds(snapshotData);
        if (snapshotImages.isEmpty()) {
            remove(previous);
            return;
        }

        List<Reference> current = extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.CURRENT, resourceId);
        List<Reference> candidates = new ArrayList<>(previous);
        candidates.addAll(current);
        List<Reference> retained = candidates.stream().filter(ref -> containsImage(snapshotImages, ref)).toList();
        if (!retained.isEmpty()) {
            requireTransaction();
            ModuleFormConfigDTO config = StringUtils.isBlank(snapshotForm) ? null
                    : JSON.parseObject(snapshotForm, ModuleFormConfigDTO.class);
            Map<String, Boolean> readableFields = new HashMap<>();
            if (config != null && config.getFields() != null) {
                for (BaseField field : config.getFields()) {
                    readableFields.put(field.getId(), FieldType.RICH_TEXT.name().equals(field.getType())
                            && Boolean.TRUE.equals(field.getReadable()));
                }
            }
            for (String imageId : retained.stream().map(Reference::imageId).distinct().sorted().toList()) {
                Image image = extRichTextImageMapper.find(imageId, true);
                if (image == null || image.status() != RichTextImageStatus.BOUND
                        || !orgId.equals(image.organizationId()) || !resourceId.equals(image.resourceId())) {
                    continue;
                }
                Map<String, Boolean> fieldVisibility = new HashMap<>();
                for (Reference ref : retained) {
                    if (imageId.equals(ref.imageId())) {
                        boolean readable = ref.sourceType() == RichTextImageSource.BUSINESS_SNAPSHOT
                                ? ref.snapshotReadable() : isLiveFieldReadable(ref);
                        fieldVisibility.merge(ref.fieldId(), readable, Boolean::logicalOr);
                    }
                }
                fieldVisibility.forEach((fieldId, readable) -> extRichTextImageMapper.addReference(
                        new Reference(imageId, orgId, image.formId(), resourceId, RichTextImageSource.BUSINESS_SNAPSHOT,
                                snapshotId, fieldId, readable && Boolean.TRUE.equals(readableFields.get(fieldId)))));
            }
        }
        remove(previous.stream().filter(ref -> !containsImage(snapshotImages, ref)).toList());
    }

    /**
     * 删除业务快照时延迟解除引用，允许同一事务先为重建的快照登记图片。
     */
    public void removeBusinessSnapshot(String orgId, String snapshotId) {
        List<Reference> refs = extRichTextImageMapper.referenceSource(
                orgId, RichTextImageSource.BUSINESS_SNAPSHOT, snapshotId);
        if (!refs.isEmpty()) {
            beforeCommit(() -> remove(refs));
        }
    }

    private boolean isLiveFieldReadable(Reference ref) {
        return moduleFormService.getAllFields(ref.formId()).stream()
                .anyMatch(field -> ref.fieldId().equals(field.getId())
                        && FieldType.RICH_TEXT.name().equals(field.getType())
                        && Boolean.TRUE.equals(field.getReadable()));
    }

    private static boolean containsImage(Map<String, Set<String>> snapshotImages, Reference ref) {
        return snapshotImages.getOrDefault(ref.fieldId(), Set.of()).contains(ref.imageId());
    }

    private static Map<String, Set<String>> snapshotImageIds(String snapshotData) {
        if (StringUtils.isBlank(snapshotData)) {
            return Map.of();
        }
        Object raw = JSON.parseObject(snapshotData);
        if (!(raw instanceof Map<?, ?> snapshot) || !(snapshot.get("moduleFields") instanceof List<?> fields)) {
            return Map.of();
        }
        Map<String, Set<String>> snapshotImages = new HashMap<>();
        for (Object field : fields) {
            if (field instanceof Map<?, ?> value && value.get("fieldId") instanceof String fieldId
                    && value.get("fieldValue") instanceof Map<?, ?> document
                    && RichTextDocument.isDocument(document)) {
                Set<String> ids = RichTextDocument.parse(document).images();
                if (!ids.isEmpty()) {
                    snapshotImages.put(fieldId, ids);
                }
            }
        }
        return snapshotImages;
    }

    public void removeSnapshot(String orgId, String snapshotId) {
        remove(extRichTextImageMapper.referenceSource(orgId, RichTextImageSource.SNAPSHOT, snapshotId));
    }

    private void remove(Collection<Reference> refs) {
        if (refs.isEmpty()) {
            return;
        }
        requireTransaction();
        for (String id : refs.stream().map(Reference::imageId).distinct().sorted().toList()) {
            extRichTextImageMapper.find(id, true);
            refs.stream().filter(ref -> ref.imageId().equals(id)).forEach(extRichTextImageMapper::removeReference);
            // 持有图片行锁时检查所有来源，保留仍被其他字段或审批快照引用的文件。
            if (extRichTextImageMapper.lockReferencedImageId(id) == null) {
                enqueue(id, System.currentTimeMillis());
            }
        }
    }

    private boolean canRead(Reference ref, String userId) {
        if (ref.sourceType() == RichTextImageSource.BUSINESS_SNAPSHOT) {
            // 字段定义可能已删除，历史字段的可见性取自保存快照时的记录。
            if (!ref.snapshotReadable()) {
                return false;
            }
            try {
                attachmentPermissionService.checkBusinessPermission(ref.resourceId(), userId, ref.organizationId());
                return true;
            } catch (GenericException e) {
                return false;
            }
        }
        ModuleForm form;
        try {
            form = requireForm(ref.formId(), ref.organizationId());
            BaseField field = requireField(ref.formId(), ref.fieldId());
            if (!Boolean.TRUE.equals(field.getReadable())) {
                return false;
            }
        } catch (GenericException e) {
            return false;
        }
        try {
            attachmentPermissionService.checkBusinessPermission(ref.resourceId(), userId, ref.organizationId());
            return true;
        } catch (GenericException e) {
            // 审批授权只补充资源读取权限，字段类型和可见性仍由表单定义决定。
            return ref.sourceType() == RichTextImageSource.SNAPSHOT
                    && !relatedResourcePermissionService.isIsolatedData(form.getFormKey(), ref.resourceId(), userId,
                            ref.organizationId())
                    && resourcePermissionService.hasApprovalViewPermission(ref.resourceId(), userId,
                            ref.organizationId(), form.getFormKey());
        }
    }

    public void copyFieldValues(String orgId, String userId, String sourceId, String targetFormKey,
            List<BaseField> fields, List<BaseModuleFieldValue> values) {
        if (values == null) {
            return;
        }
        Set<String> richTextFields = fields.stream().filter(field -> FieldType.RICH_TEXT.name().equals(field.getType()))
                .map(BaseField::getId).collect(java.util.stream.Collectors.toSet());
        for (BaseModuleFieldValue value : values) {
            if (richTextFields.contains(value.getFieldId())) {
                String copied = copyField(orgId, userId, sourceId, targetFormKey, value.getFieldId(),
                        value.getFieldValue());
                value.setFieldValue(RichTextDocument.read(copied));
            }
        }
    }

    public String copyField(String orgId, String userId, String sourceId, String targetFormKey, String fieldId,
            Object value) {
        RichTextDocument.Content content = RichTextDocument.parse(value);
        if (content.images().isEmpty()) {
            return content.json();
        }
        requireTransaction();
        ModuleForm form = findForm(targetFormKey, orgId);
        requireField(form.getId(), fieldId);
        Map<String, String> replacements = new HashMap<>();
        for (String id : content.images()) {
            Image source = extRichTextImageMapper.find(id, true);
            if (source == null || !orgId.equals(source.organizationId()) || !sourceId.equals(source.resourceId())
                    || source.status() != RichTextImageStatus.BOUND
                    || !hasReadableCurrentReference(source, userId)) {
                throw forbidden();
            }
            replacements.put(id, copyImage(source, orgId, form.getId(), fieldId, userId));
        }
        return content.rewriteImages(replacements);
    }

    private boolean hasReadableCurrentReference(Image image, String userId) {
        return extRichTextImageMapper.referenceImage(image.id()).stream()
                .anyMatch(ref -> ref.sourceType() == RichTextImageSource.CURRENT
                        && matchesImage(ref, image) && canRead(ref, userId));
    }

    private String copyImage(Image source, String orgId, String formId, String fieldId, String userId) {
        // 文件复制无法随业务事务回滚，独立提交临时记录供失败后回收。
        TransactionTemplate reservation = new TransactionTemplate(transactionTemplate.getTransactionManager());
        reservation.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        String targetId = IDGenerator.nextStr();
        reservation.executeWithoutResult(status -> {
            long deadline = System.currentTimeMillis() + UPLOAD_LEASE;
            extRichTextImageMapper.insertImage(new Image(targetId, orgId, formId, fieldId, userId, null,
                    source.mime(), source.size(), RichTextImageStatus.UPLOADING, deadline));
        });
        try (InputStream stream = files.getFileInputStream(fileRequest(source.id()))) {
            if (stream == null) {
                throw new GenericException("Source rich text image is missing");
            }
            FileCenter.getRepository(StorageType.LOCAL.name()).saveFile(stream, fileRequest(targetId));
        } catch (Exception e) {
            throw new GenericException("Failed to copy rich text image", e);
        }
        long now = System.currentTimeMillis();
        reservation.executeWithoutResult(status -> finishUpload(targetId,
                now + Duration.ofHours(tempHours).toMillis(), now, "Copied rich text image expired"));
        return targetId;
    }

    private ModuleForm findForm(String formKey, String orgId) {
        if (StringUtils.isAnyBlank(formKey, orgId)) {
            throw forbidden();
        }
        ModuleForm example = new ModuleForm();
        example.setOrganizationId(orgId);
        example.setFormKey(formKey);
        ModuleForm form = moduleFormMapper.selectOne(example);
        if (form == null || !orgId.equals(form.getOrganizationId())) {
            throw forbidden();
        }
        return form;
    }

    private ModuleForm resolveUploadForm(String identifier, String orgId) {
        FormKey builtIn = FormKey.ofKey(identifier);
        if (builtIn != null) {
            return findForm(builtIn.getKey(), orgId);
        }
        // 自定义表单业务 ID 存在 form_key，部分调用方也会直接传表单主键。
        ModuleForm form = moduleFormMapper.selectByPrimaryKey(identifier);
        return form != null && orgId.equals(form.getOrganizationId()) ? form : findForm(identifier, orgId);
    }

    private ModuleForm requireForm(String formId, String orgId) {
        ModuleForm form = moduleFormMapper.selectByPrimaryKey(formId);
        if (form == null || StringUtils.isBlank(orgId) || !orgId.equals(form.getOrganizationId())) {
            throw forbidden();
        }
        return form;
    }

    private BaseField requireField(String formId, String fieldId) {
        return moduleFormService.getAllFields(formId).stream()
                .filter(field -> field.getId().equals(fieldId) && FieldType.RICH_TEXT.name().equals(field.getType())
                        && StringUtils.isBlank(field.getResourceFieldId()))
                .findFirst().orElseThrow(RichTextImageService::forbidden);
    }

    private void checkUploadPermission(ModuleForm form, String resourceId, String userId, String orgId) {
        FormKey type = FormKey.ofKey(form.getFormKey());
        if (type == null) {
            customFormDataService.checkRichTextUploadPermission(form.getFormKey(), resourceId, userId, orgId);
            return;
        }
        String permissionPrefix = switch (type) {
            case CLUE -> "CLUE_MANAGEMENT";
            case CUSTOMER -> "CUSTOMER_MANAGEMENT";
            case CONTACT -> "CUSTOMER_MANAGEMENT_CONTACT";
            case FOLLOW_RECORD -> "FOLLOW_RECORD";
            case FOLLOW_PLAN -> "FOLLOW_PLAN";
            case OPPORTUNITY -> "OPPORTUNITY_MANAGEMENT";
            case PRODUCT -> "PRODUCT_MANAGEMENT";
            case PRICE -> "PRICE";
            case QUOTATION -> "OPPORTUNITY_QUOTATION";
            case CONTRACT -> "CONTRACT";
            case INVOICE -> "CONTRACT_INVOICE";
            case CONTRACT_PAYMENT_PLAN -> "CONTRACT_PAYMENT_PLAN";
            case CONTRACT_PAYMENT_RECORD -> "CONTRACT_PAYMENT_RECORD";
            case ORDER -> "ORDER";
        };
        if (resourceId == null) {
            // 业务新增接口也允许具备合同回款权限的用户登记回款。
            if (type == FormKey.CONTRACT_PAYMENT_RECORD
                    && PermissionUtils.hasPermission(PermissionConstants.CONTRACT_PAYMENT)) {
                return;
            }
            resourcePermissionService.checkPermission(permissionPrefix + ":ADD");
        } else {
            resourcePermissionService.checkResourcePermission(permissionPrefix + ":UPDATE",
                    resourceId, form.getFormKey(), userId, orgId);
        }
    }

    @QuartzScheduled(cron = "0 0 * * * ?")
    public void scanExpiredUploads() {
        long now = System.currentTimeMillis();
        for (RichTextImageStatus uploadStatus : List.of(RichTextImageStatus.TEMP, RichTextImageStatus.UPLOADING)) {
            forEachCleanupBatch(after -> extRichTextImageMapper.expired(now, uploadStatus, after),
                    id -> transactionTemplate.executeWithoutResult(status -> enqueueExpired(id, now)));
        }
    }

    @QuartzScheduled(cron = "0 5 * * * ?")
    public void cleanup() {
        long now = System.currentTimeMillis();
        forEachCleanupBatch(after -> extRichTextImageMapper.due(now, after),
                id -> transactionTemplate.executeWithoutResult(status -> cleanupFile(id, now)));
    }

    private void enqueueExpired(String id, long now) {
        // 候选可能在查询后被绑定，持有图片行锁时重新校验状态和到期时间。
        Image image = extRichTextImageMapper.find(id, true);
        if (image != null && (image.status() == RichTextImageStatus.TEMP
                || image.status() == RichTextImageStatus.UPLOADING)
                && image.expiresAt() <= now) {
            enqueue(id, now);
        }
    }

    private void forEachCleanupBatch(Function<CleanupCandidate, List<CleanupCandidate>> fetchBatch,
            Consumer<String> cleanup) {
        // 在处理本批次前保留查询返回的游标，任务重试会修改下次执行时间。
        List<CleanupCandidate> batch = fetchBatch.apply(null);
        while (!batch.isEmpty()) {
            CleanupCandidate after = batch.getLast();
            for (CleanupCandidate candidate : batch) {
                try {
                    cleanup.accept(candidate.imageId());
                } catch (RuntimeException e) {
                    // 每条任务独立提交。失败事务回滚后，保留原任务并继续处理本批其他图片。
                    log.warn("Failed to process rich text image cleanup candidate {}", candidate.imageId(), e);
                }
            }
            batch = fetchBatch.apply(after);
        }
    }

    private void cleanupFile(String id, long now) {
        Image image = extRichTextImageMapper.find(id, true);
        // 图片锁和任务锁把同一文件的清理串行化，并在删除前复核引用。
        Integer attempts = extRichTextImageMapper.lockTask(id, now);
        if (image == null || attempts == null || image.status() != RichTextImageStatus.PENDING_DELETE
                || extRichTextImageMapper.lockReferencedImageId(id) != null) {
            return;
        }
        try {
            FileCenter.getRepository(StorageType.LOCAL.name()).delete(fileRequest(id));
        } catch (Exception e) {
            log.warn("Failed to delete rich text image {}", id, e);
            // 文件删除失败时保留任务，按有上限的指数退避重试。
            long delay = Duration.ofMinutes(1L << Math.min(attempts, 10)).toMillis();
            extRichTextImageMapper.retry(id, Math.min(attempts + 1, 30), System.currentTimeMillis() + delay);
            return;
        }
        extRichTextImageMapper.deleteCleanupTask(id);
        extRichTextImageMapper.deletePendingImage(id, RichTextImageStatus.PENDING_DELETE);
    }

    /**
     * 文件写入后将上传记录转为临时图片。租约失效时终止操作，避免返回不可用的图片 ID。
     */
    private void finishUpload(String id, long expiresAt, long now, String expiredMessage) {
        if (extRichTextImageMapper.finishUpload(id, expiresAt, now,
                RichTextImageStatus.TEMP, RichTextImageStatus.UPLOADING) != 1) {
            throw new GenericException(expiredMessage);
        }
    }

    private void enqueue(String id, long now) {
        extRichTextImageMapper.markPendingDelete(id, RichTextImageStatus.PENDING_DELETE);
        extRichTextImageMapper.insertCleanupTask(id, now);
    }

    private static FileRequest fileRequest(String id) {
        return new FileRequest("/rich-text-image", StorageType.LOCAL.name(), id);
    }

    private static GenericException forbidden() {
        return new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Rich text image references require an active transaction");
        }
    }

    private static void beforeCommit(Runnable action) {
        requireTransaction();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                action.run();
            }
        });
    }
}
