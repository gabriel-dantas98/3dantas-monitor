package br.com.gdantas.watch;

import android.content.Context;

/** Keep localized text at the UI boundary. Never show a remote error body. */
final class CloudMessages {
    private CloudMessages() {}

    static String text(Context c, CloudClient.Failure error) {
        switch (error.key) {
            case "cloud_challenge": return c.getString(R.string.cloud_challenge);
            case "cloud_code": return c.getString(R.string.cloud_code);
            case "cloud_uid": return c.getString(R.string.cloud_uid);
            case "cloud_email": return c.getString(R.string.cloud_email);
            case "cloud_session": return c.getString(R.string.cloud_session);
            case "cloud_rejected": return c.getString(R.string.cloud_rejected);
            case "cloud_network": return c.getString(R.string.cloud_network);
            case "cloud_unconfirmed": return c.getString(R.string.cloud_unconfirmed, c.getString(R.string.existing_code));
            case "cloud_invalid": return c.getString(R.string.cloud_invalid);
            case "cloud_unauthorized": return c.getString(R.string.cloud_unauthorized);
            case "cloud_forbidden": return c.getString(R.string.cloud_forbidden);
            case "cloud_limit": return c.getString(R.string.cloud_limit);
            case "cloud_http": return c.getString(R.string.cloud_http);
            default: return c.getString(R.string.cloud_invalid);
        }
    }
}
