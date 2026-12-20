package org.telegram.messenger.fork;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flags the cached messages and conversations the server deleted but the app keeps. The messages
 * stay in the stock tables. Writes run on the storage queue, reads on any thread.
 */
public final class DeletedArchive {

    private static final int IN_BOX = 1;
    /** Only the media expired; the message itself is still on the server. */
    public static final int MEDIA_ONLY = 2;

    private static final DeletedArchive[] instances = new DeletedArchive[UserConfig.MAX_ACCOUNT_COUNT];

    static {
        for (int account = 0; account < instances.length; account++) {
            instances[account] = new DeletedArchive();
        }
    }

    public static DeletedArchive of(int account) {
        return instances[account];
    }

    public static boolean enabled() {
        return SharedConfig.keepDeletedMessages;
    }

    public static ArrayList<Integer> remaining(ArrayList<Integer> messageIds, Collection<Integer> kept) {
        if (kept == null || kept.isEmpty()) {
            return messageIds;
        }
        Set<Integer> keptIds = new HashSet<>(kept);
        ArrayList<Integer> rest = new ArrayList<>(messageIds.size());
        for (int messageId : messageIds) {
            if (!keptIds.contains(messageId)) {
                rest.add(messageId);
            }
        }
        return rest;
    }

    /** Condition that leaves kept messages out of a DELETE on a table with uid and mid columns. */
    public static String exceptKept(String table) {
        return " AND NOT EXISTS (SELECT 1 FROM deleted_messages AS kept WHERE kept.uid = " + table + ".uid AND kept.mid = " + table + ".mid)";
    }

    /** Condition for the messages of a table with uid and mid columns that are still on the server. */
    public static String onlyLive(String table) {
        return " AND NOT EXISTS (SELECT 1 FROM deleted_messages AS kept WHERE kept.uid = " + table + ".uid AND kept.mid = " + table + ".mid AND (kept.box & " + MEDIA_ONLY + ") = 0)";
    }

    private final ConcurrentHashMap<Long, ConcurrentHashMap<Integer, Integer>> chats = new ConcurrentHashMap<>();
    private final Set<Integer> boxIds = ConcurrentHashMap.newKeySet();

    public boolean hasKeptMessages() {
        return !chats.isEmpty();
    }

    public boolean hasKeptMessages(long dialogId) {
        return chats.containsKey(dialogId);
    }

    public boolean isKept(long dialogId, int messageId) {
        return kindOf(dialogId, messageId) != null || isDeleted(dialogId, messageId);
    }

    /** A kept message the server no longer has, so no request may name it. */
    public boolean isDeleted(long dialogId, int messageId) {
        Integer kind = kindOf(dialogId, messageId);
        return kind != null && (kind & MEDIA_ONLY) == 0;
    }

    public boolean isDeletedInBox(int messageId) {
        return boxIds.contains(messageId);
    }

    public boolean isMediaOnly(long dialogId, int messageId) {
        Integer kind = kindOf(dialogId, messageId);
        return kind != null && (kind & MEDIA_ONLY) != 0;
    }

    private Integer kindOf(long dialogId, int messageId) {
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        return kinds == null ? null : kinds.get(messageId);
    }

    private static void createTables(SQLiteDatabase database) throws SQLiteException {
        database.executeFast("CREATE TABLE IF NOT EXISTS deleted_messages(uid INTEGER, mid INTEGER, box INTEGER, PRIMARY KEY(uid, mid))").stepThis().dispose();
    }

    public void open(SQLiteDatabase database) throws SQLiteException {
        createTables(database);
        reset();
        SQLiteCursor cursor = database.queryFinalized("SELECT uid, mid, box FROM deleted_messages");
        try {
            while (cursor.next()) {
                add(cursor.longValue(0), cursor.intValue(2), cursor.intValue(1));
            }
        } finally {
            cursor.dispose();
        }
    }

    /** Writes the flags in memory to a database rebuilt without them. */
    public void save(SQLiteDatabase database) throws SQLiteException {
        createTables(database);
        SQLitePreparedStatement state = database.executeFast("REPLACE INTO deleted_messages VALUES(?, ?, ?)");
        try {
            for (Map.Entry<Long, ConcurrentHashMap<Integer, Integer>> chat : chats.entrySet()) {
                for (Map.Entry<Integer, Integer> message : chat.getValue().entrySet()) {
                    write(state, chat.getKey(), message.getValue(), message.getKey());
                }
            }
        } finally {
            state.dispose();
        }
    }

    public void reset() {
        chats.clear();
        boxIds.clear();
    }

    /** A deletion overrides what was known about a message; {@link #MEDIA_ONLY} and {@link #WITH_CHAT} do not. */
    public void keep(SQLiteDatabase database, long dialogId, boolean box, int kind, Collection<Integer> messageIds) throws SQLiteException {
        SQLitePreparedStatement state = database.executeFast("REPLACE INTO deleted_messages VALUES(?, ?, ?)");
        try {
            for (int messageId : messageIds) {
                if (kind != 0 && kindOf(dialogId, messageId) != null) {
                    continue;
                }
                int flags = box ? kind | IN_BOX : kind;
                write(state, dialogId, flags, messageId);
                add(dialogId, flags, messageId);
            }
        } finally {
            state.dispose();
        }
    }

    private static void write(SQLitePreparedStatement state, long dialogId, int flags, int messageId) throws SQLiteException {
        state.requery();
        state.bindLong(1, dialogId);
        state.bindInteger(2, messageId);
        state.bindInteger(3, flags);
        state.step();
    }

    public void forget(SQLiteDatabase database, long dialogId, Collection<Integer> messageIds) throws SQLiteException {
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        if (kinds == null) {
            return;
        }
        for (int messageId : messageIds) {
            Integer flags = kinds.remove(messageId);
            if (flags != null) {
                if ((flags & IN_BOX) != 0) {
                    boxIds.remove(messageId);
                }
                database.executeFast("DELETE FROM deleted_messages WHERE uid = " + dialogId + " AND mid = " + messageId).stepThis().dispose();
            }
        }
        if (kinds.isEmpty()) {
            chats.remove(dialogId);
        }
    }

    public void forgetChat(SQLiteDatabase database, long dialogId) throws SQLiteException {
        ConcurrentHashMap<Integer, Integer> kinds = chats.remove(dialogId);
        if (kinds != null) {
            for (Map.Entry<Integer, Integer> message : kinds.entrySet()) {
                if ((message.getValue() & IN_BOX) != 0) {
                    boxIds.remove(message.getKey());
                }
            }
        }
        database.executeFast("DELETE FROM deleted_messages WHERE uid = " + dialogId).stepThis().dispose();
    }

    void add(long dialogId, boolean box, int messageId) {
        add(dialogId, box ? IN_BOX : 0, messageId);
    }

    void add(long dialogId, int flags, int messageId) {
        chats.computeIfAbsent(dialogId, id -> new ConcurrentHashMap<>()).put(messageId, flags);
        if ((flags & IN_BOX) != 0) {
            if ((flags & MEDIA_ONLY) == 0) {
                boxIds.add(messageId);
            } else {
                boxIds.remove(messageId);
            }
        }
    }
}
