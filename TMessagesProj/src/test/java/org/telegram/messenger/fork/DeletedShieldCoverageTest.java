package org.telegram.messenger.fork;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.telegram.messenger.DialogObject;
import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** Walks every request class, so one that an upstream merge adds is checked without anyone listing it. */
public class DeletedShieldCoverageTest {

    private static final int ACCOUNT = 7;
    private static final long CHANNEL = 1000;
    private static final int KEPT = 77;

    private static final String MESSAGE_ID_NAME = "(^|.*_)(id|ids)$|.*(msg|message).*";

    /** Integer fields that look like message ids and are not. Review a new entry before adding it. */
    private static final List<String> NOT_MESSAGE_IDS = Arrays.asList(
            "TLMethod_auth_exportAuthorization.dc_id",
            "TLMethod_auth_exportLoginToken.api_id",
            "TLMethod_auth_initFirebasePnvLogin.api_id",
            "TLMethod_auth_sendCode.api_id",
            "TLMethod_channels_searchPosts.offset_id",
            "TLRPC.TL_folders_deleteFolder.folder_id",
            "TLMethod_messages_acceptUrlAuth.button_id",
            "TLMethod_messages_deleteQuickReplyMessages.id",
            "TLMethod_messages_deleteQuickReplyMessages.shortcut_id",
            "TLMethod_messages_deleteQuickReplyShortcut.shortcut_id",
            "TLMethod_messages_deleteScheduledMessages.id",
            "TLMethod_messages_discardEncryption.chat_id",
            "TLMethod_messages_editMessage.quick_reply_shortcut_id",
            "TLRPC.TL_messages_editMessage_layer226.quick_reply_shortcut_id",
            "TLMethod_messages_editQuickReplyShortcut.shortcut_id",
            "TLMethod_messages_getDialogs.folder_id",
            "TLMethod_messages_getDialogs.offset_id",
            "TLMethod_messages_getPinnedDialogs.folder_id",
            "TLMethod_messages_getQuickReplyMessages.id",
            "TLMethod_messages_getQuickReplyMessages.shortcut_id",
            "TLMethod_messages_getSavedDialogs.offset_id",
            "TLMethod_messages_getScheduledMessages.id",
            "TLMethod_messages_reorderPinnedDialogs.folder_id",
            "TLMethod_messages_requestEncryption.random_id",
            "TLMethod_messages_requestUrlAuth.button_id",
            "TLMethod_messages_searchGlobal.folder_id",
            "TLMethod_messages_searchGlobal.offset_id",
            "TLMethod_messages_sendBotRequestedPeer.button_id",
            "TLMethod_messages_sendQuickReplyMessages.id",
            "TLMethod_messages_sendQuickReplyMessages.shortcut_id",
            "TLMethod_messages_sendScheduledMessages.id",
            "TLMethod_messages_updateDialogFilter.id",
            "TLMethod_auth_finishPasskeyLogin.from_dc_id",
            "TLMethod_auth_importBotAuthorization.api_id",
            "TLMethod_auth_importWebTokenAuthorization.api_id",
            "TLMethod_auth_initPasskeyLogin.api_id",
            "TLMethod_ephemeral_deleteMessage.id",
            "TLMethod_ephemeral_deleteWelcomeMessage.id",
            "TL_ephemeral.TL_editMessage.id",
            "TL_ephemeral.TL_editMessage.quick_reply_shortcut_id",
            "TLMethod_ephemeral_getCallbackAnswer.id",
            "TLMethod_ephemeral_reportMessage.id",
            "TLMethod_feed_getFeed.filter_id",
            "TLMethod_feed_readFeed.filter_id",
            "TLMethod_feed_setInterestCategories.category_ids",
            "TLMethod_messages_editForumTopic.topic_id",
            "TLMethod_messages_updatePinnedForumTopic.topic_id",
            "TLMethod_phone_createConferenceCall.random_id",
            "TLMethod_phone_createGroupCall.random_id",
            "TLMethod_phone_deleteGroupCallMessages.messages",
            "TLMethod_phone_getGroupCallChainBlocks.sub_chain_id",
            "TLMethod_phone_requestCall.random_id",
            "TLMethod_payments_deleteStarGiftCollection.collection_id",
            "TLMethod_payments_getSavedStarGifts.collection_id",
            "TLMethod_payments_updateStarGiftCollection.collection_id",
            "TLMethod_stats_getStoryPublicForwards.id",
            "TLMethod_stories_deleteAlbum.album_id",
            "TLMethod_stories_getStoryReactionsList.id",
            "TLMethod_stats_getStoryStats.id",
            "TLMethod_stories_deleteStories.id",
            "TLMethod_stories_editStory.id",
            "TLMethod_stories_exportStoryLink.id",
            "TLMethod_stories_getAlbumStories.album_id",
            "TLMethod_stories_getPinnedStories.offset_id",
            "TLMethod_stories_getStoriesArchive.offset_id",
            "TLMethod_stories_getStoriesByID.id",
            "TLMethod_stories_getStoriesViews.id",
            "TLMethod_stories_getStoryViewsList.id",
            "TLMethod_stories_incrementStoryViews.id",
            "TLMethod_stories_readStories.max_id",
            "TLMethod_stories_report.id",
            "TLMethod_stories_sendReaction.story_id",
            "TLMethod_stories_togglePinnedToTop.id",
            "TLMethod_stories_updateAlbum.album_id",
            "TLMethod_stories_togglePinned.id"
    );

    private final DeletedArchive archive = DeletedArchive.of(ACCOUNT);
    private final List<Class<? extends TLObject>> requests = requestClasses();

    @Before
    public void setUp() {
        archive.reset();
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> older ? messageId - 1 : messageId + 1;
    }

    @After
    public void tearDown() {
        archive.reset();
        DeletedShield.liveMessages = DeletedShield.STORED_MESSAGES;
    }

    @Test
    public void everyRequestClassIsFound() {
        assertTrue("found only " + requests.size(), requests.size() > 800);
    }

    @Test
    public void noRequestCarriesAKeptMessageId() throws Exception {
        archive.add(-CHANNEL, true, KEPT);
        TreeSet<String> leaks = new TreeSet<>();
        for (Class<? extends TLObject> type : requests) {
            for (Field field : fields(type)) {
                if (!field.getName().matches(MESSAGE_ID_NAME) || NOT_MESSAGE_IDS.contains(name(type, field))) {
                    continue;
                }
                TLObject request = create(type);
                if (field.getType() == int.class) {
                    field.setInt(request, KEPT);
                } else if (isIntegerList(field)) {
                    field.set(request, new ArrayList<>(Arrays.asList(KEPT - 1, KEPT)));
                } else if (elementType(field) == TLGen_InputMessage.class) {
                    field.set(request, wrapped(KEPT - 1, KEPT));
                } else {
                    continue;
                }
                fillPeers(request);
                if (DeletedShield.allows(ACCOUNT, request) && carries(field.get(request))) {
                    leaks.add(name(type, field));
                }
            }
        }
        assertEquals("requests that still name a kept message", new TreeSet<String>(), leaks);
    }

    @Test
    public void noRequestCarriesALostChat() throws Exception {
        archive.markChatGone(-CHANNEL);
        List<String> expected = Arrays.asList(
                "TLMethod_channels_joinChannel.channel", "TLMethod_messages_deleteHistory.peer",
                "TLMethod_chatlists_joinChatlistInvite.peers", "TLMethod_chatlists_joinChatlistUpdates.peers",
                // Saved Messages forwarded from a chat stay the user's own after the chat is lost
                "TLMethod_messages_deleteSavedHistory.peer",
                "TLMethod_messages_getSavedDialogsByID.ids",
                "TLMethod_messages_getSavedHistory.peer",
                "TLMethod_messages_getSavedReactionTags.peer",
                "TLMethod_messages_getSearchCounters.saved_peer_id",
                "TLMethod_messages_getSearchResultsCalendar.saved_peer_id",
                "TLMethod_messages_getSearchResultsPositions.saved_peer_id",
                "TLMethod_messages_getUnreadReactions.saved_peer_id",
                "TLMethod_messages_readReactions.saved_peer_id",
                "TLMethod_messages_readSavedHistory.peer",
                "TLMethod_messages_reorderPinnedSavedDialogs.order",
                "TLMethod_messages_search.saved_peer_id",
                "TLMethod_messages_toggleSavedDialogPin.peer",
                "TLMethod_messages_unpinAllMessages.saved_peer_id"
        );
        TreeSet<String> leaks = new TreeSet<>();
        for (Class<? extends TLObject> type : requests) {
            for (Field field : fields(type)) {
                TLObject request = create(type);
                if (!setPeer(request, field) || field.getName().equals("offset_peer")) {
                    continue;
                }
                if (DeletedShield.allows(ACCOUNT, request) && !isEmpty(field.get(request))) {
                    leaks.add(name(type, field));
                }
            }
        }
        assertEquals("requests that name a lost chat", new TreeSet<>(expected), leaks);
    }

    private static boolean isEmpty(Object value) {
        return value == null || value instanceof ArrayList<?> list && list.isEmpty();
    }

    private static boolean carries(Object value) {
        return value instanceof Integer id ? id == KEPT : ((ArrayList<?>) value).stream().anyMatch(item -> item.equals(KEPT)
                || item instanceof TLGen_InputMessage_inputMessageID message && message.id == KEPT
                || item instanceof TLGen_InputMessage_inputMessageReplyTo message && message.id == KEPT
                || item instanceof TLGen_InputMessage_inputMessageCallbackQuery message && message.id == KEPT);
    }

    /** Each id in every constructor that can wrap one, and the pinned message, which names none. */
    private static ArrayList<TLGen_InputMessage> wrapped(int... ids) {
        ArrayList<TLGen_InputMessage> messages = new ArrayList<>();
        for (int id : ids) {
            TLGen_InputMessage_inputMessageID message = new TLGen_InputMessage_inputMessageID();
            message.id = id;
            TLGen_InputMessage_inputMessageReplyTo replyTo = new TLGen_InputMessage_inputMessageReplyTo();
            replyTo.id = id;
            TLGen_InputMessage_inputMessageCallbackQuery query = new TLGen_InputMessage_inputMessageCallbackQuery();
            query.id = id;
            messages.addAll(Arrays.asList(message, replyTo, query));
        }
        messages.add(new TLGen_InputMessage_inputMessagePinned());
        return messages;
    }

    private static void fillPeers(TLObject request) throws Exception {
        for (Field field : fields(request.getClass())) {
            setPeer(request, field);
        }
    }

    private static boolean setPeer(TLObject request, Field field) throws Exception {
        Class<?> type = field.getType() == ArrayList.class ? elementType(field) : field.getType();
        Object peer = null;
        if (type == TLGen_InputPeer.class) {
            peer = peer();
        } else if (type == TLGen_InputChannel.class) {
            TLGen_InputChannel_inputChannel channel = new TLGen_InputChannel_inputChannel();
            channel.channel_id = CHANNEL;
            peer = channel;
        } else if (type == TLGen_InputDialogPeer.class) {
            TLGen_InputDialogPeer_inputDialogPeer dialog = new TLGen_InputDialogPeer_inputDialogPeer();
            dialog.peer = peer();
            peer = dialog;
        } else if (type == TLGen_InputNotifyPeer.class) {
            TLGen_InputNotifyPeer_inputNotifyPeer notify = new TLGen_InputNotifyPeer_inputNotifyPeer();
            notify.peer = peer();
            peer = notify;
        } else if (type == TLGen_InputFolderPeer.class) {
            TLGen_InputFolderPeer folder = new TLGen_InputFolderPeer();
            folder.peer = peer();
            peer = folder;
        }
        if (peer == null) {
            return false;
        }
        field.set(request, field.getType() == ArrayList.class ? new ArrayList<>(Arrays.asList(peer)) : peer);
        return true;
    }

    private static TLGen_InputPeer peer() {
        TLGen_InputPeer_inputPeerChannel peer = new TLGen_InputPeer_inputPeerChannel();
        peer.channel_id = CHANNEL;
        assertEquals(-CHANNEL, DialogObject.getPeerDialogId(peer));
        return peer;
    }

    private static Class<?> elementType(Field field) {
        return field.getGenericType() instanceof ParameterizedType type && type.getActualTypeArguments()[0] instanceof Class<?> element ? element : null;
    }

    private static boolean isIntegerList(Field field) {
        return field.getType() == ArrayList.class && elementType(field) == Integer.class;
    }

    private static List<Field> fields(Class<?> type) {
        ArrayList<Field> fields = new ArrayList<>();
        for (Field field : type.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && field.getDeclaringClass() != TLObject.class) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static String name(Class<?> type, Field field) {
        return (type.getDeclaringClass() == null ? "" : type.getDeclaringClass().getSimpleName() + ".") + type.getSimpleName() + "." + field.getName();
    }

    private static TLObject create(Class<? extends TLObject> type) throws Exception {
        return type.getDeclaredConstructor().newInstance();
    }

    private static List<Class<? extends TLObject>> requestClasses() {
        try {
            File root = new File(TLRPC.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            ArrayList<String> names = new ArrayList<>();
            collect(root, names);
            ArrayList<Class<? extends TLObject>> requests = new ArrayList<>();
            for (String name : names) {
                Class<?> type = Class.forName(name, false, TLRPC.class.getClassLoader());
                if (TLObject.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers()) && answers(type)) {
                    requests.add(type.asSubclass(TLObject.class));
                }
            }
            return requests;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void collect(File root, List<String> names) throws Exception {
        if (root.isFile()) {
            try (java.util.zip.ZipFile jar = new java.util.zip.ZipFile(root)) {
                jar.stream().map(java.util.zip.ZipEntry::getName).forEach(name -> add(name, names));
            }
            return;
        }
        java.nio.file.Path base = root.toPath();
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(base.resolve("org/telegram"))) {
            files.forEach(file -> add(base.relativize(file).toString(), names));
        }
    }

    private static void add(String path, List<String> names) {
        if ((path.startsWith("org/telegram/tgnet/") || path.startsWith("org/telegram/tlgen/")) && path.endsWith(".class")) {
            names.add(path.substring(0, path.length() - 6).replace('/', '.'));
        }
    }

    private static boolean answers(Class<?> type) {
        for (Class<?> c = type; c != null && c != TLObject.class; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod("deserializeResponse", InputSerializedData.class, int.class, boolean.class);
                return true;
            } catch (NoSuchMethodException ignored) {
            }
            for (java.lang.reflect.Method method : c.getDeclaredMethods()) {
                if (method.getName().startsWith("deserializeResponse")) {
                    return true;
                }
            }
        }
        return false;
    }
}
