package jp.local.bokashi;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Arrays;

/** Runs under the test APK's own UID, outside the receiver's instrumentation process. */
public final class ShareSenderActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        String kind = getIntent().getStringExtra("fixture");
        if (kind == null) kind = "photo";
        Uri uri = Uri.parse("content://jp.local.bokashi.test.share/" + kind);
        String type = "video".equals(kind) ? "video/mp4" : "text".equals(kind) ? "text/plain" : "image/jpeg";
        Intent outbound = new Intent(Intent.ACTION_SEND).setType(type);
        outbound.putExtra(Intent.EXTRA_STREAM, uri);
        outbound.setClipData(ClipData.newRawUri("共有用サンプル", uri));
        if (!"revoked".equals(kind)) outbound.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if ("photo".equals(kind) || "slowphoto".equals(kind) || "video".equals(kind)) {
            startActivity(Intent.createChooser(outbound, "共有先を選択"));
        } else {
            if ("multiple".equals(kind)) {
                outbound.setAction(Intent.ACTION_SEND_MULTIPLE);
                outbound.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(uri, uri)));
            }
            outbound.setClassName("jp.local.bokashi", "jp.local.bokashi.ShareActivity");
            startActivity(outbound);
        }
    }
}
