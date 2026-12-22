package zyx.report.reportcoreservice.report.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.exception.BizException;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class BatchNoGeneratorTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Test
    @DisplayName("拼接格式：RPT_{fillDataId}_{yyyyMMdd}")
    void format() {
        assertEquals("RPT_2_20261222", BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 22)));
        assertEquals("RPT_41_20260101", BatchNoGenerator.generate(41L, LocalDate.of(2026, 1, 1)));
    }

    @Test
    @DisplayName("确定性：同样输入永远同样输出")
    void deterministic() {
        String first = BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 22));
        String second = BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 22));
        assertEquals(first, second);

        String today = BatchNoGenerator.generate(2L);
        assertEquals(BatchNoGenerator.generate(2L, LocalDate.now(SHANGHAI)), today);
    }

    @Test
    @DisplayName("不同天 / 不同 fillDataId 得到不同键")
    void differentInputDifferentKey() {
        assertNotEquals(
                BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 22)),
                BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 23)));
        assertNotEquals(
                BatchNoGenerator.generate(2L, LocalDate.of(2026, 12, 22)),
                BatchNoGenerator.generate(3L, LocalDate.of(2026, 12, 22)));
    }

    @Test
    @DisplayName("整体格式匹配 RPT_数字_8位日期")
    void matchesPattern() {
        assertTrue(BatchNoGenerator.generate(2L).matches("^RPT_\\d+_\\d{8}$"));
    }

    @Test
    @DisplayName("fillDataId 为空 / 非正数被拒")
    void invalidFillDataId() {
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(null, LocalDate.of(2026, 12, 22)));
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(0L, LocalDate.of(2026, 12, 22)));
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(-1L, LocalDate.of(2026, 12, 22)));
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(null));
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(0L));

        BizException ex = assertThrows(BizException.class, () -> BatchNoGenerator.generate(-1L));
        assertEquals(BizCodeEnum.PARAM_ERROR, ex.getBizCodeEnum());
    }

    @Test
    @DisplayName("date 为空被拒")
    void nullDate() {
        assertThrows(BizException.class, () -> BatchNoGenerator.generate(2L, null));
    }
}
