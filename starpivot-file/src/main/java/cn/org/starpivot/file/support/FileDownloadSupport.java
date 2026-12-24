package cn.org.starpivot.file.support;

import cn.org.starpivot.api.file.FileBizConstants;
import cn.org.starpivot.common.exception.BizException;
import cn.org.starpivot.common.exception.ErrorCode;
import cn.org.starpivot.common.storage.FileStorageService;
import cn.org.starpivot.file.domain.entity.SysFile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 文件下载与预览支撑：预览签名链接生成。
 */
@Component
@RequiredArgsConstructor
public class FileDownloadSupport {

    private final FileStorageService fileStorageService;
    private final FileAccessSupport fileAccessSupport;

    public Map<String, String> previewUrl(Long fileId) {
        SysFile file = fileAccessSupport.requireActiveFile(fileId);
        if (!FileBizConstants.DEL_FLAG_NORMAL.equals(file.getDelFlag())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已删除文件不可预览");
        }
        try {
            String url = fileStorageService.getPresignedUrl(file.getObjectName());
            return Map.of("url", url, "objectName", file.getObjectName());
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "获取预览链接失败");
        }
    }
}
