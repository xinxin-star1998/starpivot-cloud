package cn.org.starpivot.file.support;

import cn.org.starpivot.api.file.FileBizConstants;
import cn.org.starpivot.api.file.FileMediaType;
import cn.org.starpivot.common.exception.BizException;
import cn.org.starpivot.common.exception.ErrorCode;
import cn.org.starpivot.common.util.AssertUtils;
import cn.org.starpivot.file.config.FileCenterProperties;
import cn.org.starpivot.file.domain.dto.SysFileQueryDTO;
import cn.org.starpivot.file.domain.dto.SysFileRecycleQueryDTO;
import cn.org.starpivot.file.domain.entity.SysFile;
import cn.org.starpivot.file.mapper.SysFileMapper;
import cn.org.starpivot.file.service.FileCategoryAccessService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 文件访问控制与通用校验支撑：文件加载、分类访问校验、大小与文件名校验。
 */
@Component
@RequiredArgsConstructor
public class FileAccessSupport {

    private final SysFileMapper sysFileMapper;
    private final FileCenterProperties fileCenterProperties;
    private final FileMediaTypeResolver fileMediaTypeResolver;
    private final FileCategoryAccessService fileCategoryAccessService;

    /** 查询未删除的有效文件（不再依赖 @TableLogic 自动过滤）。 */
    public SysFile getActiveFile(Long fileId) {
        if (fileId == null) {
            return null;
        }
        return sysFileMapper.selectOne(new LambdaQueryWrapper<SysFile>()
                .eq(SysFile::getFileId, fileId)
                .eq(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_NORMAL));
    }

    public SysFile requireActiveFile(Long fileId) {
        SysFile file = getActiveFile(fileId);
        AssertUtils.notNull(file, ErrorCode.NOT_FOUND, "文件不存在");
        fileCategoryAccessService.requireAccess(file.getCategory());
        return file;
    }

    public List<SysFile> listActiveFiles(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return sysFileMapper.selectList(new LambdaQueryWrapper<SysFile>()
                .in(SysFile::getFileId, ids)
                .eq(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_NORMAL));
    }

    /** 查询回收站文件（自定义 SQL，避免逻辑删除插件与 del_flag=2 冲突）。 */
    public List<SysFile> listRecycleFiles(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return sysFileMapper.selectRecycleByIds(ids);
    }

    public List<Long> normalizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    public void applyAccessibleCategories(SysFileQueryDTO queryDTO) {
        queryDTO.setAccessibleCategories(resolveAccessibleCategories());
    }

    public void applyAccessibleCategories(SysFileRecycleQueryDTO queryDTO) {
        queryDTO.setAccessibleCategories(resolveAccessibleCategories());
    }

    private List<String> resolveAccessibleCategories() {
        List<String> accessible = fileCategoryAccessService.resolveAccessibleCategories();
        if (accessible.isEmpty()) {
            throw new BizException(ErrorCode.FORBIDDEN, "无可访问的文件分类");
        }
        return accessible;
    }

    public void assertCategoryAccess(List<SysFile> files) {
        for (SysFile file : files) {
            fileCategoryAccessService.requireAccess(file.getCategory());
        }
    }

    public void validateFileSize(MultipartFile file, FileMediaType mediaType) {
        Long maxSize = fileCenterProperties.getMaxSizeByMediaType()
                .getOrDefault(mediaType.getCode(), mediaType.getDefaultMaxSize());
        if (file.getSize() > maxSize) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    String.format("文件大小超过限制（最大 %d MB）", maxSize / 1024 / 1024));
        }
    }

    public void validateDisplayFileName(String fileName) {
        if (fileName.length() > 255) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件名长度不能超过255");
        }
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件名不能包含路径分隔符");
        }
    }

    /** 若用户未带扩展名，则保留原扩展名。 */
    public String normalizeDisplayFileName(String input, String originalExt) {
        if (fileMediaTypeResolver.extractExtension(input).length() > 0) {
            return input;
        }
        if (StringUtils.hasText(originalExt)) {
            return input + "." + originalExt;
        }
        return input;
    }

    public void assertUniqueFileName(Long folderId, String fileName, Long excludeFileId) {
        LambdaQueryWrapper<SysFile> wrapper = new LambdaQueryWrapper<SysFile>()
                .eq(SysFile::getFolderId, folderId)
                .eq(SysFile::getDelFlag, FileBizConstants.DEL_FLAG_NORMAL)
                .eq(SysFile::getFileName, fileName);
        if (excludeFileId != null) {
            wrapper.ne(SysFile::getFileId, excludeFileId);
        }
        if (sysFileMapper.selectCount(wrapper) > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "当前文件夹下已存在同名文件");
        }
    }
}
