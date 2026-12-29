package org.telegram.ui.Components;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.BasePermissionsActivity;
import org.telegram.ui.LaunchActivity;

import java.util.HashSet;

public class PermissionRequest {

    private static int lastId = 1500;

    /** Bubbles are screens of their own. */
    private static Activity currentActivity() {
        final Activity foreground = ForegroundDetector.getInstance().getForegroundActivity();
        if (foreground instanceof BasePermissionsActivity) return foreground;
        return LaunchActivity.instance != null ? LaunchActivity.instance : AndroidUtilities.findActivity(ApplicationLoader.applicationContext);
    }

    public static void ensurePermission(int iconResId, int stringResId, String permission) {
        ensurePermission(iconResId, stringResId, permission, null);
    }

    public static void ensurePermission(int iconResId, int stringResId, String permission, Utilities.Callback<Boolean> whenDone) {
        ensureEitherPermission(iconResId, stringResId, new String[] { permission }, new String[] { permission }, whenDone);
    }

    public static void ensureEitherPermission(int iconResId, int stringResId, String[] permissions, Utilities.Callback<Boolean> whenDone) {
        ensureEitherPermission(iconResId, stringResId, permissions, permissions, whenDone);
    }

    public static void ensureEitherPermission(int iconResId, int stringResId, String[] checkPermissions, String[] requestPermissions, Utilities.Callback<Boolean> whenDone) {
        Activity _activity = currentActivity();
        if (_activity == null) return;
        final Activity activity = _activity;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean granted = false;
            for (String permission : checkPermissions) {
                if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }
            if (granted) {
                if (whenDone != null) whenDone.run(true);
                return;
            }
            requestPermissions(requestPermissions, ids -> {
                boolean now_granted = false;
                for (String permission : requestPermissions) {
                    if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                        now_granted = true;
                        break;
                    }
                }
                if (!now_granted) openSettingsIfBlocked(activity, requestPermissions);
                if (whenDone != null) whenDone.run(now_granted);
            });
        } else {
            if (whenDone != null) whenDone.run(true);
        }
    }

    public static void ensureAllPermissions(int iconResId, int stringResId, String[] permissions, Utilities.Callback<Boolean> whenDone) {
        ensureAllPermissions(iconResId, stringResId, permissions, permissions, whenDone);
    }

    public static void ensureAllPermissions(int iconResId, int stringResId, String[] checkPermissions, String[] requestPermissions, Utilities.Callback<Boolean> whenDone) {
        Activity _activity = currentActivity();
        if (_activity == null) return;
        final Activity activity = _activity;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean granted = true;
            for (String permission : checkPermissions) {
                if (activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }
            if (granted) {
                if (whenDone != null) whenDone.run(true);
                return;
            }
            requestPermissions(requestPermissions, ids -> {
                boolean now_granted = true;
                for (String permission : requestPermissions) {
                    if (activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                        now_granted = false;
                        break;
                    }
                }
                if (!now_granted) openSettingsIfBlocked(activity, requestPermissions);
                if (whenDone != null) whenDone.run(now_granted);
            });
        } else {
            if (whenDone != null) whenDone.run(true);
        }
    }

    public static void requestPermission(String permission, Utilities.Callback<Boolean> whenDone) {
        requestPermissions(new String[] { permission }, whenDone != null ? res -> {
            whenDone.run(res.length >= 1 && res[0] == PackageManager.PERMISSION_GRANTED);
        } : null);
    }

    public static void requestPermissions(String[] permissions, Utilities.Callback<int[]> whenDone) {
        Activity _activity = currentActivity();
        if (_activity == null) return;
        final Activity activity = _activity;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            final int code = lastId++;
            NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
            observer[0] = new NotificationCenter.NotificationCenterDelegate() {
                @Override
                public void didReceivedNotification(int id, int account, Object... args) {
                    if (id == NotificationCenter.activityPermissionsGranted) {
                        int requestCode = (int) args[0];
                        String[] permissions = (String[]) args[1];
                        int[] grantResults = (int[]) args[2];
                        if (requestCode == code) {
                            if (whenDone != null) {
                                whenDone.run(grantResults);
                            }
                            NotificationCenter.getGlobalInstance().removeObserver(observer[0], NotificationCenter.activityPermissionsGranted);
                        }
                    }
                }
            };
            NotificationCenter.getGlobalInstance().addObserver(observer[0], NotificationCenter.activityPermissionsGranted);
            activity.requestPermissions(permissions, code);
        } else if (whenDone != null) {
            int[] res = new int[ permissions.length ];
            for (int i = 0; i < permissions.length; ++i) {
                res[i] = hasPermission(permissions[i]) ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
            }
            whenDone.run(res);
        }
    }

    public static boolean hasPermission(String permission) {
        Activity _activity = currentActivity();
        if (_activity == null) return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || ApplicationLoader.applicationContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        final Activity activity = _activity;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        } else {
            return true;
        }
    }

    public static boolean canAskPermission(String permission) {
        Activity _activity = currentActivity();
        if (_activity == null) return false;
        final Activity activity = _activity;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return activity.shouldShowRequestPermissionRationale(permission);
        } else {
            return false;
        }
    }

    private static final int REFUSED_ONCE = 1, REFUSED_TWICE = 2;
    private static final long SHORTEST_ANSWER = 700, LONGEST_REFUSAL = 3000;
    private static final HashSet<String> blocked = new HashSet<>();

    /** Every activity calls this with every answer, before handling it. */
    public static void onAnswer(Activity activity, String[] permissions) {
        blocked.clear();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        for (String permission : permissions) {
            if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                MessagesController.getGlobalMainSettings().edit().remove("refused_" + permission).apply();
            } else if (refusedWithoutPrompt(activity, permission)) {
                blocked.add(permission);
            }
        }
    }

    /**
     * After two refusals the system no longer shows its prompt and refuses by itself. If the permission was
     * turned off in the settings instead, only the speed of the answer tells.
     */
    @RequiresApi(Build.VERSION_CODES.M)
    private static boolean refusedWithoutPrompt(Activity activity, String permission) {
        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        final String key = "refused_" + permission;
        if (activity.shouldShowRequestPermissionRationale(permission)) {
            preferences.edit().putInt(key, REFUSED_ONCE).apply();
            return false;
        }
        final int state = preferences.getInt(key, 0);
        final boolean withoutPrompt = ForegroundDetector.getInstance().getPausedTime() < (state == REFUSED_TWICE ? LONGEST_REFUSAL : SHORTEST_ANSWER);
        if (withoutPrompt || state == REFUSED_ONCE) {
            preferences.edit().putInt(key, REFUSED_TWICE).apply();
        }
        return withoutPrompt;
    }

    /** Whether the system gave its last answer without a prompt. */
    public static boolean isBlocked(String permission) {
        return blocked.contains(permission);
    }

    /** Call with a refusal. A prompt that the user declined is left at that. The location gets an explanation first. */
    public static void openSettingsIfBlocked(Activity activity, String... permissions) {
        for (String permission : permissions) {
            if (blocked.contains(permission)) {
                blocked.clear();
                if (Manifest.permission.ACCESS_COARSE_LOCATION.equals(permission) || Manifest.permission.ACCESS_FINE_LOCATION.equals(permission)) {
                    AlertsCreator.createLocationRequiredDialog(activity, true).show();
                } else {
                    showPermissionSettings(activity, permission);
                }
                return;
            }
        }
    }

    /** For a tap on something that needs the location. */
    public static void requestLocation() {
        final Activity activity = currentActivity();
        requestPermissions(new String[] { Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION }, results -> {
            final boolean granted = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION);
            NotificationCenter.getGlobalInstance().postNotificationName(granted ? NotificationCenter.locationPermissionGranted : NotificationCenter.locationPermissionDenied);
            openSettingsIfBlocked(activity, Manifest.permission.ACCESS_COARSE_LOCATION);
        });
    }

    public static void showPermissionSettings(String permission) {
        Activity _activity = currentActivity();
        if (_activity == null) return;
        showPermissionSettings(_activity, permission);
    }

    private static void showPermissionSettings(Activity activity, String permission) {
        // the page of a single permission opens only for system apps
        final Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + ApplicationLoader.applicationContext.getPackageName()));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Manifest.permission.POST_NOTIFICATIONS.equals(permission)) {
            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS).setData(null).putExtra(Settings.EXTRA_APP_PACKAGE, ApplicationLoader.applicationContext.getPackageName());
        }
        try {
            activity.startActivity(intent);
        } catch (Exception x) {
            FileLog.e(x);
        }
    }

}
