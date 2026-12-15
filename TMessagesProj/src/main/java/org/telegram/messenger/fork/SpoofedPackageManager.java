package org.telegram.messenger.fork;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Parcel;

/**
 * Answers {@code getPackageInfo(String, int)} for the official package name with the installed
 * package's info, renamed and, if signatures were asked for, carrying the given certificate in
 * {@link PackageInfo#signatures}. {@code signingInfo} stays real. The platform is never asked about
 * the official name: it would throw, or describe the official app if that is installed too.
 */
final class SpoofedPackageManager extends DelegatingPackageManager {

    private final String installedPackage;
    private final Signature signature;

    SpoofedPackageManager(PackageManager base, String installedPackage, String certificateHex) {
        super(base);
        this.installedPackage = installedPackage;
        this.signature = new Signature(decodeHex(certificateHex));
    }

    @Override
    @SuppressWarnings("deprecation")
    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        if (!OfficialIdentity.PACKAGE.equals(name)) {
            return base.getPackageInfo(name, flags);
        }
        // Android 11+ returns the instance from its process-wide PackageInfo cache, so editing it
        // in place would show the official identity to every other reader in the process.
        final PackageInfo copy = copyOf(base.getPackageInfo(installedPackage, flags));
        copy.packageName = OfficialIdentity.PACKAGE;
        if (copy.signatures != null) {
            copy.signatures = new Signature[] { signature };
        }
        return copy;
    }

    @Override
    public String getInstallerPackageName(String name) {
        return base.getInstallerPackageName(OfficialIdentity.PACKAGE.equals(name) ? installedPackage : name);
    }

    private static PackageInfo copyOf(PackageInfo info) {
        final Parcel parcel = Parcel.obtain();
        try {
            info.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            return PackageInfo.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    private static byte[] decodeHex(String hex) {
        final byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }
}
