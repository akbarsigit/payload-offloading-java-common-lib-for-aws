package software.amazon.payloadoffloading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;
import software.amazon.awssdk.utils.IoUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Dao layer to access S3.
 */
public class S3Dao {
    private static final Logger LOG = LoggerFactory.getLogger(S3Dao.class);
    private final S3Client s3Client;
    private final ServerSideEncryptionStrategy serverSideEncryptionStrategy;
    private final ObjectCannedACL objectCannedACL;
    private int streamUploadPartSize = 5 * 1024 * 1024; // Default 5MB
    private int streamUploadThreshold = 5 * 1024 * 1024; // Default 5MB

    public S3Dao(S3Client s3Client) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = null;
        this.objectCannedACL = null;
    }

    public S3Dao(S3Client s3Client, ServerSideEncryptionStrategy serverSideEncryptionStrategy, ObjectCannedACL objectCannedACL) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
        this.objectCannedACL = objectCannedACL;
    }

    public S3Dao(S3Client s3Client, ServerSideEncryptionStrategy serverSideEncryptionStrategy, ObjectCannedACL objectCannedACL, int streamUploadThreshold, int streamUploadPartSize) {
        this.s3Client = s3Client;
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
        this.objectCannedACL = objectCannedACL;
        this.streamUploadThreshold = streamUploadThreshold;
        this.streamUploadPartSize = streamUploadPartSize;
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
     * Stores a stream of data to S3 using multipart upload.
     * This method reads the stream in chunks and uploads each part separately,
     * which is suitable for large payloads without requiring the entire content in memory.
     * 
     * @param bucket The S3 bucket name
     * @param key The S3 object key
     * @param payloadStream The input stream to upload
     * @throws SdkException if the upload fails
     */
    public void storeTextStreamInS3(String bucket, String key, InputStream payloadStream) {
        String uploadId = null;
        List<CompletedPart> completedParts = new ArrayList<>();
        
        try {
            CreateMultipartUploadRequest.Builder createRequestBuilder = CreateMultipartUploadRequest.builder()
                .bucket(bucket)
                .key(key);
            
            if (objectCannedACL != null) {
                createRequestBuilder.acl(objectCannedACL);
            }
            
            // https://docs.aws.amazon.com/AmazonS3/latest/dev/kms-using-sdks.html
            if (serverSideEncryptionStrategy != null) {
                serverSideEncryptionStrategy.decorate(createRequestBuilder);
            }
            
            CreateMultipartUploadResponse createResponse = s3Client.createMultipartUpload(createRequestBuilder.build());
            uploadId = createResponse.uploadId();
            
            byte[] buffer = new byte[streamUploadPartSize];
            int partNumber = 1;
            int bytesRead;
            
            while ((bytesRead = payloadStream.read(buffer)) > 0) {
                RequestBody requestBody = RequestBody.fromBytes(bytesRead == buffer.length ? buffer : 
                    java.util.Arrays.copyOf(buffer, bytesRead));
                
                UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .uploadId(uploadId)
                    .partNumber(partNumber)
                    .build();
                
                UploadPartResponse uploadPartResponse = s3Client.uploadPart(uploadPartRequest, requestBody);
                
                CompletedPart completedPart = CompletedPart.builder()
                    .partNumber(partNumber)
                    .eTag(uploadPartResponse.eTag())
                    .build();
                
                completedParts.add(completedPart);
                partNumber++;
            }
            
            CompletedMultipartUpload completedMultipartUpload = CompletedMultipartUpload.builder()
                .parts(completedParts)
                .build();
            
            CompleteMultipartUploadRequest completeRequest = CompleteMultipartUploadRequest.builder()
                .bucket(bucket)
                .key(key)
                .uploadId(uploadId)
                .multipartUpload(completedMultipartUpload)
                .build();
            
            s3Client.completeMultipartUpload(completeRequest);
            LOG.info("S3 stream object created from InputStream using multipart upload, Bucket name: " + bucket + ", Object key: " + key + ".");
            
        } catch (IOException e) {
            // Abort the multipart upload if it was initiated
            if (uploadId != null) {
                try {
                    AbortMultipartUploadRequest abortRequest = AbortMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .uploadId(uploadId)
                        .build();
                    s3Client.abortMultipartUpload(abortRequest);
                } catch (Exception abortException) {
                    LOG.warn("Failed to abort multipart upload", abortException);
                }
            }
            String errorMessage = "Failed to read from InputStream during multipart upload.";
            LOG.error(errorMessage, e);
            throw SdkClientException.create(errorMessage, e);
        } catch (SdkException e) {
            // Abort the multipart upload if it was initiated
            if (uploadId != null) {
                try {
                    AbortMultipartUploadRequest abortRequest = AbortMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .uploadId(uploadId)
                        .build();
                    s3Client.abortMultipartUpload(abortRequest);
                } catch (Exception abortException) {
                    LOG.warn("Failed to abort multipart upload", abortException);
                }
            }
            String errorMessage = "Failed to store the message content from InputStream in an S3 object using multipart upload.";
            LOG.error(errorMessage, e);
            throw SdkException.create(errorMessage, e);
        }
    }
}
