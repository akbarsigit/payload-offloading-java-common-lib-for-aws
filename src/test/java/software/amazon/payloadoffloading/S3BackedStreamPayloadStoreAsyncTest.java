package software.amazon.payloadoffloading;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class S3BackedStreamPayloadStoreAsyncTest {
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    
    private S3BackedStreamPayloadStoreAsync streamPayloadStore;
    private S3AsyncDao s3AsyncDao;

    @BeforeEach
    public void setup() {
        s3AsyncDao = mock(S3AsyncDao.class);
        streamPayloadStore = new S3BackedStreamPayloadStoreAsync(s3AsyncDao, S3_BUCKET_NAME);
    }

    @Test
    public void testStoreOriginalPayloadStreamOnSuccess() {
        when(s3AsyncDao.storeTextStreamInS3(any(String.class), any(String.class), any(java.io.InputStream.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(ANY_PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String actualPayloadPointer = streamPayloadStore.storeOriginalPayloadStream(payloadStream, ANY_S3_KEY).join();

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<java.io.InputStream> payloadCaptor = ArgumentCaptor.forClass(java.io.InputStream.class);

        verify(s3AsyncDao, times(1)).storeTextStreamInS3(
                bucketCaptor.capture(),
                keyCaptor.capture(),
                payloadCaptor.capture()
        );

        assertEquals(S3_BUCKET_NAME, bucketCaptor.getValue());
        assertEquals(ANY_S3_KEY, keyCaptor.getValue());
        assertNotNull(payloadCaptor.getValue());

        PayloadS3Pointer expectedPayloadPointer = new PayloadS3Pointer(S3_BUCKET_NAME, ANY_S3_KEY);
        assertEquals(expectedPayloadPointer.toJson(), actualPayloadPointer);
    }

    @Test
    public void testStoreOriginalPayloadStreamWithCustomPartSize() {
        // Since part size is now configured at construction time, this test verifies
        // that the store operation works correctly with the configured DAO
        String payload = generateString(12 * 1024); // Small payload for testing
        String s3Key = "custom-size-key";
        java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        when(s3AsyncDao.storeTextStreamInS3(any(String.class), any(String.class), any(java.io.InputStream.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        streamPayloadStore.storeOriginalPayloadStream(payloadStream, s3Key).join();

        verify(s3AsyncDao, times(1)).storeTextStreamInS3(
                eq(S3_BUCKET_NAME),
                eq(s3Key),
                any(java.io.InputStream.class)
        );
    }

    @Test
    public void testStoreOriginalPayloadStreamOnS3Failure() {
        CompletableFuture<Void> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(SdkException.create("S3 Exception", new Throwable()));
        
        when(s3AsyncDao.storeTextStreamInS3(any(String.class), any(String.class), any(java.io.InputStream.class)))
                .thenReturn(failedFuture);

        CompletionException exception = assertThrows(CompletionException.class, () -> {
            java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(ANY_PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            streamPayloadStore.storeOriginalPayloadStream(payloadStream, ANY_S3_KEY).join();
        });
        
        assertTrue(exception.getMessage().contains("S3 Exception"));
    }

    @Test
    public void testStoreOriginalPayloadStreamHandlesNullFromDao() {
        when(s3AsyncDao.storeTextStreamInS3(any(String.class), any(String.class), any(java.io.InputStream.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(ANY_PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String actualPayloadPointer = streamPayloadStore.storeOriginalPayloadStream(payloadStream, ANY_S3_KEY).join();

        // Should still return valid pointer even if DAO returns null/void
        assertNotNull(actualPayloadPointer);
        PayloadS3Pointer pointer = PayloadS3Pointer.fromJson(actualPayloadPointer);
        assertEquals(S3_BUCKET_NAME, pointer.getS3BucketName());
        assertEquals(ANY_S3_KEY, pointer.getS3Key());
    }

    private String generateString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append('a');
        }
        return sb.toString();
    }
}
