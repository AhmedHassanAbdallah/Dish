package com.ezaza.sunedit;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/** Switches the launcher icon between the dark and light variants to follow the in-app theme (user 51551025). */
public class LauncherIcon {
    public static void sync(Context c) {
        try {
            boolean light = !Theme.dark(c);
            PackageManager pm = c.getPackageManager();
            ComponentName darkC = new ComponentName(c, MainActivity.class);
            ComponentName lightC = new ComponentName(c, "com.ezaza.sunedit.LauncherLight");
            int wantDark = light ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED : PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            int wantLight = light ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (pm.getComponentEnabledSetting(darkC) != wantDark)
                pm.setComponentEnabledSetting(darkC, wantDark, PackageManager.DONT_KILL_APP);
            if (pm.getComponentEnabledSetting(lightC) != wantLight)
                pm.setComponentEnabledSetting(lightC, wantLight, PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) { }
    }
}
