package ci.kbs.messages;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Les MMS (photos par SMS) ne sont pas pris en charge : on prévient au lieu de les ignorer en silence. */
public class MmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Notif.info(c, "MMS reçu, non téléchargé", "KBS Messages ne lit pas encore les MMS. Demandez à votre correspondant de renvoyer la photo autrement, ou remettez votre ancienne application SMS par défaut avant qu’il ne la renvoie.");
    }
}
