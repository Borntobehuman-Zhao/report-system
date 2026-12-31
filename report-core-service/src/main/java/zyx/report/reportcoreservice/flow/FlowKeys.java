package zyx.report.reportcoreservice.flow;

/**
 * Flowable 流程变量 key 常量（如填报数据 id、审批结果等），避免各处硬编码字符串。
 */
public class FlowKeys {
    public static final String FILL_APPROVAL = "fill-approval";
    public static final String VAR_FILL_DATA_ID = "fillDataId";
    public static final String VAR_PASS = "pass";


    private FlowKeys() {
    }
}
