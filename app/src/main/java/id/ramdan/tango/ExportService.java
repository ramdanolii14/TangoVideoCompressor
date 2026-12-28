package id.ramdan.tango;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import androidx.media3.common.*;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.*;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class ExportService extends Service {
    static final class Job {
        final Clip clip;
        final Plan plan;
        int pass = 1, progress;
        volatile boolean cancelled;
        boolean saving;
        String error;
        Uri output;
        long bytes;
        Job(Clip clip, Plan plan) { this.clip = clip; this.plan = plan; }
        boolean active() { return !cancelled && output == null && error == null; }
        String label() {
            if (saving) return "Menyimpan video";
            return pass == 1 ? "Mengompres video" : "Menyesuaikan ukuran, percobaan " + pass;
        }
    }

    static Job current;
    static Runnable change;
    private static ExportService running;
    private static final String CHANNEL = "compression";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ProgressHolder position = new ProgressHolder();
    private Transformer engine;
    private Job job;
    private File temp;
    private NotificationManager manager;

    static void start(Context context, Clip clip, Plan plan) {
        if (current != null && current.active()) return;
        current = new Job(clip, plan);
        try { context.startForegroundService(new Intent(context, ExportService.class)); }
        catch (RuntimeException e) { current.error = "Tidak dapat memulai kompresi. Coba lagi saat aplikasi terbuka."; }
    }

    static void cancel() {
        if (current == null || !current.active() || current.saving) return;
        current.cancelled = true;
        if (running != null) running.end(null);
        else if (change != null) change.run();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (running != null) return START_NOT_STICKY;
        job = current;
        if (job == null || !job.active()) { stopSelf(); return START_NOT_STICKY; }
        running = this;
        manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Kompresi video", NotificationManager.IMPORTANCE_LOW));
        int type = Build.VERSION.SDK_INT >= 35 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING :
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
        try {
            startForeground(3, notification(), type);
            File dir = new File(getCacheDir(), "exports");
            dir.mkdirs();
            File[] previous = dir.listFiles();
            if (previous != null) for (File file : previous) file.delete();
            temp = new File(dir, "tango-" + System.currentTimeMillis() + ".mp4");
            long free = new StatFs(dir.getPath()).getAvailableBytes();
            if (free < job.plan.estimate() * 2 + 8000000) {
                end("Ruang kosong tidak cukup. Kosongkan penyimpanan atau kecilkan target.");
            } else encode(job.plan.videoRate());
        } catch (RuntimeException e) { end("Kompresi tidak dapat dimulai. Coba resolusi lebih rendah."); }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        PendingIntent back = PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.notice)
                .setContentTitle(job.label()).setContentText(job.clip.name()).setOngoing(true)
                .setProgress(100, job.progress, job.progress == 0 || job.saving)
                .setOnlyAlertOnce(true).setContentIntent(back).build();
    }

    private void refresh() {
        if (change != null) change.run();
        if (manager.areNotificationsEnabled()) {
            try { manager.notify(3, notification()); } catch (SecurityException ignored) {}
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (engine == null) return;
            if (engine.getProgress(position) == Transformer.PROGRESS_STATE_AVAILABLE
                    && position.progress != job.progress) {
                job.progress = Math.min(position.progress, 99);
                refresh();
            }
            handler.postDelayed(this, 500);
        }
    };

    private void encode(int rate) {
        job.progress = 0;
        Plan p = job.plan;
        refresh();
        try {
            VideoEncoderSettings.Builder video = new VideoEncoderSettings.Builder().setBitrate(rate);
            if (job.pass == 3) video.setBitrateMode(android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
            DefaultEncoderFactory.Builder factory = new DefaultEncoderFactory.Builder(this)
                    .setRequestedVideoEncoderSettings(video.build());
            if (p.audioRate() > 0) factory.setRequestedAudioEncoderSettings(
                    new AudioEncoderSettings.Builder().setBitrate(p.audioRate()).build());
            Presentation fit = Presentation.createForWidthAndHeight(p.width(), p.height(), Presentation.LAYOUT_SCALE_TO_FIT);
            EditedMediaItem item = new EditedMediaItem.Builder(MediaItem.fromUri(job.clip.uri()))
                    .setRemoveAudio(p.audioRate() == 0).setEffects(new Effects(Collections.emptyList(), Collections.singletonList(fit))).build();
            Composition composition = new Composition.Builder(new EditedMediaItemSequence.Builder(item).build())
                    .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build();
            engine = new Transformer.Builder(this).setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC).setEncoderFactory(factory.build())
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition c, ExportResult result) {
                            engine = null;
                            handler.removeCallbacks(tick);
                            if (result.videoFrameCount <= 0 || temp.length() <= 0) {
                                end("Tidak ada gambar yang dapat disimpan.");
                                return;
                            }
                            job.bytes = temp.length();
                            if (job.bytes > p.ceiling()) {
                                int next = new Plan(p.ceiling(), p.estimate(), rate, p.audioRate(), p.width(), p.height())
                                        .retryRate(job.bytes);
                                if (next > 0 && job.pass < 3 && temp.delete()) {
                                    job.pass++;
                                    encode(next);
                                } else end("Hasil masih melebihi target. Turunkan resolusi atau pilih ukuran lebih besar.");
                                return;
                            }
                            job.saving = true;
                            refresh();
                            new Thread(ExportService.this::publish, "TangoSave").start();
                        }

                        @Override public void onError(Composition c, ExportResult result, ExportException error) {
                            engine = null;
                            end("Video gagal dikompres. Coba resolusi lebih rendah atau pilih video lain.");
                        }
                    }).build();
            engine.start(composition, temp.getAbsolutePath());
            handler.post(tick);
        } catch (RuntimeException e) { end("Resolusi atau format video tidak didukung perangkat ini."); }
    }

    private void publish() {
        ContentResolver resolver = getContentResolver();
        String name = "Tango_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".mp4";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Tango");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = null;
        try {
            uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException();
            try (InputStream in = new FileInputStream(temp); OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException();
                byte[] buf = new byte[262144];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (job.cancelled) throw new IOException();
                    out.write(buf, 0, n);
                }
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) != 1) throw new IOException();
            Uri saved = uri;
            handler.post(() -> {
                if (running != this) return;
                job.output = saved;
                job.progress = 100;
                recordHistory(name);
                end(null);
            });
        } catch (Exception e) {
            if (uri != null) try { resolver.delete(uri, null, null); } catch (RuntimeException ignored) {}
            handler.post(() -> { if (running == this) end("Gagal menyimpan hasil. Periksa ruang penyimpanan."); });
        }
    }

    private void recordHistory(String name) {
        SharedPreferences prefs = getSharedPreferences("tango", MODE_PRIVATE);
        try {
            JSONArray history = new JSONArray(prefs.getString("history", "[]"));
            history.put(new JSONObject().put("uri", job.output.toString()).put("name", name)
                    .put("original", job.clip.bytes()).put("bytes", job.bytes).put("date", System.currentTimeMillis()));
            while (history.length() > 50) history.remove(0);
            prefs.edit().putString("history", history.toString()).apply();
        } catch (JSONException ignored) {}
    }

    private void end(String error) {
        handler.removeCallbacks(tick);
        if (engine != null) {
            try { engine.cancel(); } catch (RuntimeException ignored) {}
            engine = null;
        }
        if (temp != null) temp.delete();
        job.error = error;
        running = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (change != null) change.run();
    }

    @Override public void onTimeout(int id, int type) {
        job.cancelled = true;
        end("Waktu pemrosesan habis. Pilih video yang lebih pendek.");
    }

    @Override public void onDestroy() {
        if (running == this) { job.cancelled = true; end("Proses terhenti. Silakan coba lagi."); }
        super.onDestroy();
    }
}
