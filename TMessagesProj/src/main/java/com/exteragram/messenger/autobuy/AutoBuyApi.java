package com.exteragram.messenger.autobuy;

import android.util.Base64;
import android.util.SparseArray;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_toncenter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/** Auto-buy of new shop gifts. The server buys and applies every limit, the client only edits the rules. */
public class AutoBuyApi {

    public static class Settings {
        public boolean enabled;
        public boolean limitedOnly;
        /** per copy, 0 is any price */
        public long maxPrice;
        public int maxCount;
        public long dailyLimit;
        public long reserve;
        /** own channel that receives the gifts, 0 is the profile */
        public long channelId;

        Settings copy() {
            final Settings s = new Settings();
            s.enabled = enabled;
            s.limitedOnly = limitedOnly;
            s.maxPrice = maxPrice;
            s.maxCount = maxCount;
            s.dailyLimit = dailyLimit;
            s.reserve = reserve;
            s.channelId = channelId;
            return s;
        }

        private static Settings parse(JSONObject o) throws Exception {
            final Settings s = new Settings();
            s.enabled = o.getBoolean("enabled");
            s.limitedOnly = "limited".equals(o.getString("scope"));
            s.maxPrice = o.getLong("max_price");
            s.maxCount = o.getInt("max_count");
            s.dailyLimit = o.getLong("daily_limit");
            s.reserve = o.getLong("reserve");
            s.channelId = o.getLong("channel_id");
            return s;
        }

        private String toJson() throws Exception {
            return new JSONObject()
                    .put("enabled", enabled).put("scope", limitedOnly ? "limited" : "all")
                    .put("max_price", maxPrice).put("max_count", maxCount).put("daily_limit", dailyLimit)
                    .put("reserve", reserve).put("channel_id", channelId).toString();
        }
    }

    public static class Gift {
        public String title;
        public long stars;
        public boolean limited;
        public int total;
        public TLRPC.Document document;
    }

    public static class Result {
        public Gift gift;
        public int count;
        public long stars, date;
        public String reason;
    }

    public static class Channel {
        public long id;
        public String title;
    }

    public static class Plan {
        public int months;
        public long stars;
    }

    public static class State {
        public Settings settings;
        public long balance, premiumUntil, spentToday, activeFrom, dailyMax;
        public int countMax;
        public final ArrayList<Result> results = new ArrayList<>();
        public final ArrayList<Channel> channels = new ArrayList<>();
        public final ArrayList<Gift> recent = new ArrayList<>();
        public final ArrayList<Plan> plans = new ArrayList<>();

        private static State parse(String json) throws Exception {
            final JSONObject o = new JSONObject(json);
            final State s = new State();
            s.settings = Settings.parse(o.getJSONObject("settings"));
            s.balance = o.getLong("balance");
            s.premiumUntil = o.getLong("premium_until");
            s.spentToday = o.getLong("spent_today");
            s.activeFrom = o.optLong("active_from");
            s.dailyMax = o.getLong("daily_max");
            s.countMax = o.getInt("count_max");

            final HashMap<String, Gift> gifts = new HashMap<>();
            final JSONObject giftsJson = o.getJSONObject("gifts");
            for (java.util.Iterator<String> it = giftsJson.keys(); it.hasNext(); ) {
                final String id = it.next();
                final JSONObject g = giftsJson.getJSONObject(id);
                final Gift gift = new Gift();
                gift.title = g.getString("title");
                gift.stars = g.getLong("stars");
                gift.limited = g.getBoolean("limited");
                gift.total = g.getInt("total");
                gift.document = document(g.optString("doc"));
                gifts.put(id, gift);
            }
            final JSONArray recent = array(o, "recent");
            for (int i = 0; i < recent.length(); i++) {
                final Gift gift = gifts.get(recent.getString(i));
                if (gift != null) s.recent.add(gift);
            }
            final JSONArray results = array(o, "results");
            for (int i = 0; i < results.length(); i++) {
                final JSONObject r = results.getJSONObject(i);
                final Result result = new Result();
                result.gift = gifts.get(String.valueOf(r.getLong("gift_id")));
                result.count = r.getInt("count");
                result.stars = r.getLong("stars");
                result.date = r.getLong("date");
                result.reason = r.optString("reason");
                if (result.gift != null) s.results.add(result);
            }
            final JSONArray channels = array(o, "channels");
            for (int i = 0; i < channels.length(); i++) {
                final Channel channel = new Channel();
                channel.id = channels.getJSONObject(i).getLong("id");
                channel.title = channels.getJSONObject(i).getString("title");
                s.channels.add(channel);
            }
            final JSONArray plans = array(o, "plans");
            for (int i = 0; i < plans.length(); i++) {
                final Plan plan = new Plan();
                plan.months = plans.getJSONObject(i).getInt("months");
                plan.stars = plans.getJSONObject(i).getLong("stars");
                s.plans.add(plan);
            }
            java.util.Collections.sort(s.plans, (a, b) -> b.months - a.months);
            return s;
        }

        private static JSONArray array(JSONObject o, String name) {
            final JSONArray array = o.optJSONArray(name);
            return array == null ? new JSONArray() : array;
        }

        private static TLRPC.Document document(String base64) {
            if (base64 == null || base64.isEmpty()) return null;
            try {
                final SerializedData data = new SerializedData(Base64.decode(base64, Base64.DEFAULT));
                final TLRPC.Document document = TLRPC.Document.TLdeserialize(data, data.readInt32(false), false);
                data.cleanup();
                return document;
            } catch (Exception e) {
                FileLog.e(e);
                return null;
            }
        }
    }

    /** The last known state, so that the screen opens filled in. */
    private static final SparseArray<State> cache = new SparseArray<>();
    private static final SparseArray<Long> cacheOwner = new SparseArray<>();

    static State cached(int account, long userId) {
        final Long owner = cacheOwner.get(account);
        return owner != null && owner == userId ? cache.get(account) : null;
    }

    static void load(int account, long userId, Utilities.Callback2<State, String> done) {
        call(account, userId, "autobuy", null, done);
    }

    static void save(int account, long userId, Settings settings, Utilities.Callback2<State, String> done) {
        try {
            call(account, userId, "autobuy_save", settings.toJson(), done);
        } catch (Exception e) {
            FileLog.e(e);
            done.run(null, "");
        }
    }

    /** nonce makes a repeated request harmless: the server charges once per nonce. */
    static void buyPremium(int account, long userId, int months, String nonce, Utilities.Callback2<State, String> done) {
        call(account, userId, "premium_buy", "{\"months\":" + months + ",\"nonce\":\"" + nonce + "\"}", done);
    }

    private static void call(int account, long userId, String method, String payload, Utilities.Callback2<State, String> done) {
        final TL_toncenter.performApiRequest request = new TL_toncenter.performApiRequest();
        request.post = payload != null;
        request.endpoint = "oceangram/" + method;
        request.payload = payload;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
            State state = null;
            String code = error == null ? "" : error.text == null ? "" : error.text;
            if (response instanceof TL_toncenter.apiResponse) {
                try {
                    state = State.parse(((TL_toncenter.apiResponse) response).response.data);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            final State result = state;
            AndroidUtilities.runOnUIThread(() -> {
                if (result != null) {
                    cache.put(account, result);
                    cacheOwner.put(account, userId);
                }
                done.run(result, code);
            });
        });
    }

    public static String tr(String ru, String en) {
        final Locale locale = LocaleController.getInstance().getCurrentLocale();
        final String lang = locale == null ? "" : locale.getLanguage();
        return "ru".equals(lang) || "uk".equals(lang) || "be".equals(lang) || "kk".equals(lang) ? ru : en;
    }

    static String errorText(String code) {
        if (code.contains("BALANCE_TOO_LOW")) return tr("Не хватает звёзд", "Not enough Stars");
        if (code.contains("PREMIUM_ACCOUNT_REQUIRED")) return tr("Нужен Premium", "Premium is required");
        if (code.contains("PREMIUM_SUB_ACTIVE")) return tr("Premium у вас уже есть", "You already have Premium");
        if (code.contains("INPUT_REQUEST_INVALID")) return tr("Автопокупка скоро заработает, загляните чуть позже", "Auto-buy is coming soon, check back later");
        return tr("Не получилось. Проверьте интернет и попробуйте ещё раз", "That didn't work. Check your connection and try again");
    }
}
