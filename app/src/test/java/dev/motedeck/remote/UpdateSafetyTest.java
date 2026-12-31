package dev.motedeck.remote;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateSafetyTest {
    @Test public void automaticModeUsesMirrorsForBothFiles() throws Exception {
        for (ReleaseVersion version:new ReleaseVersion[]{null,ReleaseVersion.parse("2.3.1")}) {
            List<String> urls=ReleaseSources.urls(0,version);
            assertTrue(urls.size()>=2);
            for (String address:urls) {
                URL url=new URL(address);
                assertTrue(ReleaseSources.accepts(url,url));
                assertFalse(url.getHost().endsWith("github.com"));
                assertFalse(url.getHost().endsWith("githubusercontent.com"));
                assertFalse(ReleaseSources.accepts(url,new URL("https://github.com/asset")));
                assertFalse(ReleaseSources.accepts(url,new URL("https://"+url.getHost()+".other.test")));
                assertFalse(ReleaseSources.accepts(url,new URL("http://"+url.getHost())));
                assertTrue(address.endsWith(version==null?"/update.json":"/MoteDeck-Android-2.3.1.apk"));
            }
        }
    }

    @Test public void explicitModeUsesOnlySelectedHost() throws Exception {
        for (int i=1;i<=ReleaseSources.PROXIES.length;i++) {
            List<String> mirrors=ReleaseSources.urls(i,null);
            assertEquals(1,mirrors.size());
            assertEquals(ReleaseSources.LABELS[i],new URL(mirrors.get(0)).getHost());
        }
        int direct=ReleaseSources.LABELS.length-1;
        assertEquals(ReleaseSources.RAW,ReleaseSources.urls(direct,null).get(0));
        assertEquals("github.com",new URL(ReleaseSources.urls(direct,ReleaseVersion.parse("2.0.0")).get(0)).getHost());
    }

    @Test public void signedContentIsBoundToTheTrustedKeyAndExactBytes() throws Exception {
        var generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var key=generator.generateKeyPair();
        byte[] data="signed manifest".getBytes(StandardCharsets.UTF_8);
        Signature s=Signature.getInstance("SHA256withRSA");
        s.initSign(key.getPrivate());
        s.update(data);
        byte[] signature=s.sign();
        assertTrue(UpdateManifest.verify(data,signature,key.getPublic()));
        assertFalse(UpdateManifest.verify(data,signature,generator.generateKeyPair().getPublic()));
        data[0]='X';
        assertFalse(UpdateManifest.verify(data,signature,key.getPublic()));
    }

    @Test public void onlySupportedActionParametersSurviveRoundTrip() {
        for (String good:List.of("NEXT","PASS","POINT:1,99","LAUNCH:dev.example.test_app","WEB:https://example.com/path?a=b")) {
            assertEquals(good,Binding.parse(good).encode());
        }
        for (String bad:List.of("NEXT:abc","POINT:0,60","POINT:1,100","LAUNCH:app/Component","WEB:file:///x","WEB:https://x@y.com","WEB:javascript:test")) {
            assertThrows(IllegalArgumentException.class,()->Binding.parse(bad));
        }
    }
}
