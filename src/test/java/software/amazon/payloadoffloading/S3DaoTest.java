package software.amazon.payloadoffloading;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class S3DaoTest {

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
    public void storeTextStreamInS3WithoutSSEOrCannedTest() {
        dao = new S3Dao(s3Client);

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

        CompleteMultipartUploadResponse completeResponse = CompleteMultipartUploadResponse.builder()
            .build();
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
            .thenReturn(completeResponse);

        byte[] testData = "Test streaming data".getBytes(StandardCharsets.UTF_8);
        InputStream inputStream = new ByteArrayInputStream(testData);

        dao.storeTextStreamInS3(S3_BUCKET_NAME, ANY_S3_KEY, inputStream);

        ArgumentCaptor<CreateMultipartUploadRequest> createCaptor = ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);
        verify(s3Client, times(1)).createMultipartUpload(createCaptor.capture());
        
        assertEquals(S3_BUCKET_NAME, createCaptor.getValue().bucket());
        assertEquals(ANY_S3_KEY, createCaptor.getValue().key());
        assertNull(createCaptor.getValue().serverSideEncryption());
        assertNull(createCaptor.getValue().acl());

        verify(s3Client, times(1)).uploadPart(any(UploadPartRequest.class), any(RequestBody.class));
        verify(s3Client, times(1)).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextStreamInS3WithSSETest() {
        dao = new S3Dao(s3Client, serverSideEncryptionStrategy, null);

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

        CompleteMultipartUploadResponse completeResponse = CompleteMultipartUploadResponse.builder()
            .build();
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
            .thenReturn(completeResponse);

        byte[] testData = "Test streaming data".getBytes(StandardCharsets.UTF_8);
        InputStream inputStream = new ByteArrayInputStream(testData);

        dao.storeTextStreamInS3(S3_BUCKET_NAME, ANY_S3_KEY, inputStream);

        ArgumentCaptor<CreateMultipartUploadRequest> createCaptor = ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);
        verify(s3Client, times(1)).createMultipartUpload(createCaptor.capture());
        
        assertEquals(S3_BUCKET_NAME, createCaptor.getValue().bucket());
        assertEquals(ANY_S3_KEY, createCaptor.getValue().key());
        assertEquals(ServerSideEncryption.AWS_KMS, createCaptor.getValue().serverSideEncryption());
        assertNull(createCaptor.getValue().acl());

        verify(s3Client, times(1)).uploadPart(any(UploadPartRequest.class), any(RequestBody.class));
        verify(s3Client, times(1)).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextStreamInS3WithBothSSEAndCannedACLTest() {
        dao = new S3Dao(s3Client, serverSideEncryptionStrategy, objectCannedACL);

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

        CompleteMultipartUploadResponse completeResponse = CompleteMultipartUploadResponse.builder()
            .build();
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
            .thenReturn(completeResponse);

        byte[] testData = "Test streaming data".getBytes(StandardCharsets.UTF_8);
        InputStream inputStream = new ByteArrayInputStream(testData);

        dao.storeTextStreamInS3(S3_BUCKET_NAME, ANY_S3_KEY, inputStream);

        ArgumentCaptor<CreateMultipartUploadRequest> createCaptor = ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);
        verify(s3Client, times(1)).createMultipartUpload(createCaptor.capture());
        
        assertEquals(S3_BUCKET_NAME, createCaptor.getValue().bucket());
        assertEquals(ANY_S3_KEY, createCaptor.getValue().key());
        assertEquals(ServerSideEncryption.AWS_KMS, createCaptor.getValue().serverSideEncryption());
        assertEquals(objectCannedACL, createCaptor.getValue().acl());

        verify(s3Client, times(1)).uploadPart(any(UploadPartRequest.class), any(RequestBody.class));
        verify(s3Client, times(1)).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }

    @Test
    public void storeTextStreamInS3WithMultiplePartsTest() {
        dao = new S3Dao(s3Client);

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

        CompleteMultipartUploadResponse completeResponse = CompleteMultipartUploadResponse.builder()
            .build();
        when(s3Client.completeMultipartUpload(any(CompleteMultipartUploadRequest.class)))
            .thenReturn(completeResponse);

        byte[] testData = new byte[5 * 1024 * 1024 + 1];
        InputStream inputStream = new ByteArrayInputStream(testData);

        dao.storeTextStreamInS3(S3_BUCKET_NAME, ANY_S3_KEY, inputStream);

        verify(s3Client, times(1)).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verify(s3Client, times(2)).uploadPart(any(UploadPartRequest.class), any(RequestBody.class));
        verify(s3Client, times(1)).completeMultipartUpload(any(CompleteMultipartUploadRequest.class));
    }
}