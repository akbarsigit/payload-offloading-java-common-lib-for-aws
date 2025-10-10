package software.amazon.payloadoffloading;

import java.io.UncheckedIOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.transfer.s3.S3TransferManager;
import software.amazon.awssdk.transfer.s3.model.UploadRequest;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dao layer to access S3.
 */
public class S3AsyncDao {
    private static final Logger LOG = LoggerFactory.getLogger(S3AsyncDao.class);
    
    private final S3AsyncClient s3Client;
    private final ServerSideEncryptionStrategy serverSideEncryptionStrategy;
    private final ObjectCannedACL objectCannedACL;

    /**
     * Constructor for basic S3 operations (non-streaming).
     * @param s3Client The S3 async client for standard operations
     */
    public S3AsyncDao(S3AsyncClient s3Client) {
        this(s3Client, null, null);
    }

    /**
     * Full constructor with SSE and ACL configuration.
     * @param s3Client The S3 async client
     * @param serverSideEncryptionStrategy Server-side encryption configuration
     * @param objectCannedACL Canned ACL configuration
     */
    public S3AsyncDao(
        S3AsyncClient s3Client,
        ServerSideEncryptionStrategy serverSideEncryptionStrategy,
        ObjectCannedACL objectCannedACL) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
        this.objectCannedACL = objectCannedACL;
    }

    public CompletableFuture<String> getTextFromS3(String s3BucketName, String s3Key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key)
                .build();

        return s3Client.getObject(getObjectRequest, AsyncResponseTransformer.toBytes())
            .thenApply(ResponseBytes::asUtf8String)
            .handle((v, tIn) -> {
                if (tIn != null) {
                    Throwable t = Util.unwrapFutureException(tIn);
                    if (t instanceof SdkException) {
                        String errorMessage = "Failed to get the S3 object which contains the payload.";
                        LOG.error(errorMessage, t);
                        throw SdkException.create(errorMessage, t);
                    }
                    if (t instanceof UncheckedIOException) {
                        String errorMessage = "Failure when handling the message which was read from S3 object.";
                        LOG.error(errorMessage, t);
                        throw SdkClientException.create(errorMessage, t);
                    }
                    throw new CompletionException(t);
                }
                return v;
            });
    }

    public CompletableFuture<ResponseInputStream<GetObjectResponse>> getTextStreamFromS3(String s3BucketName, String s3Key) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key)
                .build();

        return s3Client.getObject(getObjectRequest, AsyncResponseTransformer.toBlockingInputStream())
            .handle((v, tIn) -> {
                if (tIn != null) {
                    Throwable t = Util.unwrapFutureException(tIn);
                    if (t instanceof SdkException) {
                        String errorMessage = "Failed to get the S3 object stream which contains the payload.";
                        LOG.error(errorMessage, t);
                        throw SdkException.create(errorMessage, t);
                    }
                    throw new CompletionException(t);
                }
                LOG.info("S3 object stream retrieved, Bucket name: " + s3BucketName + ", Object key: " + s3Key);
                return v;
            });
    }

    public CompletableFuture<Void> storeTextInS3(String s3BucketName, String s3Key, String payloadContentStr) {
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

        return s3Client.putObject(putObjectRequestBuilder.build(), AsyncRequestBody.fromString(payloadContentStr))
            .handle((v, tIn) -> {
                if (tIn != null) {
                    Throwable t = Util.unwrapFutureException(tIn);
                    if (t instanceof SdkException) {
                        String errorMessage = "Failed to store the message content in an S3 object.";
                        LOG.error(errorMessage, t);
                        throw SdkException.create(errorMessage, t);
                    }
                    throw new CompletionException(t);
                }
                return null;
            });
    }

    public CompletableFuture<Void> deletePayloadFromS3(String s3BucketName, String s3Key) {
        DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                .bucket(s3BucketName)
                .key(s3Key)
                .build();
        return s3Client.deleteObject(deleteObjectRequest)
            .handle((v, tIn) -> {
                if (tIn != null) {
                    Throwable t = Util.unwrapFutureException(tIn);
                    if (t instanceof SdkException) {
                        String errorMessage = "Failed to delete the S3 object which contains the payload";
                        LOG.error(errorMessage, t);
                        throw SdkException.create(errorMessage, t);
                    }
                    throw new CompletionException(t);
                }

                LOG.info("S3 object deleted, Bucket name: " + s3BucketName + ", Object key: " + s3Key + ".");
                return null;
            });
    }


    /**
     * Stores a stream of data to S3 using TransferManager for efficient multipart uploads.
     * 
     * @param bucket The S3 bucket name
     * @param key The S3 object key
     * @param payloadStream The input stream to upload
     * @return CompletableFuture that completes when upload is finished
     */
    public CompletableFuture<Void> storeTextStreamInS3(String bucket, String key, InputStream payloadStream) {
        S3TransferManager transferManager = S3TransferManager.create();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        
        try {
            UploadRequest.Builder uploadBuilder = UploadRequest.builder()
                .putObjectRequest(b -> {
                    b.bucket(bucket).key(key);
                    if (objectCannedACL != null) {
                        b.acl(objectCannedACL);
                    }
                    // https://docs.aws.amazon.com/AmazonS3/latest/dev/kms-using-sdks.html
                    if (serverSideEncryptionStrategy != null) {
                        serverSideEncryptionStrategy.decorate(b);
                    }
                })
                .requestBody(AsyncRequestBody.fromInputStream(payloadStream, null, executor));

            return transferManager.upload(uploadBuilder.build()).completionFuture()
                .thenApply(completedUpload -> {
                    LOG.info("S3 stream object created from InputStream, Bucket name: " + bucket + ", Object key: " + key + ".");
                    return (Void) null;
                })
                .exceptionally(t -> {
                    Throwable cause = Util.unwrapFutureException(t);
                    if (cause instanceof SdkException) {
                        String errorMessage = "Failed to store the message content from InputStream in an S3 stream object.";
                        LOG.error(errorMessage, cause);
                        throw SdkException.create(errorMessage, cause);
                    }
                    throw new CompletionException(cause);
                });
        } catch (UnsupportedOperationException e) {
            LOG.warn("TransferManager creation disabled, cannot perform streaming upload: " + e.getMessage());
            throw new CompletionException(e);
        } finally {
            transferManager.close();
            executor.shutdownNow();
        }
    }
}
