package cn.org.starpivot.file.support;

import cn.org.starpivot.api.file.FileBizConstants;
import cn.org.starpivot.common.exception.BizException;
import cn.org.starpivot.common.exception.ErrorCode;
import cn.org.starpivot.common.security.SecurityContextUtils;
import cn.org.starpivot.common.storage.FileStorageService;
import cn.org.starpivot.common.util.AssertUtils;
import cn.org.starpivot.file.config.FileCenterPurgeProperties;
import cn.org.starpivot.file.domain.entity.SysFile;
import cn.org.starpivot.file.domain.entity.SysFileFolder;
import cn.org.starpivot.file.mapper.SysFileFolderMapper;
import cn.org.starpivot.file.mapper.SysFileMapper;
import cn.org.starpivot.file.service.FileCategoryAccessService;
import cn.org.starpivot.file.service.ISysFileRefService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文件维护支撑：逻辑删除、恢复、迁移、重命名与回收站物理清理。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileMaintenanceSupport {

    private final SysFileMapper sysFileMapper;
    private final SysFileFolderMapper sysFileFolderMapper;
    private final FileStorageService fileStorageService;
    private final FileCenterPurgeProperties purgeProperties;
    private final FileCategoryAccessService fileCategoryAccessService;
    private final ISysFileRefService sysFileRefService;
    private final FileMediaTypeResolver fileMediaTypeResolver;
    private final FileAccessSupport fileAccessSupport;

    @Transactional(rollbackFor = Exception.class)
    public void logicDelete(List<Long> ids) {
        AssertUtils.notEmpty(ids, ErrorCode.PARAM_INVALID, "删除ID不能为空");
        List<SysFile> files = fileAccessSupport.listActiveFiles(ids);
        if (files.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分文件不存在或已在回收站");
        }
        fileAccessSupport.assertCategoryAccess(files);
        for (SysFile file : files) {
            sysFileRefService.assertNoReference(file.getFileId());
        }

        String username = SecurityContextUtils.getUsername();
        LocalDateTime now = LocalDateTime.now();
        sysFileMapper.update(null, new LambdaUpdateWrapper<SysFile>()
                .in(SysFile::getFileId, ids)
                .eq(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_NORMAL)
                .set(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_RECYCLE)
                .set(SysFile::getDeleteBy, username)
                .set(SysFile::getDeleteTime, now));
    }

    @Transactional(rollbackFor = Exception.class)
    public void restore(List<Long> ids) {
        List<Long> distinctIds = fileAccessSupport.normalizeIds(ids);
        AssertUtils.notEmpty(distinctIds, ErrorCode.PARAM_INVALID, "恢复ID不能为空");

        List<SysFile> recycleFiles = fileAccessSupport.listRecycleFiles(distinctIds);
        if (recycleFiles.size() != distinctIds.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分文件不在回收站或不存在");
        }
        fileAccessSupport.assertCategoryAccess(recycleFiles);

        Set<Long> folderIds = recycleFiles.stream()
                .map(SysFile::getFolderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!folderIds.isEmpty()) {
            long existingFolders = sysFileFolderMapper.selectBatchIds(folderIds).size();
            if (existingFolders != folderIds.size()) {
                throw new BizException(ErrorCode.NOT_FOUND, "目标文件夹不存在，无法恢复文件");
            }
        }

        int restored = sysFileMapper.restoreByIds(distinctIds, SecurityContextUtils.getUsername());
        if (restored != distinctIds.size()) {
            throw new BizException(ErrorCode.BIZ_ERROR, "部分文件恢复失败");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void moveToFolder(List<Long> ids, Long targetFolderId) {
        AssertUtils.notEmpty(ids, ErrorCode.PARAM_INVALID, "文件ID不能为空");
        AssertUtils.notNull(targetFolderId, ErrorCode.PARAM_INVALID, "目标文件夹不能为空");

        SysFileFolder targetFolder = sysFileFolderMapper.selectById(targetFolderId);
        AssertUtils.notNull(targetFolder, ErrorCode.NOT_FOUND, "目标文件夹不存在");
        fileCategoryAccessService.requireAccess(targetFolder.getCategory());

        String category = targetFolder.getCategory();
        String username = SecurityContextUtils.getUsername();
        LocalDateTime now = LocalDateTime.now();

        List<SysFile> files = fileAccessSupport.listActiveFiles(ids);
        if (files.size() != ids.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分文件不存在或已在回收站");
        }
        fileAccessSupport.assertCategoryAccess(files);

        int moved = 0;
        for (SysFile file : files) {
            if (targetFolderId.equals(file.getFolderId())) {
                continue;
            }
            if (!category.equalsIgnoreCase(file.getCategory())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不可跨业务分类迁移文件");
            }
            sysFileMapper.update(null, new LambdaUpdateWrapper<SysFile>()
                    .eq(SysFile::getFileId, file.getFileId())
                    .set(SysFile::getFolderId, targetFolderId)
                    .set(SysFile::getCategory, category)
                    .set(SysFile::getUpdateBy, username)
                    .set(SysFile::getUpdateTime, now));
            moved++;
        }

        if (moved == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "没有可迁移的文件（可能已在目标文件夹）");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void rename(Long fileId, String fileName) {
        AssertUtils.notNull(fileId, ErrorCode.PARAM_INVALID, "文件ID不能为空");
        if (!StringUtils.hasText(fileName)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件名不能为空");
        }

        String trimmed = fileName.trim();
        fileAccessSupport.validateDisplayFileName(trimmed);

        SysFile file = fileAccessSupport.requireActiveFile(fileId);

        String finalName = fileAccessSupport.normalizeDisplayFileName(trimmed, file.getFileExt());
        if (finalName.equals(file.getFileName())) {
            return;
        }

        Long duplicate = sysFileMapper.selectCount(new LambdaQueryWrapper<SysFile>()
                .eq(SysFile::getFolderId, file.getFolderId())
                .eq(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_NORMAL)
                .eq(SysFile::getFileName, finalName)
                .ne(SysFile::getFileId, fileId));
        if (duplicate > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "当前文件夹下已存在同名文件");
        }
        String newExt = fileMediaTypeResolver.extractExtension(finalName);
        sysFileMapper.update(null, new LambdaUpdateWrapper<SysFile>()
                .eq(SysFile::getFileId, fileId)
                .set(SysFile::getFileName, finalName)
                .set(SysFile::getFileExt, StringUtils.hasText(newExt) ? newExt : file.getFileExt())
                .set(SysFile::getUpdateBy, SecurityContextUtils.getUsername())
                .set(SysFile::getUpdateTime, LocalDateTime.now()));
    }

    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredRecycleFiles() {
        LocalDateTime deadline = LocalDateTime.now().minusDays(purgeProperties.getRecycleRetentionDays());
        int batchSize = purgeProperties.getBatchSize();
        int totalPurged = 0;

        while (true) {
            List<SysFile> batch = sysFileMapper.selectExpiredRecycleFiles(deadline, batchSize);
            if (batch.isEmpty()) {
                break;
            }
            totalPurged += physicallyDeleteRecycleFiles(batch);
            if (batch.size() < batchSize) {
                break;
            }
        }
        return totalPurged;
    }

    @Transactional(rollbackFor = Exception.class)
    public void permanentDelete(List<Long> ids) {
        List<Long> distinctIds = fileAccessSupport.normalizeIds(ids);
        AssertUtils.notEmpty(distinctIds, ErrorCode.PARAM_INVALID, "删除ID不能为空");

        List<SysFile> recycleFiles = fileAccessSupport.listRecycleFiles(distinctIds);
        if (recycleFiles.size() != distinctIds.size()) {
            throw new BizException(ErrorCode.NOT_FOUND, "部分文件不在回收站或不存在");
        }
        fileAccessSupport.assertCategoryAccess(recycleFiles);

        int deleted = physicallyDeleteRecycleFiles(recycleFiles);
        if (deleted != distinctIds.size()) {
            throw new BizException(ErrorCode.BIZ_ERROR, "部分文件永久删除失败（可能存储对象删除失败）");
        }
    }

    private int physicallyDeleteRecycleFiles(List<SysFile> files) {
        if (files.isEmpty()) {
            return 0;
        }
        List<Long> fileIds = files.stream().map(SysFile::getFileId).toList();
        Set<String> deletedObjects = new HashSet<>();
        List<Long> dbDeleteIds = new ArrayList<>();

        for (SysFile file : files) {
            String objectName = file.getObjectName();
            try {
                sysFileRefService.assertNoReference(file.getFileId());
            } catch (BizException e) {
                log.warn("跳过永久删除：文件仍被业务引用, fileId={}", file.getFileId());
                continue;
            }
            if (!StringUtils.hasText(objectName)) {
                dbDeleteIds.add(file.getFileId());
                continue;
            }
            if (sysFileMapper.countReferencesByObjectName(objectName, fileIds) > 0) {
                dbDeleteIds.add(file.getFileId());
                continue;
            }
            if (!deletedObjects.contains(objectName)) {
                try {
                    fileStorageService.deleteObject(objectName);
                    deletedObjects.add(objectName);
                } catch (Exception e) {
                    log.warn("物理删除 OSS 对象失败, fileId={}, objectName={}",
                            file.getFileId(), objectName, e);
                    continue;
                }
            }
            dbDeleteIds.add(file.getFileId());
        }

        if (dbDeleteIds.isEmpty()) {
            return 0;
        }
        sysFileRefService.deleteByFileIds(dbDeleteIds);
        return sysFileMapper.deletePhysicallyByIds(dbDeleteIds);
    }
}
