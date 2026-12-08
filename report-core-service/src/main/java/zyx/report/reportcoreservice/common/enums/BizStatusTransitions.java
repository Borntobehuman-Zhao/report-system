package zyx.report.reportcoreservice.common.enums;


import java.util.Map;
import java.util.Set;

import static zyx.report.reportcoreservice.common.enums.BizStatus.*;

public final class BizStatusTransitions {

    private static final Map<BizStatus, Set<BizStatus>> ALLOWED = Map.of(

            WAIT_FILL, Set.of(WAIT_APPROVE),
            WAIT_APPROVE, Set.of(WAIT_REPORT, RETURNED),
            RETURNED, Set.of(WAIT_APPROVE),
            WAIT_REPORT, Set.of(REPORTING),
            REPORTING, Set.of(REPORTED, REPORT_FAILED),
            REPORT_FAILED, Set.of(WAIT_REPORT)
    );

    private BizStatusTransitions() {
    }

    public static boolean canTransit(BizStatus from, BizStatus to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

}
