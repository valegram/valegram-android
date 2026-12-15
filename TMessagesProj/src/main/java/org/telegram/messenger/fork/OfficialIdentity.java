package org.telegram.messenger.fork;

import org.telegram.messenger.AndroidUtilities;

/** What the fork reports to Telegram and Firebase in place of its own installed package. */
public final class OfficialIdentity {

    public static final String PACKAGE = "org.telegram.messenger.web";

    static final String FORK_PACKAGE = "org.valegram";

    /** What a normal install of the official APK reports as its installer. */
    public static final String INSTALLER = "com.google.android.packageinstaller";

    /**
     * False in every fork build. Credential providers sign the installed app's certificate into what
     * they return for Telegram, so it cannot be rewritten, only not requested.
     */
    public static boolean canUsePasskeys() {
        return "49C1522548EBACD46CE322B6FD47F6092BB745D0F88082145CAF35E14DCC38E1".equals(AndroidUtilities.getCertificateSHA256Fingerprint());
    }

    /** For local paths that are sent to Telegram: app directories are named after the package. */
    public static String inPath(String path) {
        return path.replace(FORK_PACKAGE, PACKAGE);
    }

    private OfficialIdentity() {
    }
}
