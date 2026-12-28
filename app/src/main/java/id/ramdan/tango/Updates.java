package id.ramdan.tango;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

final class Updates {
    static final String REPO = "ramdanolii14/TangoVideoCompressor";
    static final String RELEASE = "https://github.com/" + REPO + "/releases/latest";
    static final String CHANNEL = "updates";
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static String status = "Belum diperiksa", tag;
    static boolean checking;
    static Runnable change;

    static void check(Context c) {
        if (checking) return;
        Context app = c.getApplicationContext();
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = network.getNetworkCapabilities(network.getActiveNetwork());
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            update("Tidak ada koneksi internet");
            return;
        }
        checking = true;
        update("Memeriksa versi terbaru…");
        IO.execute(() -> {
            String result;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection)new URL("https://api.github.com/repos/" + REPO
                        + "/releases/latest").openConnection();
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "Tango-Android-" + BuildConfig.VERSION_NAME);
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(9000);
                if (connection.getResponseCode() == 404) result = "";
                else {
                    try (InputStream in = connection.getInputStream();
                         ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        byte[] chunk = new byte[8192];
                        int count;
                        while ((count = in.read(chunk)) != -1) out.write(chunk, 0, count);
                        JSONObject release = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                        result = release.optBoolean("draft") || release.optBoolean("prerelease")
                                ? "" : release.getString("tag_name");
                    }
                }
            } catch (Exception error) { result = null; }
            finally { if (connection != null) connection.disconnect(); }
            String latest = result;
            new Handler(Looper.getMainLooper()).post(() -> {
                checking = false;
                if (latest == null) { update("Gagal memeriksa versi. Coba lagi."); return; }
                tag = Plan.newer(latest, BuildConfig.VERSION_NAME) ? latest : null;
                update(tag != null ? "Versi " + tag + " tersedia" :
                        latest.isEmpty() ? "Belum ada rilis" : "Versi sudah terbaru");
                if (tag == null) app.getSystemService(NotificationManager.class).cancel(8);
                else notifyIfAllowed(app);
            });
        });
    }

    private static void update(String text) {
        status = text;
        if (change != null) change.run();
    }

    static void notifyIfAllowed(Context app) {
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (tag == null || !manager.areNotificationsEnabled()) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Pembaruan", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(app, 8, new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASE)),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            manager.notify(8, new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.notice)
                    .setContentTitle("Tango " + tag + " tersedia").setContentText("Ketuk untuk melihat dan mengunduh pembaruan.")
                    .setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(open).build());
        } catch (SecurityException ignored) {}
    }
}
