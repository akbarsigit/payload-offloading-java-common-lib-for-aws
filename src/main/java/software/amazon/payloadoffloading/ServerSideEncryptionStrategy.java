package software.amazon.payloadoffloading;

import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;

public interface ServerSideEncryptionStrategy {
    void decorate(PutObjectRequest.Builder putObjectRequestBuilder);
    void decorate(CreateMultipartUploadRequest.Builder createMultipartUploadRequestBuilder);
}
