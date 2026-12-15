package org.telegram.messenger.fork;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;

/**
 * The {@link Application} handed to the reCAPTCHA SDK, so that the package name, app version and
 * installer it reports to Google are the official app's. The SDK reads those from this object
 * directly. Play Integrity and Play services, which it passes this object on to, switch to
 * {@link #getApplicationContext()} first and must find the installed package there: they are checked
 * against the caller's uid.
 */
public final class RecaptchaApplication extends Application {

    private final PackageManager packageManager;

    public RecaptchaApplication(Application application) {
        attachBaseContext(application);
        packageManager = new SpoofedPackageManager(application.getPackageManager(), application.getPackageName(), PushFirebase.WEB_CERTIFICATE);
    }

    @Override
    public Context getApplicationContext() {
        return getBaseContext();
    }

    @Override
    public String getPackageName() {
        return OfficialIdentity.PACKAGE;
    }

    @Override
    public PackageManager getPackageManager() {
        return packageManager;
    }
}
