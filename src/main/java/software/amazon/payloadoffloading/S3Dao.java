package software.amazon.payloadoffloading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.transfer.s3.S3TransferManager;
import software.amazon.awssdk.transfer.s3.model.UploadRequest;
import software.amazon.awssdk.utils.IoUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/**
 * Dao layer to access S3.
 */
public class S3Dao {
    private static final Logger LOG = LoggerFactory.getLogger(S3Dao.class);
    
    private final S3Client s3Client;
    private final ServerSideEncryptionStrategy serverSideEncryptionStrategy;
    private final ObjectCannedACL objectCannedACL;
    private S3AsyncClient s3AsyncClient;
    
    public S3Dao(S3Client s3Client) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = null;
        this.objectCannedACL = null;
    }

    /**
     * Constructor with SSE and ACL configuration (non-streaming).
     * @param s3Client The S3 sync client
     * @param serverSideEncryptionStrategy Server-side encryption configuration
     * @param objectCannedACL Canned ACL configuration
     */
    public S3Dao(S3Client s3Client, ServerSideEncryptionStrategy serverSideEncryptionStrategy, ObjectCannedACL objectCannedACL) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
        this.objectCannedACL = objectCannedACL;
    }

    public S3Dao(S3Client s3Client, S3AsyncClient s3AsyncClient) {
        this.s3Client = s3Client;
        this.s3AsyncClient = s3AsyncClient;
        this.serverSideEncryptionStrategy = null;
        this.objectCannedACL = null;
    }

    public S3Dao(S3Client s3Client, S3AsyncClient s3AsyncClient, ServerSideEncryptionStrategy serverSideEncryptionStrategy, ObjectCannedACL objectCannedACL) {
        this.s3Client = s3Client;
        this.s3AsyncClient = s3AsyncClient;
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
        this.objectCannedACL = objectCannedACL;
    }

    public String getTextFromS3(String s3BucketName, String s3Key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key)
                .build();

        ResponseInputStream<GetObjectResponse> object = null;
        try {
            object = s3Client.getObject(getObjectRequest);
        } catch (SdkException e) {
            String errorMessage = "Failed to get the S3 object which contains the payload.";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        }

        String embeddedText;
        try {
            embeddedText = IoUtils.toUtf8String(object);
        } catch (IOException e) {
            String errorMessage = "Failure when handling the message which was read from S3 object.";
            LOG.error(errorMessage, e);
            throw SdkClientException.create(errorMessage, e);

        } finally {
            IoUtils.closeQuietly(object, LOG);
        }

        return embeddedText;
    }

    public ResponseInputStream<GetObjectResponse> getTextStreamFromS3(String s3BucketName, String s3Key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key)
                .build();

        try {
            ResponseInputStream<GetObjectResponse> object = s3Client.getObject(getObjectRequest);
            LOG.info("S3 object stream retrieved, Bucket name: " + s3BucketName + ", Object key: " + s3Key);
            return object;
        } catch (SdkException e) {
            String errorMessage = "Failed to get the S3 object stream which contains the payload.";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        }
    }

    public void storeTextInS3(String s3BucketName, String s3Key, String payloadContentStr) {
        PutObjectRequest.Builder putObjectRequestBuilder = PutObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key);

        if (objectCannedACL != null) {
            putObjectRequestBuilder.acl(objectCannedACL);
        }

        // https://docs.aws.amazon.com/AmazonS3/latest/dev/kms-using-sdks.html
        if (serverSideEncryptionStrategy != null) {
            serverSideEncryptionStrategy.decorate(putObjectRequestBuilder);
        }

        try {
            s3Client.putObject(putObjectRequestBuilder.build(), RequestBody.fromString(payloadContentStr));
        } catch (SdkException e) {
            String errorMessage = "Failed to store the message content in an S3 object.";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        }
    }

    public void deletePayloadFromS3(String s3BucketName, String s3Key) {
        try {
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(s3BucketName)
                    .key(s3Key)
                    .build();
            s3Client.deleteObject(deleteObjectRequest);

        } catch (SdkException e) {
            String errorMessage = "Failed to delete the S3 object which contains the payload";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        }

        LOG.info("S3 object deleted, Bucket name: " + s3BucketName + ", Object key: " + s3Key + ".");
    }


    /**
     * Stores a stream of data to S3 using TransferManager for efficient multipart uploads.
     * Requires S3AsyncClient to be provided in the constructor.
     * 
     * @param bucket The S3 bucket name
     * @param key The S3 object key
     * @param payloadStream The input stream to upload
     * @throws IllegalStateException if S3AsyncClient was not provided in constructor
     */
    public void storeTextStreamInS3(String bucket, String key, InputStream payloadStream) {
        if (s3AsyncClient == null) {
            throw new IllegalStateException("S3AsyncClient must be provided in constructor for streaming uploads");
        }

        S3TransferManager transferManager = S3TransferManager.builder().s3Client(s3AsyncClient).build();
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            UploadRequest.Builder uploadBuilder = UploadRequest.builder()
                .putObjectRequest(b -> {
                    b.bucket(bucket).key(key);
                    if (objectCannedACL != null) {
                        b.acl(objectCannedACL);
                    }
                    // https://docs.aws.amazon.com/AmazonS3/latest/dev/kms-using-sdks.htransferManagerl
                    if (serverSideEncryptionStrategy != null) {
                        serverSideEncryptionStrategy.decorate(b);
                    }
                })
                .requestBody(AsyncRequestBody.fromInputStream(payloadStream, null, executor));

            transferManager.upload(uploadBuilder.build()).completionFuture().join();
            LOG.info("S3 stream object created from InputStream, Bucket name: " + bucket + ", Object key: " + key + ".");
        } catch (Exception e) {
            String errorMessage = "Failed to store the message content from InputStream in an S3 stream object.";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        } finally {
            transferManager.close();
            executor.shutdownNow();
        }
    }
}
