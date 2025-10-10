package software.amazon.payloadoffloading;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class S3BackedStreamPayloadStoreTest {
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    
    private S3BackedStreamPayloadStore streamPayloadStore;
    private S3Dao s3Dao;

    @BeforeEach
    public void setup() {
        s3Dao = mock(S3Dao.class);
        streamPayloadStore = new S3BackedStreamPayloadStore(s3Dao, S3_BUCKET_NAME);
    }

    @Test
    public void testStoreOriginalPayloadStreamOnSuccess() {
        java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(ANY_PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String actualPayloadPointer = streamPayloadStore.storeOriginalPayloadStream(payloadStream, ANY_S3_KEY);

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<java.io.InputStream> payloadCaptor = ArgumentCaptor.forClass(java.io.InputStream.class);

        verify(s3Dao, times(1)).storeTextStreamInS3(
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

        streamPayloadStore.storeOriginalPayloadStream(payloadStream, s3Key);

        verify(s3Dao, times(1)).storeTextStreamInS3(
                eq(S3_BUCKET_NAME),
                eq(s3Key),
                any(java.io.InputStream.class)
        );
    }

    @Test
    public void testStoreOriginalPayloadStreamOnS3Failure() {
        doThrow(SdkException.create("S3 Exception", new Throwable()))
                .when(s3Dao)
                .storeTextStreamInS3(
                        any(String.class),
                        any(String.class),
                        any(java.io.InputStream.class)
                );

        assertThrows(SdkException.class, () -> {
            java.io.InputStream payloadStream = new java.io.ByteArrayInputStream(ANY_PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            streamPayloadStore.storeOriginalPayloadStream(payloadStream, ANY_S3_KEY);
        }, "S3 Exception");
    }

    private String generateString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append('a');
        }
        return sb.toString();
    }
}
