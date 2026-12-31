package dev.motedeck.remote;

import java.net.URL;
import java.util.*;

final class ReleaseSources {
    static final String REPO="wildfirelh/MoteDeck-Android";
    static final String LATEST="https://github.com/"+REPO+"/releases/latest/download/update.json";
    static final String RAW="https://raw.githubusercontent.com/"+REPO+"/main/update.json";
    static final String CDN="https://cdn.jsdelivr.net/gh/"+REPO+"@main/update.json";
    static final String[] PROXIES={"gh-proxy.com","ghproxy.net","gh-proxy.org"};
    static final String[] LABELS={"自动选择镜像", PROXIES[0], PROXIES[1], PROXIES[2], "GitHub 直连"};
    static int valid(int i) { return i>=0 && i<LABELS.length ? i : 0; }

    static List<String> urls(int mode,ReleaseVersion apk) {
        String target=apk==null ? LATEST : apk.assetUrl(REPO);
        if (mode==LABELS.length-1)
            return apk==null ? Arrays.asList(LATEST,RAW) : Collections.singletonList(target);
        List<String> urls=new ArrayList<>();
        for (int i=0;i<PROXIES.length;i++) {
            if (mode==0 || mode==i+1) urls.add("https://"+PROXIES[i]+"/"+target);
        }
        if (apk==null) {
            // Release assets and branch files use independent caches. Try all hosts
            // before queuing the second path on any one host.
            if (mode==0) urls.add(CDN);
            for (int i=0;i<PROXIES.length;i++) {
                if (mode==0 || mode==i+1) urls.add("https://"+PROXIES[i]+"/"+RAW);
            }
        }
        return urls;
    }

    static List<String> downloads(int mode,ReleaseVersion version,String preferredHost) {
        List<String> candidates=urls(mode,version);
        if (mode==0) {
            int index=Arrays.asList(PROXIES).indexOf(preferredHost);
            if (index>0) candidates.add(0,candidates.remove(index));
        }
        return candidates;
    }

    // Redirects must stay on the requested mirror. Direct mode may follow GitHub's signed CDN links.
    static boolean accepts(URL from,URL next) {
        if (!"https".equals(next.getProtocol()) || !next.getHost().equals(next.getAuthority())
                || next.getRef()!=null) return false;
        String host=from.getHost();
        if (host.equals("raw.githubusercontent.com") || host.equals("github.com"))
            return next.getHost().equals(host) || ReleaseVersion.trusted(next);
        return (Arrays.asList(PROXIES).contains(host) || host.equals("cdn.jsdelivr.net"))
                && host.equals(next.getHost());
    }
}
