package ci.kbs.messages;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Les alarmes sont perdues au redémarrage : on les remet. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) Schedule.arm(c.getApplicationContext());
    }
}
