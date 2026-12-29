package id.ramdan.tango;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.io.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class ExportCheck extends Instrumentation {
    private Bundle options;
    private volatile boolean active;

    @Override public void onCreate(Bundle args) {
        options = args;
        start();
    }

    @Override public void onStart() {
        Context app = getTargetContext();
        ContentResolver resolver = app.getContentResolver();
        Bundle result = new Bundle();
        Uri input = null, output = null;
        int status = Activity.RESULT_CANCELED;
        try {
            Activity activity = startActivitySync(new Intent(app, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, "TangoTest.mp4");
            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
            input = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            try (InputStream in = new FileInputStream(new File(app.getCacheDir(),"test.mp4"));
                 OutputStream out = resolver.openOutputStream(input)) {
                copy(in, out);
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            resolver.update(input, values, null, null);
            Clip clip = Clip.read(app, input);
            boolean audio = clip.audio() && !"true".equals(options.getString("mute"));
            int side = Integer.parseInt(options.getString("side", "0"));
            long limit = "discord".equals(options.getString("preset")) ? Plan.PRESETS[0].mb() * 1000000L : 0;
            Plan plan = Plan.calculate(clip.bytes(), clip.ms(), clip.w(), clip.h(), audio, limit, 45, side, 0, 0);
            runOnMainSync(() -> {
                ((MainActivity) activity).state.clip = clip;
                ExportService.start(activity, clip, plan);
                if ("true".equals(options.getString("compat"))) {
                    ExportService.current.recovery.next(androidx.media3.transformer.ExportException.ERROR_CODE_ENCODER_INIT_FAILED);
                }
            });
            long deadline = SystemClock.elapsedRealtime() + 1_800_000;
            do {
                SystemClock.sleep(250);
                runOnMainSync(() -> active = ExportService.current.active());
            } while (active && SystemClock.elapsedRealtime() < deadline);
            ExportService.Job job = ExportService.current;
            output = job.output;
            if (active || output == null) throw new AssertionError(active ? "Timeout" : job.error);
            Clip saved = Clip.read(app, output);
            if (saved.bytes() > plan.ceiling() || saved.audio() != audio || saved.cover() == null
                    || Math.abs(saved.ms() - clip.ms()) > 350
                    || Math.abs(saved.w() - job.plan.width()) > 16 || Math.abs(saved.h() - job.plan.height()) > 16)
                throw new AssertionError("Invalid export: " + saved.detail());
            try (InputStream in = resolver.openInputStream(output);
                 OutputStream out = new FileOutputStream(new File(app.getCacheDir(), "checked.mp4"))) {
                copy(in, out);
            }
            result.putString("export", clip.detail() + " to " + saved.detail() + ", audio=" + saved.audio()
                    + ", bytes=" + saved.bytes() + ", ceiling=" + plan.ceiling() + ", pass=" + job.pass
                    + ", compatibility=" + job.recovery.compatible());
            status = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("failure", android.util.Log.getStackTraceString(error));
        } finally {
            if (output != null) resolver.delete(output, null, null);
            if (input != null) resolver.delete(input, null, null);
            finish(status, result);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
    }
}
