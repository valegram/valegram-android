package org.telegram.messenger.fork;

import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.pm.PackageManager;

import com.google.firebase.installations.remote.FirebaseInstallationServiceClient;

/**
 * An {@link Application} facade that hands out a {@link SpoofedPackageManager} and returns itself as
 * the application context, because Firebase keeps the context it is initialized with and resolves
 * this package's signature through it. {@link android.content.Context} calls reach the real
 * application through {@link android.content.ContextWrapper}; activity lifecycle and component
 * callbacks are forwarded to it explicitly, since the framework dispatches those only to the
 * application it created. Other {@code Application}-level registries are not forwarded.
 *
 * <p>Only the installations client is told the official package name. Component discovery, Play
 * services registration and message delivery share this context and need the installed one.
 */
final class SpoofedContext extends Application {

    private static final String INSTALLATIONS_CLIENT = FirebaseInstallationServiceClient.class.getName();

    private final PackageManager packageManager;

    SpoofedContext(Context base, String certificateHex) {
        attachBaseContext(base);
        packageManager = new SpoofedPackageManager(base.getPackageManager(), base.getPackageName(), certificateHex);
    }

    @Override
    public Context getApplicationContext() {
        return this;
    }

    @Override
    public String getPackageName() {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (INSTALLATIONS_CLIENT.equals(frame.getClassName())) {
                return OfficialIdentity.PACKAGE;
            }
        }
        return super.getPackageName();
    }

    @Override
    public PackageManager getPackageManager() {
        return packageManager;
    }

    @Override
    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
        final Context base = getBaseContext();
        if (base instanceof Application) {
            ((Application) base).registerActivityLifecycleCallbacks(callback);
        } else {
            super.registerActivityLifecycleCallbacks(callback);
        }
    }

    @Override
    public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
        final Context base = getBaseContext();
        if (base instanceof Application) {
            ((Application) base).unregisterActivityLifecycleCallbacks(callback);
        } else {
            super.unregisterActivityLifecycleCallbacks(callback);
        }
    }

    @Override
    public void registerComponentCallbacks(ComponentCallbacks callback) {
        final Context base = getBaseContext();
        if (base instanceof Application) {
            ((Application) base).registerComponentCallbacks(callback);
        } else {
            super.registerComponentCallbacks(callback);
        }
    }

    @Override
    public void unregisterComponentCallbacks(ComponentCallbacks callback) {
        final Context base = getBaseContext();
        if (base instanceof Application) {
            ((Application) base).unregisterComponentCallbacks(callback);
        } else {
            super.unregisterComponentCallbacks(callback);
        }
    }
}
