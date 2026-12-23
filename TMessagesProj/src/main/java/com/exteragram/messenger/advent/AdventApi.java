package com.exteragram.messenger.advent;

import android.net.Uri;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;

/** Advent calendar backend. Amounts and dates are decided by the server, the client only shows them. */
public class AdventApi {

    private static final String BASE = "https://oceangram.pro/advent/api/";
    /** Any mini app bot of ours works: only the server-signed identity is taken from its web view. */
    private static final String BOT = "OceanGiveawayBot";

    private static final int SHOW_FROM = 1798059600; // 24 Dec 2026 00:00 MSK
    private static final int SHOW_UNTIL = 1799010000; // 4 Jan 2027 00:00 MSK

    public static boolean isShown(int account) {
        final int now = ConnectionsManager.getInstance(account).getCurrentTime();
        return now >= SHOW_FROM && now < SHOW_UNTIL
                && UserConfig.getInstance(account).isClientActivated()
                && !MessagesController.getInstance(account).isFrozen();
    }

    public static class Day {
        public int day, month;
        public boolean special;
        public int amount;
        public String state;
    }

    public static class State {
        public Day[] days;
        public boolean enabled, canClaim;
        public int claimed, now, nextAt, amount;
        public String refused, today;

        static State parse(JSONObject o) throws Exception {
            final State s = new State();
            s.enabled = o.getBoolean("enabled");
            s.canClaim = o.getBoolean("can_claim");
            s.claimed = o.getInt("claimed");
            s.now = o.getInt("now");
            s.nextAt = o.getInt("next_at");
            s.amount = o.optInt("amount");
            s.refused = o.getString("refused");
            s.today = o.getString("today");
            final JSONArray days = o.getJSONArray("days");
            s.days = new Day[days.length()];
            for (int i = 0; i < s.days.length; ++i) {
                final JSONObject d = days.getJSONObject(i);
                final Day day = s.days[i] = new Day();
                final String[] date = d.getString("date").split("-");
                day.month = Integer.parseInt(date[1]);
                day.day = Integer.parseInt(date[2]);
                day.special = d.getBoolean("special");
                day.amount = d.getInt("amount");
                day.state = d.getString("state");
            }
            return s;
        }
    }

    private static final class Auth {
        String init;
        long time;
    }

    private static final HashMap<Long, Auth> auths = new HashMap<>();

    public static void load(int account, Utilities.Callback2<State, String> done) {
        call(account, "state", true, done);
    }

    public static void claim(int account, Utilities.Callback2<State, String> done) {
        call(account, "claim", true, done);
    }

    private static void call(int account, String method, boolean retry, Utilities.Callback2<State, String> done) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        authorize(account, userId, init -> {
            if (init == null) {
                done.run(null, "network");
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                State state = null;
                String error = null;
                try {
                    final JSONObject o = post(method, new JSONObject().put("init", init));
                    if (o.optBoolean("ok")) state = State.parse(o);
                    else error = o.optString("error", "internal");
                } catch (Exception e) {
                    FileLog.e(e);
                    error = "network";
                }
                final State result = state;
                final String failure = error;
                AndroidUtilities.runOnUIThread(() -> {
                    if (retry && failure != null && failure.startsWith("auth")) {
                        auths.remove(userId);
                        call(account, method, false, done);
                        return;
                    }
                    done.run(result, failure);
                });
            });
        });
    }

    private static void authorize(int account, long userId, Utilities.Callback<String> done) {
        final Auth cached = auths.get(userId);
        if (cached != null && System.currentTimeMillis() - cached.time < 45 * 60 * 1000L) {
            done.run(cached.init);
            return;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        controller.getUserNameResolver().resolve(BOT, botId -> {
            if (botId == null || controller.getUser(botId) == null) {
                done.run(null);
                return;
            }
            final TLRPC.TL_messages_requestMainWebView req = new TLRPC.TL_messages_requestMainWebView();
            req.bot = controller.getInputUser(botId);
            req.peer = controller.getInputPeer(botId);
            req.platform = "android";
            req.start_param = "advent";
            req.flags |= 2;
            ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                String init = null;
                if (response instanceof TLRPC.TL_webViewResultUrl) {
                    init = Uri.parse(((TLRPC.TL_webViewResultUrl) response).url).getQueryParameter("tgWebAppData");
                }
                if (TextUtils.isEmpty(init)) {
                    done.run(null);
                    return;
                }
                final Auth auth = new Auth();
                auth.init = init;
                auth.time = System.currentTimeMillis();
                auths.put(userId, auth);
                done.run(init);
            }));
        });
    }

    private static JSONObject post(String method, JSONObject body) throws Exception {
        final HttpURLConnection c = (HttpURLConnection) new URL(BASE + method).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            final ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream()) {
                final byte[] buffer = new byte[4096];
                for (int n; in != null && (n = in.read(buffer)) > 0; ) data.write(buffer, 0, n);
            }
            return new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }

    static String tr(String ru, String en) {
        final Locale locale = LocaleController.getInstance().getCurrentLocale();
        final String lang = locale == null ? "" : locale.getLanguage();
        return "ru".equals(lang) || "uk".equals(lang) || "be".equals(lang) || "kk".equals(lang) ? ru : en;
    }

    static String errorText(String code) {
        if ("frozen".equals(code)) return tr("Аккаунт заморожен, подарки недоступны", "Your account is frozen, gifts are unavailable");
        if ("new_account".equals(code)) return tr("Подарки доступны аккаунтам, созданным до 25 декабря", "Gifts are for accounts created before December 25");
        if ("closed".equals(code)) return tr("Сейчас подарки не выдаются", "Gifts are not available right now");
        if ("slow_down".equals(code)) return tr("Слишком часто, подожди минуту", "Too many attempts, wait a minute");
        return tr("Не получилось связаться с сервером. Проверь интернет и попробуй ещё раз", "Couldn't reach the server. Check your connection and try again");
    }
}
