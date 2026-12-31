package zyx.report.reportfileservice.artifact.generator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import zyx.report.reportfileservice.artifact.dto.ReportItem;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XmlBuilderTest {

    private final XmlBuilder xmlBuilder = new XmlBuilder();

    private ReportPayload payload(String... values) {
        ReportPayload payload = new ReportPayload();
        payload.setTaskName("2026年四季度国资上报");
        payload.setCompanyName("示例企业");
        payload.setPeriod("2026Q4");
        List<ReportItem> items = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            ReportItem item = new ReportItem();
            item.setCode("010" + (i + 1));
            item.setValue(values[i]);
            items.add(item);
        }
        payload.setItems(items);
        return payload;
    }

    private Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("正常生成：声明/根属性/头信息/指标标签与值完整")
    void buildNormal() throws Exception {
        String xml = xmlBuilder.build("RPT_2_20261231", payload("1200.00", "500.00"));

        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"));
        Document doc = parse(xml);
        assertEquals("report", doc.getDocumentElement().getTagName());
        assertEquals("RPT_2_20261231", doc.getDocumentElement().getAttribute("batchNo"));
        assertEquals("2026年四季度国资上报", doc.getElementsByTagName("taskName").item(0).getTextContent());
        assertEquals("示例企业", doc.getElementsByTagName("companyName").item(0).getTextContent());
        assertEquals("2026Q4", doc.getElementsByTagName("period").item(0).getTextContent());
        assertEquals("1200.00", doc.getElementsByTagName("IND_0101").item(0).getTextContent());
        assertEquals("500.00", doc.getElementsByTagName("IND_0102").item(0).getTextContent());
    }

    @Test
    @DisplayName("特殊字符转义：& < > \" ' 不破坏 XML，解析后原样读回")
    void escapeSpecialChars() throws Exception {
        String value = "A&B <测试> \"双引号\" '单引号'";
        String xml = xmlBuilder.build("RPT_2_20261231", payload(value));

        assertTrue(xml.contains("&amp;"));
        assertTrue(xml.contains("&lt;"));
        assertTrue(xml.contains("&gt;"));
        Document doc = parse(xml);
        assertEquals(value, doc.getElementsByTagName("IND_0101").item(0).getTextContent());
    }

    @Test
    @DisplayName("null 值输出空文本；items 为 null 也能解析通过")
    void nullValueAndNullItems() throws Exception {
        ReportPayload nullValue = payload((String) null);
        Document doc1 = parse(xmlBuilder.build("RPT_2_20261231", nullValue));
        assertEquals("", doc1.getElementsByTagName("IND_0101").item(0).getTextContent());

        ReportPayload noItems = payload();
        noItems.setItems(null);
        Document doc2 = parse(xmlBuilder.build("RPT_2_20261231", noItems));
        assertEquals(0, doc2.getElementsByTagName("items").item(0).getChildNodes().getLength());
    }

    @Test
    @DisplayName("非法码处理：数字开头加 IND_ 前缀，非法字符替换为下划线")
    void tagNameSanitize() throws Exception {
        ReportPayload p = payload();
        p.setItems(List.of(item("01.02", "1")));

        Document doc = parse(xmlBuilder.build("RPT_2_20261231", p));

        assertEquals("1", doc.getElementsByTagName("IND_01_02").item(0).getTextContent());
        assertEquals("IND_01_02", xmlBuilder.toTagName("01.02"));
        assertEquals("IND_0101", xmlBuilder.toTagName(" 0101 "));
    }

    @Test
    @DisplayName("参数校验：batchNo/payload/code 为空时抛 IllegalArgumentException")
    void invalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> xmlBuilder.build(" ", payload("1")));
        assertThrows(IllegalArgumentException.class, () -> xmlBuilder.build("RPT_2_20261231", null));
        ReportPayload p = new ReportPayload();
        p.setItems(List.of(item(" ", "1")));
        assertThrows(IllegalArgumentException.class, () -> xmlBuilder.build("RPT_2_20261231", p));
    }

    private ReportItem item(String code, String value) {
        ReportItem item = new ReportItem();
        item.setCode(code);
        item.setValue(value);
        return item;
    }
}
