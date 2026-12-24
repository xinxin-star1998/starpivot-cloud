package cn.org.starpivot.file.support;

import cn.org.starpivot.common.entity.PageResponse;
import cn.org.starpivot.file.domain.bo.SysFileVO;
import cn.org.starpivot.file.domain.dto.SysFileQueryDTO;
import cn.org.starpivot.file.domain.dto.SysFileRecycleQueryDTO;
import cn.org.starpivot.file.domain.entity.SysFile;
import cn.org.starpivot.file.mapper.SysFileMapper;
import cn.org.starpivot.file.service.FileCategoryAccessService;
import cn.org.starpivot.file.service.ISysFileRefService;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 文件查询支撑：分页列表、回收站分页与详情查询。
 */
@Component
@RequiredArgsConstructor
public class FileQuerySupport {

    private final SysFileMapper sysFileMapper;
    private final FileCategoryAccessService fileCategoryAccessService;
    private final ISysFileRefService sysFileRefService;
    private final FileAccessSupport fileAccessSupport;
    private final FileVoAssembler fileVoAssembler;

    public PageResponse<SysFileVO> pageList(SysFileQueryDTO queryDTO) {
        fileAccessSupport.applyAccessibleCategories(queryDTO);
        if (StringUtils.hasText(queryDTO.getCategory())) {
            fileCategoryAccessService.requireAccess(queryDTO.getCategory());
        }
        Page<SysFile> page = new Page<>(queryDTO.getPageNum(), queryDTO.getPageSize());
        IPage<SysFile> result = sysFileMapper.selectPageList(page, queryDTO);
        return fileVoAssembler.toPageResponse(result, true);
    }

    public PageResponse<SysFileVO> recyclePage(SysFileRecycleQueryDTO queryDTO) {
        fileAccessSupport.applyAccessibleCategories(queryDTO);
        if (StringUtils.hasText(queryDTO.getCategory())) {
            fileCategoryAccessService.requireAccess(queryDTO.getCategory());
        }
        Page<SysFile> page = new Page<>(queryDTO.getPageNum(), queryDTO.getPageSize());
        IPage<SysFile> result = sysFileMapper.selectRecyclePageList(page, queryDTO);
        return fileVoAssembler.toPageResponse(result, false);
    }

    public SysFileVO getDetail(Long fileId) {
        SysFileVO vo = fileVoAssembler.toVO(fileAccessSupport.requireActiveFile(fileId), null, false);
        vo.setRefCount(sysFileRefService.countByFileId(fileId));
        return vo;
    }
}
