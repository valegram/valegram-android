package org.telegram.messenger.fork;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.messenger.DialogObject;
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
    /** The message went away with its chat and may come back with it. */
    public static final int WITH_CHAT = 4;
    /** Added to {@link #WITH_CHAT} when the server deleted the message too, perhaps only for the user who lost the chat. */
    static final int DELETED_WHILE_LOST = 8;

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

    /** Condition that hides messages from before the user lost the chat, until the server sends them again. */
    public static String exceptLostWithChat(String table) {
        return " AND NOT EXISTS (SELECT 1 FROM deleted_messages AS kept WHERE kept.uid = " + table + ".uid AND kept.mid = " + table + ".mid AND (kept.box & " + WITH_CHAT + ") != 0)";
    }

    /** Condition for the messages of a table with uid and mid columns that are still on the server. */
    public static String onlyLive(String table) {
        return " AND NOT EXISTS (SELECT 1 FROM deleted_messages AS kept WHERE kept.uid = " + table + ".uid AND kept.mid = " + table + ".mid AND (kept.box & " + MEDIA_ONLY + ") = 0)";
    }

    /** Condition that leaves the rows of lost chats out of a DELETE. */
    public static String exceptLost(String dialogColumn) {
        return " WHERE " + dialogColumn + " NOT IN (SELECT uid FROM deleted_dialogs)";
    }

    private final ConcurrentHashMap<Long, ConcurrentHashMap<Integer, Integer>> chats = new ConcurrentHashMap<>();
    private final Set<Integer> boxIds = ConcurrentHashMap.newKeySet();
    private final Set<Long> goneChats = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<Long, Integer> flushedChats = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Long> upgradedChats = new ConcurrentHashMap<>();

    public boolean hasKeptMessages() {
        return !chats.isEmpty();
    }

    public boolean hasKeptMessages(long dialogId) {
        return chats.containsKey(dialogId);
    }

    public boolean hasGoneChats() {
        return !goneChats.isEmpty();
    }

    public boolean isKept(long dialogId, int messageId) {
        return kindOf(dialogId, messageId) != null || isDeleted(dialogId, messageId);
    }

    /** A kept message the server no longer has, so no request may name it. */
    public boolean isDeleted(long dialogId, int messageId) {
        if (messageId != 0 && !DialogObject.isEncryptedDialog(dialogId) && isChatGone(dialogId)) {
            return true;
        }
        Integer newestFlushed = flushedChats.get(dialogId);
        if (newestFlushed != null && messageId < 0 && messageId > newestFlushed) {
            return true;
        }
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

    public boolean isLostWithChat(long dialogId, int messageId) {
        Integer kind = kindOf(dialogId, messageId);
        return kind != null && (kind & WITH_CHAT) != 0;
    }

    /** Gone together with its chat; once the user is back, only what the server deleted for good still counts. */
    public boolean isGoneWithChat(long dialogId, int messageId) {
        return isChatGone(dialogId) || isDeleted(dialogId, messageId) && !mayStillExist(dialogId, messageId);
    }

    /** Lost with its chat without a word about the message itself, so the server may still have it. */
    public boolean mayStillExist(long dialogId, int messageId) {
        Integer kind = kindOf(dialogId, messageId);
        return kind != null && (kind & (WITH_CHAT | DELETED_WHILE_LOST)) == WITH_CHAT;
    }

    public boolean hasLostMessages(long dialogId) {
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        if (kinds != null) {
            for (int kind : kinds.values()) {
                if ((kind & WITH_CHAT) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean hasLostBefore(long dialogId, int messageId) {
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        if (kinds != null) {
            for (Map.Entry<Integer, Integer> message : kinds.entrySet()) {
                if ((message.getValue() & WITH_CHAT) != 0 && message.getKey() > 0 && message.getKey() < messageId) {
                    return true;
                }
            }
        }
        return false;
    }

    private Integer kindOf(long dialogId, int messageId) {
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        return kinds == null ? null : kinds.get(messageId);
    }

    /** A basic group that became a supergroup is lost together with it. */
    public boolean isChatGone(long dialogId) {
        if (goneChats.contains(dialogId)) {
            return true;
        }
        Long upgraded = upgradedChats.get(dialogId);
        return upgraded != null && goneChats.contains(upgraded);
    }

    public void noteUpgrade(long basicGroupId, long supergroupId) {
        upgradedChats.put(basicGroupId, supergroupId);
    }

    private static void createTables(SQLiteDatabase database) throws SQLiteException {
        database.executeFast("CREATE TABLE IF NOT EXISTS deleted_messages(uid INTEGER, mid INTEGER, box INTEGER, PRIMARY KEY(uid, mid))").stepThis().dispose();
        database.executeFast("CREATE TABLE IF NOT EXISTS deleted_dialogs(uid INTEGER PRIMARY KEY)").stepThis().dispose();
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
        cursor = database.queryFinalized("SELECT uid FROM deleted_dialogs");
        try {
            while (cursor.next()) {
                goneChats.add(cursor.longValue(0));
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
        for (long dialogId : goneChats) {
            persistChatGone(database, dialogId);
        }
    }

    public void reset() {
        chats.clear();
        boxIds.clear();
        goneChats.clear();
        flushedChats.clear();
        upgradedChats.clear();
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

    public void keepDeletedWhileLost(SQLiteDatabase database, long dialogId, Collection<Integer> messageIds) throws SQLiteException {
        SQLitePreparedStatement state = database.executeFast("REPLACE INTO deleted_messages VALUES(?, ?, ?)");
        try {
            for (int messageId : messageIds) {
                if (kindOf(dialogId, messageId) == null || mayStillExist(dialogId, messageId)) {
                    write(state, dialogId, WITH_CHAT | DELETED_WHILE_LOST, messageId);
                    add(dialogId, WITH_CHAT | DELETED_WHILE_LOST, messageId);
                }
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

    public ArrayList<Integer> forgetLost(SQLiteDatabase database, long dialogId) throws SQLiteException {
        ArrayList<Integer> messageIds = new ArrayList<>();
        ConcurrentHashMap<Integer, Integer> kinds = chats.get(dialogId);
        if (kinds == null) {
            return messageIds;
        }
        for (Map.Entry<Integer, Integer> message : kinds.entrySet()) {
            if ((message.getValue() & WITH_CHAT) != 0) {
                messageIds.add(message.getKey());
            }
        }
        forget(database, dialogId, messageIds);
        return messageIds;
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
        flushedChats.remove(dialogId);
        markChatBack(dialogId);
        persistChatBack(database, dialogId);
    }

    public void markChatGone(long dialogId) {
        goneChats.add(dialogId);
    }

    /** Locks a secret chat the peer emptied; its messages have local ids above {@code newestId}. */
    public void markFlushed(long dialogId, int newestId) {
        flushedChats.put(dialogId, newestId);
        markChatGone(dialogId);
    }

    public void persistChatGone(SQLiteDatabase database, long dialogId) throws SQLiteException {
        database.executeFast("REPLACE INTO deleted_dialogs VALUES(" + dialogId + ")").stepThis().dispose();
    }

    public void markChatBack(long dialogId) {
        goneChats.remove(dialogId);
    }

    public void persistChatBack(SQLiteDatabase database, long dialogId) throws SQLiteException {
        database.executeFast("DELETE FROM deleted_dialogs WHERE uid = " + dialogId).stepThis().dispose();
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
