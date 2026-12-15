package org.telegram.messenger.fork;

import android.content.pm.PackageManager;

/**
 * WebView sends its host application's package name as X-Requested-With on every request. It reads
 * the name from the application context once per process, on whichever thread gets there first, in
 * the two Chromium classes below, and looks that same name up in the package manager. Only those
 * classes are shown the official package: the rest of WebView, like the rest of the app, needs the
 * installed one. See docs/IDENTITY.md.
 */
public final class WebViewIdentity {

    // Both keep their names in WebView's own obfuscation, because native code calls into them.
    private static final String HOST_INFO = "org.chromium.base.ApkInfo";
    private static final String HOST_INFO_BEFORE_136 = "org.chromium.base.BuildInfo";

    private WebViewIdentity() {
    }

    public static String packageName(String installedPackage) {
        return isHostInfoLookup(installedPackage) ? OfficialIdentity.PACKAGE : installedPackage;
    }

    /** The official name is not installed, so the lookups that follow need answers for it. */
    public static PackageManager packageManager(PackageManager packageManager, String installedPackage) {
        return isHostInfoLookup(installedPackage)
                ? new SpoofedPackageManager(packageManager, installedPackage, PushFirebase.WEB_CERTIFICATE)
                : packageManager;
    }

    private static boolean isHostInfoLookup(String installedPackage) {
        if (!OfficialIdentity.FORK_PACKAGE.equals(installedPackage)) {
            return false;
        }
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            final String name = frame.getClassName();
            if (HOST_INFO.equals(name) || HOST_INFO_BEFORE_136.equals(name)) {
                return true;
            }
        }
        return false;
    }
}
