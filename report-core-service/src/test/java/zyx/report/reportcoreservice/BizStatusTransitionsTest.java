package zyx.report.reportcoreservice;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import zyx.report.reportcoreservice.common.enums.BizStatus;
import zyx.report.reportcoreservice.common.enums.BizStatusTransitions;

import static org.junit.jupiter.api.Assertions.*;
import static zyx.report.reportcoreservice.common.enums.BizStatus.*;

public class BizStatusTransitionsTest {

    @Test
    @DisplayName("状态合法迁移测试")
    void allowed() {
        assertTrue(BizStatusTransitions.canTransit(WAIT_FILL, WAIT_APPROVE));
        assertTrue(BizStatusTransitions.canTransit(WAIT_APPROVE, WAIT_REPORT));
        assertTrue(BizStatusTransitions.canTransit(WAIT_APPROVE, RETURNED));
        assertTrue(BizStatusTransitions.canTransit(RETURNED, WAIT_APPROVE));
        assertTrue(BizStatusTransitions.canTransit(WAIT_REPORT, REPORTING));
        assertTrue(BizStatusTransitions.canTransit(REPORTING, REPORTED));
        assertTrue(BizStatusTransitions.canTransit(REPORTING, REPORT_FAILED));
        assertTrue(BizStatusTransitions.canTransit(REPORT_FAILED, WAIT_REPORT));
    }

    @Test
    @DisplayName("跨级迁移必须被拒")
    void skipLevelRejected() {
        assertFalse(BizStatusTransitions.canTransit(WAIT_FILL, WAIT_REPORT));   // 0 → 3
        assertFalse(BizStatusTransitions.canTransit(WAIT_APPROVE, REPORTED));   // 1 → 5
        assertFalse(BizStatusTransitions.canTransit(WAIT_REPORT, REPORTED));    // 3 → 5
    }

    @Test
    @DisplayName("回退只允许 1→2，其他回退全拒")
    void rollbackRejected() {
        assertFalse(BizStatusTransitions.canTransit(WAIT_REPORT, WAIT_APPROVE));
        assertFalse(BizStatusTransitions.canTransit(REPORTED, REPORTING));      // 终态
        assertFalse(BizStatusTransitions.canTransit(REPORTING, WAIT_REPORT));
    }

    @Test
    @DisplayName("终态没有后继")
    void terminalHasNoNext() {
        for (BizStatus to : BizStatus.values()) {
            assertFalse(BizStatusTransitions.canTransit(REPORTED, to));
        }
    }

    @Test
    @DisplayName("自己到自己永远不允许")
    void selfTransitRejected() {
        for (BizStatus s : BizStatus.values()) {
            assertFalse(BizStatusTransitions.canTransit(s, s));
        }
    }

    @Test
    @DisplayName("未知状态码抛异常")
    void unknownCode() {
        assertThrows(IllegalArgumentException.class, () -> BizStatus.of(99));
    }

}
