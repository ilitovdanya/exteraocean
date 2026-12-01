package com.exteragram.messenger.frames;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ExteraOcean avatar frames: catalog, purchases and drawing.
 * Server: https://oceangram.pro/frames (service /opt/exteraocean-frames on the VPS).
 * A frame PNG is 1024x1024 with the avatar circle centred, diameter 540 (AVATAR_RATIO).
 */
public final class AvatarFrames {

    public static final String BASE = "https://oceangram.pro/frames/";
    public static final float AVATAR_RATIO = 540f / 1024f;
    private static final long EQUIPPED_TTL = 120_000;
    private static final long CODE_SENDER = 777000;
    private static final Pattern CODE_PATTERN = Pattern.compile("Код ExteraOcean для магазина рамок:\\s*(\\d{6})");

    public interface Callback<T> {
        void run(T result, String error);
    }

    // ---------- state ----------
    private static final Object lock = new Object();
    private static final HashMap<Long, Integer> equipped = new HashMap<>();
    private static final HashMap<Integer, String> images = new HashMap<>();
    private static long equippedAt;
    private static boolean equippedLoading;

    private static final LruCache<String, Bitmap> bitmaps = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final HashSet<String> bitmapsLoading = new HashSet<>();
    private static final WeakHashMap<View, Boolean> views = new WeakHashMap<>();
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final RectF rect = new RectF();

    private AvatarFrames() {
    }

    // ---------- drawing ----------

    /** Draws the frame of {@code userId} around {@code avatar} (call right after avatar.draw). */
    public static void draw(Canvas canvas, long userId, ImageReceiver avatar, View parent) {
        if (userId <= 0 || avatar == null) {
            return;
        }
        draw(canvas, userId, avatar.getCenterX(), avatar.getCenterY(), avatar.getImageWidth(), avatar.getAlpha(), parent);
    }

    public static void draw(Canvas canvas, MessageObject messageObject, ImageReceiver avatar, View parent) {
        if (messageObject == null) {
            return;
        }
        draw(canvas, messageObject.getFromChatId(), avatar, parent);
    }

    public static void draw(Canvas canvas, long userId, float cx, float cy, float avatarSize, float alpha, View parent) {
        if (userId <= 0 || avatarSize <= 0) {
            return;
        }
        if (parent != null) {
            synchronized (lock) {
                views.put(parent, Boolean.TRUE);
            }
        }
        checkEquipped();
        Integer frameId;
        synchronized (lock) {
            frameId = equipped.get(userId);
        }
        if (frameId == null) {
            return;
        }
        drawFrame(canvas, frameId, cx, cy, avatarSize, alpha, parent);
    }

    /** Draws a frame by id (shop previews). Returns false while the image is loading. */
    public static boolean drawFrame(Canvas canvas, int frameId, float cx, float cy, float avatarSize, float alpha, View parent) {
        String image;
        synchronized (lock) {
            image = images.get(frameId);
        }
        if (image == null) {
            return false;
        }
        Bitmap bitmap = getBitmap(image, parent);
        if (bitmap == null) {
            return false;
        }
        float size = avatarSize / AVATAR_RATIO;
        rect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
        paint.setAlpha((int) (255 * Math.max(0f, Math.min(1f, alpha))));
        canvas.drawBitmap(bitmap, null, rect, paint);
        return true;
    }

    public static Integer getEquipped(long userId) {
        synchronized (lock) {
            return equipped.get(userId);
        }
    }

    // ---------- equipped map ----------

    public static void checkEquipped() {
        long now = System.currentTimeMillis();
        synchronized (lock) {
            if (equippedLoading || now - equippedAt < EQUIPPED_TTL) {
                return;
            }
            equippedLoading = true;
        }
        Utilities.globalQueue.postRunnable(() -> {
            boolean changed = false;
            try {
                JSONObject j = new JSONObject(http("GET", "api/equipped", null, null));
                JSONObject m = j.optJSONObject("m");
                JSONObject img = j.optJSONObject("img");
                HashMap<Long, Integer> eq = new HashMap<>();
                if (m != null) {
                    for (java.util.Iterator<String> it = m.keys(); it.hasNext(); ) {
                        String k = it.next();
                        eq.put(Long.parseLong(k), m.getInt(k));
                    }
                }
                HashMap<Integer, String> im = new HashMap<>();
                if (img != null) {
                    for (java.util.Iterator<String> it = img.keys(); it.hasNext(); ) {
                        String k = it.next();
                        im.put(Integer.parseInt(k), img.getString(k));
                    }
                }
                synchronized (lock) {
                    changed = !eq.equals(equipped) || !im.equals(images);
                    equipped.clear();
                    equipped.putAll(eq);
                    images.putAll(im);
                    equippedAt = System.currentTimeMillis();
                }
            } catch (Throwable e) {
                FileLog.e(e);
                synchronized (lock) {
                    equippedAt = System.currentTimeMillis() - EQUIPPED_TTL + 30_000; // retry in 30 s
                }
            } finally {
                synchronized (lock) {
                    equippedLoading = false;
                }
            }
            if (changed) {
                AndroidUtilities.runOnUIThread(AvatarFrames::invalidateViews);
            }
        });
    }

    public static void forceRefresh() {
        synchronized (lock) {
            equippedAt = 0;
        }
        checkEquipped();
    }

    static void setLocalEquipped(long userId, Integer frameId) {
        synchronized (lock) {
            if (frameId == null) {
                equipped.remove(userId);
            } else {
                equipped.put(userId, frameId);
            }
        }
        invalidateViews();
    }

    static void putImage(int frameId, String image) {
        synchronized (lock) {
            images.put(frameId, image);
        }
    }

    private static void invalidateViews() {
        ArrayList<View> list;
        synchronized (lock) {
            list = new ArrayList<>(views.keySet());
        }
        for (View v : list) {
            if (v != null) {
                v.invalidate();
            }
        }
    }

    // ---------- bitmaps ----------

    private static Bitmap getBitmap(String image, View parent) {
        Bitmap b = bitmaps.get(image);
        if (b != null) {
            return b;
        }
        if (parent != null) {
            synchronized (lock) {
                views.put(parent, Boolean.TRUE);
            }
        }
        synchronized (lock) {
            if (!bitmapsLoading.add(image)) {
                return null;
            }
        }
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap loaded = null;
            try {
                File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), "ocean_frames");
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                File file = new File(dir, image.replaceAll("[^A-Za-z0-9._-]", "_"));
                if (!file.exists() || file.length() == 0) {
                    byte[] data = httpBytes(BASE + image);
                    File tmp = new File(dir, file.getName() + ".tmp");
                    try (OutputStream os = new FileOutputStream(tmp)) {
                        os.write(data);
                    }
                    tmp.renameTo(file);
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2; // 512x512 is enough for any avatar size
                loaded = BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final Bitmap result = loaded;
            AndroidUtilities.runOnUIThread(() -> {
                synchronized (lock) {
                    bitmapsLoading.remove(image);
                }
                if (result != null) {
                    bitmaps.put(image, result);
                    invalidateViews();
                }
            });
        });
        return null;
    }

    // ---------- account token ----------

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("ocean_frames", Context.MODE_PRIVATE);
    }

    static String getToken(int account) {
        long uid = UserConfig.getInstance(account).getClientUserId();
        return prefs().getString("token_" + uid, null);
    }

    static void clearToken(int account) {
        long uid = UserConfig.getInstance(account).getClientUserId();
        prefs().edit().remove("token_" + uid).apply();
    }

    /**
     * Makes sure this account has a frames token. The server sends a one-time code from the service
     * account (777000); we read it from the incoming message, confirm it and delete that message.
     */
    static void ensureToken(int account, Callback<String> callback) {
        String saved = getToken(account);
        if (saved != null) {
            callback.run(saved, null);
            return;
        }
        final long uid = UserConfig.getInstance(account).getClientUserId();
        final NotificationCenter nc = NotificationCenter.getInstance(account);
        final boolean[] done = {false};
        final NotificationCenter.NotificationCenterDelegate[] holder = new NotificationCenter.NotificationCenterDelegate[1];
        final Runnable[] timeout = new Runnable[1];
        final Callback<String> finish = (token, error) -> {
            if (done[0]) {
                return;
            }
            done[0] = true;
            nc.removeObserver(holder[0], NotificationCenter.didReceiveNewMessages);
            AndroidUtilities.cancelRunOnUIThread(timeout[0]);
            callback.run(token, error);
        };
        holder[0] = (id, acc, args) -> {
            if (id != NotificationCenter.didReceiveNewMessages || done[0] || args.length < 2) {
                return;
            }
            long dialogId = (Long) args[0];
            if (dialogId != CODE_SENDER) {
                return;
            }
            @SuppressWarnings("unchecked")
            ArrayList<MessageObject> list = (ArrayList<MessageObject>) args[1];
            for (MessageObject mo : list) {
                CharSequence text = mo.messageOwner != null ? mo.messageOwner.message : null;
                if (text == null) {
                    continue;
                }
                Matcher matcher = CODE_PATTERN.matcher(text);
                if (!matcher.find()) {
                    continue;
                }
                final String code = matcher.group(1);
                final int messageId = mo.getId();
                Utilities.globalQueue.postRunnable(() -> {
                    String token = null, error = null;
                    try {
                        JSONObject body = new JSONObject().put("user_id", String.valueOf(uid)).put("code", code);
                        JSONObject r = new JSONObject(http("POST", "api/auth/verify", body.toString(), null));
                        if (r.optBoolean("ok")) {
                            token = r.getString("token");
                            prefs().edit().putString("token_" + uid, token).apply();
                        } else {
                            error = r.optString("error", "AUTH_FAILED");
                        }
                    } catch (Throwable e) {
                        error = "NETWORK";
                    }
                    final String t = token, err = error;
                    AndroidUtilities.runOnUIThread(() -> {
                        // hide the code message: it was meant only for the app
                        ArrayList<Integer> ids = new ArrayList<>();
                        ids.add(messageId);
                        MessagesController.getInstance(account).deleteMessages(ids, null, null, CODE_SENDER, 0, false, 0);
                        finish.run(t, err);
                    });
                });
                return;
            }
        };
        nc.addObserver(holder[0], NotificationCenter.didReceiveNewMessages);
        timeout[0] = () -> finish.run(null, "TIMEOUT");
        AndroidUtilities.runOnUIThread(timeout[0], 90_000);
        Utilities.globalQueue.postRunnable(() -> {
            String error = null;
            try {
                JSONObject r = new JSONObject(http("POST", "api/auth/start", new JSONObject().put("user_id", String.valueOf(uid)).toString(), null));
                if (!r.optBoolean("ok")) {
                    error = r.optString("error", "AUTH_FAILED");
                }
            } catch (Throwable e) {
                error = "NETWORK";
            }
            if (error != null) {
                final String err = error;
                AndroidUtilities.runOnUIThread(() -> finish.run(null, err));
            }
        });
    }

    // ---------- API ----------

    /** Runs an authorized API call on a background thread; result on the UI thread. */
    static void call(int account, String method, String path, JSONObject body, Callback<JSONObject> callback) {
        ensureToken(account, (token, error) -> {
            if (token == null) {
                callback.run(null, error);
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                JSONObject res = null;
                String err = null;
                try {
                    res = new JSONObject(http(method, path, body != null ? body.toString() : null, token));
                    if (!res.optBoolean("ok")) {
                        err = res.optString("error", "ERROR");
                        if ("AUTH_REQUIRED".equals(err)) {
                            clearToken(account);
                        }
                    }
                } catch (Throwable e) {
                    err = "NETWORK";
                }
                final JSONObject r = res;
                final String e2 = err;
                AndroidUtilities.runOnUIThread(() -> callback.run(e2 == null ? r : null, e2));
            });
        });
    }

    static void catalog(Callback<JSONArray> callback) {
        Utilities.globalQueue.postRunnable(() -> {
            JSONArray arr = null;
            String err = null;
            try {
                JSONObject j = new JSONObject(http("GET", "api/catalog", null, null));
                arr = j.getJSONArray("frames");
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject f = arr.getJSONObject(i);
                    putImage(f.getInt("id"), f.getString("image"));
                }
            } catch (Throwable e) {
                err = "NETWORK";
            }
            final JSONArray a = arr;
            final String e2 = err;
            AndroidUtilities.runOnUIThread(() -> callback.run(a, e2));
        });
    }

    // ---------- http ----------

    static String http(String method, String path, String body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(20_000);
        c.setRequestMethod(method);
        c.setRequestProperty("Accept", "application/json");
        if (token != null) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = c.getResponseCode();
        InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String s = is == null ? "{}" : new String(readAll(is), StandardCharsets.UTF_8);
        c.disconnect();
        return s;
    }

    private static byte[] httpBytes(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        if (c.getResponseCode() != 200) {
            throw new IllegalStateException("http " + c.getResponseCode());
        }
        try (InputStream is = c.getInputStream()) {
            return readAll(is);
        } finally {
            c.disconnect();
        }
    }

    private static byte[] readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        is.close();
        return bos.toByteArray();
    }
}
