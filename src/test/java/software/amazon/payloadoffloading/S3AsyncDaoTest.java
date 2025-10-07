package software.amazon.payloadoffloading;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadResponse;


public class S3AsyncDaoTest {

    private static String s3ServerSideEncryptionKMSKeyId = "test-customer-managed-kms-key-id";
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    private ServerSideEncryptionStrategy serverSideEncryptionStrategy = ServerSideEncryptionFactory.awsManagedCmk();
    private ObjectCannedACL objectCannedACL = ObjectCannedACL.PUBLIC_READ;
    private S3AsyncClient s3AsyncClient;
    private S3AsyncDao dao;

    @BeforeEach
    public void setup() {
        s3AsyncClient = mock(S3AsyncClient.class);
    }

    @Test
    public void storeTextInS3WithoutSSEOrCannedTest() {
        dao = new S3AsyncDao(s3AsyncClient);
        when(s3AsyncClient.putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class))).thenReturn(
            CompletableFuture.completedFuture(null));
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD).join();

        verify(s3AsyncClient, times(1)).putObject(argument.capture(), any(AsyncRequestBody.class));

        assertNull(argument.getValue().serverSideEncryption());
        assertNull(argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void storeTextInS3WithSSETest() {
        dao = new S3AsyncDao(s3AsyncClient, serverSideEncryptionStrategy, null);
        when(s3AsyncClient.putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class))).thenReturn(
            CompletableFuture.completedFuture(null));
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD).join();

        verify(s3AsyncClient, times(1)).putObject(argument.capture(), any(AsyncRequestBody.class));

        assertEquals(ServerSideEncryption.AWS_KMS, argument.getValue().serverSideEncryption());
        assertNull(argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void storeTextInS3WithBothTest() {
        dao = new S3AsyncDao(s3AsyncClient, serverSideEncryptionStrategy, objectCannedACL);
        when(s3AsyncClient.putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class))).thenReturn(
            CompletableFuture.completedFuture(null));
        ArgumentCaptor<PutObjectRequest> argument = ArgumentCaptor.forClass(PutObjectRequest.class);

        dao.storeTextInS3(S3_BUCKET_NAME, ANY_S3_KEY, ANY_PAYLOAD).join();

        verify(s3AsyncClient, times(1)).putObject(argument.capture(), any(AsyncRequestBody.class));

        assertEquals(ServerSideEncryption.AWS_KMS, argument.getValue().serverSideEncryption());
        assertEquals(objectCannedACL, argument.getValue().acl());
        assertEquals(S3_BUCKET_NAME, argument.getValue().bucket());
    }

    @Test
    public void getTextTest() {
        dao = new S3AsyncDao(s3AsyncClient);
        when(s3AsyncClient.getObject(any(GetObjectRequest.class), any(AsyncResponseTransformer.class))).thenReturn(
            CompletableFuture.completedFuture(ResponseBytes.fromByteArray(
                GetObjectRequest.builder().build(), ANY_PAYLOAD.getBytes(StandardCharsets.UTF_8))));

        String payload = dao.getTextFromS3(S3_BUCKET_NAME, ANY_S3_KEY).join();

        verify(s3AsyncClient, times(1)).getObject(any(GetObjectRequest.class), any(AsyncResponseTransformer.class));

        assertEquals(payload, ANY_PAYLOAD);
    }

    @Test
    public void deleteTextTest() {
        dao = new S3AsyncDao(s3AsyncClient);
        when(s3AsyncClient.deleteObject(any(DeleteObjectRequest.class))).thenReturn(
            CompletableFuture.completedFuture(null));

        dao.deletePayloadFromS3(S3_BUCKET_NAME, ANY_S3_KEY).join();

        verify(s3AsyncClient, times(1)).deleteObject(any(DeleteObjectRequest.class));
    }


    @Test
    public void storeTextMultipartInS3_FallbackToSinglePut_WhenBelowThreshold() {
        dao = new S3AsyncDao(s3AsyncClient);
        String smallPayload = "Small payload";
        int multipartThreshold = 1000;
        int partSize = 5 * 1024 * 1024;

        when(s3AsyncClient.putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, smallPayload, partSize, multipartThreshold).join();

        verify(s3AsyncClient, times(1)).putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class));
        verify(s3AsyncClient, never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3AsyncClient, never()).uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class));
        verify(s3AsyncClient, never()).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextMultipartInS3_UseMultipart_WhenAboveThreshold() {
        dao = new S3AsyncDao(s3AsyncClient);
        String largePayload = generateString(10 * 1024 * 1024); // 10MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3AsyncClient.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(createResponse));

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("test-etag")
                .build();
        when(s3AsyncClient.uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class)))
                .thenReturn(CompletableFuture.completedFuture(uploadPartResponse));

        when(s3AsyncClient.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold).join();

        verify(s3AsyncClient, times(1)).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3AsyncClient, times(2)).uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class)); // 10MB / 5MB = 2 parts
        verify(s3AsyncClient, times(1)).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
        verify(s3AsyncClient, never()).putObject(any(PutObjectRequest.class), any(AsyncRequestBody.class));
    }

    @Test
    public void storeTextMultipartInS3_WithSSEAndACL() {
        dao = new S3AsyncDao(s3AsyncClient, serverSideEncryptionStrategy, objectCannedACL);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3AsyncClient.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(createResponse));

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("test-etag")
                .build();
        when(s3AsyncClient.uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class)))
                .thenReturn(CompletableFuture.completedFuture(uploadPartResponse));

        when(s3AsyncClient.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        ArgumentCaptor<CreateMultipartUploadRequest> createCaptor = 
                ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold).join();

        verify(s3AsyncClient, times(1)).createMultipartUpload(createCaptor.capture());
        CreateMultipartUploadRequest capturedRequest = createCaptor.getValue();
        
        assertEquals(S3_BUCKET_NAME, capturedRequest.bucket());
        assertEquals(ANY_S3_KEY, capturedRequest.key());
        assertEquals(ServerSideEncryption.AWS_KMS, capturedRequest.serverSideEncryption());
        assertEquals(objectCannedACL, capturedRequest.acl());
    }

    @Test
    public void storeTextMultipartInS3_VerifyCompleteRequest() {
        dao = new S3AsyncDao(s3AsyncClient);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3AsyncClient.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(createResponse));

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("etag-test")
                .build();
        when(s3AsyncClient.uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class)))
                .thenReturn(CompletableFuture.completedFuture(uploadPartResponse));

        when(s3AsyncClient.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        ArgumentCaptor<CompleteMultipartUploadRequest> completeCaptor = 
                ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);

        dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold).join();

        verify(s3AsyncClient, times(1)).completeMultipartUpload(completeCaptor.capture());
        CompleteMultipartUploadRequest capturedRequest = completeCaptor.getValue();
        
        assertEquals(S3_BUCKET_NAME, capturedRequest.bucket());
        assertEquals(ANY_S3_KEY, capturedRequest.key());
        assertEquals("test-upload-id", capturedRequest.uploadId());
        assertNotNull(capturedRequest.multipartUpload());
        assertEquals(2, capturedRequest.multipartUpload().parts().size());
    }

    @Test
    public void storeTextMultipartInS3_AbortOnCompleteFailure() {
        dao = new S3AsyncDao(s3AsyncClient);
        String largePayload = generateString(6 * 1024 * 1024); // 6MB
        int multipartThreshold = 5 * 1024 * 1024; // 5MB
        int partSize = 5 * 1024 * 1024; // 5MB

        CreateMultipartUploadResponse createResponse = CreateMultipartUploadResponse.builder()
                .uploadId("test-upload-id")
                .build();
        when(s3AsyncClient.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(createResponse));

        UploadPartResponse uploadPartResponse = UploadPartResponse.builder()
                .eTag("test-etag")
                .build();
        when(s3AsyncClient.uploadPart(any(UploadPartRequest.class), any(AsyncRequestBody.class)))
                .thenReturn(CompletableFuture.completedFuture(uploadPartResponse));

        CompletableFuture<CompleteMultipartUploadResponse> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(SdkException.builder().message("Complete failed").build());
        when(s3AsyncClient.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
                .thenReturn(failedFuture);

        when(s3AsyncClient.abortMultipartUpload(any(AbortMultipartUploadRequest.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThrows(CompletionException.class, () -> {
            dao.storeTextMultipartInS3(S3_BUCKET_NAME, ANY_S3_KEY, largePayload, partSize, multipartThreshold).join();
        });

        verify(s3AsyncClient, times(1)).abortMultipartUpload(any(AbortMultipartUploadRequest.class));
    }

    private String generateString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append('a');
        }
        return sb.toString();
    }
}
