package id.ramdan.tango;

import java.util.Locale;

record Plan(long ceiling, long estimate, int videoRate, int audioRate, int width, int height) {
    record Preset(String name, int mb) {
        String limit() { return mb >= 1000 ? mb / 1000 + " GB" : mb + " MB"; }
    }

    static final Preset[] PRESETS = {
        new Preset("Discord", 20),
        new Preset("Gmail pribadi", 25),
        new Preset("Messenger", 100),
        new Preset("Discord Nitro Basic", 50),
        new Preset("Discord Nitro", 500),
        new Preset("Facebook Reels (iklan)", 4000),
        new Preset("Telegram", 2000),
        new Preset("Telegram Premium", 4000)
    };
    static final int MIN_VIDEO = 96000;

    static Plan calculate(long bytes, long ms, int w, int h, boolean audio, long limit,
                          int reduction, int shortSide, int customW, int customH) {
        if (bytes <= 0 || ms <= 0 || w < 2 || h < 2) throw new IllegalArgumentException("Video tidak dapat dibaca.");
        if (reduction < 1 || reduction > 95) throw new IllegalArgumentException("Periksa persentase.");
        long cap = limit > 0 ? Math.min(limit, (long)(bytes * 0.96)) : (long)(bytes * (100 - reduction) / 100.0);
        double seconds = ms / 1000.0;
        long overhead = (long)(4096 + seconds * 1000);
        double budget = (cap * (limit > 0 ? 0.955 : 0.982) - overhead) * 8 / seconds;
        int sound = !audio ? 0 : budget < 350000 ? 48000 : budget < 900000 ? 80000 : 128000;
        if (budget < MIN_VIDEO + sound) {
            throw new IllegalArgumentException("Target terlalu kecil untuk durasi ini. Naikkan ukuran atau matikan suara.");
        }
        int video = (int)Math.min(80000000, budget - sound);
        if (shortSide == 0) {
            shortSide = video < 500000 ? 360 : video < 1050000 ? 480 :
                video < 2600000 ? 720 : video < 7500000 ? 1080 : video < 16000000 ? 1440 : 2160;
        }
        int x, y;
        if (shortSide == -1) {
            x = customW;
            y = customH;
            if (x < 64 || y < 64 || x > w || y > h || x % 2 != 0 || y % 2 != 0) {
                throw new IllegalArgumentException("Gunakan angka genap mulai 64 piksel hingga resolusi asli.");
            }
        } else {
            double scale = Math.min(1, shortSide / (double)Math.min(w, h));
            x = (int)Math.round(w * scale / 2) * 2;
            y = (int)Math.round(h * scale / 2) * 2;
        }
        if (Math.max(x, y) > 4096 || Math.min(x, y) < 64)
            throw new IllegalArgumentException("Pilih resolusi dengan sisi antara 64 dan 4096 piksel.");
        video = (int)Math.min(video, Math.max(MIN_VIDEO, x * (double)y * 7));
        long estimate = overhead + Math.round((video + sound) * seconds / 8);
        return new Plan(cap, estimate, video, sound, x, y);
    }

    boolean fitsStreamableHeader() {
        return ceiling - estimate >= 400_000L;
    }

    int retryRate(long actual) {
        if (actual <= ceiling) return 0;
        int rate = (int)((videoRate + audioRate) * (ceiling * 0.91 / actual) - audioRate);
        return rate >= MIN_VIDEO ? rate : 0;
    }

    static String size(long n) {
        if (n < 1000000) return Math.max(1, Math.round(n / 1000.0)) + " KB";
        return String.format(Locale.forLanguageTag("id"), n >= 1000000000 ? "%.2f GB" : "%.1f MB",
                n >= 1000000000 ? n / 1e9 : n / 1e6);
    }

    static boolean newer(String tag, String installed) {
        if (!tag.matches("v?[0-9]{1,8}([.][0-9]{1,8}){1,2}")) return false;
        String[] next = tag.replaceFirst("^v", "").split("[.]");
        String[] now = installed.split("[.]");
        for (int i = 0; i < 3; i++) {
            int diff = (i < next.length ? Integer.parseInt(next[i]) : 0)
                    - (i < now.length ? Integer.parseInt(now[i]) : 0);
            if (diff != 0) return diff > 0;
        }
        return false;
    }
}
