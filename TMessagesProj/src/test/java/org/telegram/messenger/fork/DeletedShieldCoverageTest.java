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
            "TLRPC.TL_auth_exportAuthorization.dc_id",
            "TLRPC.TL_auth_exportLoginToken.api_id",
            "TLRPC.TL_auth_initFirebasePnvLogin.api_id",
            "TLRPC.TL_auth_sendCode.api_id",
            "TLRPC.TL_channels_searchPosts.offset_id",
            "TLRPC.TL_folders_deleteFolder.folder_id",
            "TLRPC.TL_messages_acceptUrlAuth.button_id",
            "TLRPC.TL_messages_deleteQuickReplyMessages.id",
            "TLRPC.TL_messages_deleteQuickReplyMessages.shortcut_id",
            "TLRPC.TL_messages_deleteQuickReplyShortcut.shortcut_id",
            "TLRPC.TL_messages_deleteScheduledMessages.id",
            "TLRPC.TL_messages_discardEncryption.chat_id",
            "TLRPC.TL_messages_editMessage.quick_reply_shortcut_id",
            "TLRPC.TL_messages_editMessage_layer226.quick_reply_shortcut_id",
            "TLRPC.TL_messages_editQuickReplyShortcut.shortcut_id",
            "TLRPC.TL_messages_getDialogs.folder_id",
            "TLRPC.TL_messages_getDialogs.offset_id",
            "TLRPC.TL_messages_getPinnedDialogs.folder_id",
            "TLRPC.TL_messages_getQuickReplyMessages.id",
            "TLRPC.TL_messages_getQuickReplyMessages.shortcut_id",
            "TLRPC.TL_messages_getSavedDialogs.offset_id",
            "TLRPC.TL_messages_getScheduledMessages.id",
            "TLRPC.TL_messages_reorderPinnedDialogs.folder_id",
            "TLRPC.TL_messages_requestEncryption.random_id",
            "TLRPC.TL_messages_requestUrlAuth.button_id",
            "TLRPC.TL_messages_searchGlobal.folder_id",
            "TLRPC.TL_messages_searchGlobal.offset_id",
            "TLRPC.TL_messages_sendBotRequestedPeer.button_id",
            "TLRPC.TL_messages_sendQuickReplyMessages.id",
            "TLRPC.TL_messages_sendQuickReplyMessages.shortcut_id",
            "TLRPC.TL_messages_sendScheduledMessages.id",
            "TLRPC.TL_messages_updateDialogFilter.id",
            "TL_account.finishPasskeyLogin.from_dc_id",
            "TL_account.initPasskeyLogin.api_id",
            "TL_ephemeral.TL_deleteMessage.id",
            "TL_ephemeral.TL_deleteWelcomeMessage.id",
            "TL_ephemeral.TL_editMessage.id",
            "TL_ephemeral.TL_editMessage.quick_reply_shortcut_id",
            "TL_ephemeral.TL_getCallbackAnswer.id",
            "TL_ephemeral.TL_reportMessage.id",
            "TL_feed.TL_feed_getFeed.filter_id",
            "TL_feed.TL_feed_readFeed.filter_id",
            "TL_feed.TL_feed_setInterestCategories.category_ids",
            "TL_forum.TL_messages_editForumTopic.topic_id",
            "TL_forum.TL_messages_updatePinnedForumTopic.topic_id",
            "TL_phone.createConferenceCall.random_id",
            "TL_phone.createGroupCall.random_id",
            "TL_phone.deleteGroupCallMessages.messages",
            "TL_phone.getGroupCallChainBlocks.sub_chain_id",
            "TL_phone.requestCall.random_id",
            "TL_stars.deleteStarGiftCollection.collection_id",
            "TL_stars.getSavedStarGifts.collection_id",
            "TL_stars.updateStarGiftCollection.collection_id",
            "TL_stats.TL_getStoryPublicForwards.id",
            "TL_stories.TL_deleteAlbum.album_id",
            "TL_stories.TL_getStoryReactionsList.id",
            "TL_stories.TL_stats_getStoryStats.id",
            "TL_stories.TL_stories_deleteStories.id",
            "TL_stories.TL_stories_editStory.id",
            "TL_stories.TL_stories_exportStoryLink.id",
            "TL_stories.TL_stories_getAlbumStories.album_id",
            "TL_stories.TL_stories_getPinnedStories.offset_id",
            "TL_stories.TL_stories_getStoriesArchive.offset_id",
            "TL_stories.TL_stories_getStoriesByID.id",
            "TL_stories.TL_stories_getStoriesViews.id",
            "TL_stories.TL_stories_getStoryViewsList.id",
            "TL_stories.TL_stories_incrementStoryViews.id",
            "TL_stories.TL_stories_readStories.max_id",
            "TL_stories.TL_stories_report.id",
            "TL_stories.TL_stories_sendReaction.story_id",
            "TL_stories.TL_togglePinnedToTop.id",
            "TL_stories.TL_updateAlbum.album_id",
            "TL_stories.togglePinned.id"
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
                "TLRPC.TL_channels_joinChannel.channel", "TLRPC.TL_messages_deleteHistory.peer",
                "TL_chatlists.TL_chatlists_joinChatlistInvite.peers", "TL_chatlists.TL_chatlists_joinChatlistUpdates.peers",
                // Saved Messages forwarded from a chat stay the user's own after the chat is lost
                "TLRPC.TL_messages_deleteSavedHistory.peer",
                "TLRPC.TL_messages_getSavedDialogsByID.ids",
                "TLRPC.TL_messages_getSavedHistory.peer",
                "TLRPC.TL_messages_getSavedReactionTags.peer",
                "TLRPC.TL_messages_getSearchCounters.saved_peer_id",
                "TLRPC.TL_messages_getSearchResultsCalendar.saved_peer_id",
                "TLRPC.TL_messages_getSearchResultsPositions.saved_peer_id",
                "TLRPC.TL_messages_getUnreadReactions.saved_peer_id",
                "TLRPC.TL_messages_readReactions.saved_peer_id",
                "TLRPC.TL_messages_readSavedHistory.peer",
                "TLRPC.TL_messages_reorderPinnedSavedDialogs.order",
                "TLRPC.TL_messages_search.saved_peer_id",
                "TLRPC.TL_messages_toggleSavedDialogPin.peer",
                "TLRPC.TL_messages_unpinAllMessages.saved_peer_id"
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
        return value instanceof Integer id ? id == KEPT : ((ArrayList<?>) value).contains(KEPT);
    }

    private static void fillPeers(TLObject request) throws Exception {
        for (Field field : fields(request.getClass())) {
            setPeer(request, field);
        }
    }

    private static boolean setPeer(TLObject request, Field field) throws Exception {
        Class<?> type = field.getType() == ArrayList.class ? elementType(field) : field.getType();
        Object peer = null;
        if (type == TLRPC.InputPeer.class) {
            peer = peer();
        } else if (type == TLRPC.InputChannel.class) {
            TLRPC.TL_inputChannel channel = new TLRPC.TL_inputChannel();
            channel.channel_id = CHANNEL;
            peer = channel;
        } else if (type == TLRPC.InputDialogPeer.class) {
            TLRPC.TL_inputDialogPeer dialog = new TLRPC.TL_inputDialogPeer();
            dialog.peer = peer();
            peer = dialog;
        } else if (type == TLRPC.InputNotifyPeer.class) {
            TLRPC.TL_inputNotifyPeer notify = new TLRPC.TL_inputNotifyPeer();
            notify.peer = peer();
            peer = notify;
        } else if (type == TLRPC.TL_inputFolderPeer.class) {
            TLRPC.TL_inputFolderPeer folder = new TLRPC.TL_inputFolderPeer();
            folder.peer = peer();
            peer = folder;
        }
        if (peer == null) {
            return false;
        }
        field.set(request, field.getType() == ArrayList.class ? new ArrayList<>(Arrays.asList(peer)) : peer);
        return true;
    }

    private static TLRPC.InputPeer peer() {
        TLRPC.TL_inputPeerChannel peer = new TLRPC.TL_inputPeerChannel();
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
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(base.resolve("org/telegram/tgnet"))) {
            files.forEach(file -> add(base.relativize(file).toString(), names));
        }
    }

    private static void add(String path, List<String> names) {
        if (path.startsWith("org/telegram/tgnet/") && path.endsWith(".class")) {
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
