package org.telegram.messenger.fork;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Parcel;

/**
 * Reports the given certificate in {@link PackageInfo#signatures} for {@code getPackageInfo(String,
 * int)} calls on this package that asked for signatures. {@code signingInfo} and every other query
 * are answered by the platform, so a call with both signature flags gets the official
 * {@code signatures} and the real {@code signingInfo}.
 */
final class SpoofedPackageManager extends DelegatingPackageManager {

    private final String packageName;
    private final Signature signature;

    SpoofedPackageManager(PackageManager base, String packageName, String certificateHex) {
        super(base);
        this.packageName = packageName;
        this.signature = new Signature(decodeHex(certificateHex));
    }

    @Override
    @SuppressWarnings("deprecation")
    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        final PackageInfo info = base.getPackageInfo(name, flags);
        if (!packageName.equals(name) || info == null || info.signatures == null) {
            return info;
        }
        // Android 11+ returns the instance from its process-wide PackageInfo cache, so editing it
        // in place would show the official certificate to every other reader in the process.
        final PackageInfo copy = copyOf(info);
        copy.signatures = new Signature[] { signature };
        return copy;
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
