package software.amazon.payloadoffloading;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.annotations.NotThreadSafe;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;

/**
 * <p>Base class for Amazon payload storage configuration options such as Amazon S3 client,
 * bucket name, and payload size threshold for payloads.</p>
 *
 * @see PayloadStorageConfiguration
 * @see PayloadStorageAsyncConfiguration
 */
@NotThreadSafe
public abstract class PayloadStorageConfigurationBase {
    private static final Logger LOG = LoggerFactory.getLogger(PayloadStorageConfigurationBase.class);

    private String s3BucketName;
    private String s3Region = "ap-southeast-1";
    private int payloadSizeThreshold = 0;
    private boolean alwaysThroughS3 = false;
    private boolean payloadSupport = false;
    // Enable stream upload support (opt-in, default false)
    private boolean streamUploadEnabled = false;
    // Threshold (bytes) above which stream should be attempted when enabled (default 5MB)
    private long streamUploadThreshold = 5 * 1024 * 1024L;
    // Stream part size (bytes). Each part (except last) must be >=5MB. Default 5MB.
    private long streamUploadPartSize = 5 * 1024 * 1024L;
    /**
     * This field is optional, it is set only when we want to configure S3 Server Side Encryption with KMS.
     */
    private ServerSideEncryptionStrategy serverSideEncryptionStrategy;
    /**
     * This field is optional, it is set only when we want to add access control list to Amazon S3 buckets and objects
     */
    private ObjectCannedACL objectCannedACL;

    public PayloadStorageConfigurationBase() {
        s3BucketName = null;
        serverSideEncryptionStrategy = null;
        objectCannedACL = null;
    }

    public PayloadStorageConfigurationBase(PayloadStorageConfigurationBase other) {
        this.s3BucketName = other.getS3BucketName();
        this.payloadSupport = other.isPayloadSupportEnabled();
        this.alwaysThroughS3 = other.isAlwaysThroughS3();
        this.payloadSizeThreshold = other.getPayloadSizeThreshold();
        this.serverSideEncryptionStrategy = other.getServerSideEncryptionStrategy();
        this.objectCannedACL = other.getObjectCannedACL();
        this.streamUploadEnabled = other.isStreamUploadEnabled();
        this.streamUploadThreshold = other.getStreamUploadThreshold();
        this.streamUploadPartSize = other.getStreamUploadPartSize();
        this.s3Region = other.getS3Region();
    }

    /**
     * Enables support for payloads .
     *
     * @param s3BucketName Name of the bucket which is going to be used for storing payload.
     *                     The bucket must be already created and configured in s3.
     */
    protected void setPayloadSupportEnabled(String s3BucketName) {
        if (s3BucketName == null) {
            String errorMessage = "S3 bucket name cannot be null.";
            LOG.error(errorMessage);
            throw SdkClientException.create(errorMessage);
        }
        if (isPayloadSupportEnabled()) {
            LOG.warn("Payload support is already enabled. Overwriting AmazonS3Client and S3BucketName.");
        }
        this.s3BucketName = s3BucketName;
        this.payloadSupport = true;
        LOG.info("Payload support enabled.");
    }

    /**
     * Disables support for payloads.
     */
    public void setPayloadSupportDisabled() {
        s3BucketName = null;
        payloadSupport = false;
        LOG.info("Payload support disabled.");
    }

    /**
     * Check if the support for payloads if enabled.
     *
     * @return true if support for payloads is enabled.
     */
    public boolean isPayloadSupportEnabled() {
        return payloadSupport;
    }

    /**
     * Gets the name of the S3 bucket which is being used for storing payload.
     *
     * @return The name of the bucket which is being used.
     */
    public String getS3BucketName() {
        return s3BucketName;
    }

    /**
     * Gets the payload size threshold for storing payloads in Amazon S3.
     *
     * @return payload size threshold which is being used for storing in Amazon S3. Default: 256KB.
     */
    public int getPayloadSizeThreshold() {
        return payloadSizeThreshold;
    }

    /**
     * Sets the payload size threshold for storing payloads in Amazon S3.
     *
     * @param payloadSizeThreshold Payload size threshold to be used for storing in Amazon S3.
     *                             Default: 256KB.
     */
    public void setPayloadSizeThreshold(int payloadSizeThreshold) {
        this.payloadSizeThreshold = payloadSizeThreshold;
    }

    /**
     * Checks whether or not all payloads regardless of their size are being stored in Amazon S3.
     *
     * @return True if all payloads regardless of their size are being stored in Amazon S3. Default: false
     */
    public boolean isAlwaysThroughS3() {
        return alwaysThroughS3;
    }

    /**
     * Sets whether or not all payloads regardless of their size should be stored in Amazon S3.
     *
     * @param alwaysThroughS3 Whether or not all payloads regardless of their size
     *                        should be stored in Amazon S3. Default: false
     */
    public void setAlwaysThroughS3(boolean alwaysThroughS3) {
        this.alwaysThroughS3 = alwaysThroughS3;
    }

    /**
     * Sets which method of server side encryption should be use, if required.
     *
     * This is optional, it is set only when you want to configure S3 Server Side Encryption with KMS.
     *
     * @param serverSideEncryptionStrategy The method of encryption required for S3 server side encryption with KMS.
     */
    public void setServerSideEncryptionStrategy(ServerSideEncryptionStrategy serverSideEncryptionStrategy) {
        this.serverSideEncryptionStrategy = serverSideEncryptionStrategy;
    }

    /**
     * The method of service side encryption which should be used, if required.
     *
     * @return The server side encryption method required. Default null.
     */
    public ServerSideEncryptionStrategy getServerSideEncryptionStrategy() {
        return this.serverSideEncryptionStrategy;
    }

    /**
     * Configures the ACL to apply to the Amazon S3 putObject request.
     * @param objectCannedACL
     *            The ACL to be used when storing objects in Amazon S3
     */
    public void setObjectCannedACL(ObjectCannedACL objectCannedACL) {
        this.objectCannedACL = objectCannedACL;
    }

    /**
     * Checks whether an ACL have been configured for storing objects in Amazon S3.
     * @return True if ACL is defined
     */
    public boolean isObjectCannedACLDefined() {
        return null != objectCannedACL;
    }

    /**
     * Gets the AWS ACL to apply to the Amazon S3 putObject request.
     * @return Amazon S3 object ACL
     */
    public ObjectCannedACL getObjectCannedACL() {
        return objectCannedACL;
    }

    /**
     * Checks whether stream upload support is enabled. Default: false.
     *
     * @return true if stream upload support is enabled.
     */
    public boolean isStreamUploadEnabled() { return streamUploadEnabled; }

    /**
     * Enable or disable stream upload support. When enabling, callers should ensure they provide a PayloadStore
     * implementation capable of stream operations; otherwise normal single PUT behavior will be used.
     *
     * @param streamUploadEnabled flag to enable/disable stream support.
     */
    public void setStreamUploadEnabled(boolean streamUploadEnabled) { this.streamUploadEnabled = streamUploadEnabled; }

    /**
     * Gets the stream upload threshold in bytes. Default 5MB.
     *
     * @return threshold in bytes.
     */
    public long getStreamUploadThreshold() { return streamUploadThreshold; }

    /**
     * Sets the stream upload threshold in bytes. Values less than or equal to zero will reset to default (5MB).
     *
     * @param streamUploadThreshold threshold in bytes
     */
    public void setStreamUploadThreshold(long streamUploadThreshold) {
        long min = 5 * 1024 * 1024L;
        if (streamUploadThreshold <= min) {
            this.streamUploadThreshold = min;
        } else {
            this.streamUploadThreshold = streamUploadThreshold;
        }
    }

    /**
     * Gets the configured stream upload part size (bytes). Default 5MB.
     */
    public long getStreamUploadPartSize() { return streamUploadPartSize; }

    /**
     * Sets the stream upload part size (bytes). Values < 5MB are rounded up to 5MB.
     */
    public void setStreamUploadPartSize(long partSize) {
        long min = 5 * 1024 * 1024L;
        if (partSize < min) {
            this.streamUploadPartSize = min;
        } else {
            this.streamUploadPartSize = partSize;
        }
    }

    public void setS3Region(String s3Region) {
        this.s3Region = s3Region;
    }

    public String getS3Region() {
        return this.s3Region;
    }
}