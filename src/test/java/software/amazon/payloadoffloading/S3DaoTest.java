package software.amazon.payloadoffloading;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.util.List;

public class S3DaoTest {

    private static final String s3ServerSideEncryptionKMSKeyId = "test-customer-managed-kms-key-id";
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    private final ServerSideEncryptionStrategy serverSideEncryptionStrategy = ServerSideEncryptionFactory.awsManagedCmk();
    private final ObjectCannedACL objectCannedACL = ObjectCannedACL.PUBLIC_READ;
    private S3Client s3Client;
    private S3Dao dao;

    @BeforeEach
    public void setup() {
        s3Client = mock(S3Client.class);
    }

    @Test
    public void storeTextInS3WithoutSSEOrCannedTest() {
        dao = new S3Dao(s3Client);
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD);

        verify(s3Client, times(1)).putObject(argument.capture(), any(RequestBody.class));

        assertNull(argument.getValue().serverSideEncryption());
        assertNull(argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void storeTextInS3WithSSETest() {
        dao = new S3Dao(s3Client, serverSideEncryptionStrategy, null);
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD);

        verify(s3Client, times(1)).putObject(argument.capture(), any(RequestBody.class));

        assertEquals(ServerSideEncryption.AWS_KMS, argument.getValue().serverSideEncryption());
        assertNull(argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void storeTextInS3WithBothTest() {
        dao = new S3Dao(s3Client, serverSideEncryptionStrategy, objectCannedACL);
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD);

        verify(s3Client, times(1)).putObject(argument.capture(), any(RequestBody.class));

        assertEquals(ServerSideEncryption.AWS_KMS, argument.getValue().serverSideEncryption());
        assertEquals(objectCannedACL, argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void storeTextMultipartInS3_FallbackToSinglePut_WhenBelowThreshold() {
        dao = new S3Dao(s3Client);
        String smallPayload = "Small payload";
        int multipartThreshold = 1000;
        int partSize = 5 * 1024 * 1024;

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, smallPayload, partSize, multipartThreshold);

        verify(s3Client, times(1)).putObject(any(PutObjectRequest.class), any(RequestBody.class));
        verify(s3Client, never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3Client, never()).uploadPart(any(UploadPartRequest.class), any(RequestBody.class));
        verify(s3Client, never()).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextMultipartInS3_VerifyCompleteRequest() {
        dao = new S3Dao(s3Client);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(createResponse);

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("etag-test")
                .build();
        when(s3Client.uploadPart(any(UploadPartRequest.class), any(RequestBody.class)))
                .thenReturn(uploadPartResponse);

        ArgumentCaptor<CompleteMultipartUploadRequest> completeCaptor = 
                ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold);

        verify(s3Client, times(1)).completeMultipartUpload(completeCaptor.capture());
        CompleteMultipartUploadRequest capturedRequest = completeCaptor.getValue();
        
        assertEquals(S3_BUCKET_NAME, capturedRequest.bucket());
        assertEquals(ANY_S3_KEY, capturedRequest.key());
        assertEquals("test-upload-id", capturedRequest.uploadId());
        assertNotNull(capturedRequest.multipartUpload());
        assertEquals(2, capturedRequest.multipartUpload().parts().size());
    }

    @Test
    public void storeTextMultipartInS3_WithSSEAndACL() {
        dao = new S3Dao(s3Client, serverSideEncryptionStrategy, objectCannedACL);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(createResponse);

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("test-etag")
                .build();
        when(s3Client.uploadPart(any(UploadPartRequest.class), any(RequestBody.class)))
                .thenReturn(uploadPartResponse);

        ArgumentCaptor<CreateMultipartUploadRequest> createCaptor = 
                ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold);

        verify(s3Client, times(1)).createMultipartUpload(createCaptor.capture());
        CreateMultipartUploadRequest capturedRequest = createCaptor.getValue();
        
        assertEquals(S3_BUCKET_NAME, capturedRequest.bucket());
        assertEquals(ANY_S3_KEY, capturedRequest.key());
        assertEquals(ServerSideEncryption.AWS_KMS, capturedRequest.serverSideEncryption());
        assertEquals(objectCannedACL, capturedRequest.acl());
    }

    @Test
    public void storeTextMultipartInS3_AbortOnUploadPartFailure() {
        dao = new S3Dao(s3Client);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(createResponse);

        when(s3Client.uploadPart(any(UploadPartRequest.class), any(RequestBody.class)))
                .thenThrow(SdkException.builder().message("Upload part failed").build());

        assertThrows(SdkException.class, () -> {
            dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold);
        });

        verify(s3Client, times(1)).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
        verify(s3Client, never()).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextMultipartInS3_AbortOnCompleteFailure() {
        dao = new S3Dao(s3Client);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3Client.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(createResponse);

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("test-etag")
                .build();
        when(s3Client.uploadPart(any(UploadPartRequest.class), any(RequestBody.class)))
                .thenReturn(uploadPartResponse);

        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenThrow(SdkException.builder().message("Complete failed").build());

        assertThrows(SdkException.class, () -> {
            dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold);
        });

        verify(s3Client, times(1)).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    private String generateString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append('a');
        }
        return sb.toString();
    }
}