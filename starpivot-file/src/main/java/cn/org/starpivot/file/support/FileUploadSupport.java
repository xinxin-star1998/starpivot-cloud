package cn.org.starpivot.file.support;

import cn.org.starpivot.api.file.FileBizConstants;
import cn.org.starpivot.api.file.FileCategory;
import cn.org.starpivot.api.file.FileMediaType;
import cn.org.starpivot.common.exception.BizException;
import cn.org.starpivot.common.exception.ErrorCode;
import cn.org.starpivot.common.security.SecurityContextUtils;
import cn.org.starpivot.common.storage.FileCenterUploadHelper;
import cn.org.starpivot.common.storage.FileStorageService;
import cn.org.starpivot.common.storage.UploadResult;
import cn.org.starpivot.common.util.AssertUtils;
import cn.org.starpivot.file.domain.bo.SysFileVO;
import cn.org.starpivot.file.domain.dto.SysFileUploadDTO;
import cn.org.starpivot.file.domain.entity.SysFile;
import cn.org.starpivot.file.domain.entity.SysFileFolder;
import cn.org.starpivot.file.mapper.SysFileFolderMapper;
import cn.org.starpivot.file.mapper.SysFileMapper;
import cn.org.starpivot.file.service.FileCategoryAccessService;
import cn.org.starpivot.file.service.ISysFileRefService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

/**
 * 文件上传支撑：普通上传、秒传、业务引用绑定与上传补偿。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileUploadSupport {

    private final SysFileMapper sysFileMapper;
    private final SysFileFolderMapper sysFileFolderMapper;
    private final FileCenterUploadHelper fileCenterUploadHelper;
    private final FileMediaTypeResolver fileMediaTypeResolver;
    private final FileStorageService fileStorageService;
    private final FileCategoryAccessService fileCategoryAccessService;
    private final ISysFileRefService sysFileRefService;
    private final FileAccessSupport fileAccessSupport;
    private final FileVoAssembler fileVoAssembler;

    @Value("${oss.enabled:true}")
    private boolean ossEnabled;

    @Transactional(rollbackFor = Exception.class)
    public SysFileVO upload(MultipartFile file, Long folderId, SysFileUploadDTO uploadDTO) {
        AssertUtils.notNull(folderId, ErrorCode.PARAM_INVALID, "文件夹ID不能为空");
        SysFileFolder folder = sysFileFolderMapper.selectById(folderId);
        AssertUtils.notNull(folder, ErrorCode.NOT_FOUND, "文件夹不存在");

        FileCategory category = FileCategory.of(folder.getCategory());
        fileCategoryAccessService.requireAccess(category.getCode());
        FileMediaType mediaType = fileMediaTypeResolver.resolve(file);
        fileAccessSupport.validateFileSize(file, mediaType);

        String originalName = file.getOriginalFilename();
        if (!StringUtils.hasText(originalName)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件名不能为空");
        }
        String trimmedName = originalName.trim();
        fileAccessSupport.validateDisplayFileName(trimmedName);
        String fileExt = fileMediaTypeResolver.extractExtension(trimmedName);
        String displayName = fileAccessSupport.normalizeDisplayFileName(trimmedName, fileExt);
        fileAccessSupport.assertUniqueFileName(folderId, displayName, null);

        String fileHash = FileHashUtils.sha256Hex(file);
        SysFile existing = sysFileMapper.selectActiveByHash(fileHash);
        // 仅同分类文件允许秒传复用，防止跨分类复用他人文件对象绕过分类授权
        if (existing != null && category.getCode().equals(existing.getCategory())) {
            return saveInstantUpload(
                    file, folderId, category, mediaType, displayName, fileExt, fileHash, existing, uploadDTO);
        }

        UploadResult uploadResult;
        try {
            uploadResult = fileCenterUploadHelper.upload(
                    file, category.getObjectPathSegment(), folderId);
        } catch (Exception e) {
            log.error("文件上传失败, folderId={}", folderId, e);
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件上传失败，请稍后重试");
        }

        SysFile entity = new SysFile();
        entity.setFolderId(folderId);
        entity.setCategory(category.getCode());
        entity.setMediaType(mediaType.getCode());
        entity.setFileName(displayName);
        entity.setFileExt(StringUtils.hasText(fileExt) ? fileExt : fileMediaTypeResolver.extractExtension(displayName));
        entity.setContentType(file.getContentType());
        entity.setFileSize(file.getSize());
        entity.setObjectName(uploadResult.getObjectName());
        entity.setFileHash(fileHash);
        entity.setStorageProvider(ossEnabled ? "OSS" : "LOCAL");
        entity.setDelFlag(FileBizConstants.DEL_FLAG_NORMAL);
        entity.setCreateBy(SecurityContextUtils.getUsername());
        entity.setCreateTime(LocalDateTime.now());

        if (uploadDTO != null) {
            entity.setBizType(uploadDTO.getBizType());
            entity.setBizId(uploadDTO.getBizId());
            entity.setRemark(uploadDTO.getRemark());
        }

        try {
            sysFileMapper.insert(entity);
        } catch (RuntimeException e) {
            compensateUploadedObject(uploadResult.getObjectName());
            throw e;
        }
        bindBizRefIfPresent(entity.getFileId(), uploadDTO);
        return fileVoAssembler.toVO(entity, uploadResult.getPresignedUrl(), false);
    }

    private SysFileVO saveInstantUpload(
            MultipartFile file,
            Long folderId,
            FileCategory category,
            FileMediaType mediaType,
            String displayName,
            String fileExt,
            String fileHash,
            SysFile existing,
            SysFileUploadDTO uploadDTO) {
        SysFile entity = new SysFile();
        entity.setFolderId(folderId);
        entity.setCategory(category.getCode());
        entity.setMediaType(mediaType.getCode());
        entity.setFileName(displayName);
        entity.setFileExt(StringUtils.hasText(fileExt) ? fileExt : fileMediaTypeResolver.extractExtension(displayName));
        entity.setContentType(StringUtils.hasText(file.getContentType()) ? file.getContentType() : existing.getContentType());
        entity.setFileSize(file.getSize());
        entity.setObjectName(existing.getObjectName());
        entity.setFileHash(fileHash);
        entity.setStorageProvider(existing.getStorageProvider());
        entity.setDelFlag(FileBizConstants.DEL_FLAG_NORMAL);
        entity.setCreateBy(SecurityContextUtils.getUsername());
        entity.setCreateTime(LocalDateTime.now());

        if (uploadDTO != null) {
            entity.setBizType(uploadDTO.getBizType());
            entity.setBizId(uploadDTO.getBizId());
            entity.setRemark(uploadDTO.getRemark());
        }

        sysFileMapper.insert(entity);
        bindBizRefIfPresent(entity.getFileId(), uploadDTO);

        String presignedUrl = null;
        try {
            presignedUrl = fileStorageService.getPresignedUrl(existing.getObjectName());
        } catch (Exception e) {
            log.warn("秒传文件生成预览链接失败, fileId={}, objectName={}",
                    entity.getFileId(), existing.getObjectName(), e);
        }
        return fileVoAssembler.toVO(entity, presignedUrl, true);
    }

    private void bindBizRefIfPresent(Long fileId, SysFileUploadDTO uploadDTO) {
        if (uploadDTO == null || fileId == null) {
            return;
        }
        if (StringUtils.hasText(uploadDTO.getBizType()) && StringUtils.hasText(uploadDTO.getBizId())) {
            sysFileRefService.bind(fileId, uploadDTO.getBizType(), uploadDTO.getBizId());
        }
    }

    /** DB 写入失败时尽力删除已上传的存储对象，避免孤儿文件。 */
    private void compensateUploadedObject(String objectName) {
        if (!StringUtils.hasText(objectName)) {
            return;
        }
        try {
            fileStorageService.deleteObject(objectName);
        } catch (Exception ignored) {
            // 补偿删除失败时不掩盖原始异常
        }
    }
}
