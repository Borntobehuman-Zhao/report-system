package zyx.report.reportfileservice.artifact.generator;

import org.springframework.stereotype.Component;
import zyx.report.reportfileservice.artifact.dto.ReportItem;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.StringWriter;
import java.util.List;

/**
 * 把上报数据构建为 well-formed 的 UTF-8 XML。
 * 用 StAX 流式写入：文本/属性中的 & < > " ' 由 XMLStreamWriter 自动转义，不再手写 escapeXml。
 */
@Component
public class XmlBuilder {

    /**
     * 生成报表 XML 字符串。
     * 结构：<report batchNo="..."><taskName/><companyName/><period/><items><IND_0101>值</IND_0101>...</items></report>
     *
     * @throws IllegalArgumentException batchNo/payload/指标编码为空
     */
    public String build(String batchNo, ReportPayload payload) {
        if (batchNo == null || batchNo.isBlank()) {
            throw new IllegalArgumentException("batchNo 不能为空");
        }
        if (payload == null) {
            throw new IllegalArgumentException("payload 不能为空");
        }

        StringWriter out = new StringWriter(512);
        XMLStreamWriter xml = null;
        try {
            xml = XMLOutputFactory.newFactory().createXMLStreamWriter(out);
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement("report");
            xml.writeAttribute("batchNo", batchNo);

            writeElement(xml, "taskName", payload.getTaskName());
            writeElement(xml, "companyName", payload.getCompanyName());
            writeElement(xml, "period", payload.getPeriod());

            xml.writeStartElement("items");
            List<ReportItem> items = payload.getItems();
            if (items != null) {
                for (ReportItem item : items) {
                    if (item == null || item.getCode() == null || item.getCode().isBlank()) {
                        throw new IllegalArgumentException("指标项 code 不能为空");
                    }
                    String tag = toTagName(item.getCode());
                    xml.writeStartElement(tag);
                    xml.writeCharacters(item.getValue() == null ? "" : item.getValue());
                    xml.writeEndElement();
                }
            }
            xml.writeEndElement(); // </items>
            xml.writeEndElement(); // </report>
            xml.writeEndDocument();
            xml.flush();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("生成 XML 失败 batchNo=" + batchNo, e);
        } finally {
            if (xml != null) {
                try {
                    xml.close();
                } catch (XMLStreamException ignored) {
                    // 关闭 StringWriter 不会失败，忽略即可
                }
            }
        }
    }

    private void writeElement(XMLStreamWriter xml, String tag, String value) throws XMLStreamException {
        xml.writeStartElement(tag);
        xml.writeCharacters(value == null ? "" : value);
        xml.writeEndElement();
    }

    /**
     * 指标编码不能直接做 XML 标签（如 "0101" 不能以数字开头）：
     * 统一加 IND_ 前缀，非字母/数字/_/- 的字符替换为下划线，保证标签合法。
     */
    String toTagName(String code) {
        String trimmed = code.trim();
        StringBuilder tag = new StringBuilder("IND_");
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean valid = (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_' || c == '-';
            tag.append(valid ? c : '_');
        }
        return tag.toString();
    }
}
