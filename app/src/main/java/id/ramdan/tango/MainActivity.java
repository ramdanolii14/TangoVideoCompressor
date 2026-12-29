package id.ramdan.tango;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;
import static id.ramdan.tango.ExportService.current;

public final class MainActivity extends Screen {
    private static final int PICK = 10, NOTIFY = 11;
    private static final String[] PAGES = {"Kompres","Preset","Riwayat","Setelan"};
    private static final int[] MARKS = {11,10,12,11,11,13,14,14};
    private static final int[] SIDES = {0,360,480,720,1080,1440,2160,-1};
    private static final String[] RES = {"Otomatis","360p","480p","720p","1080p","1440p","2160p","Kustom"};
    static final class State {
        int tab, mode, preset, reduction = 50, res, width, height;
        long manual = 10000000;
        Clip clip;
        boolean silent, loading;
        MainActivity owner;
    }
    State state;
    private TextView estimate, detail, percent, start, updateText, progressLabel, stage, progressDetail;
    private ProgressBar progress;
    private Plan plan;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("tango", MODE_PRIVATE);
        state = (State)getLastNonConfigurationInstance();
        if (state == null) state = new State();
        state.owner = this;
        if (current != null && state.clip == null) {
            state.clip = current.clip;
            state.silent = current.plan.audioRate() == 0;
            state.width = current.plan.width();
            state.height = current.plan.height();
        }
        draw();
    }

    @Override public Object onRetainNonConfigurationInstance() { return state; }

    @Override protected void onStart() {
        super.onStart();
        ExportService.change = this::onJob;
        Updates.change = () -> {
            if (updateText != null) updateText.setText(Updates.status);
        };
        if (current != null || state.tab == 3) draw();
        Updates.check(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
        }
    }

    @Override protected void onStop() {
        ExportService.change = null;
        Updates.change = null;
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (state.owner == this) state.owner = null;
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] result) {
        super.onRequestPermissionsResult(code, names, result);
        if (code == NOTIFY) { Updates.notifyIfAllowed(this); if (state.tab == 3) draw(); }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (current != null) go(0);
    }

    @Override public void onBackPressed() {
        if (state.tab != 0) go(0);
        else if (current != null && current.active()) moveTaskToBack(true);
        else if (state.clip != null) reset();
        else super.onBackPressed();
    }

    private void reset() {
        current = null;
        state.clip = null;
        state.mode = 0;
        go(0);
    }

    void go(int tab) {
        int direction = Integer.compare(tab, state.tab);
        state.tab = tab;
        draw(direction);
    }

    void draw() { draw(0); }

    private void draw(int direction) {
        base(direction);
        progress = null;
        updateText = null;
        switch (state.tab) {
            case 0 -> {
                if (current != null) jobPage();
                else if (state.loading) { heading("Membaca video"); gap(20); add(body, new ProgressBar(this), 40, 40); }
                else if (state.clip == null) home();
                else editor();
            }
            case 1 -> {
                heading("Preset");
                hint("Pilih batas ukuran untuk satu video. Tango menyisakan sedikit ruang agar hasilnya muat.");
                gap(18);
                presets(Plan.PRESETS.length);
                gap(16);
                hint("Batas Gmail berlaku untuk total lampiran. Di Messenger dan Telegram, kirim video sebagai file.");
            }
            case 2 -> history();
            case 3 -> settings();
        }
        divider(root);
        LinearLayout bar = add(root, row(), F, W);
        bar.setBackgroundColor(card);
        for (int i = 0; i < 4; i++) {
            int tab = i;
            boolean active = tab == state.tab;
            LinearLayout cell = add(bar, column(), 0, W);
            cell.setGravity(Gravity.CENTER);
            pad(cell, 0, 9, 0, 10);
            LinearLayout mark = add(cell, icon(i, active ? onAccent : muted, 0, 21), 54, 31);
            mark.setBackground(shape(active ? accent : 0, 18));
            if (active && direction != 0 && root.isLaidOut() && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                mark.setScaleX(.8f);
                mark.setScaleY(.8f);
                mark.animate().scaleX(1f).scaleY(1f).setDuration(190).start();
            }
            space(cell, 4);
            add(cell, label(PAGES[i], 12, active ? accent : muted, active ? 650 : 450), W, W);
            cell.setSelected(active);
            action(cell, Color.TRANSPARENT, 18, () -> go(tab));
        }
    }

    private void redraw() {
        int offset = scroll.getScrollY();
        draw();
        ScrollView destination = scroll;
        destination.post(() -> destination.scrollTo(0, offset));
    }

    private void heading(String title) {
        gap(9);
        add(body, label(title, 31, text, 700), F, W);
        gap(16);
    }

    private void theme() {
        prefs.edit().putBoolean("dark", !dark).apply();
        redraw();
    }

    private void home() {
        LinearLayout header = add(body, row(), F, W);
        ImageView brand = add(header, new ImageView(this), 37, 37);
        brand.setImageResource(R.drawable.tango);
        space(header, 10);
        add(header, label("Tango", 29, text, 720), 0, W);
        iconButton(header, dark ? 5 : 4, dark ? "Mode terang" : "Mode gelap", this::theme);
        gap(22);
        FrameLayout hero = add(body, new FrameLayout(this), F, W);
        hero.setMinimumHeight(dp(234));
        hero.setBackground(shape(0xff171719, 26));
        hero.setClipToOutline(true);
        hero.addView(new Artwork(this, -1, 0), new FrameLayout.LayoutParams(F,F));
        LinearLayout overlay = row();
        pad(overlay, 21, 112, 20, 21);
        LinearLayout copy = add(overlay, column(), 0, W);
        add(copy, label("Pilih video", 27, Color.WHITE, 660), F, W);
        space(copy, 5);
        add(copy, label("Dari galeri atau penyimpanan", 14, 0xffe0e0e2, 400), F, W);
        space(overlay, 8);
        add(overlay, icon(7, 0xff18181a, Color.WHITE, 27), 52, 52);
        hero.addView(overlay, new FrameLayout.LayoutParams(F, W, Gravity.BOTTOM));
        hero.setForeground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x50ffffff),null,shape(Color.WHITE,26)));
        hero.setOnClickListener(v -> { state.mode = 0; pick(); });
        gap(26);
        LinearLayout title = add(body, row(), F, W);
        add(title, label("Preset aplikasi", 20, text, 650), 0, W);
        TextView all = add(title, label("Lihat semua", 14, accent, 600), W, W);
        pad(all, 8, 13, 4, 13);
        action(all, 0, 10, () -> go(1));
        gap(6);
        presets(3);
        gap(17);
        hint("Video diproses di perangkat. File asli tetap tersimpan.");
    }

    private void presets(int count) {
        LinearLayout list = panel();
        for (int i = 0; i < count; i++) {
            int index = i;
            Plan.Preset preset = Plan.PRESETS[i];
            if (i != 0) divider(list);
            LinearLayout r = add(list, row(), F, W);
            pad(r, 0, 14, 0, 14);
            add(r, icon(MARKS[i], text, soft, 22), 40, 40);
            space(r, 12);
            add(r, label(preset.name(), 15, text, 550), 0, W);
            space(r, 6);
            add(r, label(preset.limit(), 14, muted, 500), W, W);
            space(r, 8);
            add(r, new Artwork(this, 6, muted), 16, 16);
            action(r, 0, 12, () -> {
                if (state.loading || current != null && current.active()) { go(0); return; }
                current = null;
                state.mode = 1;
                state.preset = index;
                if (state.clip == null) pick(); else go(0);
            });
        }
    }

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        launch(intent);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        State s = state;
        s.tab = 0;
        s.loading = true;
        draw();
        Context app = getApplicationContext();
        new Thread(() -> {
            Clip clip;
            try { clip = Clip.read(app, uri); } catch (Exception e) { clip = null; }
            Clip loaded = clip;
            new Handler(Looper.getMainLooper()).post(() -> {
                s.loading = false;
                if (loaded != null) {
                    s.clip = loaded;
                    s.silent = !loaded.audio();
                    s.res = 0;
                    s.width = loaded.w() & ~1;
                    s.height = loaded.h() & ~1;
                }
                if (s.owner != null) {
                    s.owner.draw();
                    if (loaded == null) s.owner.toast("Video tidak dapat dibaca. Coba simpan di perangkat terlebih dahulu.");
                }
            });
        }, "TangoRead").start();
    }

    private void launch(Intent intent) {
        try {
            if (Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) startActivityForResult(intent, PICK);
            else startActivity(intent);
        } catch (RuntimeException e) { toast("Tidak ada aplikasi yang dapat membuka file atau tautan ini."); }
    }

    private void preview(boolean replace) {
        Clip clip = state.clip;
        LinearLayout r = add(body, row(), F, W);
        pad(r, 12, 12, 12, 12);
        r.setBackground(shape(card, 20));
        ImageView frame = add(r, new ImageView(this), 72, 65);
        frame.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.setBackground(shape(soft, 12));
        frame.setClipToOutline(true);
        if (clip.cover() != null) frame.setImageBitmap(clip.cover());
        else frame.setImageResource(R.drawable.tango);
        space(r, 14);
        LinearLayout info = add(r, column(), 0, W);
        TextView name = add(info, label(clip.name(), 16, text, 600), F, W);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        space(info, 5);
        add(info, label(clip.detail(), 13, muted, 400), F, W);
        if (replace) action(r, card, 20, this::pick);
    }

    private void editor() {
        LinearLayout header = add(body, row(), F, W);
        iconButton(header, 8, "Kembali", this::reset);
        space(header, 12);
        add(header, label("Kompres video", 23, text, 670), 0, W);
        TextView replace = add(header, label("Ganti", 15, accent, 600), W, W);
        pad(replace,8,14,8,14);
        action(replace, 0, 12, this::pick);
        gap(14);
        preview(true);
        gap(18);
        LinearLayout group = add(body, row(), F, W);
        group.setBackground(shape(soft, 16));
        pad(group, 4, 4, 4, 4);
        String[] modes = {"Persen","Aplikasi","Ukuran"};
        for (int i = 0; i < 3; i++) {
            int index = i;
            boolean chosen = state.mode == i;
            TextView entry = add(group, label(modes[i], 14, chosen ? onAccent : muted, 580), 0, W);
            entry.setGravity(Gravity.CENTER);
            pad(entry, 1, 13, 1, 13);
            entry.setSelected(chosen);
            action(entry, chosen ? accent : 0, 13, () -> {
                int direction = Integer.compare(index, state.mode);
                if (direction == 0) return;
                state.mode = index;
                int offset = scroll.getScrollY();
                draw(direction);
                ScrollView destination = scroll;
                destination.post(() -> destination.scrollTo(0, offset));
            });
        }
        gap(12);
        LinearLayout options = panel();
        if (state.mode == 0) {
            LinearLayout top = item(options, "Kurangi ukuran", null, null);
            percent = add(top, label("", 20, accent, 650), W, W);
            SeekBar slider = add(options, new SeekBar(this), F, 44);
            slider.setMin(1);
            slider.setMax(95);
            slider.setProgress(state.reduction);
            slider.setContentDescription("Persentase pengurangan ukuran");
            slider.setProgressTintList(ColorStateList.valueOf(accent));
            slider.setThumbTintList(ColorStateList.valueOf(accent));
            slider.setProgressBackgroundTintList(ColorStateList.valueOf(line));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
                @Override public void onProgressChanged(SeekBar bar, int n, boolean fromUser) {
                    state.reduction = n;
                    recalculate();
                }
            });
            space(options, 8);
        } else if (state.mode == 1) {
            Plan.Preset preset = Plan.PRESETS[state.preset];
            item(options, preset.name(), preset.limit(), () -> go(1));
        } else item(options, "Batas ukuran", Plan.size(state.manual), () -> custom(false));
        divider(options);
        item(options, "Resolusi", state.res == 7 ? state.width + " × " + state.height : RES[state.res], this::resolution);
        if (state.clip.audio()) {
            divider(options);
            toggle(options, "Sertakan suara", !state.silent, () -> { state.silent = !state.silent; redraw(); });
        }
        gap(18);
        LinearLayout summary = add(body, column(), F, W);
        pad(summary, 4, 0, 4, 0);
        add(summary, label("Estimasi hasil", 14, muted, 500), F, W);
        space(summary, 4);
        estimate = add(summary, label("", 28, text, 700), F, W);
        space(summary, 5);
        detail = add(summary, label("", 14, muted, 400), F, W);
        detail.setLineSpacing(dp(3), 1);
        gap(18);
        start = add(body, button("Mulai kompresi", true, () -> {
            if (plan == null) return;
            ExportService.start(this, state.clip, plan);
            draw();
        }), F, W);
        recalculate();
    }

    private void recalculate() {
        Clip c = state.clip;
        if (state.mode == 0) percent.setText(getString(R.string.percent, state.reduction));
        long target = switch (state.mode) {
            case 1 -> Plan.PRESETS[state.preset].mb() * 1000000L;
            case 2 -> state.manual;
            default -> 0;
        };
        try {
            plan = Plan.calculate(c.bytes(), c.ms(), c.w(), c.h(), !state.silent, target,
                    state.reduction, SIDES[state.res], state.width, state.height);
            estimate.setText(Plan.size(plan.estimate()));
            String info = "MP4   ·   " + plan.width() + " × " + plan.height() + "   ·   "
                    + plan.videoRate() / 1000 + " kbps";
            if (target >= c.bytes()) info += "\nUkuran video asli sudah sesuai batas.";
            else if (state.mode == 1) info += "\nBatas " + Plan.PRESETS[state.preset].limit() + " termasuk suara dan data video.";
            if (state.res == 7 && Math.abs(plan.width() * (double)c.h() / plan.height() / c.w() - 1) > .01)
                info += "\nTepi hitam akan ditambahkan agar gambar tetap proporsional.";
            if (plan.videoRate() < plan.width() * (double)plan.height() * .45)
                info += "\nGambar bisa buram. Coba resolusi lebih rendah atau ukuran lebih besar.";
            detail.setText(info);
        } catch (IllegalArgumentException e) {
            plan = null;
            estimate.setText(R.string.check_target);
            detail.setText(e.getMessage());
        }
        start.setEnabled(plan != null);
        start.setAlpha(plan != null ? 1f : .45f);
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, dark ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private void resolution() {
        ArrayList<String> choices = new ArrayList<>();
        ArrayList<Integer> ids = new ArrayList<>();
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i] <= Math.min(state.clip.w(), state.clip.h())) {
                choices.add(RES[i]);
                ids.add(i);
            }
        }
        dialog().setTitle("Resolusi").setSingleChoiceItems(choices.toArray(new String[0]), ids.indexOf(state.res),
                (d, i) -> {
                    d.dismiss();
                    int index = ids.get(i);
                    if (index == 7) custom(true);
                    else { state.res = index; redraw(); }
                }).setNegativeButton("Batal", null).show();
    }

    private EditText field(LinearLayout parent, String title, String value, boolean decimal) {
        add(parent, label(title, 14, muted, 500), F, W);
        EditText input = add(parent, new EditText(this), F, W);
        input.setTextColor(text);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        input.setText(value);
        input.setSelectAllOnFocus(true);
        input.setContentDescription(title);
        return input;
    }

    private void custom(boolean resolution) {
        LinearLayout inputs = column();
        pad(inputs, 24, 18, 24, 0);
        EditText a = field(inputs, resolution ? "Lebar dalam piksel" : "Ukuran dalam MB",
                resolution ? String.valueOf(state.width) : String.valueOf(state.manual / 1e6), !resolution);
        EditText b = resolution ? field(inputs,"Tinggi dalam piksel", String.valueOf(state.height),false) : null;
        AlertDialog d = dialog().setTitle(resolution ? "Resolusi kustom" : "Batas ukuran").setView(inputs)
                .setPositiveButton("Terapkan", null).setNegativeButton("Batal", null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                if (resolution) {
                    int w = Integer.parseInt(a.getText().toString()), h = Integer.parseInt(b.getText().toString());
                    if (w < 64 || h < 64 || w > Math.min(4096,state.clip.w()) || h > Math.min(4096,state.clip.h())
                            || (w & 1) != 0 || (h & 1) != 0) {
                        a.setError("Gunakan angka genap mulai 64 hingga ukuran asli, maksimal 4096 piksel.");
                        return;
                    }
                    state.width = w;
                    state.height = h;
                    state.res = 7;
                } else {
                    double mb = Double.parseDouble(a.getText().toString().replace(',', '.'));
                    if (!(mb >= .01 && mb <= 100000)) { a.setError("Masukkan 0,01 hingga 100000 MB."); return; }
                    state.manual = Math.round(mb * 1e6);
                }
                d.dismiss();
                redraw();
            } catch (NumberFormatException e) { a.setError("Periksa angka yang dimasukkan."); }
        });
    }

    private void onJob() {
        if (state.tab != 0) {
            if (state.tab == 2 && !current.active()) draw();
            return;
        }
        if (progress == null || !current.active()) { draw(); return; }
        updateProgress();
    }

    private void updateProgress() {
        progressLabel.setText(getString(R.string.percent, current.progress));
        progress.setIndeterminate(current.progress == 0 || current.saving);
        if (!progress.isIndeterminate()) progress.setProgress(current.progress);
        stage.setText(current.label());
        Plan p = current.plan;
        progressDetail.setText(getString(R.string.export_detail, Plan.size(p.ceiling()), p.width(), p.height()));
    }

    private void jobPage() {
        ExportService.Job j = current;
        if (j.active()) {
            heading("Kompresi");
            preview(false);
            gap(36);
            stage = add(body, label("", 17, muted, 500), F, W);
            gap(6);
            progressLabel = add(body, label("", 46, text, 650), F, W);
            gap(12);
            progress = add(body, new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal), F, 18);
            progress.setProgressTintList(ColorStateList.valueOf(accent));
            progress.setIndeterminateTintList(ColorStateList.valueOf(accent));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(line));
            gap(20);
            progressDetail = add(body, label("", 15, text, 500), F, W);
            updateProgress();
            gap(8);
            hint("Kompresi tetap berjalan saat kamu membuka aplikasi lain.");
            gap(26);
            add(body, button("Batalkan", false, () -> {
                if (j.saving) { toast("Video sedang disimpan."); return; }
                dialog().setTitle("Batalkan kompresi?").setMessage("Progres saat ini akan hilang.")
                        .setPositiveButton("Batalkan kompresi", (d, i) -> { if (current == j) ExportService.cancel(); })
                        .setNegativeButton("Lanjutkan",null).show();
            }), F, W);
        } else if (j.output != null) {
            heading("Video tersimpan");
            preview(false);
            gap(24);
            results(j.clip.bytes(), j.bytes, j.output);
            gap(12);
            add(body, button("Pilih video lain", false, () -> { reset(); pick(); }), F, W);
        } else {
            heading(j.error != null ? "Kompresi terhenti" : "Kompresi dibatalkan");
            hint(j.error == null ? "Video asli tetap tersimpan." : j.error);
            gap(22);
            add(body, button("Atur ulang kompresi",true, () -> { current = null; draw(); }), F, W);
            gap(12);
            add(body, button("Kembali ke awal",false,this::reset), F, W);
        }
    }

    private void results(long before, long after, Uri uri) {
        add(body, label(Plan.size(after), 34, text, 700), F, W);
        gap(6);
        hint("Hemat " + Plan.size(before - after) + " dari " + Plan.size(before) + ". Video ada di folder Tango dalam Movies.");
        gap(24);
        add(body, button("Bagikan video",true, () -> open(uri, true)), F, W);
        gap(12);
        add(body, button("Putar video",false, () -> open(uri, false)), F, W);
    }

    private void open(Uri uri, boolean share) {
        Intent intent = share ? new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        launch(share ? Intent.createChooser(intent, "Bagikan video") : intent);
    }

    private void history() {
        heading("Riwayat");
        JSONArray entries;
        try { entries = new JSONArray(prefs.getString("history","[]")); }
        catch (JSONException e) { entries = new JSONArray(); }
        if (entries.length() == 0) {
            gap(42);
            add(body, icon(2, muted, soft, 36), 68, 68);
            gap(20);
            add(body, label("Belum ada hasil", 22, text, 600), F, W);
            gap(8);
            hint("Video yang selesai dikompres akan muncul di sini.");
            gap(22);
            add(body, button("Buka kompresi", true, () -> go(0)), F, W);
            return;
        }
        LinearLayout list = panel();
        for (int i = entries.length()-1; i >= 0; i--) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            Uri uri = Uri.parse(entry.optString("uri"));
            String title = entry.optString("name");
            String date = new SimpleDateFormat("dd MMM yyyy, HH:mm",Locale.forLanguageTag("id"))
                    .format(new Date(entry.optLong("date")));
            LinearLayout row = add(list, row(), F, W);
            pad(row,0,14,0,14);
            add(row, icon(15, text, soft, 21), 40, 40);
            space(row, 12);
            LinearLayout info = add(row, column(), 0, W);
            add(info, label(title, 14, text, 550), F, W);
            space(info,5);
            add(info, label(date + "   ·   " + Plan.size(entry.optLong("bytes")), 13, muted, 400), F, W);
            add(row, new Artwork(this,6,muted), 18, 18);
            action(row, 0, 10, () -> dialog().setTitle(title)
                    .setMessage("Asli " + Plan.size(entry.optLong("original")) + "   ·   Hasil " + Plan.size(entry.optLong("bytes")))
                    .setPositiveButton("Bagikan", (d, n) -> open(uri,true))
                    .setNegativeButton("Putar", (d, n) -> open(uri,false)).show());
            if (i > 0) divider(list);
        }
        gap(18);
        add(body,button("Bersihkan riwayat",false, () -> dialog().setTitle("Bersihkan riwayat?")
                .setMessage("Semua video tetap tersimpan di galeri.").setNegativeButton("Batal",null)
                .setPositiveButton("Bersihkan",(d,i) -> { prefs.edit().remove("history").apply(); draw(); }).show()), F, W);
    }

    private void settings() {
        heading("Setelan");
        LinearLayout p = panel();
        toggle(p,"Mode gelap",dark,this::theme);
        section("Palet warna");
        LinearLayout themes = panel();
        for (int i = 0; i < accents.length; i++) {
            int index = i;
            LinearLayout r = add(themes, row(), F, W);
            pad(r,0,13,0,13);
            add(r,icon(i == palette ? 9 : 7, i == palette ? Color.WHITE : 0,accents[i],18), 32,32);
            space(r,12);
            add(r,label(palettes[i],15,text,530),0,W);
            if (i == palette) add(r,label("Aktif",14,muted,500),W,W);
            action(r,0,12, () -> { prefs.edit().putInt("palette",index).apply(); redraw(); });
        }
        section("Pembaruan");
        LinearLayout about = panel();
        item(about,"Tango",BuildConfig.VERSION_NAME,null);
        divider(about);
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(Updates.CHANNEL);
        boolean allowed = manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
        item(about,"Notifikasi",allowed ? "Aktif" : "Nonaktif", () -> launch(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())));
        divider(about);
        item(about,"Periksa sekarang",null, () -> Updates.check(this));
        divider(about);
        item(about,"Buka halaman rilis",null, () -> launch(new Intent(Intent.ACTION_VIEW,Uri.parse(Updates.RELEASE))));
        gap(12);
        updateText = add(body,label(Updates.status,14,muted,500),F,W);
        gap(8);
        hint("Tango memeriksa pembaruan setiap kali dibuka saat terhubung ke internet.");
    }
}
