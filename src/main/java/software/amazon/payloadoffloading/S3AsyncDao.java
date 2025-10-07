package software.amazon.payloadoffloading;

import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;

import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;


/**
 * Dao layer to access S3.
 */
public class S3AsyncDao {
    private static final Logger LOG = LoggerFactory.getLogger(S3AsyncDao.class);
    private final S3AsyncClient s3Client;
    private final ServerSideEncryptionStrategy serverSideEncryptionStrategy;
    private final ObjectCannedACL objectCannedACL;

    public S3AsyncDao(S3AsyncClient s3Client) {
        this(s3Client, null, null);
    }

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


    public CompletableFuture<Void> storeTextMultipartInS3(String bucket, String key, String payloadContentStr, int partSize, int multipartThreshold) {
        byte[] data = payloadContentStr.getBytes(StandardCharsets.UTF_8);
        if (data.length < multipartThreshold) {
            return storeTextInS3(bucket, key, payloadContentStr);
        }

        CreateMultipartUploadRequest.Builder createBuilder = CreateMultipartUploadRequest.builder()
            .bucket(bucket)
            .key(key);
        if (objectCannedACL != null) {
            createBuilder.acl(objectCannedACL);
        }
        // https://docs.aws.amazon.com/AmazonS3/latest/dev/kms-using-sdks.html
        if (serverSideEncryptionStrategy != null) {
            serverSideEncryptionStrategy.decorate(createBuilder);
        }

        return s3Client.createMultipartUpload(createBuilder.build())
            .thenCompose(createResp -> {
                String uploadId = createResp.uploadId();
                int partCount = (int) Math.ceil((double) data.length / partSize);
                List<CompletableFuture<CompletedPart>> partFutures = new ArrayList<>(partCount);

                int offset = 0;
                int partNumber = 1;
                while (offset < data.length) {
                    int currSize = Math.min(partSize, data.length - offset);
                    byte[] slice = Arrays.copyOfRange(data, offset, offset + currSize);
                    offset += currSize;
                    final int thisPartNumber = partNumber++;

                    UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .uploadId(uploadId)
                        .partNumber(thisPartNumber)
                        .contentLength((long) slice.length)
                        .build();

                    CompletableFuture<CompletedPart> fut = s3Client.uploadPart(uploadPartRequest, AsyncRequestBody.fromBytes(slice))
                        .thenApply(resp -> CompletedPart.builder().partNumber(thisPartNumber).eTag(resp.eTag()).build());
                    partFutures.add(fut);
                }

                CompletableFuture<Void> all = CompletableFuture.allOf(partFutures.toArray(new CompletableFuture[0]));
                return all.thenCompose(v -> {
                    List<CompletedPart> completed = new ArrayList<>(partFutures.size());
                    for (CompletableFuture<CompletedPart> f : partFutures) {
                        completed.add(f.join());
                    }
                    CompletedMultipartUpload cmu = CompletedMultipartUpload.builder().parts(completed).build();
                    CompleteMultipartUploadRequest completeReq = CompleteMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .uploadId(uploadId)
                        .multipartUpload(cmu)
                        .build();
                    return s3Client.completeMultipartUpload(completeReq)
                        .handle((vv, t) -> {
                            if (t != null) {
                                s3Client.abortMultipartUpload(AbortMultipartUploadRequest.builder().bucket(bucket).key(key).uploadId(uploadId).build());
                                throw new CompletionException(t);
                            }
                            LOG.info("S3 multipart object created, Bucket name: " + bucket + ", Object key: " + key + ".");
                            return (Void) null;
                        });
                });
            }).exceptionally(t -> {
                Throwable cause = Util.unwrapFutureException(t);
                if (cause instanceof SdkException) {
                    String errorMessage = "Failed to store the message content in an S3 multipart object.";
                    LOG.error(errorMessage, cause);
                    throw SdkException.create(errorMessage, cause);
                }
                throw new CompletionException(cause);
            });
    }
}
