package org.telegram.messenger.fork;

import android.content.Context;
import android.util.Log;

import com.google.android.gms.common.wrappers.Wrappers;
import com.google.firebase.FirebaseApp;

/**
 * Valegram is built from upstream sources but not signed with Telegram's key, so Firebase refuses to
 * register it for push: the installations service answers 403 PERMISSION_DENIED unless the caller's
 * package name and the SHA-1 of its signing certificate match an app entry in upstream's Firebase
 * project. Push has to come from that project either way, because Telegram's servers can only deliver
 * to tokens issued for their sender id.
 *
 * <p>This initializes the default {@link FirebaseApp} with a context that reports the official
 * release certificate of this package for that check, before FirebaseInitProvider claims the default
 * app with the real one. Upstream's google-services values (project, application id, API key, sender
 * id) are used unchanged, straight from the generated resources. Only this package's GET_SIGNATURES
 * results change, and only for readers going through Play services' Wrappers; the token itself is
 * still minted by Play services under the real certificate. See docs/IDENTITY.md.
 *
 * <p>Approach based on Open Grind's FCM service (MIT), which spoofs Grindr's package and certificate
 * for its own add-on: https://git.opengrind.org/open-grind/fcm-service
 */
public final class PushFirebase {

    /**
     * Signing certificate (DER) of the official org.telegram.messenger.web builds from
     * telegram.org/dl/android/apk: CN=Nikolay Kudashov, SHA-1
     * 9723e5838612e9c7c08ca2c6573b6026d7a51f8f, SHA-256
     * 49C1522548EBACD46CE322B6FD47F6092BB745D0F88082145CAF35E14DCC38E1 — the fingerprint
     * telegram.org/.well-known/assetlinks.json publishes for this package.
     */
    private static final String WEB_CERTIFICATE =
            "3082021730820180a0030201020204521f9d49300d06092a864886f70d01010505003050311930170603550407131053" +
            "61696e742d50657465727362757267310b3009060355040a1302564b310b3009060355040b1302564b31193017060355" +
            "040313104e696b6f6c6179204b75646173686f76301e170d3133303832393139313331335a170d333830383233313931" +
            "3331335a305031193017060355040713105361696e742d50657465727362757267310b3009060355040a1302564b310b" +
            "3009060355040b1302564b31193017060355040313104e696b6f6c6179204b75646173686f7630819f300d06092a8648" +
            "86f70d010101050003818d0030818902818100df5e993a0dec0ab5b557dfff77e0b2227186cbf13d1fd1ed8e9deb5650" +
            "c5fd4467bb51bfa585228d084bd27045f7415b7c4e38f08be362639a2eeb9b0c749da460f2705f6a7e14aca76abe3360" +
            "af00b719cc5f3ff4d4da05958327e948b3679e6417ad7baa8779b9d689799ba345839a049fd44362499054a0803a0178" +
            "c773790203010001300d06092a864886f70d010105050003818100dda58cdd90159c431ecc4a15902eafb07a50e01ba9" +
            "d4f8e655ec14b06bd8e8771239710a28991039e02e352762eb524af07602bbdfb479d3718658a534d411dfab30122c8d" +
            "0a5efd165a620669d80a221a04ac7d68b3811150c769cf97d3274be9b9f27c4c5877eabbcf8990409e5943df8deb509f" +
            "a83d68eabc74f7c5976743";

    private PushFirebase() {
    }

    /**
     * Initializes the default FirebaseApp under the official signing identity of this package. Call
     * from {@code attachBaseContext}, before content providers run. Does nothing for builds whose
     * package has no known official certificate, leaving upstream's auto-initialization in place.
     */
    public static void initialize(Context application) {
        final String certificate = certificateFor(application.getPackageName());
        if (certificate == null) {
            return;
        }
        try {
            final SpoofedContext context = new SpoofedContext(application, certificate);
            // The installations client reads the signature through Play services' PackageManagerWrapper,
            // and Wrappers builds exactly one per process from whichever context reaches it first. Seed
            // it here, before anything else in the process can (GoogleApiAvailability would, in
            // PushListenerController.hasServices()), or the real certificate is what gets sent.
            Wrappers.packageManager(context);
            FirebaseApp.initializeApp(context);
        } catch (Throwable error) {
            Log.e("Valegram", "Firebase init under the official signing identity failed", error);
        }
    }

    private static String certificateFor(String packageName) {
        if ("org.telegram.messenger.web".equals(packageName)) {
            return WEB_CERTIFICATE;
        }
        return null;
    }
}
