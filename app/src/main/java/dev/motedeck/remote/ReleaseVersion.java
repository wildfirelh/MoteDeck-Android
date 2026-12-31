package dev.motedeck.remote;

import java.net.URL;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReleaseVersion implements Comparable<ReleaseVersion> {
    private static final String NUMBER = "(0|[1-9][0-9]{0,9})";
    private static final Pattern TAG = Pattern.compile("v?" + NUMBER + "\\." + NUMBER + "\\." + NUMBER);
    private final int major, minor, patch;

    private ReleaseVersion(int major, int minor, int patch) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
    }

    static ReleaseVersion parse(String tag) {
        if (tag == null) throw new IllegalArgumentException("Missing release tag");
        Matcher match = TAG.matcher(tag);
        if (!match.matches()) throw new IllegalArgumentException("Invalid release tag");
        return new ReleaseVersion(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                Integer.parseInt(match.group(3)));
    }

    @Override public int compareTo(ReleaseVersion other) {
        int order = Integer.compare(major, other.major);
        if (order == 0) order = Integer.compare(minor, other.minor);
        if (order == 0) order = Integer.compare(patch, other.patch);
        return order;
    }

    @Override public boolean equals(Object other) {
        return other instanceof ReleaseVersion && compareTo((ReleaseVersion) other) == 0;
    }

    @Override public int hashCode() { return Objects.hash(major, minor, patch); }

    @Override public String toString() { return major + "." + minor + "." + patch; }

    String fileName() { return "MoteDeck-Android-" + this + ".apk"; }

    String assetUrl(String repo) {
        if (repo == null || !repo.matches("[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+")
                || repo.endsWith("/.") || repo.endsWith("/..")) {
            throw new IllegalArgumentException("Expected owner/repository");
        }
        return "https://github.com/" + repo + "/releases/download/v" + this + "/" + fileName();
    }

    static boolean trusted(URL url) {
        if (url == null || !"https".equals(url.getProtocol()) || url.getRef() != null) return false;
        String host = url.getHost();
        // A bare authority excludes credentials and explicit ports, including an empty ":".
        if (host == null || !host.equals(url.getAuthority())) return false;
        return switch (host.toLowerCase(Locale.ROOT)) {
            case "github.com", "api.github.com", "objects.githubusercontent.com",
                    "release-assets.githubusercontent.com", "github-releases.githubusercontent.com" -> true;
            default -> false;
        };
    }
}
