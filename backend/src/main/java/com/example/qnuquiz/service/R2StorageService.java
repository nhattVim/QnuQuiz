package com.example.qnuquiz.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.model.*;

@Service
@Slf4j
public class R2StorageService {
    public static final String PREFIX = "r2://";
    private static final Pattern KEY = Pattern.compile("qnuquiz/(?:media/[1-9][0-9]*|avatars/[0-9a-f-]{36})/[0-9a-f-]{36}\\.(?:jpg|jpeg|png|gif|webp|mp4|webm|mp3|wav)");
    private static final Map<String, String> TYPES = Map.of("jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "gif", "image/gif", "webp", "image/webp", "mp4", "video/mp4", "webm", "video/webm", "mp3", "audio/mpeg", "wav", "audio/wav");
    private final String endpoint, access, secret, bucket, region;

    public R2StorageService(@Value("${S3_ENDPOINT:}") String endpoint,
            @Value("${S3_ACCESS_KEY_ID:}") String access,
            @Value("${S3_SECRET_ACCESS_KEY:}") String secret,
            @Value("${S3_BUCKET:}") String bucket,
            @Value("${S3_REGION:auto}") String region) {
        this.endpoint = endpoint; this.access = access; this.secret = secret; this.bucket = bucket; this.region = region;
    }

    public static boolean isReference(String ref) { return ref != null && ref.startsWith(PREFIX); }
    public static String key(String ref) {
        if (!isReference(ref) || !KEY.matcher(ref.substring(PREFIX.length())).matches())
            throw new IllegalArgumentException("Invalid QNUQuiz media reference");
        return ref.substring(PREFIX.length());
    }
    private URI endpointUri() {
        if (endpoint.isBlank() || access.isBlank() || secret.isBlank() || bucket.isBlank())
            throw new IllegalStateException("R2 storage is not configured");
        URI uri = URI.create(endpoint);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null ||
                !uri.getHost().endsWith(".r2.cloudflarestorage.com") ||
                uri.getUserInfo() != null || uri.getQuery() != null ||
                !(uri.getPath().isEmpty() || uri.getPath().equals("/")))
            throw new IllegalStateException("Invalid R2 endpoint");
        return uri;
    }
    private StaticCredentialsProvider credentials() {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(access, secret));
    }
    private S3Configuration configuration() {
        return S3Configuration.builder().pathStyleAccessEnabled(true).chunkedEncodingEnabled(false).build();
    }
    private S3Client client() {
        return S3Client.builder().endpointOverride(endpointUri()).region(Region.of(region))
            .credentialsProvider(credentials()).serviceConfiguration(configuration())
            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED).build();
    }
    private S3Presigner presigner() {
        return S3Presigner.builder().endpointOverride(endpointUri()).region(Region.of(region))
            .credentialsProvider(credentials()).serviceConfiguration(configuration()).build();
    }
    public record Uploaded(String ref, String name, String mime, long size) {}

    public Uploaded upload(MultipartFile file, String folder, boolean avatar) {
        if (file == null || file.isEmpty() || file.getSize() > (avatar ? 5L : 50L) * 1024 * 1024)
            throw new IllegalArgumentException("Invalid file size");
        String name = file.getOriginalFilename();
        if (name == null) throw new IllegalArgumentException("Missing filename");
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.isBlank() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid filename");
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot+1).toLowerCase(Locale.ROOT);
        String mime = TYPES.get(ext);
        if (mime == null || (avatar && !mime.startsWith("image/")))
            throw new IllegalArgumentException("Unsupported file type");
        try (InputStream in = file.getInputStream()) {
            if (!matchesSignature(ext, in.readNBytes(16))) throw new IllegalArgumentException("File content does not match file type");
        } catch (IOException e) { throw new IllegalArgumentException("Cannot read upload"); }
        String ref = PREFIX + "qnuquiz/" + folder + "/" + UUID.randomUUID() + "." + ext;
        String objectKey = key(ref);
        try (S3Client s3 = client(); InputStream in = file.getInputStream()) {
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(objectKey).contentType(mime).build(),
                         RequestBody.fromInputStream(in, file.getSize()));
        } catch (Exception e) {
            log.warn("R2 upload failed ({})", e.getClass().getSimpleName());
            // A timed-out PUT may have succeeded. Only clean this generated key.
            deleteQuietly(ref);
            throw new IllegalStateException("R2 upload failed; please try again");
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) deleteQuietly(ref);
                }
            });
        }
        return new Uploaded(ref,name,mime,file.getSize());
    }
    static boolean matchesSignature(String ext, byte[] b) {
        return switch(ext) {
            case "jpg", "jpeg" -> starts(b,0,255,216,255);
            case "png" -> starts(b,0,137,80,78,71,13,10,26,10);
            case "gif" -> starts(b,0,71,73,70,56) && b.length >= 6 && (b[4]=='7'||b[4]=='9') && b[5]=='a';
            case "webp" -> starts(b,0,82,73,70,70) && starts(b,8,87,69,66,80);
            case "mp4" -> starts(b,4,102,116,121,112);
            case "webm" -> starts(b,0,26,69,223,163);
            case "mp3" -> starts(b,0,73,68,51) || (b.length>1 && (b[0]&255)==255 && (b[1]&224)==224);
            case "wav" -> starts(b,0,82,73,70,70) && starts(b,8,87,65,86,69);
            default -> false;
        };
    }
    private static boolean starts(byte[] b,int offset,int... value) {
        if (b.length < offset+value.length) return false;
        for(int i=0;i<value.length;i++) if((b[offset+i]&255)!=value[i]) return false;
        return true;
    }
    public String signedReadUrl(String ref) {
        String objectKey = key(ref);
        try (S3Presigner p = presigner()) {
            return p.presignGetObject(b -> b.signatureDuration(Duration.ofHours(1))
                .getObjectRequest(r -> r.bucket(bucket).key(objectKey))).url().toString();
        } catch (Exception e) {
            log.warn("R2 presign failed ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("R2 download unavailable");
        }
    }
    public void deleteAfterCommit(String ref) {
        if (!isReference(ref)) return; // Do not delete legacy Appwrite assets.
        key(ref);
        if (!TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("R2 cleanup needs a transaction");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { deleteQuietly(ref); }
        });
    }
    private void deleteQuietly(String ref) {
        if (!isReference(ref)) return;
        try (S3Client s3 = client()) {
            s3.deleteObject(b -> b.bucket(bucket).key(key(ref)));
        } catch (Exception e) {
            // Do not log credentials or signed URLs. An orphan can be swept later.
            log.warn("R2 cleanup failed ({})",e.getClass().getSimpleName());
        }
    }
}
