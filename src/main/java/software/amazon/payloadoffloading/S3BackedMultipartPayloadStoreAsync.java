package software.amazon.payloadoffloading;

import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class S3BackedMultipartPayloadStoreAsync extends S3BackedPayloadStoreAsync implements MultipartPayloadStoreAsync {
    private static final Logger LOG = LoggerFactory.getLogger(S3BackedMultipartPayloadStoreAsync.class);
    private final S3AsyncDao multipartDao;
    private final String s3BucketName;
    private final int partSize;
    private final int threshold;

    public S3BackedMultipartPayloadStoreAsync(S3AsyncDao s3Dao, String s3BucketName, int partSize, int threshold) {
        super(s3Dao, s3BucketName);
        this.multipartDao = s3Dao;
        this.s3BucketName = s3BucketName;
        this.partSize = partSize;
        this.threshold = threshold;
    }

    @Override
    public CompletableFuture<String> storeOriginalPayloadMultipart(String payload, String s3Key) {
        return multipartDao.storeTextMultipartInS3(s3BucketName, s3Key, payload, partSize, threshold)
            .thenApply(v -> {
                LOG.info("S3 multipart object created, Bucket name: " + s3BucketName + ", Object key: " + s3Key + ".");
                return new PayloadS3Pointer(s3BucketName, s3Key).toJson();
            });
    }
}
