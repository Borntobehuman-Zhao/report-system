package zyx.report.reportfileservice.artifact.generator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ZipBuilderTest {

    private final ZipBuilder zipBuilder = new ZipBuilder();

    @Test
    @DisplayName("正常打包：entry 名与内容与原始 XML 一致，中文无乱码")
    void zipAndUnzip() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><report><taskName>2026年四季度国资上报</taskName>"
            + "<items><IND_0101>A&amp;B &lt;测试&gt;</IND_0101></items></report>";

        byte[] zipped = zipBuilder.zip("RPT_2_20261231.xml", xml);

        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipped), StandardCharsets.UTF_8)) {
            ZipEntry entry = zip.getNextEntry();
            assertNotNull(entry);
            assertEquals("RPT_2_20261231.xml", entry.getName());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            zip.transferTo(out);
            assertEquals(xml, out.toString(StandardCharsets.UTF_8));
            assertNull(zip.getNextEntry());
        }
    }

    @Test
    @DisplayName("参数校验：entryName/xmlContent 为空时抛异常")
    void invalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> zipBuilder.zip(" ", "<report/>"));
        assertThrows(IllegalArgumentException.class, () -> zipBuilder.zip("a.xml", null));
    }
}
