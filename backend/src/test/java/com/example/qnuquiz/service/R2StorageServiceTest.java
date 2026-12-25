package com.example.qnuquiz.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class R2StorageServiceTest {
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+fE2sAAAAASUVORK5CYII=");
    private R2StorageService unconfigured() { return new R2StorageService("","","","","auto"); }
    @Test void namespaceAndTypes() {
        String ref="r2://qnuquiz/media/1/"+UUID.randomUUID()+".png";
        assertTrue(R2StorageService.key(ref).startsWith("qnuquiz/media/1/"));
        assertThrows(IllegalArgumentException.class,()->R2StorageService.key("r2://qlcv/private.png"));
        assertThrows(IllegalArgumentException.class,()->R2StorageService.key("r2://qnuquiz/../qlcv/private.png"));
        assertThrows(IllegalArgumentException.class,()->R2StorageService.key("https://example.com/x"));
        assertTrue(R2StorageService.matchesSignature("png", PNG));
        assertFalse(R2StorageService.matchesSignature("jpg", PNG));
        assertThrows(IllegalArgumentException.class,()->unconfigured().upload(new MockMultipartFile("file","x.svg","image/svg+xml",new byte[]{1}),"media/1",false));
        assertThrows(IllegalArgumentException.class,()->unconfigured().upload(new MockMultipartFile("file","x.png","image/png",new byte[]{1}),"media/1",false));
    }

    @Test @EnabledIfEnvironmentVariable(named="QNUQUIZ_R2_LIVE_TEST", matches="true")
    void livePutSignedGetDelete() throws Exception {
        var env=System.getenv();
        var storage=new R2StorageService(env.get("S3_ENDPOINT"),env.get("S3_ACCESS_KEY_ID"),env.get("S3_SECRET_ACCESS_KEY"),env.get("S3_BUCKET"),env.getOrDefault("S3_REGION","auto"));
        var client=HttpClient.newHttpClient();
        String ref=null;
        TransactionSynchronizationManager.initSynchronization();
        try {
            var uploaded=storage.upload(new MockMultipartFile("file","qa.png","image/png",PNG),"media/999999999",false);
            ref=uploaded.ref();
            var signed=URI.create(storage.signedReadUrl(ref));
            var response=client.send(HttpRequest.newBuilder(signed).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200,response.statusCode());
            assertArrayEquals(PNG,response.body());
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("image/png"));
            // Exercise cleanup only for the unique object generated in this test.
            storage.deleteAfterCommit(ref);
            for(var callback:TransactionSynchronizationManager.getSynchronizations()) callback.afterCommit();
            response=client.send(HttpRequest.newBuilder(signed).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(404,response.statusCode());
            ref=null;
        } finally {
            if(ref!=null) {
                for(var callback:TransactionSynchronizationManager.getSynchronizations())
                    callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
