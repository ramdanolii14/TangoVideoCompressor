package id.ramdan.tango;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.media.MediaCodecInfo;
import android.util.Log;
import static android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR;
import android.os.*;
import android.provider.MediaStore;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Clock;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import com.google.common.collect.ImmutableList;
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
        Plan plan;
        int pass = 1, progress;
        volatile boolean cancelled;
        boolean saving, copying;
        final ExportRecovery recovery = new ExportRecovery();
        String error;
        Uri output;
        long bytes;
        Job(Clip clip, Plan plan) { this.clip = clip; this.plan = plan; }
        boolean active() { return !cancelled && output == null && error == null; }
        String label() {
            if (saving) return "Menyimpan video";
            if (copying) return "Menyiapkan salinan video";
            if (recovery.compatible() && pass == 1) return "Mengompres dalam mode kompatibilitas";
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
    private boolean usingCbr, cbrRejected;
    private File temp, localInput;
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
            } else encode();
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

    private void recover(ExportException error) {
        Log.w("TangoExport", error.getErrorCodeName(), error);
        handler.removeCallbacks(tick);
        engine = null;
        if (!job.active() || running != this) return;
        if (temp.exists() && !temp.delete()) {
            end("File sementara tidak dapat dibersihkan. Periksa penyimpanan perangkat.");
            return;
        }
        if (usingCbr && (error.codecInfo == null || error.codecInfo.isVideo)
                && (error.errorCode == ExportException.ERROR_CODE_ENCODER_INIT_FAILED
                || error.errorCode == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED
                || error.errorCode == ExportException.ERROR_CODE_ENCODING_FAILED)) {
            cbrRejected = true;
            restart();
            return;
        }
        switch (job.recovery.next(error.errorCode)) {
            case COPY -> copyInput();
            case COMPATIBLE -> {
                cbrRejected = false;
                restart();
            }
            case STOP -> end(ExportRecovery.explain(error));
        }
    }

    private void copyInput() {
        long available = new StatFs(getCacheDir().getPath()).getAvailableBytes();
        if (available < job.clip.bytes() + job.plan.estimate() * 2 + 8000000) {
            end("Ruang kosong untuk salinan sementara tidak cukup. Pilih video yang sudah ada di perangkat.");
            return;
        }
        job.copying = true;
        job.progress = 0;
        refresh();
        File copy = new File(temp.getParentFile(), temp.getName() + ".source");
        localInput = copy;
        new Thread(() -> {
            try {
                try (InputStream in = getContentResolver().openInputStream(job.clip.uri());
                     OutputStream out = new FileOutputStream(copy)) {
                    if (in == null) throw new IOException();
                    byte[] chunk = new byte[262144];
                    int n;
                    while ((n = in.read(chunk)) != -1) {
                        if (job.cancelled) throw new InterruptedIOException();
                        out.write(chunk, 0, n);
                    }
                }
                if (copy.length() != job.clip.bytes()) throw new EOFException();
                handler.post(() -> {
                    if (running != this || !job.active()) { copy.delete(); return; }
                    job.copying = false;
                    encode();
                });
            } catch (Exception error) {
                copy.delete();
                handler.post(() -> {
                    if (running == this) end("Video tidak terbaca lengkap. Simpan file ke perangkat lalu pilih kembali.");
                });
            }
        }, "TangoRead").start();
    }

    private void restart() {
        job.progress = 0;
        refresh();
        handler.postDelayed(() -> {
            if (running == this && job.active()) encode();
        }, 350);
    }

    private static ImmutableList<MediaCodecInfo> softwareFirst(String mime) {
        var available = EncoderUtil.getSupportedEncoders(mime);
        var software = ImmutableList.<MediaCodecInfo>builder();
        for (var codec : available) if (codec.isSoftwareOnly()) software.add(codec);
        var choices = software.build();
        return choices.isEmpty() ? available : choices;
    }

    private boolean supportsCbr(EncoderSelector selector, Plan p) {
        if (cbrRejected || (job.pass == 1 && p.videoRate() > 1050000)) return false;
        String mime = MimeTypes.VIDEO_H264;
        try {
            for (var codec : selector.selectEncoderInfos(mime)) {
                if (EncoderUtil.isBitrateModeSupported(codec, mime, BITRATE_MODE_CBR)
                        && EncoderUtil.isSizeSupported(codec, mime, Math.max(p.width(), p.height()),
                        Math.min(p.width(), p.height()))) return true;
            }
        } catch (RuntimeException e) {
            Log.w("TangoExport", "Encoder capabilities unavailable", e);
        }
        return false;
    }

    private void encode() {
        job.progress = 0;
        Plan p = job.plan;
        refresh();
        try {
            boolean fallback = job.recovery.compatible();
            EncoderSelector selector = fallback ? ExportService::softwareFirst : EncoderSelector.DEFAULT;
            usingCbr = supportsCbr(selector, p);
            Log.i("TangoExport", "pass=" + job.pass + " limit=" + p.ceiling() + " video=" + p.videoRate()
                    + " audio=" + p.audioRate() + " size=" + p.width() + "x" + p.height()
                    + " cbr=" + usingCbr + " compatibility=" + fallback);
            VideoEncoderSettings.Builder video = new VideoEncoderSettings.Builder().setBitrate(p.videoRate())
                    .setEncoderPerformanceParameters(VideoEncoderSettings.RATE_UNSET, VideoEncoderSettings.RATE_UNSET);
            if (usingCbr) video.setBitrateMode(BITRATE_MODE_CBR);
            DefaultEncoderFactory.Builder factory = new DefaultEncoderFactory.Builder(this)
                    .setVideoEncoderSelector(selector)
                    .setEnableFallback(true).setRequestedVideoEncoderSettings(video.build());
            DefaultDecoderFactory.Builder decoder = new DefaultDecoderFactory.Builder(this)
                    .setEnableDecoderFallback(true).setShouldConfigureOperatingRate(false);
            if (fallback) {
                decoder.setMediaCodecSelector((mime, secure, tunneled) -> {
                    var codecs = new ArrayList<>(MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneled));
                    codecs.sort(Comparator.comparing(info -> !info.softwareOnly));
                    return codecs;
                });
            }
            if (p.audioRate() > 0) factory.setRequestedAudioEncoderSettings(
                    new AudioEncoderSettings.Builder().setBitrate(p.audioRate()).build());
            Uri source = localInput == null ? job.clip.uri() : Uri.fromFile(localInput);
            EditedMediaItem.Builder edit = new EditedMediaItem.Builder(MediaItem.fromUri(source))
                    .setRemoveAudio(p.audioRate() == 0);
            if (p.width() != job.clip.w() || p.height() != job.clip.h()) {
                Presentation fit = Presentation.createForWidthAndHeight(p.width(), p.height(), Presentation.LAYOUT_SCALE_TO_FIT);
                edit.setEffects(new Effects(Collections.emptyList(), Collections.singletonList(fit)));
            }
            Composition composition = new Composition.Builder(new EditedMediaItemSequence.Builder(edit.build()).build())
                    .setHdrMode(fallback ? Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC
                            : Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build();
            Transformer.Builder builder = new Transformer.Builder(this)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setEncoderFactory(factory.build())
                    .setAssetLoaderFactory(new DefaultAssetLoaderFactory(this, decoder.build(), Clock.DEFAULT, null))
                    .setMaxDelayBetweenMuxerSamplesMs(fallback ? 180000 : 45000);
            if (fallback || !p.fitsStreamableHeader()) {
                builder.setMuxerFactory(new FrameworkMuxer.Factory());
            }
            if (p.audioRate() > 0) builder.setAudioMimeType(MimeTypes.AUDIO_AAC);
            engine = builder
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition c, ExportResult result) {
                            engine = null;
                            handler.removeCallbacks(tick);
                            if (result.videoFrameCount <= 0 || temp.length() <= 0) {
                                end("Tidak ada gambar yang dapat disimpan.");
                                return;
                            }
                            job.bytes = temp.length();
                            Log.i("TangoExport", "pass=" + job.pass + " bytes=" + job.bytes
                                    + " video=" + result.averageVideoBitrate + " audio=" + result.averageAudioBitrate);
                            if (job.bytes > p.ceiling()) {
                                Plan next = p.retry(job.bytes, job.clip.ms(), result.averageAudioBitrate);
                                if (next == null || job.pass >= 3) {
                                    end("Hasil " + Plan.size(job.bytes) + " masih melebihi batas "
                                            + Plan.size(p.ceiling()) + ". Pilih ukuran lebih besar atau resolusi lebih rendah.");
                                } else if (!temp.delete()) {
                                    end("File sementara tidak dapat dibersihkan. Periksa penyimpanan perangkat.");
                                } else {
                                    job.pass++;
                                    job.plan = next;
                                    restart();
                                }
                                return;
                            }
                            job.saving = true;
                            refresh();
                            new Thread(ExportService.this::publish, "TangoSave").start();
                        }

                        @Override public void onError(Composition c, ExportResult result, ExportException error) {
                            recover(error);
                        }
                    }).build();
            engine.start(composition, temp.getAbsolutePath());
            handler.post(tick);
        } catch (RuntimeException e) {
            if (engine != null) {
                try { engine.cancel(); } catch (RuntimeException ignored) {}
            }
            recover(ExportException.createForUnexpected(e));
        }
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
        if (localInput != null) localInput.delete();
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
