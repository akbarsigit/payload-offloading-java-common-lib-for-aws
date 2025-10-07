package software.amazon.payloadoffloading;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class S3BackedMultipartPayloadStoreTest {
    private static final String S3_BUCKET_NAME = "test-bucket-name";
    private static final String ANY_PAYLOAD = "AnyPayload";
    private static final String ANY_S3_KEY = "AnyS3key";
    private static final int PART_SIZE = 5 * 1024 * 1024; // 5MB
    private static final int THRESHOLD = 5 * 1024 * 1024; // 5MB
    
    private S3BackedMultipartPayloadStore multipartPayloadStore;
    private S3Dao s3Dao;

    @BeforeEach
    public void setup() {
        s3Dao = mock(S3Dao.class);
        multipartPayloadStore = new S3BackedMultipartPayloadStore(s3Dao, S3_BUCKET_NAME, PART_SIZE, THRESHOLD);
    }

    @Test
    public void testStoreOriginalPayloadMultipartOnSuccess() {
        String actualPayloadPointer = multipartPayloadStore.storeOriginalPayloadMultipart(ANY_PAYLOAD, ANY_S3_KEY);

        ArgumentCaptor<String> bucketCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Integer> partSizeCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> thresholdCaptor = ArgumentCaptor.forClass(Integer.class);

        verify(s3Dao, times(1)).storeTextMultipartInS3(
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
        
        multipartPayloadStore = new S3BackedMultipartPayloadStore(s3Dao, S3_BUCKET_NAME, customPartSize, customThreshold);
        
        String payload = generateString(12 * 1024 * 1024); // 12MB
        String s3Key = "custom-size-key";

        multipartPayloadStore.storeOriginalPayloadMultipart(payload, s3Key);

        verify(s3Dao, times(1)).storeTextMultipartInS3(
                eq(S3_BUCKET_NAME),
                eq(s3Key),
                eq(payload),
                eq(customPartSize),
                eq(customThreshold)
        );
    }

    @Test
    public void testStoreOriginalPayloadMultipartOnS3Failure() {
        doThrow(SdkException.create("S3 Exception", new Throwable()))
                .when(s3Dao)
                .storeTextMultipartInS3(
                        any(String.class),
                        any(String.class),
                        any(String.class),
                        any(Integer.class),
                        any(Integer.class)
                );

        assertThrows(SdkException.class, () -> {
            multipartPayloadStore.storeOriginalPayloadMultipart(ANY_PAYLOAD, ANY_S3_KEY);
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
