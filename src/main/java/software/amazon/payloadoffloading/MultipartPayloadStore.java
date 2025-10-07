package software.amazon.payloadoffloading;

/**
 * Optional extension interface for {@link PayloadStore} implementations that can perform multipart
 * upload and streaming retrieval for very large payloads to reduce memory pressure.
 */
public interface MultipartPayloadStore extends PayloadStore {

    /**
     * Store a payload using streaming/multipart-aware logic. Default falls back to normal storage.
     * @param payload UTF-8 text payload
     * @param s3Key pre-generated S3 key (or equivalent object key) to use
     * @return pointer string (JSON) referencing stored payload
     */
    default String storeOriginalPayloadMultipart(String payload, String s3Key) {
        return storeOriginalPayload(payload, s3Key);
    }

    /**
     * Retrieve a payload potentially using streaming/multipart-aware logic. Default falls back to normal retrieval.
     * @param payloadPointer pointer JSON string
     * @return original payload content
     */
    default String getOriginalPayloadMultipart(String payloadPointer) {
        return getOriginalPayload(payloadPointer);
    }
}
