package software.amazon.payloadoffloading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class S3BackedMultipartPayloadStore extends S3BackedPayloadStore implements MultipartPayloadStore {
    private static final Logger LOG = LoggerFactory.getLogger(S3BackedMultipartPayloadStore.class);
    private final S3Dao multipartDao;
    private final int partSize;
    private final int threshold;
    private final String s3BucketName;

    public S3BackedMultipartPayloadStore(S3Dao s3Dao, String s3BucketName, int partSize, int threshold) {
        super(s3Dao, s3BucketName);
        this.multipartDao = s3Dao;
        this.partSize = partSize;
        this.threshold = threshold;
        this.s3BucketName = s3BucketName;
    }

    @Override
    public String storeOriginalPayloadMultipart(String payload, String s3Key) {
        multipartDao.storeTextMultipartInS3(s3BucketName, s3Key, payload, partSize, threshold);
        LOG.info("S3 multipart object created, Bucket name: " + s3BucketName + ", Object key: " + s3Key + ".");
        return new PayloadS3Pointer(s3BucketName, s3Key).toJson();
    }
}
