package zyx.report.reportfileservice.artifact.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class FileArtifactService {

    private static final int ERROR_MSG_MAX_LENGTH = 512;
    private final FileArtifactMapper fileArtifactMapper;

    @Transactional(rollbackFor = Exception.class)
    public boolean markSuccess(String batchNo, String objectKey, String fileName, long fileSize, String md5) {
        int rows = fileArtifactMapper.markSuccess(batchNo, objectKey, fileName, fileSize, md5);
        if (rows == 0) {
            log.warn("记录已被别人接管/已终态  batchNo={}", batchNo);
            return false;
        }
        return rows == 1;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean markFailed(String batchNo, String errorMsg) {
        errorMsg = normalizeErrorMsg(errorMsg);
        int rows = fileArtifactMapper.markFailed(batchNo, errorMsg);
        if (rows == 0) {
            log.warn("标记失败未命中 batchNo={}", batchNo);
            return false;
        }
        return rows == 1;
    }

    private String normalizeErrorMsg(String errorMsg) {
        if (errorMsg == null || errorMsg.isBlank()) {
            return "文件生成失败";
        }
        String trimmed = errorMsg.trim();
        if (trimmed.length() <= ERROR_MSG_MAX_LENGTH) {
            return trimmed;
        }
        return trimmed.substring(0, ERROR_MSG_MAX_LENGTH);
    }
}
