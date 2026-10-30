package com.example.core.buildchain;

import com.android.apksig.ApkSigner;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Collections;

/**
 * Isolated Cryptographic Debug APK Signer Module using Google's official apksig library.
 * Responsibility: Sign an APK archive with APK Signature Scheme v1 (JAR) and v2 using the
 * Android Debug Keystore credentials (CN=Android Debug,O=Android,C=US).
 */
public final class DebugApkSignerModule {

    public static final String DEBUG_CERT_ASSET_PATH = "gradle_runtime/debug_cert.der";
    public static final String DEBUG_KEY_ASSET_PATH = "gradle_runtime/debug_key.pk8";

    public String signApkWithOfficialApkSig(
            File unsignedApk,
            File signedApkOut,
            byte[] certDerBytes,
            byte[] keyPk8Bytes
    ) throws Exception {
        byte[] certBytes = (certDerBytes != null && certDerBytes.length > 0)
                ? certDerBytes
                : loadHostFileBytes(DEBUG_CERT_ASSET_PATH);
        byte[] keyBytes = (keyPk8Bytes != null && keyPk8Bytes.length > 0)
                ? keyPk8Bytes
                : loadHostFileBytes(DEBUG_KEY_ASSET_PATH);

        CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
        X509Certificate debugCert = (X509Certificate) certFactory.generateCertificate(
                new ByteArrayInputStream(certBytes)
        );

        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(keyBytes);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        PrivateKey debugPrivateKey = keyFactory.generatePrivate(keySpec);

        File parent = signedApkOut.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        if (signedApkOut.exists()) {
            signedApkOut.delete();
        }

        ApkSigner.SignerConfig signerConfig = new ApkSigner.SignerConfig.Builder(
                "ANDROID",
                debugPrivateKey,
                Collections.singletonList(debugCert)
        ).build();

        ApkSigner apkSigner = new ApkSigner.Builder(Collections.singletonList(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApkOut)
                .setMinSdkVersion(21)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build();

        apkSigner.sign();

        MessageDigest fpMd = MessageDigest.getInstance("SHA-256");
        byte[] fp = fpMd.digest(debugCert.getEncoded());
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < Math.min(8, fp.length); i++) {
            if (i > 0) hex.append(':');
            hex.append(String.format("%02X", fp[i]));
        }
        return hex.toString();
    }

    private static byte[] loadHostFileBytes(String assetRelativePath) {
        File f = new File("src/main/assets/" + assetRelativePath);
        if (!f.exists()) {
            f = new File("app/src/main/assets/" + assetRelativePath);
        }
        if (!f.exists()) {
            return new byte[0];
        }
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) != -1) {
                bos.write(buf, 0, len);
            }
            return bos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }
}
