package software.amazon.payloadoffloading;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import java.io.InputStream;

/**
 * Optional extension interface for {@link PayloadStore} implementations that can perform stream
 * upload and streaming retrieval for very large payloads to reduce memory pressure.
 */
public interface StreamPayloadStore extends PayloadStore {

    /**
     * Store a payload from an InputStream using streaming-aware logic to avoid loading large payloads into memory.
     * @param payloadStream InputStream containing UTF-8 text payload
     * @param s3Key pre-generated S3 key (or equivalent object key) to use
     * @return pointer string (JSON) referencing stored payload
     * @throws UnsupportedOperationException if streaming upload from InputStream is not implemented
     */
    default String storeOriginalPayloadStream(InputStream payloadStream, String s3Key) {
        throw new UnsupportedOperationException("Streaming upload from InputStream not implemented");
    }

    /**
     * Retrieve a payload as a stream to avoid loading large payloads into memory.
     * @param payloadPointer pointer JSON string
     * @return stream containing the original payload content
     * @throws UnsupportedOperationException if streaming retrieval is not implemented
     */
    default ResponseInputStream<GetObjectResponse> getOriginalPayloadStreamStream(String payloadPointer) {
        throw new UnsupportedOperationException("Streaming retrieval not implemented");
    }
}
