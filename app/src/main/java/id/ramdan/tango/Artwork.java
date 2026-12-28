package id.ramdan.tango;

import android.content.Context;
import android.graphics.*;
import androidx.core.graphics.PathParser;
import android.view.View;
import java.util.Random;

final class Artwork extends View {
    private static final String[] SHAPES = {
        "M8 3H5Q3 3 3 5V8 M16 3H19Q21 3 21 5V8 M3 16V19Q3 21 5 21H8 M21 16V19Q21 21 19 21H16 M10 8L16 12L10 16Z",
        "M4 6H9 M13 6H20 M4 12H13 M17 12H20 M4 18H7 M11 18H20 M9 4V8 M17 10V14 M7 16V20",
        "M3 5V10H8 M3 10A9 9 0 1 1 4 17 M12 7V12L15 14",
        "M9 4L10 2H14L15 4L17 5L19 5L21 8L20 11V13L21 16L19 19L17 19L15 20L14 22H10L9 20L7 19L5 19L3 16L4 13V11L3 8L5 5L7 5Z M15.5 12A3.5 3.5 0 1 1 8.5 12A3.5 3.5 0 1 1 15.5 12",
        "M20 14A8.7 8.7 0 0 1 10 4A8.4 8.4 0 1 0 20 14Z",
        "M12 2V4 M12 20V22 M2 12H4 M20 12H22 M5 5L6 6 M18 18L19 19 M5 19L6 18 M18 6L19 5 M17 12A5 5 0 1 1 7 12A5 5 0 1 1 17 12",
        "M9 6L15 12L9 18",
        "M12 5V19 M5 12H19",
        "M5 12H19 M12 5L5 12L12 19",
        "M4 13L9 18L20 6",
        "M3 5H21V19H3Z M3 5L12 13L21 5",
        "M2 18Q0 12 5 5L10 4L11 6H13L14 4L19 5Q24 12 22 18L17 20L15 17Q12 18 9 17L7 20Z M8 10A1.7 2.2 0 1 0 8.1 10Z M16 10A1.7 2.2 0 1 0 16.1 10Z",
        "M2 12A10 10 0 1 1 12 22L9 21L5 22V19Q2 17 2 12Z M5 15L11 9L14 11L19 8L13 15L10 13Z",
        "M21 12A9 9 0 1 0 10 21V15H7V12H10V10Q10 5 16 7V9Q13 9 13 11V12H16L15 15H13V21Q20 20 21 12Z",
        "M2 11L22 3L18 21L10 15L18 7L8 14Z",
        "M3 5H21V19H3Z M8 5V19 M16 5V19 M3 10H8 M16 10H21 M3 15H8 M16 15H21",
        "M21 8V3 M21 8H16 M3 16V21 M3 16H8 M21 8A10 10 0 0 0 4 6 M3 16A10 10 0 0 0 20 18"
    };
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path;
    private static Bitmap landscape;
    private final RectF bounds = new RectF();
    private final Path clip = new Path();

    public Artwork(Context context) { this(context, -1, 0); }

    Artwork(Context c, int index, int color) {
        super(c);
        path = index < 0 ? null : PathParser.createPathFromPathData(SHAPES[index]);
        ink.setColor(color);
        if (path != null) path.setFillType(Path.FillType.EVEN_ODD);
        ink.setStyle(index >= 11 && index <= 14 ? Paint.Style.FILL : Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeWidth(1.85f);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (path != null) {
            canvas.scale(getWidth() / 24f, getHeight() / 24f);
            canvas.drawPath(path, ink);
            return;
        }
        if (landscape == null || landscape.getHeight() != Math.max(460, 960 * getHeight() / getWidth())) landscape = ridge();
        bounds.set(0, 0, getWidth(), getHeight());
        float radius = 26 * getResources().getDisplayMetrics().density;
        clip.rewind();
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawBitmap(landscape, null, bounds, null);
    }

    private Bitmap ridge() {
        int w = 960, h = Math.max(460, 960 * getHeight() / getWidth());
        Bitmap image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(image);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 0, h * .58f, 0xff8a8c8f, 0xffeeeeec, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(0xfffaf9f5);
        c.drawCircle(671, h * .29f, 77, paint);
        Random random = new Random(1207);
        float[][] lines = {
            {.36f,.32f,.39f,.4f,.34f,.39f,.44f,.46f,.39f,.41f,.34f,.27f,.30f},
            {.29f,.34f,.39f,.48f,.44f,.49f,.52f,.43f,.47f,.42f,.39f,.34f,.31f},
            {.43f,.42f,.5f,.52f,.56f,.59f,.52f,.54f,.48f,.41f,.43f,.35f,.32f},
            {.35f,.41f,.47f,.53f,.56f,.61f,.65f,.63f,.59f,.55f,.52f,.49f,.45f},
            {.58f,.59f,.62f,.68f,.7f,.69f,.64f,.56f,.54f,.45f,.43f,.37f,.31f},
            {.44f,.5f,.55f,.57f,.62f,.66f,.71f,.73f,.71f,.66f,.67f,.61f,.58f}
        };
        int[] shade = {185,149,112,80,52,26};
        for (int k = 0; k < lines.length; k++) {
            Path ridge = new Path();
            ridge.moveTo(0, h);
            float jitter = 0;
            for (int x = 0; x < w; x++) {
                int i = x / 80;
                float fraction = (x % 80) / 80f;
                jitter = jitter * .92f + (random.nextFloat() - .5f) * 5;
                float y = h * (lines[k][i] * (1 - fraction) + lines[k][i + 1] * fraction);
                ridge.lineTo(x, y + jitter + (float)Math.sin(x * .07 + k) * 3);
            }
            ridge.lineTo(w, h);
            ridge.close();
            int v = shade[k];
            paint.setColor(Color.rgb(v, v + 1, v + 3));
            c.drawPath(ridge, paint);
        }
        paint.setColor(0xff343434);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.8f);
        for (float[] bird : new float[][]{{269,.26f,18},{313,.21f,12},{345,.27f,9}}) {
            float x = bird[0], y = bird[1] * h, s = bird[2];
            Path wings = new Path();
            wings.moveTo(x-s, y-4);
            wings.quadTo(x-4, y-4, x, y+5);
            wings.quadTo(x+4, y-3, x+s, y-9);
            c.drawPath(wings, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, h*.44f, 0, h, 0x00121214, 0xff101012, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            image.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) row[x] += (random.nextInt(11)-5) * 0x10101;
            image.setPixels(row, 0, w, 0, y, w, 1);
        }
        return image;
    }
}
