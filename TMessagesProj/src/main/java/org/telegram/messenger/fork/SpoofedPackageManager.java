package org.telegram.messenger.fork;

import android.annotation.SuppressLint;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Parcel;

/**
 * Answers for the official package name with the installed package's info: {@link PackageInfo} is
 * renamed and, if signatures were asked for, carries the given certificate in
 * {@link PackageInfo#signatures}. {@code signingInfo} stays real. The methods overridden here never
 * ask the platform about the official name: it would throw, or describe the official app if that is
 * installed too.
 */
@SuppressLint("NewApi")
@SuppressWarnings("deprecation")
final class SpoofedPackageManager extends DelegatingPackageManager {

    private final String installedPackage;
    private final Signature signature;

    SpoofedPackageManager(PackageManager base, String installedPackage, String certificateHex) {
        super(base);
        this.installedPackage = installedPackage;
        this.signature = new Signature(decodeHex(certificateHex));
    }

    @Override
    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        return renamed(name, base.getPackageInfo(installed(name), flags));
    }

    @Override
    public PackageInfo getPackageInfo(String name, PackageInfoFlags flags) throws NameNotFoundException {
        return renamed(name, base.getPackageInfo(installed(name), flags));
    }

    @Override
    public ApplicationInfo getApplicationInfo(String name, int flags) throws NameNotFoundException {
        return base.getApplicationInfo(installed(name), flags);
    }

    @Override
    public ApplicationInfo getApplicationInfo(String name, ApplicationInfoFlags flags) throws NameNotFoundException {
        return base.getApplicationInfo(installed(name), flags);
    }

    @Override
    public int getPackageUid(String name, int flags) throws NameNotFoundException {
        return base.getPackageUid(installed(name), flags);
    }

    @Override
    public int getPackageUid(String name, PackageInfoFlags flags) throws NameNotFoundException {
        return base.getPackageUid(installed(name), flags);
    }

    @Override
    public int checkPermission(String permission, String name) {
        return base.checkPermission(permission, installed(name));
    }

    @Override
    public String getInstallerPackageName(String name) {
        // Firebase asks under the installed name too, for the user agent it sends with the official one.
        return OfficialIdentity.PACKAGE.equals(name) || installedPackage.equals(name) ? OfficialIdentity.INSTALLER : base.getInstallerPackageName(name);
    }

    @Override
    public InstallSourceInfo getInstallSourceInfo(String name) throws NameNotFoundException {
        if (!OfficialIdentity.PACKAGE.equals(name)) {
            return base.getInstallSourceInfo(name);
        }
        final InstallSourceInfo official = officialInstallSource();
        return official != null ? official : base.getInstallSourceInfo(installedPackage);
    }

    /** InstallSourceInfo has no public constructor, only a Parcel form. Null if that form changed. */
    private static InstallSourceInfo officialInstallSource() {
        final Parcel parcel = Parcel.obtain();
        try {
            parcel.writeString(OfficialIdentity.INSTALLER); // initiating package
            parcel.writeParcelable(null, 0);                // its signing info
            parcel.writeString(null);                       // originating package
            parcel.writeString(OfficialIdentity.INSTALLER); // installing package
            parcel.setDataPosition(0);
            final InstallSourceInfo info = InstallSourceInfo.CREATOR.createFromParcel(parcel);
            return OfficialIdentity.INSTALLER.equals(info.getInitiatingPackageName()) ? info : null;
        } catch (RuntimeException ignore) {
            return null;
        } finally {
            parcel.recycle();
        }
    }

    private String installed(String name) {
        return OfficialIdentity.PACKAGE.equals(name) ? installedPackage : name;
    }

    private PackageInfo renamed(String name, PackageInfo info) {
        if (!OfficialIdentity.PACKAGE.equals(name)) {
            return info;
        }
        // Android 11+ returns the instance from its process-wide PackageInfo cache, so editing it
        // in place would show the official identity to every other reader in the process.
        final PackageInfo copy = copyOf(info);
        copy.packageName = OfficialIdentity.PACKAGE;
        if (copy.signatures != null) {
            copy.signatures = new Signature[] { signature };
        }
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
