package cn.org.starpivot.file.support;

import cn.org.starpivot.api.file.FileCategory;
import cn.org.starpivot.api.file.FileMediaType;
import cn.org.starpivot.common.entity.PageResponse;
import cn.org.starpivot.common.storage.FileStorageService;
import cn.org.starpivot.file.domain.bo.SysFileVO;
import cn.org.starpivot.file.domain.entity.SysFile;
import cn.org.starpivot.file.domain.entity.SysFileFolder;
import cn.org.starpivot.file.mapper.SysFileFolderMapper;
import cn.org.starpivot.file.service.ISysFileRefService;
import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文件视图组装支撑：VO 构建、分页响应组装、展示 URL 批量签名。
 */
@Component
@RequiredArgsConstructor
public class FileVoAssembler {

    private final SysFileFolderMapper sysFileFolderMapper;
    private final FileStorageService fileStorageService;
    private final ISysFileRefService sysFileRefService;

    public PageResponse<SysFileVO> toPageResponse(IPage<SysFile> page, boolean includeDisplayUrl) {
        List<SysFile> records = page.getRecords();
        Map<Long, String> folderNameMap = loadFolderNameMap(records);
        Map<String, String> displayUrlMap = includeDisplayUrl ? batchResolveDisplayUrls(records) : Collections.emptyMap();
        Map<Long, Long> refCountMap = loadRefCountMap(records);

        PageResponse<SysFileVO> response = new PageResponse<>();
        response.setTotal(page.getTotal());
        response.setPageNum(page.getCurrent());
        response.setPageSize(page.getSize());
        response.setPageCount(page.getPages());
        response.setRows(records.stream()
                .map(file -> buildVO(file, null, folderNameMap, displayUrlMap, refCountMap, includeDisplayUrl, false))
                .collect(Collectors.toList()));
        return response;
    }

    public SysFileVO toVO(SysFile file, String presignedUrl, boolean instantUpload) {
        Map<Long, String> folderNameMap = Collections.emptyMap();
        if (file.getFolderId() != null) {
            SysFileFolder folder = sysFileFolderMapper.selectById(file.getFolderId());
            if (folder != null) {
                folderNameMap = Map.of(folder.getFolderId(), folder.getFolderName());
            }
        }
        return buildVO(file, presignedUrl, folderNameMap, Collections.emptyMap(), Collections.emptyMap(), true, instantUpload);
    }

    private Map<Long, Long> loadRefCountMap(List<SysFile> files) {
        List<Long> fileIds = files.stream()
                .map(SysFile::getFileId)
                .filter(Objects::nonNull)
                .toList();
        if (fileIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return sysFileRefService.countByFileIds(fileIds);
    }

    private Map<Long, String> loadFolderNameMap(List<SysFile> files) {
        Set<Long> folderIds = files.stream()
                .map(SysFile::getFolderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (folderIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return sysFileFolderMapper.selectBatchIds(folderIds).stream()
                .collect(Collectors.toMap(
                        SysFileFolder::getFolderId,
                        SysFileFolder::getFolderName,
                        (left, right) -> left));
    }

    /** 列表场景批量签名：仅图片类型需要缩略图 URL。 */
    private Map<String, String> batchResolveDisplayUrls(List<SysFile> files) {
        List<String> objectNames = files.stream()
                .filter(file -> FileMediaType.IMAGE.getCode().equals(file.getMediaType()))
                .map(SysFile::getObjectName)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        if (objectNames.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            return fileStorageService.getPresignedUrls(objectNames);
        } catch (Exception e) {
            return objectNames.stream()
                    .collect(Collectors.toMap(
                            objectName -> objectName,
                            fileStorageService::getPermanentUrl,
                            (left, right) -> left));
        }
    }

    private SysFileVO buildVO(
            SysFile file,
            String presignedUrl,
            Map<Long, String> folderNameMap,
            Map<String, String> displayUrlMap,
            Map<Long, Long> refCountMap,
            boolean includeDisplayUrl,
            boolean instantUpload) {
        SysFileVO vo = new SysFileVO();
        BeanUtils.copyProperties(file, vo);
        vo.setInstantUpload(instantUpload);
        if (file.getFileId() != null) {
            vo.setRefCount(refCountMap.getOrDefault(file.getFileId(), 0L));
        }

        try {
            FileCategory category = FileCategory.of(file.getCategory());
            vo.setCategoryLabel(category.getLabel());
        } catch (IllegalArgumentException ignored) {
            vo.setCategoryLabel(file.getCategory());
        }

        FileMediaType mediaType = FileMediaType.of(file.getMediaType());
        vo.setMediaTypeLabel(mediaType.getLabel());
        vo.setPreviewMode(resolvePreviewMode(mediaType, file.getFileExt()));

        if (file.getFolderId() != null) {
            vo.setFolderName(folderNameMap.get(file.getFolderId()));
        }

        if (!includeDisplayUrl) {
            return vo;
        }

        if (StringUtils.hasText(presignedUrl)) {
            vo.setDisplayUrl(presignedUrl);
            return vo;
        }

        if (!StringUtils.hasText(file.getObjectName())) {
            return vo;
        }

        if (FileMediaType.IMAGE.getCode().equals(file.getMediaType())) {
            String cachedUrl = displayUrlMap.get(file.getObjectName());
            if (StringUtils.hasText(cachedUrl)) {
                vo.setDisplayUrl(cachedUrl);
                return vo;
            }
            try {
                vo.setDisplayUrl(fileStorageService.getPresignedUrl(file.getObjectName()));
            } catch (Exception e) {
                vo.setDisplayUrl(fileStorageService.getPermanentUrl(file.getObjectName()));
            }
            return vo;
        }

        // 列表 batch 模式：非图片不生成 URL
        if (!displayUrlMap.isEmpty()) {
            return vo;
        }

        try {
            vo.setDisplayUrl(fileStorageService.getPresignedUrl(file.getObjectName()));
        } catch (Exception e) {
            vo.setDisplayUrl(fileStorageService.getPermanentUrl(file.getObjectName()));
        }
        return vo;
    }

    private String resolvePreviewMode(FileMediaType mediaType, String fileExt) {
        return switch (mediaType) {
            case IMAGE -> "image";
            case VIDEO -> "video";
            case AUDIO -> "audio";
            case DOCUMENT -> "pdf".equalsIgnoreCase(fileExt) ? "pdf" : "download";
            default -> "download";
        };
    }
}
