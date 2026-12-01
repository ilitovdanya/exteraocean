package com.exteragram.messenger.deleted;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.ColoredImageSpan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;

/**
 * ExteraOcean: keeps messages that other people delete.
 *
 * Server deletions arrive as updateDeleteMessages (private chats and basic groups, ids are unique per account,
 * stored under key 0) and updateDeleteChannelMessages (channels/supergroups, stored under the channel dialog id).
 * Instead of erasing such messages we remember their ids here; the chat shows them dimmed with a trash icon.
 * Messages the user deletes himself are recorded in {@link #noteSelfDelete} and are erased as usual.
 */
public final class DeletedMessages {

    private static final DeletedMessages[] instances = new DeletedMessages[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long SELF_DELETE_TTL_MS = 10 * 60 * 1000L;
    public static final int DIMMED_ALPHA = 0xA6; // ~65%

    private static CharSequence trashIcon;

    private final int account;
    private final HashMap<Long, HashSet<Integer>> deleted = new HashMap<>();
    private final HashMap<Long, HashMap<Integer, Long>> selfDeleted = new HashMap<>();
    private SQLiteOpenHelper helper;
    private boolean loaded;

    public static DeletedMessages getInstance(int account) {
        DeletedMessages local = instances[account];
        if (local == null) {
            synchronized (DeletedMessages.class) {
                local = instances[account];
                if (local == null) {
                    instances[account] = local = new DeletedMessages(account);
                }
            }
        }
        return local;
    }

    private DeletedMessages(int account) {
        this.account = account;
    }

    public static boolean isEnabled() {
        return ExteraConfig.getSaveDeletedMessages();
    }

    /** Key under which a message id is stored: channel dialog id for channels, 0 otherwise. */
    public static long keyFor(MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null || messageObject.messageOwner.peer_id == null) {
            return 0;
        }
        long channelId = messageObject.messageOwner.peer_id.channel_id;
        return channelId != 0 ? -channelId : 0;
    }

    public static boolean isDeleted(MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null || messageObject.getId() <= 0
                || messageObject.scheduled || messageObject.isSponsored()) {
            return false;
        }
        return getInstance(messageObject.currentAccount).contains(keyFor(messageObject), messageObject.getId());
    }

    public static CharSequence getTrashIcon() {
        if (trashIcon == null) {
            SpannableStringBuilder sb = new SpannableStringBuilder("‍");
            ColoredImageSpan span = new ColoredImageSpan(R.drawable.ocean_deleted_trash);
            span.setTranslateX(-AndroidUtilities.dp(1));
            sb.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            trashIcon = sb;
        }
        return trashIcon;
    }

    public static int getTrashIconWidth() {
        return AndroidUtilities.dp(14);
    }

    public synchronized boolean contains(long key, int id) {
        ensureLoaded();
        HashSet<Integer> set = deleted.get(key);
        return set != null && set.contains(id);
    }

    /** Called before the user's own delete request so the echoed server update really erases the messages. */
    public synchronized void noteSelfDelete(long dialogId, ArrayList<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        ensureLoaded();
        long now = SystemClock.elapsedRealtime();
        long[] keys = dialogId < 0 ? new long[]{0, dialogId} : new long[]{0};
        for (long key : keys) {
            HashMap<Integer, Long> map = selfDeleted.get(key);
            if (map == null) {
                selfDeleted.put(key, map = new HashMap<>());
            }
            for (Integer id : ids) {
                if (id != null) {
                    map.put(id, now);
                }
            }
        }
        forget(keys, ids);
    }

    /**
     * Splits a server deletion: returns ids that must really be erased (deleted by this user),
     * the rest are remembered as "deleted by someone else" and kept in the chat.
     */
    public ArrayList<Integer> filterServerDeletion(long key, ArrayList<Integer> ids) {
        if (!isEnabled() || ids == null || ids.isEmpty()) {
            return ids;
        }
        ArrayList<Integer> erase = new ArrayList<>();
        ArrayList<Integer> keep = new ArrayList<>();
        synchronized (this) {
            ensureLoaded();
            long now = SystemClock.elapsedRealtime();
            HashMap<Integer, Long> mine = selfDeleted.get(key);
            if (mine != null) {
                Iterator<Map.Entry<Integer, Long>> it = mine.entrySet().iterator();
                while (it.hasNext()) {
                    if (now - it.next().getValue() > SELF_DELETE_TTL_MS) {
                        it.remove();
                    }
                }
            }
            HashSet<Integer> set = deleted.get(key);
            if (set == null) {
                deleted.put(key, set = new HashSet<>());
            }
            for (Integer id : ids) {
                if (id == null) {
                    continue;
                }
                if (mine != null && mine.containsKey(id)) {
                    erase.add(id);
                } else if (set.add(id)) {
                    keep.add(id);
                }
            }
        }
        if (!keep.isEmpty()) {
            persist(key, keep);
            final ArrayList<Integer> kept = keep;
            AndroidUtilities.runOnUIThread(() -> NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.oceanMessagesMarkedDeleted, key, kept));
        }
        return erase;
    }

    private void forget(long[] keys, ArrayList<Integer> ids) {
        boolean changed = false;
        for (long key : keys) {
            HashSet<Integer> set = deleted.get(key);
            if (set != null && set.removeAll(ids)) {
                changed = true;
            }
        }
        if (!changed) {
            return;
        }
        final ArrayList<Integer> copy = new ArrayList<>(ids);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getHelper().getWritableDatabase();
                db.beginTransaction();
                try {
                    for (long key : keys) {
                        for (Integer id : copy) {
                            db.delete("deleted", "k = ? AND mid = ?", new String[]{String.valueOf(key), String.valueOf(id)});
                        }
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private void persist(long key, ArrayList<Integer> ids) {
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getHelper().getWritableDatabase();
                db.beginTransaction();
                try {
                    long now = System.currentTimeMillis() / 1000;
                    for (Integer id : ids) {
                        ContentValues cv = new ContentValues();
                        cv.put("k", key);
                        cv.put("mid", id);
                        cv.put("date", now);
                        db.insertWithOnConflict("deleted", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        try (Cursor c = getHelper().getReadableDatabase().rawQuery("SELECT k, mid FROM deleted", null)) {
            while (c.moveToNext()) {
                long key = c.getLong(0);
                HashSet<Integer> set = deleted.get(key);
                if (set == null) {
                    deleted.put(key, set = new HashSet<>());
                }
                set.add(c.getInt(1));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private synchronized SQLiteOpenHelper getHelper() {
        if (helper == null) {
            helper = new SQLiteOpenHelper(ApplicationLoader.applicationContext, "ocean_deleted_" + account + ".db", null, 1) {
                @Override
                public void onCreate(SQLiteDatabase db) {
                    db.execSQL("CREATE TABLE deleted (k INTEGER NOT NULL, mid INTEGER NOT NULL, date INTEGER, PRIMARY KEY (k, mid))");
                }

                @Override
                public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
                }
            };
        }
        return helper;
    }
}
