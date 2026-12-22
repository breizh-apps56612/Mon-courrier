package banc.visionneuse;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import java.io.InputStream;

/**
 * Reçoit un fichier ouvert par l'appli testée (VIEW ou SEND), le lit en entier et vérifie qu'il correspond
 * à son type. Écrit une ligne « BancVisionneuse: OK|ECHEC … » dans le journal et l'affiche à l'écran.
 */
public class Visionneuse extends Activity {
    private static final String TAG = "BancVisionneuse";

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        TextView vue = new TextView(this);
        vue.setPadding(40, 120, 40, 40);
        vue.setTextSize(18);
        setContentView(vue);
        String resultat = verifier(getIntent());
        Log.i(TAG, resultat);
        vue.setText("Visionneuse du banc\n\n" + resultat);
    }

    private String verifier(Intent intent) {
        Uri uri = intent.getData();
        if (uri == null) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        String type = intent.getType();
        if (uri == null) return "ECHEC aucun fichier reçu (action " + intent.getAction() + ")";
        if (type == null) type = getContentResolver().getType(uri);
        byte[] debut = new byte[16];
        long taille = 0;
        int lus = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return "ECHEC flux vide type=" + type;
            byte[] tampon = new byte[65536];
            int n;
            while ((n = in.read(tampon)) > 0) {
                if (lus < 16) {
                    int k = Math.min(16 - lus, n);
                    System.arraycopy(tampon, 0, debut, lus, k);
                    lus += k;
                }
                taille += n;
            }
        } catch (Exception e) {
            return "ECHEC lecture impossible type=" + type + " : " + e;
        }
        if (taille == 0) return "ECHEC fichier vide type=" + type;
        String sig = new String(debut, 0, lus, java.nio.charset.StandardCharsets.ISO_8859_1);
        String attendu = null;
        boolean bon = true;
        if (type != null) {
            if (type.contains("pdf")) { attendu = "%PDF"; bon = sig.startsWith("%PDF"); }
            else if (type.contains("png")) { attendu = "PNG"; bon = sig.startsWith("\u0089PNG"); }
            else if (type.contains("jpeg") || type.contains("jpg")) { attendu = "JPEG"; bon = (debut[0] & 0xff) == 0xff && (debut[1] & 0xff) == 0xd8; }
            else if (type.contains("zip") || type.contains("officedocument")) { attendu = "ZIP"; bon = sig.startsWith("PK"); }
        }
        String detail = "type=" + type + " taille=" + taille + " octets" + (attendu != null ? " signature " + attendu : "");
        return (bon ? "OK " : "ECHEC contenu abîmé ") + detail;
    }
}
