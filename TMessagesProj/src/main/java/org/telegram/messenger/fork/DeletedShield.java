package org.telegram.messenger.fork;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the server from learning that a deleted message or conversation is still on the device.
 * Every outgoing request is searched for kept message ids and lost chats by field name and type, so a
 * request type nobody reviewed is refused, not let through. Where a client without the message would
 * still send something, the request is rewritten to that instead.
 */
public final class DeletedShield {

    interface LiveMessages {
        int nearest(int account, long dialogId, long topicId, int messageId, boolean older, boolean adjacent);
    }

    static final LiveMessages STORED_MESSAGES = (account, dialogId, topicId, messageId, older, adjacent) ->
            MessagesStorage.getInstance(account).nearestLiveMessage(dialogId, topicId, messageId, older, adjacent);
    static LiveMessages liveMessages = STORED_MESSAGES;

    private static final String ERROR_TEXT = "KEPT_LOCALLY";
    private static final int MAX_DEPTH = 6;

    private static final List<String> HOME_FIELDS = Arrays.asList("from_peer", "parent_peer", "peer", "channel");
    private static final Set<String> ID_FIELDS = setOf("id", "msg_id", "top_msg_id", "offer_msg_id", "request_msg_id");
    private static final Set<String> CURSOR_FIELDS = setOf("offset_id", "max_id", "min_id", "read_max_id");

    /** Requests whose ids count something other than ordinary messages. */
    private static final Set<Class<?>> OTHER_ID_SPACES = setOf(
            TLMethod_messages_getScheduledMessages.class, TLMethod_messages_deleteScheduledMessages.class, TLMethod_messages_sendScheduledMessages.class,
            TLMethod_messages_getQuickReplyMessages.class, TLMethod_messages_deleteQuickReplyMessages.class, TLMethod_messages_sendQuickReplyMessages.class,
            TLMethod_stats_getStoryPublicForwards.class, TLMethod_stats_getStoryStats.class
    );
    /** Requests that list shared-box message ids without naming a chat. */
    private static final Set<Class<?>> BOX_LISTS = setOf(
            TLMethod_messages_getMessages.class, TLMethod_messages_readMessageContents.class, TLMethod_messages_deleteMessages.class
    );
    /** Id lists the caller does not match by position with the answer, so kept ids can be left out. */
    private static final Set<Class<?>> SHORTENED_LISTS = setOf(
            TLMethod_messages_getMessages.class, TLMethod_messages_readMessageContents.class, TLMethod_messages_deleteMessages.class,
            TLMethod_channels_getMessages.class, TLMethod_channels_readMessageContents.class, TLMethod_channels_deleteMessages.class,
            TLMethod_messages_getMessagesViews.class, TLMethod_messages_getMessagesReactions.class, TLMethod_messages_getExtendedMedia.class,
            TLMethod_messages_report.class, TLMethod_channels_reportSpam.class, TLMethod_messages_reportMessagesDelivery.class
    );
    /** Requests that list chats or events one by one, so an item can be left out. */
    private static final Set<Class<?>> ITEM_LISTS = setOf(
            TLMethod_messages_getPeerDialogs.class, TLMethod_messages_reorderPinnedDialogs.class, TLMethod_folders_editPeerFolders.class,
            TLMethod_channels_getChannels.class, TLMethod_chatlists_leaveChatlist.class,
            TLMethod_messages_reportReadMetrics.class, TLMethod_messages_reportFeedEvents.class
    );
    /**
     * Requests the official client also sends about a chat it has lost: joining again, the goodbye of a
     * basic group ({@code MessagesController.deleteDialog} holds back any later one) and folders, which
     * keep a lost chat until they are edited.
     */
    private static final Set<Class<?>> LOST_CHAT_REQUESTS = setOf(
            TLMethod_channels_joinChannel.class, TLMethod_chatlists_joinChatlistInvite.class, TLMethod_chatlists_joinChatlistUpdates.class,
            TLMethod_messages_deleteHistory.class, TLMethod_messages_updateDialogFilter.class
    );
    /** Requests that announce the reply in their first flag bit; the others compute it when serialized. */
    private static final Set<Class<?>> REPLY_IN_FIRST_FLAG = setOf(
            TLRPC.TL_messages_sendMessage.class, TLRPC.TL_messages_sendMedia.class, TLMethod_messages_sendMultiMedia.class,
            TLMethod_messages_sendInlineBotResult.class, TLMethod_messages_requestWebView.class, TLMethod_messages_prolongWebView.class
    );

    private static final ConcurrentHashMap<Class<?>, Shape> shapes = new ConcurrentHashMap<>();
    private static final Set<TLObject> permitted = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final int account;
    private final DeletedArchive archive;
    private final TLObject request;
    private final Shape shape;
    private final Long home;

    private DeletedShield(int account, DeletedArchive archive, TLObject request) throws IllegalAccessException {
        this.account = account;
        this.archive = archive;
        this.request = request;
        shape = shapeOf(request);
        home = homeOf(request, shape, null);
    }

    public static boolean allows(int account, TLObject request) {
        DeletedArchive archive = DeletedArchive.of(account);
        if (!archive.hasKeptMessages() && !archive.hasGoneChats() || permitted.remove(request)) {
            return true;
        }
        try {
            return new DeletedShield(account, archive, request).rewrite();
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    /** Lets one request about a lost chat through, for what the official client sends when it loses a chat. */
    public static void permit(TLObject request) {
        permitted.add(request);
    }

    public static void refuse(int account, TLObject request, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp) {
        if (onComplete != null && answerLocally(account, request, onComplete)) {
            return;
        }
        TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = 406; // the stock error messages stay silent for this code
        error.text = ERROR_TEXT;
        Utilities.stageQueue.postRunnable(() -> {
            if (onComplete != null) {
                onComplete.run(null, error);
            } else if (onCompleteTimestamp != null) {
                onCompleteTimestamp.run(null, error, 0);
            }
        });
    }

    public static boolean isKept(int account, Object parent) {
        if (parent instanceof MessageObject messageObject) {
            return messageObject.isKeptDeleted();
        } else if (parent instanceof TLRPC.Message message) {
            return DeletedArchive.of(account).isKept(MessageObject.getDialogId(message), message.id);
        }
        return false;
    }

    public static ArrayList<MessageObject> withoutKept(ArrayList<MessageObject> messages) {
        ArrayList<MessageObject> live = new ArrayList<>(messages.size());
        for (MessageObject message : messages) {
            if (!message.isKeptDeleted()) {
                live.add(message);
            }
        }
        return live.size() == messages.size() ? messages : live;
    }

    /** The server no longer answers for a lost chat, so its history comes from the database. */
    private static boolean answerLocally(int account, TLObject request, RequestDelegate onComplete) {
        Utilities.Callback<TLGen_messages_Messages> answer = messages -> Utilities.stageQueue.postRunnable(() -> onComplete.run(messages, null));
        MessagesStorage storage = MessagesStorage.getInstance(account);
        if (request instanceof TLMethod_messages_getHistory req && isLost(account, req.peer)) {
            storage.loadLostHistory(DialogObject.getPeerDialogId(req.peer), 0, req.offset_id, req.offset_date, req.add_offset, req.limit, req.max_id, req.min_id, answer);
        } else if (request instanceof TLMethod_messages_getReplies req && isLost(account, req.peer)) {
            storage.loadLostHistory(DialogObject.getPeerDialogId(req.peer), req.msg_id, req.offset_id, req.offset_date, req.add_offset, req.limit, req.max_id, req.min_id, answer);
        } else if (request instanceof TLMethod_messages_search req && isLost(account, req.peer)) {
            if (req.filter instanceof TLGen_MessagesFilter_inputMessagesFilterChatPhotos) {
                return false;
            } else if (req.filter instanceof TLGen_MessagesFilter_inputMessagesFilterEmpty && (req.flags & 12) == 0) {
                storage.searchKeptMessages(req, answer);
            } else {
                answer.run(new TLGen_messages_Messages_messages());
            }
        } else {
            return false;
        }
        return true;
    }

    private static boolean isLost(int account, TLGen_InputPeer peer) {
        return DeletedArchive.of(account).isChatGone(DialogObject.getPeerDialogId(peer));
    }

    /** Saved Messages are never kept, and their lists go on naming chats the user has lost. */
    private boolean concernsSavedMessages() {
        return request instanceof TLMethod_messages_getSavedHistory history && history.parent_peer == null
                || request instanceof TLMethod_messages_readSavedHistory read && read.parent_peer == null
                || request instanceof TLMethod_messages_deleteSavedHistory delete && delete.parent_peer == null
                || request instanceof TLMethod_messages_getSavedDialogsByID dialogs && dialogs.parent_peer == null
                || request instanceof TLMethod_messages_reorderPinnedSavedDialogs || request instanceof TLMethod_messages_getSavedReactionTags || request instanceof TLMethod_messages_toggleSavedDialogPin;
    }

    private boolean rewrite() throws IllegalAccessException {
        if (concernsSavedMessages()) {
            return true;
        }
        if (LOST_CHAT_REQUESTS.contains(request.getClass()) && (home == null || archive.isChatGone(home))) {
            return !(request instanceof TLMethod_messages_deleteHistory delete) || delete.min_date == 0;
        }
        if (ITEM_LISTS.contains(request.getClass()) && !shortenItems()) {
            return false;
        }
        if (namesLostChat(request, shape, 0)) {
            return false;
        }
        dropKeptReply();
        return moveCursors() && shortenIds() && !namesKeptMessage(request, shape, home, 0);
    }

    static boolean countsMessages(TLObject request) {
        String name = request.getName(); // the release build renames the classes
        return !name.startsWith("stories.") && !name.startsWith("ephemeral.") && !OTHER_ID_SPACES.contains(request.getClass())
                && !(request instanceof TLMethod_messages_editMessage edit && (edit.schedule_date != 0 || edit.quick_reply_shortcut_id != 0));
    }

    private boolean isDeleted(Long chat, int messageId) {
        return chat == null || chat == 0 ? archive.isDeletedInBox(messageId) : archive.isDeleted(chat, messageId);
    }

    /** A thread of a chat the user is back in exists again, even before the server has sent its first message. */
    private boolean isDeletedRoot(Long chat, int messageId) {
        return isDeleted(chat, messageId) && !(chat != null && archive.mayStillExist(chat, messageId));
    }

    private static boolean namesThread(TLObject object, Field field) {
        return field.getName().equals("top_msg_id") || object instanceof TLMethod_messages_getReplies || object instanceof TLMethod_messages_readDiscussion;
    }

    private boolean shortenItems() throws IllegalAccessException {
        for (Field field : shape.lists) {
            if (!(field.get(request) instanceof ArrayList<?> items) || items.isEmpty() || !(items.get(0) instanceof TLObject)) {
                continue;
            }
            ArrayList<Object> live = new ArrayList<>(items.size());
            for (Object item : items) {
                TLObject object = (TLObject) item;
                Shape itemShape = shapeOf(object);
                if (!namesLostChat(object, itemShape, 1) && !namesKeptMessage(object, itemShape, homeOf(object, itemShape, home), 1)) {
                    live.add(item);
                }
            }
            if (live.size() != items.size()) {
                field.set(request, live);
                if (live.isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean shortenIds() throws IllegalAccessException {
        if (!countsMessages(request)) {
            return true;
        }
        for (Field field : shape.lists) {
            if (!(field.get(request) instanceof ArrayList<?> ids) || ids.isEmpty() || !(ids.get(0) instanceof Integer || ids.get(0) instanceof TLGen_InputMessage) || !mayNameMessage(field)) {
                continue;
            }
            ArrayList<Object> live = new ArrayList<>(ids.size());
            for (Object id : ids) {
                if (!isDeleted(home, listedId(id))) {
                    live.add(id);
                }
            }
            if (live.size() != ids.size()) {
                if (live.isEmpty() || !SHORTENED_LISTS.contains(request.getClass())) {
                    return false;
                }
                field.set(request, live);
            }
        }
        return true;
    }

    /** An item of an id list: the id itself or an InputMessage around it; 0 for the pinned message, which has none. */
    private static int listedId(Object item) throws IllegalAccessException {
        if (item instanceof TLGen_InputMessage message) {
            List<Field> ids = shapeOf(message).ids;
            return ids.isEmpty() ? 0 : ids.get(0).getInt(message);
        }
        return (Integer) item;
    }

    private boolean mayNameMessage(Field field) {
        return ID_FIELDS.contains(field.getName()) && (home != null || field.getName().endsWith("msg_id") || BOX_LISTS.contains(request.getClass()));
    }

    private boolean moveCursors() throws IllegalAccessException {
        if (!countsMessages(request)) {
            return true;
        }
        String type = request.getName().toLowerCase();
        boolean marksUpTo = type.contains("read") || type.contains("delete");
        for (Field field : shape.cursors) {
            int messageId = field.getInt(request);
            if (messageId <= 0 || !isDeleted(home, messageId)) {
                continue;
            }
            if (home == null) {
                return false; // no chat to look for a live message in
            }
            boolean upTo = marksUpTo && field.getName().endsWith("max_id");
            boolean topicList = request instanceof TLMethod_messages_getForumTopics;
            boolean loadsNewer = field.getName().equals("offset_id") && shape.addOffset != null && shape.addOffset.getInt(request) < -1;
            boolean older = upTo || topicList || loadsNewer || field.getName().equals("min_id");
            boolean adjacent = !upTo && !topicList;
            long topicId = topicOf(request);
            int live = liveMessages.nearest(account, home, topicId, messageId, older, adjacent);
            boolean listed = live != 0;
            if (live == 0 && topicId != 0 && !upTo) {
                live = liveMessages.nearest(account, home, 0, messageId, older, adjacent);
            }
            if (live == 0 && field.getName().equals("offset_id") && archive.mayStillExist(home, messageId)) {
                continue; // back in a chat, the server decides which of its messages still exist
            }
            if (live == 0 && upTo) {
                if (!type.contains("delete")) {
                    return false;
                }
                live = Integer.MAX_VALUE;
            } else if (live == 0) {
                live = messageId;
                while (live > 0 && isDeleted(home, live)) {
                    live += older ? -1 : 1;
                }
            }
            field.setInt(request, live);
            if (!listed && field.getName().equals("offset_id") && shape.addOffset != null && shape.addOffset.getInt(request) < 0) {
                shape.addOffset.setInt(request, shape.addOffset.getInt(request) + 1); // the page no longer starts with the offset message
            }
        }
        return true;
    }

    private static long topicOf(TLObject request) {
        if (request instanceof TLMethod_messages_readDiscussion req) {
            return req.msg_id;
        } else if (request instanceof TLMethod_messages_getReplies req) {
            return req.msg_id;
        } else if (request instanceof TLMethod_messages_readSavedHistory req) {
            return DialogObject.getPeerDialogId(req.peer);
        } else if (request instanceof TLMethod_messages_getSavedHistory req) {
            return DialogObject.getPeerDialogId(req.peer);
        } else if (request instanceof TLMethod_messages_getForumTopics req) {
            return req.offset_topic;
        }
        return 0;
    }

    private void dropKeptReply() throws IllegalAccessException {
        if (shape.reply == null || !(shape.reply.get(request) instanceof TLGen_InputReplyTo_inputReplyToMessage reply) || !isDeletedRoot(replyHome(reply), reply.reply_to_msg_id)
                || request instanceof TLMethod_messages_sendScreenshotNotification) {
            return;
        }
        if (reply.top_msg_id != 0) {
            TLGen_InputReplyTo_inputReplyToMessage thread = new TLGen_InputReplyTo_inputReplyToMessage();
            thread.reply_to_msg_id = reply.top_msg_id;
            shape.reply.set(request, thread);
            return;
        }
        if (reply.monoforum_peer_id != null) {
            TLGen_InputReplyTo_inputReplyToMonoForum direct = new TLGen_InputReplyTo_inputReplyToMonoForum();
            direct.monoforum_peer_id = reply.monoforum_peer_id;
            shape.reply.set(request, direct);
            return;
        }
        shape.reply.set(request, null);
        if (REPLY_IN_FIRST_FLAG.contains(request.getClass()) && shape.flags != null) {
            shape.flags.setInt(request, shape.flags.getInt(request) & ~1);
        }
    }

    /** A forward names its messages in the source chat and its topic in the destination. */
    private Long idHome(TLObject object, Field field, Long chat) {
        return object instanceof TLMethod_messages_forwardMessages forward && field.getName().equals("top_msg_id") ? Long.valueOf(DialogObject.getPeerDialogId(forward.to_peer)) : chat;
    }

    private Long replyHome(TLGen_InputReplyTo reply) {
        if (reply.reply_to_peer_id != null) {
            return DialogObject.getPeerDialogId(reply.reply_to_peer_id);
        }
        return request instanceof TLMethod_messages_forwardMessages forward ? Long.valueOf(DialogObject.getPeerDialogId(forward.to_peer)) : home;
    }

    private boolean namesLostChat(TLObject object, Shape objectShape, int depth) throws IllegalAccessException {
        if (!archive.hasGoneChats() || depth > MAX_DEPTH) {
            return false;
        }
        if (object instanceof TLGen_InputPeer peer && archive.isChatGone(DialogObject.getPeerDialogId(peer))
                || object instanceof TLGen_InputChannel channel && archive.isChatGone(-channel.channel_id)) {
            return true;
        }
        if (depth == 0 && objectShape.chatId != null && archive.isChatGone(-objectShape.chatId.getLong(object))) {
            return true;
        }
        for (Field field : objectShape.objects) {
            if (field.get(object) instanceof TLObject child && namesLostChat(child, shapeOf(child), depth + 1)) {
                return true;
            }
        }
        for (Field field : objectShape.lists) {
            if (field.get(object) instanceof Collection<?> children) {
                for (Object item : children) {
                    if (item instanceof TLObject child && namesLostChat(child, shapeOf(child), depth + 1)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean namesKeptMessage(TLObject object, Shape objectShape, Long chat, int depth) throws IllegalAccessException {
        if (depth > MAX_DEPTH) {
            return false;
        }
        if (object instanceof TLGen_InputReplyTo reply) {
            Long replyChat = replyHome(reply);
            for (Field field : objectShape.ids) {
                if (namesThread(reply, field) && field.getInt(reply) != 0 && isDeletedRoot(replyChat, field.getInt(reply))) {
                    return true;
                }
            }
            return reply.reply_to_msg_id != 0 && isDeletedRoot(replyChat, reply.reply_to_msg_id);
        }
        if (object instanceof TLGen_InputMessage) {
            return isDeleted(chat, listedId(object));
        }
        if (depth > 0 || countsMessages(request)) {
            for (Field field : objectShape.ids) {
                boolean message = depth == 0 ? mayNameMessage(field) : field.getName().endsWith("msg_id");
                if (message && field.getInt(object) != 0) {
                    Long idChat = idHome(object, field, chat);
                    if (namesThread(object, field) ? isDeletedRoot(idChat, field.getInt(object)) : isDeleted(idChat, field.getInt(object))) {
                        return true;
                    }
                }
            }
        }
        for (Field field : objectShape.objects) {
            if (field.get(object) instanceof TLObject child) {
                Shape childShape = shapeOf(child);
                if (namesKeptMessage(child, childShape, homeOf(child, childShape, chat), depth + 1)) {
                    return true;
                }
            }
        }
        for (Field field : objectShape.lists) {
            if (field.get(object) instanceof Collection<?> children) {
                for (Object item : children) {
                    if (item instanceof TLObject child) {
                        Shape childShape = shapeOf(child);
                        if (namesKeptMessage(child, childShape, homeOf(child, childShape, chat), depth + 1)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static Long homeOf(TLObject object, Shape shape, Long inherited) throws IllegalAccessException {
        for (Field field : shape.homes) {
            Object value = field.get(object);
            if (value instanceof TLGen_InputPeer peer) {
                return DialogObject.getPeerDialogId(peer);
            } else if (value instanceof TLGen_InputChannel channel) {
                return -channel.channel_id;
            }
        }
        return inherited;
    }

    private static Shape shapeOf(TLObject object) {
        return shapes.computeIfAbsent(object.getClass(), Shape::new);
    }

    @SafeVarargs
    private static <T> Set<T> setOf(T... items) {
        return new HashSet<>(Arrays.asList(items));
    }

    private static final class Shape {
        final ArrayList<Field> homes = new ArrayList<>();
        final ArrayList<Field> ids = new ArrayList<>();
        final ArrayList<Field> cursors = new ArrayList<>();
        final ArrayList<Field> objects = new ArrayList<>();
        final ArrayList<Field> lists = new ArrayList<>();
        Field reply;
        Field flags;
        Field chatId;
        Field addOffset;

        Shape(Class<?> type) {
            boolean pages = false;
            for (Field field : type.getFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                String name = field.getName();
                if (field.getType() == int.class) {
                    if (ID_FIELDS.contains(name)) {
                        ids.add(field);
                    } else if (CURSOR_FIELDS.contains(name)) {
                        cursors.add(field);
                    } else if (name.equals("flags")) {
                        flags = field;
                    } else if (name.equals("add_offset")) {
                        addOffset = field;
                    }
                } else if (field.getType() == long.class && name.equals("chat_id")) {
                    chatId = field;
                } else if (name.equals("offset_peer")) {
                    pages = true;
                } else if (name.equals("saved_peer_id")) {
                    continue;
                } else if (TLObject.class.isAssignableFrom(field.getType())) {
                    objects.add(field);
                    if (TLGen_InputReplyTo.class.isAssignableFrom(field.getType())) {
                        reply = field;
                    }
                } else if (Collection.class.isAssignableFrom(field.getType())) {
                    lists.add(field);
                }
            }
            if (pages) {
                cursors.clear();
            }
            for (String name : HOME_FIELDS) {
                for (Field field : objects) {
                    if (field.getName().equals(name)) {
                        homes.add(field);
                    }
                }
            }
        }
    }
}
