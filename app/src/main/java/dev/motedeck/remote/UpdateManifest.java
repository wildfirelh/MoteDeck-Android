package dev.motedeck.remote;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.Arrays;

final class UpdateManifest {
    final int code;
    final long size;
    final String notes,sha256,manifest,via;
    final ReleaseVersion version;
    final boolean newer;
    private final byte[] signer;

    @SuppressWarnings("deprecation")
    private static int flags() {
        return Build.VERSION.SDK_INT>=28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private static byte[] signer(PackageInfo info) {
        Signature[] signatures=Build.VERSION.SDK_INT>=28 ? info.signingInfo.getApkContentsSigners() : info.signatures;
        if (signatures==null || signatures.length!=1) throw new SecurityException();
        return signatures[0].toByteArray();
    }
    @SuppressWarnings("deprecation")
    private static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT>=28 ? info.getLongVersionCode() : info.versionCode;
    }

    static boolean verify(byte[] data,byte[] signature,PublicKey key) throws Exception {
        java.security.Signature verifier=java.security.Signature.getInstance("SHA256withRSA");
        verifier.initVerify(key);
        verifier.update(data);
        return verifier.verify(signature);
    }

    UpdateManifest(Context c,String raw,String source) throws Exception {
        PackageInfo installed=c.getPackageManager().getPackageInfo(c.getPackageName(),flags());
        signer=signer(installed);
        PublicKey publicKey=CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(signer)).getPublicKey();
        JSONObject envelope=new JSONObject(raw);
        byte[] data=Base64.getDecoder().decode(envelope.getString("payload"));
        byte[] signature=Base64.getDecoder().decode(envelope.getString("signature"));
        if (!verify(data,signature,publicKey)) throw new SecurityException();
        JSONObject payload=new JSONObject(new String(data,StandardCharsets.UTF_8));
        manifest=raw;
        via=source;
        version=ReleaseVersion.parse(payload.getString("version"));
        code=payload.getInt("code");
        size=payload.getLong("size");
        sha256=payload.getString("sha256");
        notes=payload.getString("notes");
        if (!installed.packageName.equals(payload.getString("package")) || !sha256.matches("[0-9a-f]{64}")
                || size<=0 || size>128*1024*1024 || code<=0) throw new SecurityException();
        int compare=version.compareTo(ReleaseVersion.parse(installed.versionName));
        if (Integer.signum(compare)!=Long.compare(code,code(installed))) throw new SecurityException();
        newer=compare>0;
        if (compare<0) throw new IOException("旧版清单");
    }

    void checkApk(Context context,File file) throws Exception {
        if (file.length()!=size) throw new SecurityException();
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try (InputStream in=new FileInputStream(file)) {
            byte[] buffer=new byte[16384];
            for (int read;(read=in.read(buffer))!=-1;) digest.update(buffer,0,read);
        }
        String hex=String.format(java.util.Locale.ROOT,"%064x",new java.math.BigInteger(1,digest.digest()));
        if (!sha256.equals(hex)) throw new SecurityException();
        PackageInfo downloaded=context.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),flags());
        if (downloaded==null || !context.getPackageName().equals(downloaded.packageName)
                || code(downloaded)!=code || !version.toString().equals(downloaded.versionName)
                || !Arrays.equals(signer,signer(downloaded))) throw new SecurityException();
    }
}
