package software.amazon.payloadoffloading;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

/**
 * Optional extension interface for {@link PayloadStoreAsync} implementations that can perform stream
 * upload and streaming retrieval for very large payloads to reduce memory pressure.
 */
public interface StreamPayloadStoreAsync extends PayloadStoreAsync {

    /**
     * Store payload content from an InputStream using stream semantics to avoid loading large payloads into memory.
     * @param payloadStream InputStream containing UTF-8 text payload
     * @param s3Key object key to use
     * @return future pointer string (JSON) referencing stored payload
     * @throws UnsupportedOperationException if streaming upload from InputStream is not implemented
     */
    default CompletableFuture<String> storeOriginalPayloadStream(InputStream payloadStream, String s3Key) {
        throw new UnsupportedOperationException("Streaming upload from InputStream not implemented");
    }

    /**
     * Retrieve payload as a stream to avoid loading large payloads into memory.
     * @param payloadPointer pointer JSON string
     * @return future stream containing the original payload content
     * @throws UnsupportedOperationException if streaming retrieval is not implemented
     */
    default CompletableFuture<ResponseInputStream<GetObjectResponse>> getOriginalPayloadStreamStream(String payloadPointer) {
        throw new UnsupportedOperationException("Streaming retrieval not implemented");
    }
}
