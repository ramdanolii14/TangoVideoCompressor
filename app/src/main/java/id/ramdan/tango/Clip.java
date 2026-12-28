package id.ramdan.tango;

import android.content.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.IOException;
import java.util.Locale;
import static android.media.MediaMetadataRetriever.*;

record Clip(Uri uri, String name, long bytes, long ms, int w, int h, boolean audio, Bitmap cover) {
    static Clip read(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String name = "Video";
        long bytes = -1;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                if (!cursor.isNull(0)) name = cursor.getString(0);
                if (!cursor.isNull(1)) bytes = cursor.getLong(1);
            }
        }
        if (bytes <= 0) {
            try (ParcelFileDescriptor file = resolver.openFileDescriptor(uri, "r")) {
                if (file != null) bytes = file.getStatSize();
            }
        }
        try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
            reader.setDataSource(context, uri);
            int w = Integer.parseInt(reader.extractMetadata(METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(reader.extractMetadata(METADATA_KEY_VIDEO_HEIGHT));
            String rotation = reader.extractMetadata(METADATA_KEY_VIDEO_ROTATION);
            if ("90".equals(rotation) || "270".equals(rotation)) {
                int old = h;
                h = w;
                w = old;
            }
            long ms = Long.parseLong(reader.extractMetadata(METADATA_KEY_DURATION));
            if (bytes <= 0 || ms <= 0 || w <= 0 || h <= 0) throw new IOException();
            boolean audio = "yes".equals(reader.extractMetadata(METADATA_KEY_HAS_AUDIO));
            Bitmap frame = null;
            try { frame = reader.getScaledFrameAtTime(ms * 100, OPTION_CLOSEST_SYNC, 960, 720); }
            catch (RuntimeException ignored) {}
            return new Clip(uri, name, bytes, ms, w, h, audio, frame);
        }
    }

    String detail() {
        long seconds = (ms + 500) / 1000;
        return Plan.size(bytes) + "   ·   " + w + " × " + h + "   ·   "
                + String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
