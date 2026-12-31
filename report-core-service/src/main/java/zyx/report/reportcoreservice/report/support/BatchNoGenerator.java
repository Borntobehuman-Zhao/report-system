package zyx.report.reportcoreservice.report.support;

import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.common.exception.BizException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 上报批次号生成器：格式 RPT_{fillDataId}_{yyyyMMdd}（按 Asia/Shanghai 时区取日期）。
 * 同一填报数据同一天生成同一个批次号，天然幂等；重试/补偿复用该批次号，绝不重建。
 */
public final class BatchNoGenerator {

    private static final String PREFIX = "RPT_";
    private static final String SHANGHAI_ZONE = "Asia/Shanghai";
    private static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.ofPattern("yyyyMMdd");

    private BatchNoGenerator() {
    }

    /**
     * 生成当天批次号（上海时区）；测试可通过两参重载注入固定日期。
     */
    public static String generate(Long fillDataId) {
        ZoneId zone = ZoneId.of(SHANGHAI_ZONE);
        LocalDate now = LocalDate.now(zone);
        return generate(fillDataId, now);
    }

    /**
     * 可注入日期版本：校验 fillDataId/date 后拼出 RPT_{id}_{yyyyMMdd}。
     * 校验放在这个两参入口，避免一参重载绕过校验。
     */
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
