package org.telegram.messenger.fork;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ArchivedPackageInfo;
import android.content.pm.ChangedPackages;
import android.content.pm.FeatureInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.InstrumentationInfo;
import android.content.pm.ModuleInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.PermissionGroupInfo;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.pm.SharedLibraryInfo;
import android.content.pm.VersionedPackage;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.UserHandle;

import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.util.List;
import java.util.Set;

/**
 * Forwards {@link PackageManager} calls to the platform one, so subclasses only override what they
 * change. Generated from the public API 36 surface, minus the four methods that take
 * {@code java.util.function} types; callers are responsible for API levels, hence the blanket lint
 * suppression on pure delegation.
 */
@SuppressLint("NewApi")
@SuppressWarnings("deprecation")
abstract class DelegatingPackageManager extends PackageManager {

    protected final PackageManager base;

    DelegatingPackageManager(PackageManager base) {
        this.base = base;
    }

    @Override
    public void addPackageToPreferred(String p0) {
        base.addPackageToPreferred(p0);
    }

    @Override
    public boolean addPermission(PermissionInfo p0) {
        return base.addPermission(p0);
    }

    @Override
    public boolean addPermissionAsync(PermissionInfo p0) {
        return base.addPermissionAsync(p0);
    }

    @Override
    public void addPreferredActivity(IntentFilter p0, int p1, ComponentName[] p2, ComponentName p3) {
        base.addPreferredActivity(p0, p1, p2, p3);
    }

    @Override
    public boolean canRequestPackageInstalls() {
        return base.canRequestPackageInstalls();
    }

    @Override
    public String[] canonicalToCurrentPackageNames(String[] p0) {
        return base.canonicalToCurrentPackageNames(p0);
    }

    @Override
    public int checkPermission(String p0, String p1) {
        return base.checkPermission(p0, p1);
    }

    @Override
    public int checkSignatures(int p0, int p1) {
        return base.checkSignatures(p0, p1);
    }

    @Override
    public int checkSignatures(String p0, String p1) {
        return base.checkSignatures(p0, p1);
    }

    @Override
    public void clearInstantAppCookie() {
        base.clearInstantAppCookie();
    }

    @Override
    public void clearPackagePreferredActivities(String p0) {
        base.clearPackagePreferredActivities(p0);
    }

    @Override
    public String[] currentToCanonicalPackageNames(String[] p0) {
        return base.currentToCanonicalPackageNames(p0);
    }

    @Override
    public void extendVerificationTimeout(int p0, int p1, long p2) {
        base.extendVerificationTimeout(p0, p1, p2);
    }

    @Override
    public Drawable getActivityBanner(ComponentName p0) throws NameNotFoundException {
        return base.getActivityBanner(p0);
    }

    @Override
    public Drawable getActivityBanner(Intent p0) throws NameNotFoundException {
        return base.getActivityBanner(p0);
    }

    @Override
    public Drawable getActivityIcon(ComponentName p0) throws NameNotFoundException {
        return base.getActivityIcon(p0);
    }

    @Override
    public Drawable getActivityIcon(Intent p0) throws NameNotFoundException {
        return base.getActivityIcon(p0);
    }

    @Override
    public ActivityInfo getActivityInfo(ComponentName p0, int p1) throws NameNotFoundException {
        return base.getActivityInfo(p0, p1);
    }

    @Override
    public Drawable getActivityLogo(ComponentName p0) throws NameNotFoundException {
        return base.getActivityLogo(p0);
    }

    @Override
    public Drawable getActivityLogo(Intent p0) throws NameNotFoundException {
        return base.getActivityLogo(p0);
    }

    @Override
    public List<PermissionGroupInfo> getAllPermissionGroups(int p0) {
        return base.getAllPermissionGroups(p0);
    }

    @Override
    public Drawable getApplicationBanner(ApplicationInfo p0) {
        return base.getApplicationBanner(p0);
    }

    @Override
    public Drawable getApplicationBanner(String p0) throws NameNotFoundException {
        return base.getApplicationBanner(p0);
    }

    @Override
    public int getApplicationEnabledSetting(String p0) {
        return base.getApplicationEnabledSetting(p0);
    }

    @Override
    public Drawable getApplicationIcon(ApplicationInfo p0) {
        return base.getApplicationIcon(p0);
    }

    @Override
    public Drawable getApplicationIcon(String p0) throws NameNotFoundException {
        return base.getApplicationIcon(p0);
    }

    @Override
    public ApplicationInfo getApplicationInfo(String p0, int p1) throws NameNotFoundException {
        return base.getApplicationInfo(p0, p1);
    }

    @Override
    public CharSequence getApplicationLabel(ApplicationInfo p0) {
        return base.getApplicationLabel(p0);
    }

    @Override
    public Drawable getApplicationLogo(ApplicationInfo p0) {
        return base.getApplicationLogo(p0);
    }

    @Override
    public Drawable getApplicationLogo(String p0) throws NameNotFoundException {
        return base.getApplicationLogo(p0);
    }

    @Override
    public ChangedPackages getChangedPackages(int p0) {
        return base.getChangedPackages(p0);
    }

    @Override
    public int getComponentEnabledSetting(ComponentName p0) {
        return base.getComponentEnabledSetting(p0);
    }

    @Override
    public Drawable getDefaultActivityIcon() {
        return base.getDefaultActivityIcon();
    }

    @Override
    public Drawable getDrawable(String p0, int p1, ApplicationInfo p2) {
        return base.getDrawable(p0, p1, p2);
    }

    @Override
    public List<ApplicationInfo> getInstalledApplications(int p0) {
        return base.getInstalledApplications(p0);
    }

    @Override
    public List<PackageInfo> getInstalledPackages(int p0) {
        return base.getInstalledPackages(p0);
    }

    @Override
    public String getInstallerPackageName(String p0) {
        return base.getInstallerPackageName(p0);
    }

    @Override
    public byte[] getInstantAppCookie() {
        return base.getInstantAppCookie();
    }

    @Override
    public int getInstantAppCookieMaxBytes() {
        return base.getInstantAppCookieMaxBytes();
    }

    @Override
    public InstrumentationInfo getInstrumentationInfo(ComponentName p0, int p1) throws NameNotFoundException {
        return base.getInstrumentationInfo(p0, p1);
    }

    @Override
    public Intent getLaunchIntentForPackage(String p0) {
        return base.getLaunchIntentForPackage(p0);
    }

    @Override
    public Intent getLeanbackLaunchIntentForPackage(String p0) {
        return base.getLeanbackLaunchIntentForPackage(p0);
    }

    @Override
    public String getNameForUid(int p0) {
        return base.getNameForUid(p0);
    }

    @Override
    public int[] getPackageGids(String p0) throws NameNotFoundException {
        return base.getPackageGids(p0);
    }

    @Override
    public int[] getPackageGids(String p0, int p1) throws NameNotFoundException {
        return base.getPackageGids(p0, p1);
    }

    @Override
    public PackageInfo getPackageInfo(VersionedPackage p0, int p1) throws NameNotFoundException {
        return base.getPackageInfo(p0, p1);
    }

    @Override
    public PackageInstaller getPackageInstaller() {
        return base.getPackageInstaller();
    }

    @Override
    public int getPackageUid(String p0, int p1) throws NameNotFoundException {
        return base.getPackageUid(p0, p1);
    }

    @Override
    public String[] getPackagesForUid(int p0) {
        return base.getPackagesForUid(p0);
    }

    @Override
    public List<PackageInfo> getPackagesHoldingPermissions(String[] p0, int p1) {
        return base.getPackagesHoldingPermissions(p0, p1);
    }

    @Override
    public PermissionGroupInfo getPermissionGroupInfo(String p0, int p1) throws NameNotFoundException {
        return base.getPermissionGroupInfo(p0, p1);
    }

    @Override
    public PermissionInfo getPermissionInfo(String p0, int p1) throws NameNotFoundException {
        return base.getPermissionInfo(p0, p1);
    }

    @Override
    public int getPreferredActivities(List<IntentFilter> p0, List<ComponentName> p1, String p2) {
        return base.getPreferredActivities(p0, p1, p2);
    }

    @Override
    public List<PackageInfo> getPreferredPackages(int p0) {
        return base.getPreferredPackages(p0);
    }

    @Override
    public ProviderInfo getProviderInfo(ComponentName p0, int p1) throws NameNotFoundException {
        return base.getProviderInfo(p0, p1);
    }

    @Override
    public ActivityInfo getReceiverInfo(ComponentName p0, int p1) throws NameNotFoundException {
        return base.getReceiverInfo(p0, p1);
    }

    @Override
    public Resources getResourcesForActivity(ComponentName p0) throws NameNotFoundException {
        return base.getResourcesForActivity(p0);
    }

    @Override
    public Resources getResourcesForApplication(ApplicationInfo p0) throws NameNotFoundException {
        return base.getResourcesForApplication(p0);
    }

    @Override
    public Resources getResourcesForApplication(String p0) throws NameNotFoundException {
        return base.getResourcesForApplication(p0);
    }

    @Override
    public ServiceInfo getServiceInfo(ComponentName p0, int p1) throws NameNotFoundException {
        return base.getServiceInfo(p0, p1);
    }

    @Override
    public List<SharedLibraryInfo> getSharedLibraries(int p0) {
        return base.getSharedLibraries(p0);
    }

    @Override
    public FeatureInfo[] getSystemAvailableFeatures() {
        return base.getSystemAvailableFeatures();
    }

    @Override
    public String[] getSystemSharedLibraryNames() {
        return base.getSystemSharedLibraryNames();
    }

    @Override
    public CharSequence getText(String p0, int p1, ApplicationInfo p2) {
        return base.getText(p0, p1, p2);
    }

    @Override
    public Drawable getUserBadgedDrawableForDensity(Drawable p0, UserHandle p1, Rect p2, int p3) {
        return base.getUserBadgedDrawableForDensity(p0, p1, p2, p3);
    }

    @Override
    public Drawable getUserBadgedIcon(Drawable p0, UserHandle p1) {
        return base.getUserBadgedIcon(p0, p1);
    }

    @Override
    public CharSequence getUserBadgedLabel(CharSequence p0, UserHandle p1) {
        return base.getUserBadgedLabel(p0, p1);
    }

    @Override
    public XmlResourceParser getXml(String p0, int p1, ApplicationInfo p2) {
        return base.getXml(p0, p1, p2);
    }

    @Override
    public boolean hasSystemFeature(String p0) {
        return base.hasSystemFeature(p0);
    }

    @Override
    public boolean hasSystemFeature(String p0, int p1) {
        return base.hasSystemFeature(p0, p1);
    }

    @Override
    public boolean isInstantApp() {
        return base.isInstantApp();
    }

    @Override
    public boolean isInstantApp(String p0) {
        return base.isInstantApp(p0);
    }

    @Override
    public boolean isPermissionRevokedByPolicy(String p0, String p1) {
        return base.isPermissionRevokedByPolicy(p0, p1);
    }

    @Override
    public boolean isSafeMode() {
        return base.isSafeMode();
    }

    @Override
    public List<ResolveInfo> queryBroadcastReceivers(Intent p0, int p1) {
        return base.queryBroadcastReceivers(p0, p1);
    }

    @Override
    public List<ProviderInfo> queryContentProviders(String p0, int p1, int p2) {
        return base.queryContentProviders(p0, p1, p2);
    }

    @Override
    public List<InstrumentationInfo> queryInstrumentation(String p0, int p1) {
        return base.queryInstrumentation(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentActivities(Intent p0, int p1) {
        return base.queryIntentActivities(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentActivityOptions(ComponentName p0, Intent[] p1, Intent p2, int p3) {
        return base.queryIntentActivityOptions(p0, p1, p2, p3);
    }

    @Override
    public List<ResolveInfo> queryIntentContentProviders(Intent p0, int p1) {
        return base.queryIntentContentProviders(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentServices(Intent p0, int p1) {
        return base.queryIntentServices(p0, p1);
    }

    @Override
    public List<PermissionInfo> queryPermissionsByGroup(String p0, int p1) throws NameNotFoundException {
        return base.queryPermissionsByGroup(p0, p1);
    }

    @Override
    public void removePackageFromPreferred(String p0) {
        base.removePackageFromPreferred(p0);
    }

    @Override
    public void removePermission(String p0) {
        base.removePermission(p0);
    }

    @Override
    public ResolveInfo resolveActivity(Intent p0, int p1) {
        return base.resolveActivity(p0, p1);
    }

    @Override
    public ProviderInfo resolveContentProvider(String p0, int p1) {
        return base.resolveContentProvider(p0, p1);
    }

    @Override
    public ResolveInfo resolveService(Intent p0, int p1) {
        return base.resolveService(p0, p1);
    }

    @Override
    public void setApplicationCategoryHint(String p0, int p1) {
        base.setApplicationCategoryHint(p0, p1);
    }

    @Override
    public void setApplicationEnabledSetting(String p0, int p1, int p2) {
        base.setApplicationEnabledSetting(p0, p1, p2);
    }

    @Override
    public void setComponentEnabledSetting(ComponentName p0, int p1, int p2) {
        base.setComponentEnabledSetting(p0, p1, p2);
    }

    @Override
    public void setInstallerPackageName(String p0, String p1) {
        base.setInstallerPackageName(p0, p1);
    }

    @Override
    public void updateInstantAppCookie(byte[] p0) {
        base.updateInstantAppCookie(p0);
    }

    @Override
    public void verifyPendingInstall(int p0, int p1) {
        base.verifyPendingInstall(p0, p1);
    }

    @Override
    public IntentSender getLaunchIntentSenderForPackage(String p0) {
        return base.getLaunchIntentSenderForPackage(p0);
    }

    @Override
    public ActivityInfo getActivityInfo(ComponentName p0, ComponentInfoFlags p1) throws NameNotFoundException {
        return base.getActivityInfo(p0, p1);
    }

    @Override
    public ActivityInfo getReceiverInfo(ComponentName p0, ComponentInfoFlags p1) throws NameNotFoundException {
        return base.getReceiverInfo(p0, p1);
    }

    @Override
    public ApplicationInfo getApplicationInfo(String p0, ApplicationInfoFlags p1) throws NameNotFoundException {
        return base.getApplicationInfo(p0, p1);
    }

    @Override
    public ArchivedPackageInfo getArchivedPackage(String p0) {
        return base.getArchivedPackage(p0);
    }

    @Override
    public InstallSourceInfo getInstallSourceInfo(String p0) throws NameNotFoundException {
        return base.getInstallSourceInfo(p0);
    }

    @Override
    public ModuleInfo getModuleInfo(String p0, int p1) throws NameNotFoundException {
        return base.getModuleInfo(p0, p1);
    }

    @Override
    public PackageInfo getPackageArchiveInfo(String p0, PackageInfoFlags p1) {
        return base.getPackageArchiveInfo(p0, p1);
    }

    @Override
    public PackageInfo getPackageArchiveInfo(String p0, int p1) {
        return base.getPackageArchiveInfo(p0, p1);
    }

    @Override
    public PackageInfo getPackageInfo(VersionedPackage p0, PackageInfoFlags p1) throws NameNotFoundException {
        return base.getPackageInfo(p0, p1);
    }

    @Override
    public PackageInfo getPackageInfo(String p0, PackageInfoFlags p1) throws NameNotFoundException {
        return base.getPackageInfo(p0, p1);
    }

    @Override
    public Property getProperty(String p0, ComponentName p1) throws NameNotFoundException {
        return base.getProperty(p0, p1);
    }

    @Override
    public Property getProperty(String p0, String p1) throws NameNotFoundException {
        return base.getProperty(p0, p1);
    }

    @Override
    public ProviderInfo getProviderInfo(ComponentName p0, ComponentInfoFlags p1) throws NameNotFoundException {
        return base.getProviderInfo(p0, p1);
    }

    @Override
    public ProviderInfo resolveContentProvider(String p0, ComponentInfoFlags p1) {
        return base.resolveContentProvider(p0, p1);
    }

    @Override
    public ResolveInfo resolveActivity(Intent p0, ResolveInfoFlags p1) {
        return base.resolveActivity(p0, p1);
    }

    @Override
    public ResolveInfo resolveService(Intent p0, ResolveInfoFlags p1) {
        return base.resolveService(p0, p1);
    }

    @Override
    public ServiceInfo getServiceInfo(ComponentName p0, ComponentInfoFlags p1) throws NameNotFoundException {
        return base.getServiceInfo(p0, p1);
    }

    @Override
    public Resources getResourcesForApplication(ApplicationInfo p0, Configuration p1) throws NameNotFoundException {
        return base.getResourcesForApplication(p0, p1);
    }

    @Override
    public Bundle getSuspendedPackageAppExtras() {
        return base.getSuspendedPackageAppExtras();
    }

    @Override
    public boolean addWhitelistedRestrictedPermission(String p0, String p1, int p2) {
        return base.addWhitelistedRestrictedPermission(p0, p1, p2);
    }

    @Override
    public boolean canPackageQuery(String p0, String p1) throws NameNotFoundException {
        return base.canPackageQuery(p0, p1);
    }

    @Override
    public boolean getSyntheticAppDetailsActivityEnabled(String p0) {
        return base.getSyntheticAppDetailsActivityEnabled(p0);
    }

    @Override
    public boolean hasSigningCertificate(int p0, byte[] p1, int p2) {
        return base.hasSigningCertificate(p0, p1, p2);
    }

    @Override
    public boolean hasSigningCertificate(String p0, byte[] p1, int p2) {
        return base.hasSigningCertificate(p0, p1, p2);
    }

    @Override
    public boolean isAppArchivable(String p0) throws NameNotFoundException {
        return base.isAppArchivable(p0);
    }

    @Override
    public boolean isAutoRevokeWhitelisted() {
        return base.isAutoRevokeWhitelisted();
    }

    @Override
    public boolean isAutoRevokeWhitelisted(String p0) {
        return base.isAutoRevokeWhitelisted(p0);
    }

    @Override
    public boolean isDefaultApplicationIcon(Drawable p0) {
        return base.isDefaultApplicationIcon(p0);
    }

    @Override
    public boolean isDeviceUpgrading() {
        return base.isDeviceUpgrading();
    }

    @Override
    public boolean isPackageStopped(String p0) throws NameNotFoundException {
        return base.isPackageStopped(p0);
    }

    @Override
    public boolean isPackageSuspended() {
        return base.isPackageSuspended();
    }

    @Override
    public boolean isPackageSuspended(String p0) throws NameNotFoundException {
        return base.isPackageSuspended(p0);
    }

    @Override
    public boolean removeWhitelistedRestrictedPermission(String p0, String p1, int p2) {
        return base.removeWhitelistedRestrictedPermission(p0, p1, p2);
    }

    @Override
    public boolean setAutoRevokeWhitelisted(String p0, boolean p1) {
        return base.setAutoRevokeWhitelisted(p0, p1);
    }

    @Override
    public boolean[] canPackageQuery(String p0, String[] p1) throws NameNotFoundException {
        return base.canPackageQuery(p0, p1);
    }

    @Override
    public int getPackageUid(String p0, PackageInfoFlags p1) throws NameNotFoundException {
        return base.getPackageUid(p0, p1);
    }

    @Override
    public int getTargetSdkVersion(String p0) throws NameNotFoundException {
        return base.getTargetSdkVersion(p0);
    }

    @Override
    public int[] getPackageGids(String p0, PackageInfoFlags p1) throws NameNotFoundException {
        return base.getPackageGids(p0, p1);
    }

    @Override
    public CharSequence getBackgroundPermissionOptionLabel() {
        return base.getBackgroundPermissionOptionLabel();
    }

    @Override
    public List<ApplicationInfo> getInstalledApplications(ApplicationInfoFlags p0) {
        return base.getInstalledApplications(p0);
    }

    @Override
    public List<ModuleInfo> getInstalledModules(int p0) {
        return base.getInstalledModules(p0);
    }

    @Override
    public List<PackageInfo> getInstalledPackages(PackageInfoFlags p0) {
        return base.getInstalledPackages(p0);
    }

    @Override
    public List<PackageInfo> getPackagesHoldingPermissions(String[] p0, PackageInfoFlags p1) {
        return base.getPackagesHoldingPermissions(p0, p1);
    }

    @Override
    public List<Property> queryActivityProperty(String p0) {
        return base.queryActivityProperty(p0);
    }

    @Override
    public List<Property> queryApplicationProperty(String p0) {
        return base.queryApplicationProperty(p0);
    }

    @Override
    public List<Property> queryProviderProperty(String p0) {
        return base.queryProviderProperty(p0);
    }

    @Override
    public List<Property> queryReceiverProperty(String p0) {
        return base.queryReceiverProperty(p0);
    }

    @Override
    public List<Property> queryServiceProperty(String p0) {
        return base.queryServiceProperty(p0);
    }

    @Override
    public List<ProviderInfo> queryContentProviders(String p0, int p1, ComponentInfoFlags p2) {
        return base.queryContentProviders(p0, p1, p2);
    }

    @Override
    public List<ResolveInfo> queryBroadcastReceivers(Intent p0, ResolveInfoFlags p1) {
        return base.queryBroadcastReceivers(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentActivities(Intent p0, ResolveInfoFlags p1) {
        return base.queryIntentActivities(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentActivityOptions(ComponentName p0, List<Intent> p1, Intent p2, ResolveInfoFlags p3) {
        return base.queryIntentActivityOptions(p0, p1, p2, p3);
    }

    @Override
    public List<ResolveInfo> queryIntentContentProviders(Intent p0, ResolveInfoFlags p1) {
        return base.queryIntentContentProviders(p0, p1);
    }

    @Override
    public List<ResolveInfo> queryIntentServices(Intent p0, ResolveInfoFlags p1) {
        return base.queryIntentServices(p0, p1);
    }

    @Override
    public List<SharedLibraryInfo> getSharedLibraries(PackageInfoFlags p0) {
        return base.getSharedLibraries(p0);
    }

    @Override
    public Set<String> getMimeGroup(String p0) {
        return base.getMimeGroup(p0);
    }

    @Override
    public Set<String> getWhitelistedRestrictedPermissions(String p0, int p1) {
        return base.getWhitelistedRestrictedPermissions(p0, p1);
    }

    @Override
    public void relinquishUpdateOwnership(String p0) {
        base.relinquishUpdateOwnership(p0);
    }

    @Override
    public void requestChecksums(String p0, boolean p1, int p2, List<Certificate> p3, OnChecksumsReadyListener p4) throws CertificateEncodingException, NameNotFoundException {
        base.requestChecksums(p0, p1, p2, p3, p4);
    }

    @Override
    public void setComponentEnabledSettings(List<ComponentEnabledSetting> p0) {
        base.setComponentEnabledSettings(p0);
    }

    @Override
    public void setMimeGroup(String p0, Set<String> p1) {
        base.setMimeGroup(p0, p1);
    }
}
