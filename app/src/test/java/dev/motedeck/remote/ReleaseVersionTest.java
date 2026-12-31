package dev.motedeck.remote;

import java.net.URL;
import org.junit.Test;

import static dev.motedeck.remote.ReleaseVersion.parse;
import static dev.motedeck.remote.ReleaseVersion.trusted;
import static org.junit.Assert.*;

public class ReleaseVersionTest {
    @Test public void tagsAndInstalledVersionsUseTheSameCanonicalForm() {
        assertEquals("0.0.0", parse("0.0.0").toString());
        assertEquals("2.0.0", parse("v2.0.0").toString());
        assertEquals(parse("v2.0.0"), parse("2.0.0"));
        assertEquals(0, parse("2.0.0").compareTo(parse("v2.0.0")));
        assertEquals("2147483647.0.0", parse("v2147483647.0.0").toString());
    }

    @Test public void numericOrderingConsidersMostSignificantComponentFirst() {
        assertTrue(parse("2.0.10").compareTo(parse("v2.0.9")) > 0);
        assertTrue(parse("v2.10.0").compareTo(parse("2.9.99")) > 0);
        assertTrue(parse("v9.99.99").compareTo(parse("10.0.0")) < 0);
    }

    @Test public void rejectsNonCanonicalAndUnstableVersions() {
        for (String tag : new String[]{null, "", "v", "V2.0.0", "vv2.0.0", "2", "2.0", "2.0.0.0",
                "2.0.0-rc1", "v2.0.0+build", " 2.0.0", "2.0.0\n", "1..0", "-1.0.0", "0.-1.0",
                "0.0.+1", "01.0.0", "1.02.3", "0.0.00", "2x0x0", "2.0.０", "2147483648.0.0",
                "0.2147483648.0", "0.0.2147483648", "0.0.1234567890123"}) {
            assertThrows(tag, IllegalArgumentException.class, () -> parse(tag));
        }
    }

    @Test public void buildsExactAssetNameAndUrl() {
        ReleaseVersion version = parse("v2.10.1");
        assertEquals("MoteDeck-Android-2.10.1.apk", version.fileName());
        assertEquals("https://github.com/example-owner/MoteDeck.Android/releases/download/v2.10.1/"
                + "MoteDeck-Android-2.10.1.apk", version.assetUrl("example-owner/MoteDeck.Android"));
        for (String repo : new String[]{null, "", "owner", "owner/..", "owner/.", "owner/repo/file",
                "owner/repo?x", "owner/repo#x", "https://github.com/owner/repo"}) {
            assertThrows(repo, IllegalArgumentException.class, () -> version.assetUrl(repo));
        }
    }

    @Test public void allowsOnlyGitHubAndReleaseHostsWithSignedQueries() throws Exception {
        for (String host : new String[]{"github.com", "api.github.com", "objects.githubusercontent.com",
                "release-assets.githubusercontent.com", "github-releases.githubusercontent.com"}) {
            assertTrue(host, trusted(new URL("https://" + host + "/asset?sig=abc%3D&data=x")));
        }
    }

    @Test public void rejectsLookalikesCredentialsPortsFragmentsAndInsecureSchemes() throws Exception {
        assertFalse(trusted(null));
        for (String url : new String[]{"http://github.com/", "ftp://github.com/", "file:///asset",
                "https://github.com.example.com/", "https://fakegithub.com/", "https://www.github.com/",
                "https://raw.githubusercontent.com/", "https://github.com./", "https://github.com@evil.test/",
                "https://user@github.com/", "https://user:password@api.github.com/", "https://@github.com/",
                "https://github.com:443/", "https://github.com:8443/", "https://github.com:/",
                "https://github.com/#", "https://github.com/asset?x=y#fragment"}) {
            assertFalse(url, trusted(new URL(url)));
        }
    }
}
