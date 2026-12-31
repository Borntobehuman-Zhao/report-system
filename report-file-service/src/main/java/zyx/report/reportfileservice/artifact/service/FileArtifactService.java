package zyx.report.reportfileservice.artifact.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

/**
 * file_artifact 的短事务回写服务。
 * <p>
 * 只负责把状态机结果落到数据库（markSuccess / markFailed），事务里只有一条 update；
 * XML 生成、MinIO 上传等外部操作不放在事务里，避免长事务占着数据库连接。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FileArtifactService {

    /** 与 file_artifact.error_msg VARCHAR(512) 对齐的字符数上限 */
    private static final int ERROR_MSG_MAX_LENGTH = 512;
    private final FileArtifactMapper fileArtifactMapper;

    /**
     * 生成并上传成功后回写成功态：CAS 条件为 status=0（只有当前仍处于处理中的记录才能改成成功）。
     * rows=0 说明记录已被其他消费者接管或已终态，返回 false 由调用方打 warn，不抛异常。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean markSuccess(String batchNo, String objectKey, String fileName, long fileSize, String md5) {
        int rows = fileArtifactMapper.markSuccess(batchNo, objectKey, fileName, fileSize, md5);
        if (rows == 0) {
            log.warn("记录已被别人接管/已终态  batchNo={}", batchNo);
            return false;
        }
        return rows == 1;
    }

    /**
     * 生成或上传失败时回写失败态：CAS 条件同样为 status=0，写 error_msg 供后续排查/补偿。
     * 失败后消息重投会走 claim 的 FAILED→PROCESSING 分支重新认领，再重试生成。
     */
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

    /**
     * 规范化错误信息：空值兜底为“文件生成失败”，去首尾空白，超长按字符截断到 512。
     */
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
