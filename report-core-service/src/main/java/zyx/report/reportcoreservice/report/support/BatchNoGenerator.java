package zyx.report.reportcoreservice.report.support;

import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.exception.BizException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class BatchNoGenerator {

    private static final String PREFIX = "RPT_";
    private static final String SHANGHAI_ZONE = "Asia/Shanghai";
    private static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.ofPattern("yyyyMMdd");

    private BatchNoGenerator() {
    }

    public static String generate(Long fillDataId) {
        if (fillDataId == null || fillDataId <= 0L) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误，上报id有问题  fillDataId= " + fillDataId);
        }
        var zone = ZoneId.of(SHANGHAI_ZONE);
        LocalDate now = LocalDate.now(zone);
        return generate(fillDataId, now);
    }

    public static String generate(Long fillDataId, LocalDate date) {
        if (fillDataId == null || fillDataId <= 0L) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误，上报id有问题  fillDataId= " + fillDataId);
        }
        if (date == null) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误，时间有问题  date= " + date);
        }

        String formattedDate = formatDate(date);
        return PREFIX + fillDataId + "_" + formattedDate;
    }

    static String formatDate(LocalDate date) {
        return date.format(YYYYMMDD);
    }
}
