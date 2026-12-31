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
            String prefix="https://"+ReleaseSources.LABELS[i]+"/";
            assertEquals(List.of(prefix+ReleaseSources.LATEST,prefix+ReleaseSources.RAW),mirrors);
            assertEquals(1,ReleaseSources.urls(i,ReleaseVersion.parse("2.0.1")).size());
        }
        int direct=ReleaseSources.LABELS.length-1;
        assertEquals(List.of(ReleaseSources.LATEST,ReleaseSources.RAW),ReleaseSources.urls(direct,null));
        assertEquals("github.com",new URL(ReleaseSources.urls(direct,ReleaseVersion.parse("2.0.0")).get(0)).getHost());
    }

    @Test public void releaseAndBranchCanPropagateIndependently() {
        List<String> urls=ReleaseSources.urls(0,null);
        assertEquals(2*ReleaseSources.PROXIES.length+1,urls.size());
        for (String host:ReleaseSources.PROXIES) {
            String prefix="https://"+host+"/https://";
            assertTrue(urls.contains(prefix+"github.com/wildfirelh/MoteDeck-Android/releases/latest/download/update.json"));
            assertTrue(urls.contains(prefix+"raw.githubusercontent.com/wildfirelh/MoteDeck-Android/main/update.json"));
        }
        assertTrue(urls.contains(ReleaseSources.CDN));
    }

    @Test public void downloadPreferenceNeverAddsAHostOrOverridesManualChoice() throws Exception {
        ReleaseVersion version=ReleaseVersion.parse("2.0.1");
        List<String> fixed=ReleaseSources.urls(1,version);
        List<String> normal=ReleaseSources.urls(0,version);
        assertEquals(normal,ReleaseSources.downloads(0,version,"untrusted.test"));
        assertEquals(normal,ReleaseSources.downloads(0,version,"cdn.jsdelivr.net"));
        for (String host:ReleaseSources.PROXIES) {
            List<String> ordered=ReleaseSources.downloads(0,version,host);
            assertEquals(host,new URL(ordered.get(0)).getHost());
            assertEquals(normal.size(),ordered.size());
            assertTrue(ordered.containsAll(normal));
            assertEquals(fixed,ReleaseSources.downloads(1,version,host));
        }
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
