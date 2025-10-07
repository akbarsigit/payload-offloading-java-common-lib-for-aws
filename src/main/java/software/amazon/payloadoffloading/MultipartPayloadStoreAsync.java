package software.amazon.payloadoffloading;

import java.util.concurrent.CompletableFuture;

/**
 * Optional extension interface for {@link PayloadStoreAsync} implementations that can perform multipart
 * upload and streaming retrieval for very large payloads to reduce memory pressure.
 */
public interface MultipartPayloadStoreAsync extends PayloadStoreAsync {

    /**
     * Store payload content using multipart semantics when possible.
     * @param payload UTF-8 text payload
     * @param s3Key object key to use
     * @return future pointer string (JSON) referencing stored payload
     */
    default CompletableFuture<String> storeOriginalPayloadMultipart(String payload, String s3Key) {
        return storeOriginalPayload(payload, s3Key);
    }

    /**
     * Retrieve payload using streaming/multipart logic when available. Default delegates to normal method.
     * @param payloadPointer pointer JSON string
     * @return future original payload content
     */
    default CompletableFuture<String> getOriginalPayloadMultipart(String payloadPointer) {
        return getOriginalPayload(payloadPointer);
    }
}
