package cn.org.starpivot.file.service.impl;

import cn.org.starpivot.common.entity.PageResponse;
import cn.org.starpivot.file.domain.bo.SysFileVO;
import cn.org.starpivot.file.domain.dto.SysFileQueryDTO;
import cn.org.starpivot.file.domain.dto.SysFileRecycleQueryDTO;
import cn.org.starpivot.file.domain.dto.SysFileUploadDTO;
import cn.org.starpivot.file.service.ISysFileService;
import cn.org.starpivot.file.support.FileDownloadSupport;
import cn.org.starpivot.file.support.FileMaintenanceSupport;
import cn.org.starpivot.file.support.FileQuerySupport;
import cn.org.starpivot.file.support.FileUploadSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 文件中心门面：上传、查询、回收站维护与预览能力委托给对应支撑组件。
 */
@Service
@RequiredArgsConstructor
public class SysFileServiceImpl implements ISysFileService {

    private final FileUploadSupport fileUploadSupport;
    private final FileQuerySupport fileQuerySupport;
    private final FileMaintenanceSupport fileMaintenanceSupport;
    private final FileDownloadSupport fileDownloadSupport;

    @Override
    public SysFileVO upload(MultipartFile file, Long folderId, SysFileUploadDTO uploadDTO) {
        return fileUploadSupport.upload(file, folderId, uploadDTO);
    }

    @Override
    public PageResponse<SysFileVO> pageList(SysFileQueryDTO queryDTO) {
        return fileQuerySupport.pageList(queryDTO);
    }

    @Override
    public SysFileVO getDetail(Long fileId) {
        return fileQuerySupport.getDetail(fileId);
    }

    @Override
    public void logicDelete(List<Long> ids) {
        fileMaintenanceSupport.logicDelete(ids);
    }

    @Override
    public void restore(List<Long> ids) {
        fileMaintenanceSupport.restore(ids);
    }

    @Override
    public PageResponse<SysFileVO> recyclePage(SysFileRecycleQueryDTO queryDTO) {
        return fileQuerySupport.recyclePage(queryDTO);
    }

    @Override
    public Map<String, String> previewUrl(Long fileId) {
        return fileDownloadSupport.previewUrl(fileId);
    }

    @Override
    public void moveToFolder(List<Long> ids, Long targetFolderId) {
        fileMaintenanceSupport.moveToFolder(ids, targetFolderId);
    }

    @Override
    public void rename(Long fileId, String fileName) {
        fileMaintenanceSupport.rename(fileId, fileName);
    }

    @Override
    public int purgeExpiredRecycleFiles() {
        return fileMaintenanceSupport.purgeExpiredRecycleFiles();
    }

    @Override
    public void permanentDelete(List<Long> ids) {
        fileMaintenanceSupport.permanentDelete(ids);
    }
}
