package software.amazon.payloadoffloading;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;

public class S3BackedStreamPayloadStoreAsync extends S3BackedPayloadStoreAsync implements StreamPayloadStoreAsync {
    private static final Logger LOG = LoggerFactory.getLogger(S3BackedStreamPayloadStoreAsync.class);
    private final S3AsyncDao streamDao;
    private final String s3BucketName;

    public S3BackedStreamPayloadStoreAsync(S3AsyncDao s3Dao, String s3BucketName) {
        super(s3Dao, s3BucketName);
        this.streamDao = s3Dao;
        this.s3BucketName = s3BucketName;
    }

    @Override
    public CompletableFuture<String> storeOriginalPayloadStream(InputStream payloadStream, String s3Key) {
        return streamDao.storeTextStreamInS3(s3BucketName, s3Key, payloadStream)
            .thenApply(v -> {
                LOG.info("S3 stream object created from InputStream, Bucket name: " + s3BucketName + ", Object key: " + s3Key + ".");
                return new PayloadS3Pointer(s3BucketName, s3Key).toJson();
            });
    }

    @Override
    public CompletableFuture<ResponseInputStream<GetObjectResponse>>  getOriginalPayloadStreamStream(String payloadPointer) {
        PayloadS3Pointer s3Pointer = PayloadS3Pointer.fromJson(payloadPointer);
        String s3BucketName = s3Pointer.getS3BucketName();
        String s3Key = s3Pointer.getS3Key();

        return streamDao.getTextStreamFromS3(s3BucketName, s3Key)
            .thenApply(stream -> {
                LOG.info("S3 object stream retrieved, Bucket name: " + s3BucketName + ", Object key: " + s3Key);
                return stream;
            });
    }
}
