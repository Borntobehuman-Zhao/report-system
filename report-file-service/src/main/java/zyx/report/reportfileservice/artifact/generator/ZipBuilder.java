package zyx.report.reportfileservice.artifact.generator;

import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 把 XML 内容按指定 entry 名打成 zip 字节数组（D5 上传 MinIO 用）。
 * ZipOutputStream 显式指定 UTF-8，避免中文文件名依赖平台默认编码。
 */
@Component
public class ZipBuilder {

    /**
     * 把 xmlContent 以 entryName 为文件名打进 zip。
     * 使用 UTF-8 构造 ZipOutputStream，保证中文 entry 名在 Windows 上也不会乱码；
     * 返回完整 zip 字节数组，供后续算大小/MD5 并上传 MinIO。
     */
    public byte[] zip(String entryName, String xmlContent) {
        if (entryName == null || entryName.isBlank()) {
            throw new IllegalArgumentException("entryName 不能为空");
        }
        if (xmlContent == null) {
            throw new IllegalArgumentException("xmlContent 不能为空");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(xmlContent.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (IOException e) {
            throw new IllegalStateException("打包 zip 失败 entryName=" + entryName, e);
        }
        return out.toByteArray();
    }
}
