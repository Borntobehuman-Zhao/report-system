package zyx.report.reportfileservice.artifact.storage;

public interface FileStorage {

    String upload(String objectKey, byte[] content, String contentType);
}
