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

public class S3BackedMultipartPayloadStoreAsyncTest {
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    private static final int PART_SIZE = 5 * 1024 * 1024; // 5MB
    private static final int THRESHOLD = 5 * 1024 * 1024; // 5MB
    
    private S3BackedMultipartPayloadStoreAsync multipartPayloadStore;
    private S3AsyncDao s3AsyncDao;

    @BeforeEach
    public void setup() {
        s3AsyncDao = mock(S3AsyncDao.class);
        multipartPayloadStore = new S3BackedMultipartPayloadStoreAsync(s3AsyncDao, S3_BUCKET_NAME, PART_SIZE, THRESHOLD);
    }

    @Test
    public void testStoreOriginalPayloadMultipartOnSuccess() {
        when(s3AsyncDao.storeTextMultipartInS3(any(String.class), any(String.class), any(String.class), 
                any(Integer.class), any(Integer.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        String actualPayloadPointer = multipartPayloadStore.storeOriginalPayloadMultipart(ANY_PAYLOAD, ANY_S3_KEY).join();

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Integer> partSizeCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> thresholdCaptor = ArgumentCaptor.forClass(Integer.class);

        verify(s3AsyncDao, times(1)).storeTextMultipartInS3(
                bucketCaptor.capture(),
                keyCaptor.capture(),
                payloadCaptor.capture(),
                partSizeCaptor.capture(),
                thresholdCaptor.capture()
        );

        assertEquals(S3_BUCKET_NAME, bucketCaptor.getValue());
        assertEquals(ANY_S3_KEY, keyCaptor.getValue());
        assertEquals(ANY_PAYLOAD, payloadCaptor.getValue());
        assertEquals(PART_SIZE, partSizeCaptor.getValue());
        assertEquals(THRESHOLD, thresholdCaptor.getValue());

        PayloadS3Pointer expectedPayloadPointer = new PayloadS3Pointer(S3_BUCKET_NAME, ANY_S3_KEY);
        assertEquals(expectedPayloadPointer.toJson(), actualPayloadPointer);
    }

    @Test
    public void testStoreOriginalPayloadMultipartWithCustomPartSize() {
        int customPartSize = 10 * 1024 * 1024; // 10MB
        int customThreshold = 8 * 1024 * 1024; // 8MB
        
        multipartPayloadStore = new S3BackedMultipartPayloadStoreAsync(s3AsyncDao, S3_BUCKET_NAME, customPartSize, customThreshold);
        
        String payload = generateString(12 * 1024 * 1024); // 12MB
        String s3Key = "custom-size-key";

        when(s3AsyncDao.storeTextMultipartInS3(any(String.class), any(String.class), any(String.class), 
                any(Integer.class), any(Integer.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        multipartPayloadStore.storeOriginalPayloadMultipart(payload, s3Key).join();

        verify(s3AsyncDao, times(1)).storeTextMultipartInS3(
                eq(S3_BUCKET_NAME),
                eq(s3Key),
                eq(payload),
                eq(customPartSize),
                eq(customThreshold)
        );
    }

    @Test
    public void testStoreOriginalPayloadMultipartOnS3Failure() {
        CompletableFuture<Void> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(SdkException.create("S3 Exception", new Throwable()));
        
        when(s3AsyncDao.storeTextMultipartInS3(any(String.class), any(String.class), any(String.class), 
                any(Integer.class), any(Integer.class)))
                .thenReturn(failedFuture);

        CompletionException exception = assertThrows(CompletionException.class, () -> {
            multipartPayloadStore.storeOriginalPayloadMultipart(ANY_PAYLOAD, ANY_S3_KEY).join();
        });
        
        assertTrue(exception.getMessage().contains("S3 Exception"));
    }

    @Test
    public void testStoreOriginalPayloadMultipartHandlesNullFromDao() {
        when(s3AsyncDao.storeTextMultipartInS3(any(String.class), any(String.class), any(String.class), 
                any(Integer.class), any(Integer.class)))
                .thenReturn(CompletableFuture.completedFuture(null));

        String actualPayloadPointer = multipartPayloadStore.storeOriginalPayloadMultipart(ANY_PAYLOAD, ANY_S3_KEY).join();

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
