package id.ramdan.tango;

import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenTest {
    private MainActivity activity;

    private <V extends View> V find(View v, Class<V> type, String title) {
        if (type.isInstance(v) && (title == null || v instanceof TextView t && title.contentEquals(t.getText())))
            return type.cast(v);
        if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                V found = find(group.getChildAt(i), type, title);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void render(String name) throws Exception {
        View root = activity.root;
        int w = 390, h = 800;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        if (!name.startsWith("tab")) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        }
        Bitmap bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bitmap));
        assertTrue(activity.body.getHeight() > 100);
        String dir = System.getProperty("tango.capture");
        if (dir != null) try (FileOutputStream stream = new FileOutputStream(new File(dir,name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
    }

    @Test public void notificationOpensLatestRelease() {
        android.app.Application app = RuntimeEnvironment.getApplication();
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        android.app.NotificationManager manager = app.getSystemService(android.app.NotificationManager.class);
        Updates.tag = "v1.1.0";
        try {
            Updates.notifyIfAllowed(app);
            android.app.Notification notice = Shadows.shadowOf(manager).getNotification(8);
            assertNotNull(notice);
            assertEquals("updates", notice.getChannelId());
            assertEquals(Updates.RELEASE, Shadows.shadowOf(notice.contentIntent).getSavedIntent().getDataString());
        } finally {
            Updates.tag = null;
            manager.cancel(8);
        }
    }

    @Test public void progressAndCancellation() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).create()) {
            activity = controller.get();
            activity.state.clip = new Clip(Uri.parse("content://media/2"), "Pantai.mp4", 120000000, 90000,
                    1920, 1080, true, null);
            ExportService.current = new ExportService.Job(activity.state.clip,
                    Plan.calculate(120000000,90000,1920,1080,true,0,50,0,0,0));
            ExportService.current.progress = 42;
            activity.draw();
            render("progress");
            assertNotNull(find(activity.root, TextView.class, "42%"));
            ExportService.cancel();
            activity.draw();
            assertNotNull(find(activity.root, TextView.class, "Kompresi dibatalkan"));
        } finally { ExportService.current = null; }
    }

    @Test public void discordRetryDisplaysCurrentResolutionAndOriginalLimit() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).create().start()) {
            activity = controller.get();
            activity.state.clip = new Clip(Uri.EMPTY, "Rekaman.mp4", 28000000, 364344, 1920, 1080, true, null);
            Plan initial = Plan.calculate(28000000, 364344, 1920, 1080, true, 20000000, 45, 0, 0, 0);
            ExportService.Job job = new ExportService.Job(activity.state.clip, initial);
            ExportService.current = job;
            activity.draw();
            String limit = Plan.size(initial.ceiling());
            assertNotNull(find(activity.root, TextView.class, activity.getString(R.string.export_detail, limit, 640, 360)));
            job.plan = initial.retry(32527825, 364344, 64000);
            job.pass++;
            ExportService.change.run();
            assertNotNull(find(activity.root, TextView.class, activity.getString(R.string.export_detail, limit, 512, 288)));
            assertNotNull(find(activity.root, TextView.class, "Menyesuaikan ukuran, percobaan 2"));
        } finally { ExportService.current = null; }
    }

    @Test public void rapidTabChangesKeepTheSameWindowAndLastPage() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).create()) {
            activity = controller.get();
            render("initial");
            LinearLayout original = activity.root;
            for (int tab : new int[]{1, 2, 0, 2, 3}) {
                activity.go(tab);
                assertSame(original, activity.root);
                assertTrue(((FrameLayout) original.getChildAt(0)).getChildCount() <= 2);
                render("tab" + tab);
            }
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
            assertEquals(1, ((FrameLayout) original.getChildAt(0)).getChildCount());
            assertEquals(1f, activity.scroll.getAlpha(), .01f);
            assertEquals(0f, activity.scroll.getTranslationX(), .01f);
            assertEquals(3, activity.state.tab);
            assertNotNull(find(activity.scroll, TextView.class, "Palet warna"));
        }
    }

    @Test public void navigateAndAdjustVideo() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).create()) {
            activity = controller.get();
            assertFalse(activity.dark);
            render("home");
            find(activity.root, TextView.class, "Lihat semua").performClick();
            assertEquals(1, activity.state.tab);
            render("presets");
            assertNotNull(find(activity.root, TextView.class, "Facebook Reels (iklan)"));
            activity.go(2);
            render("history");
            activity.go(3);
            find(activity.root, Switch.class, null).performClick();
            assertTrue(activity.dark);
            render("settings");
            activity.state.clip = new Clip(Uri.parse("content://media/1"), "Gunung.mp4", 80000000, 60000,
                    1920, 1080, true, null);
            activity.go(0);
            find(activity.root, SeekBar.class, null).setProgress(60);
            assertEquals(60, activity.state.reduction);
            assertNotNull(find(activity.root, TextView.class, "60%"));
            render("editor");
            find(activity.root, TextView.class, "Aplikasi").performClick();
            assertNotNull(find(activity.root, TextView.class, "20 MB"));
            find(activity.root, TextView.class, "Ukuran").performClick();
            assertEquals(2, activity.state.mode);
        }
    }
}
