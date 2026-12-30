package org.telegram.messenger.fork;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.telegram.messenger.DialogObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.Arrays;

public class DeletedShieldTest {

    private static final int ACCOUNT = 7;
    private static final long USER = 42;
    private static final long CHANNEL = -1000;
    private static final long SECRET = -4000000000000L;

    private final DeletedArchive archive = DeletedArchive.of(ACCOUNT);

    @Before
    public void setUp() {
        archive.reset();
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> {
            int live = messageId;
            while (live > 0 && archive.isKept(dialogId, live)) {
                live += older ? -1 : 1;
            }
            return live;
        };
    }

    @After
    public void tearDown() {
        archive.reset();
        DeletedShield.liveMessages = DeletedShield.STORED_MESSAGES;
    }

    private static ArrayList<Integer> ids(Integer... ids) {
        return new ArrayList<>(Arrays.asList(ids));
    }

    private static ArrayList<TLGen_InputMessage> wrapped(Integer... ids) {
        ArrayList<TLGen_InputMessage> messages = new ArrayList<>();
        for (int id : ids) {
            TLGen_InputMessage_inputMessageID message = new TLGen_InputMessage_inputMessageID();
            message.id = id;
            messages.add(message);
        }
        return messages;
    }

    private static ArrayList<Integer> unwrapped(ArrayList<TLGen_InputMessage> messages) {
        ArrayList<Integer> ids = new ArrayList<>();
        for (TLGen_InputMessage message : messages) {
            ids.add(((TLGen_InputMessage_inputMessageID) message).id);
        }
        return ids;
    }

    private static TLGen_InputPeer userPeer(long id) {
        TLGen_InputPeer_inputPeerUser peer = new TLGen_InputPeer_inputPeerUser();
        peer.user_id = id;
        return peer;
    }

    private static TLGen_InputPeer_inputPeerChannel channelPeer(long id) {
        TLGen_InputPeer_inputPeerChannel peer = new TLGen_InputPeer_inputPeerChannel();
        peer.channel_id = id;
        return peer;
    }

    private static TLGen_InputChannel_inputChannel inputChannel(long id) {
        TLGen_InputChannel_inputChannel channel = new TLGen_InputChannel_inputChannel();
        channel.channel_id = id;
        return channel;
    }

    @Test
    public void nothingKeptAllowsEverythingUntouched() {
        TLMethod_messages_getMessages request = new TLMethod_messages_getMessages();
        request.id = wrapped(1, 2, 3);
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(ids(1, 2, 3), unwrapped(request.id));
    }

    @Test
    public void boxMessagesDropKeptIdsFromACopy() {
        archive.add(USER, true, 20);
        TLMethod_messages_getMessages request = new TLMethod_messages_getMessages();
        ArrayList<TLGen_InputMessage> original = wrapped(10, 20, 30);
        request.id = original;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(ids(10, 30), unwrapped(request.id));
        assertEquals(ids(10, 20, 30), unwrapped(original));
    }

    @Test
    public void askingForTheMessageAKeptOneRepliesToIsRefused() {
        archive.add(CHANNEL, false, 20);
        TLMethod_channels_getMessages request = new TLMethod_channels_getMessages();
        request.channel = inputChannel(-CHANNEL);
        TLGen_InputMessage_inputMessageReplyTo replyTo = new TLGen_InputMessage_inputMessageReplyTo();
        replyTo.id = 20;
        request.id.add(replyTo);
        assertFalse(DeletedShield.allows(ACCOUNT, request));
    }

    @Test
    public void askingForThePinnedMessageIsAllowed() {
        archive.add(CHANNEL, false, 20);
        TLMethod_channels_getMessages request = new TLMethod_channels_getMessages();
        request.channel = inputChannel(-CHANNEL);
        request.id.add(new TLGen_InputMessage_inputMessagePinned());
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(1, request.id.size());
    }

    @Test
    public void aStoryWithTheIdOfAKeptMessageIsNotAMessage() {
        archive.add(CHANNEL, false, 20);
        TLMethod_stories_readStories request = new TLMethod_stories_readStories();
        request.peer = channelPeer(-CHANNEL);
        request.max_id = 20;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(20, request.max_id);
    }

    @Test
    public void boxMessagesAllKeptAreRefused() {
        archive.add(USER, true, 20);
        TLMethod_messages_readMessageContents request = new TLMethod_messages_readMessageContents();
        request.id = ids(20);
        assertFalse(DeletedShield.allows(ACCOUNT, request));
    }

    @Test
    public void channelIdsAreScopedToTheirChannel() {
        archive.add(CHANNEL, false, 5);
        TLMethod_channels_getMessages inChannel = new TLMethod_channels_getMessages();
        inChannel.channel = inputChannel(-CHANNEL);
        inChannel.id = wrapped(5);
        assertFalse(DeletedShield.allows(ACCOUNT, inChannel));

        TLMethod_channels_getMessages other = new TLMethod_channels_getMessages();
        other.channel = inputChannel(2000);
        other.id = wrapped(5);
        assertTrue(DeletedShield.allows(ACCOUNT, other));

        TLMethod_messages_getMessages box = new TLMethod_messages_getMessages();
        box.id = wrapped(5);
        assertTrue(DeletedShield.allows(ACCOUNT, box));
    }

    @Test
    public void readHistoryStepsBelowKeptRun() {
        archive.add(USER, true, 9);
        archive.add(USER, true, 10);
        TLMethod_messages_readHistory request = new TLMethod_messages_readHistory();
        request.peer = userPeer(USER);
        request.max_id = 10;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(8, request.max_id);
    }

    @Test
    public void readHistoryWithNothingLiveBelowIsRefused() {
        archive.add(USER, true, 1);
        TLMethod_messages_readHistory request = new TLMethod_messages_readHistory();
        request.peer = userPeer(USER);
        request.max_id = 1;
        assertFalse(DeletedShield.allows(ACCOUNT, request));
    }

    @Test
    public void readHistoryReadAllIsLeftAlone() {
        archive.add(USER, true, 1);
        TLMethod_messages_readHistory request = new TLMethod_messages_readHistory();
        request.peer = userPeer(USER);
        request.max_id = 0;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(0, request.max_id);
    }

    @Test
    public void historyOffsetsMoveOffKeptIds() {
        archive.add(USER, true, 50);
        archive.add(USER, true, 51);
        archive.add(USER, true, 70);
        TLMethod_messages_getHistory request = new TLMethod_messages_getHistory();
        request.peer = userPeer(USER);
        request.offset_id = 50;
        request.max_id = 51;
        request.min_id = 70;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(52, request.offset_id);
        assertEquals(52, request.max_id);
        assertEquals(69, request.min_id);
    }

    @Test
    public void historyOfAnotherPeerIsUntouched() {
        archive.add(USER, true, 50);
        TLMethod_messages_getHistory request = new TLMethod_messages_getHistory();
        request.peer = userPeer(USER + 1);
        request.offset_id = 50;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(50, request.offset_id);
    }

    @Test
    public void singleMessageActionsOnKeptMessagesAreRefused() {
        archive.add(USER, true, 33);
        TLMethod_messages_sendReaction reaction = new TLMethod_messages_sendReaction();
        reaction.peer = userPeer(USER);
        reaction.msg_id = 33;
        assertFalse(DeletedShield.allows(ACCOUNT, reaction));
        reaction.msg_id = 34;
        assertTrue(DeletedShield.allows(ACCOUNT, reaction));

        TLMethod_messages_editMessage edit = new TLMethod_messages_editMessage();
        edit.peer = userPeer(USER);
        edit.id = 33;
        assertFalse(DeletedShield.allows(ACCOUNT, edit));
    }

    @Test
    public void replyToAKeptMessageIsDropped() {
        archive.add(USER, true, 33);
        TLRPC.TL_messages_sendMessage request = new TLRPC.TL_messages_sendMessage();
        request.peer = userPeer(USER);
        request.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
        request.reply_to.reply_to_msg_id = 33;
        request.flags |= 1;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(null, request.reply_to);
        assertEquals(0, request.flags & 1);
    }

    @Test
    public void replyInAThreadFallsBackToTheThreadRoot() {
        archive.add(CHANNEL, false, 33);
        TLRPC.TL_messages_sendMessage request = new TLRPC.TL_messages_sendMessage();
        request.peer = channelPeer(-CHANNEL);
        request.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
        request.reply_to.reply_to_msg_id = 33;
        ((TLGen_InputReplyTo_inputReplyToMessage) request.reply_to).top_msg_id = 20;
        request.flags |= 1;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(20, request.reply_to.reply_to_msg_id);
        assertEquals(1, request.flags & 1);
    }

    @Test
    public void replyToALiveMessageIsUntouched() {
        archive.add(USER, true, 33);
        TLRPC.TL_messages_sendMessage request = new TLRPC.TL_messages_sendMessage();
        request.peer = userPeer(USER);
        request.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
        request.reply_to.reply_to_msg_id = 34;
        request.flags |= 1;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(34, request.reply_to.reply_to_msg_id);
    }

    @Test
    public void viewsAndReactionPollsSkipKeptMessages() {
        archive.add(CHANNEL, false, 8);
        TLMethod_messages_getMessagesViews views = new TLMethod_messages_getMessagesViews();
        views.peer = channelPeer(-CHANNEL);
        views.id = ids(7, 8, 9);
        assertTrue(DeletedShield.allows(ACCOUNT, views));
        assertEquals(ids(7, 9), views.id);

        TLMethod_messages_getMessagesReactions reactions = new TLMethod_messages_getMessagesReactions();
        reactions.peer = channelPeer(-CHANNEL);
        reactions.id = ids(8);
        assertFalse(DeletedShield.allows(ACCOUNT, reactions));
    }

    @Test
    public void goneChatRefusesEveryRequestAboutIt() {
        archive.markChatGone(CHANNEL);
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = channelPeer(-CHANNEL);
        assertFalse(DeletedShield.allows(ACCOUNT, history));

        TLMethod_channels_getFullChannel full = new TLMethod_channels_getFullChannel();
        full.channel = inputChannel(-CHANNEL);
        assertFalse(DeletedShield.allows(ACCOUNT, full));

        TLMethod_messages_forwardMessages forward = new TLMethod_messages_forwardMessages();
        forward.from_peer = userPeer(USER);
        forward.to_peer = channelPeer(-CHANNEL);
        forward.id = ids(1);
        assertFalse(DeletedShield.allows(ACCOUNT, forward));
    }

    @Test
    public void goneChatDoesNotBlockOtherChatsOrDialogPaging() {
        archive.markChatGone(CHANNEL);
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = userPeer(USER);
        assertTrue(DeletedShield.allows(ACCOUNT, history));

        TLMethod_messages_getDialogs dialogs = new TLMethod_messages_getDialogs();
        dialogs.offset_peer = channelPeer(-CHANNEL);
        assertTrue(DeletedShield.allows(ACCOUNT, dialogs));
    }

    @Test
    public void peerDialogsDropGoneChats() {
        archive.markChatGone(CHANNEL);
        TLMethod_messages_getPeerDialogs request = new TLMethod_messages_getPeerDialogs();
        TLGen_InputDialogPeer_inputDialogPeer gone = new TLGen_InputDialogPeer_inputDialogPeer();
        gone.peer = channelPeer(-CHANNEL);
        TLGen_InputDialogPeer_inputDialogPeer live = new TLGen_InputDialogPeer_inputDialogPeer();
        live.peer = userPeer(USER);
        request.peers.add(gone);
        request.peers.add(live);
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(1, request.peers.size());
        assertEquals(live, request.peers.get(0));
    }

    @Test
    public void keptMessagesOfAGoneChatCountAsKeptForEveryId() {
        archive.markChatGone(CHANNEL);
        assertTrue(archive.isKept(CHANNEL, 1));
        assertFalse(archive.isKept(CHANNEL, 0));
    }

    @Test
    public void secretChatMessagesWithNegativeIdsCanBeKept() {
        archive.add(SECRET, false, -5);
        assertTrue(archive.isKept(SECRET, -5));
        assertFalse(archive.isKept(SECRET, -6));
        assertFalse(archive.isDeletedInBox(-5));
    }

    @Test
    public void remainingDropsKeptIdsOnly() {
        assertEquals(ids(1, 3), DeletedArchive.remaining(ids(1, 2, 3), ids(2)));
        ArrayList<Integer> all = ids(1, 2);
        assertTrue(all == DeletedArchive.remaining(all, null));
        assertTrue(all == DeletedArchive.remaining(all, ids()));
    }

    @Test
    public void screenshotNotificationAboutAKeptMessageIsRefused() {
        archive.add(USER, true, 12);
        TLMethod_messages_sendScreenshotNotification notice = new TLMethod_messages_sendScreenshotNotification();
        notice.peer = userPeer(USER);
        TLGen_InputReplyTo_inputReplyToMessage reply = new TLGen_InputReplyTo_inputReplyToMessage();
        reply.reply_to_msg_id = 12;
        notice.reply_to = reply;
        assertFalse(DeletedShield.allows(ACCOUNT, notice));
        reply.reply_to_msg_id = 13;
        assertTrue(DeletedShield.allows(ACCOUNT, notice));
    }

    @Test
    public void keptMessagesAreTrackedPerChatAndBox() {
        archive.add(USER, true, 1);
        archive.add(USER, true, 2);
        archive.add(CHANNEL, false, 3);
        assertTrue(archive.isDeletedInBox(1));
        assertFalse(archive.isDeletedInBox(3));
        assertTrue(archive.isKept(USER, 2));
        assertFalse(archive.isKept(USER, 3));
        assertFalse(archive.isKept(CHANNEL, 1));
    }

    @Test
    public void searchAndHistoryCursorsMoveOffKeptIds() {
        archive.add(USER, true, 50);
        TLMethod_messages_search search = new TLMethod_messages_search();
        search.peer = userPeer(USER);
        search.offset_id = 50;
        assertTrue(DeletedShield.allows(ACCOUNT, search));
        assertEquals(51, search.offset_id);

        TLMethod_messages_deleteHistory clear = new TLMethod_messages_deleteHistory();
        clear.peer = userPeer(USER);
        clear.max_id = 50;
        assertTrue(DeletedShield.allows(ACCOUNT, clear));
        assertEquals(49, clear.max_id);
    }

    @Test
    public void pollVoteOnAKeptMessageIsRefused() {
        archive.add(USER, true, 12);
        TLMethod_messages_sendVote vote = new TLMethod_messages_sendVote();
        vote.peer = userPeer(USER);
        vote.msg_id = 12;
        assertFalse(DeletedShield.allows(ACCOUNT, vote));
        vote.msg_id = 13;
        assertTrue(DeletedShield.allows(ACCOUNT, vote));
    }

    @Test
    public void goneChatMuteArchiveAndPinStayOnTheDevice() {
        archive.markChatGone(CHANNEL);
        TLGen_InputNotifyPeer_inputNotifyPeer notifyPeer = new TLGen_InputNotifyPeer_inputNotifyPeer();
        notifyPeer.peer = channelPeer(-CHANNEL);
        TLMethod_account_updateNotifySettings mute = new TLMethod_account_updateNotifySettings();
        mute.peer = notifyPeer;
        assertFalse(DeletedShield.allows(ACCOUNT, mute));

        TLGen_InputDialogPeer_inputDialogPeer dialogPeer = new TLGen_InputDialogPeer_inputDialogPeer();
        dialogPeer.peer = channelPeer(-CHANNEL);
        TLMethod_messages_toggleDialogPin pin = new TLMethod_messages_toggleDialogPin();
        pin.peer = dialogPeer;
        assertFalse(DeletedShield.allows(ACCOUNT, pin));
        TLMethod_messages_markDialogUnread unread = new TLMethod_messages_markDialogUnread();
        unread.peer = dialogPeer;
        assertFalse(DeletedShield.allows(ACCOUNT, unread));

        TLGen_InputFolderPeer gone = new TLGen_InputFolderPeer();
        gone.peer = channelPeer(-CHANNEL);
        TLGen_InputFolderPeer live = new TLGen_InputFolderPeer();
        live.peer = userPeer(USER);
        TLMethod_folders_editPeerFolders archiveBoth = new TLMethod_folders_editPeerFolders();
        archiveBoth.folder_peers.add(gone);
        archiveBoth.folder_peers.add(live);
        assertTrue(DeletedShield.allows(ACCOUNT, archiveBoth));
        assertEquals(1, archiveBoth.folder_peers.size());
        assertEquals(live, archiveBoth.folder_peers.get(0));
        TLMethod_folders_editPeerFolders archiveGone = new TLMethod_folders_editPeerFolders();
        archiveGone.folder_peers.add(gone);
        assertFalse(DeletedShield.allows(ACCOUNT, archiveGone));
    }

    @Test
    public void pinnedOrderDropsGoneChats() {
        archive.markChatGone(CHANNEL);
        TLGen_InputDialogPeer_inputDialogPeer gone = new TLGen_InputDialogPeer_inputDialogPeer();
        gone.peer = channelPeer(-CHANNEL);
        TLGen_InputDialogPeer_inputDialogPeer live = new TLGen_InputDialogPeer_inputDialogPeer();
        live.peer = userPeer(USER);
        TLMethod_messages_reorderPinnedDialogs order = new TLMethod_messages_reorderPinnedDialogs();
        order.order.add(gone);
        order.order.add(live);
        assertTrue(DeletedShield.allows(ACCOUNT, order));
        assertEquals(1, order.order.size());
        assertEquals(live, order.order.get(0));
    }

    @Test
    public void reportsSkipKeptMessages() {
        archive.add(USER, true, 5);
        TLMethod_messages_report report = new TLMethod_messages_report();
        report.peer = userPeer(USER);
        report.id = ids(4, 5);
        assertTrue(DeletedShield.allows(ACCOUNT, report));
        assertEquals(ids(4), report.id);
        report.id = ids(5);
        assertFalse(DeletedShield.allows(ACCOUNT, report));

        archive.add(CHANNEL, false, 9);
        TLMethod_channels_reportSpam spam = new TLMethod_channels_reportSpam();
        spam.channel = inputChannel(-CHANNEL);
        spam.id = ids(8, 9);
        assertTrue(DeletedShield.allows(ACCOUNT, spam));
        assertEquals(ids(8), spam.id);
    }

    @Test
    public void readingAThreadStepsToALiveMessageOfThatThread() {
        archive.add(CHANNEL, false, 90);
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> topicId == 7 ? 60 : 89;
        TLMethod_messages_readDiscussion request = new TLMethod_messages_readDiscussion();
        request.peer = channelPeer(-CHANNEL);
        request.msg_id = 7;
        request.read_max_id = 90;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(60, request.read_max_id);

        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> topicId == 7 ? 0 : 89;
        request.read_max_id = 90;
        assertFalse(DeletedShield.allows(ACCOUNT, request));
    }

    @Test
    public void clearingAChatOfOnlyKeptMessagesStillClearsIt() {
        archive.add(USER, true, 1);
        TLMethod_messages_deleteHistory request = new TLMethod_messages_deleteHistory();
        request.peer = userPeer(USER);
        request.max_id = 1;
        assertTrue(DeletedShield.allows(ACCOUNT, request));
        assertEquals(Integer.MAX_VALUE, request.max_id);
    }

    @Test
    public void listsMatchedByPositionAreRefusedNotShortened() {
        archive.add(USER, true, 5);
        TLMethod_messages_translateText translate = new TLMethod_messages_translateText();
        translate.peer = userPeer(USER);
        translate.id = ids(4, 5, 6);
        assertFalse(DeletedShield.allows(ACCOUNT, translate));
        assertEquals(ids(4, 5, 6), translate.id);

        TLMethod_messages_forwardMessages forward = new TLMethod_messages_forwardMessages();
        forward.from_peer = new TLGen_InputPeer_inputPeerEmpty();
        forward.to_peer = userPeer(USER + 1);
        forward.id = ids(4, 5);
        assertFalse(DeletedShield.allows(ACCOUNT, forward));
        forward.id = ids(4);
        assertTrue(DeletedShield.allows(ACCOUNT, forward));
    }

    @Test
    public void feedReportsLeaveOutKeptPostsAndLostChats() {
        archive.add(CHANNEL, false, 9);
        TLMethod_messages_reportReadMetrics metrics = new TLMethod_messages_reportReadMetrics();
        metrics.peer = channelPeer(-CHANNEL);
        metrics.metrics = new ArrayList<>();
        for (int id = 8; id <= 9; id++) {
            TLGen_InputMessageReadMetric metric = new TLGen_InputMessageReadMetric();
            metric.msg_id = id;
            metrics.metrics.add(metric);
        }
        assertTrue(DeletedShield.allows(ACCOUNT, metrics));
        assertEquals(1, metrics.metrics.size());
        assertEquals(8, metrics.metrics.get(0).msg_id);

        archive.markChatGone(-2000);
        TLMethod_messages_reportFeedEvents events = new TLMethod_messages_reportFeedEvents();
        events.events = new ArrayList<>();
        events.events.add(feedEvent(-CHANNEL, 9));
        events.events.add(feedEvent(2000, 1));
        assertFalse(DeletedShield.allows(ACCOUNT, events));
        events.events = new ArrayList<>();
        events.events.add(feedEvent(-CHANNEL, 9));
        events.events.add(feedEvent(-CHANNEL, 8));
        assertTrue(DeletedShield.allows(ACCOUNT, events));
        assertEquals(1, events.events.size());
    }

    private static TLGen_InputFeedEvent feedEvent(long channelId, int postId) {
        TLGen_InputFeedEvent event = new TLGen_InputFeedEvent();
        event.peer = channelPeer(channelId);
        event.msg_id = postId;
        return event;
    }

    @Test
    public void draftsDropTheReplyWithoutTouchingOtherFlags() {
        archive.add(USER, true, 33);
        TLMethod_messages_saveDraft draft = new TLMethod_messages_saveDraft();
        draft.peer = userPeer(USER);
        draft.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
        draft.reply_to.reply_to_msg_id = 33;
        draft.flags = 3;
        assertTrue(DeletedShield.allows(ACCOUNT, draft));
        assertEquals(null, draft.reply_to);
        assertEquals(3, draft.flags);
    }

    @Test
    public void lostChatsCanBeJoinedAgainAndLeftOnce() {
        archive.markChatGone(CHANNEL);
        TLMethod_channels_joinChannel join = new TLMethod_channels_joinChannel();
        join.channel = inputChannel(-CHANNEL);
        assertTrue(DeletedShield.allows(ACCOUNT, join));

        TLMethod_channels_getFullChannel full = new TLMethod_channels_getFullChannel();
        full.channel = inputChannel(-CHANNEL);
        DeletedShield.permit(full);
        assertTrue(DeletedShield.allows(ACCOUNT, full));
        assertFalse(DeletedShield.allows(ACCOUNT, full));
    }

    @Test
    public void scheduledMessagesHaveTheirOwnIds() {
        archive.add(USER, true, 5);
        TLMethod_messages_getScheduledMessages scheduled = new TLMethod_messages_getScheduledMessages();
        scheduled.peer = userPeer(USER);
        scheduled.id = ids(5);
        assertTrue(DeletedShield.allows(ACCOUNT, scheduled));
        TLMethod_messages_editMessage edit = new TLMethod_messages_editMessage();
        edit.peer = userPeer(USER);
        edit.id = 5;
        edit.schedule_date = 1;
        assertTrue(DeletedShield.allows(ACCOUNT, edit));
    }

    @Test
    public void flushedSecretChatsKeepOnlyWhatCameBeforeTheFlush() {
        long secret = DialogObject.makeEncryptedDialogId(5);
        archive.markFlushed(secret, -100);
        assertTrue(archive.isKept(secret, -99));
        assertFalse(archive.isKept(secret, -100));
        assertFalse(archive.isKept(secret, -101));
        archive.markChatBack(secret);
        assertTrue(archive.isKept(secret, -99));
    }

    @Test
    public void loadingNewerHistoryStartsFromTheMessageBefore() {
        archive.add(CHANNEL, false, 50);
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> older ? 40 : 60;
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = channelPeer(-CHANNEL);
        history.offset_id = 50;
        history.add_offset = -31;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(40, history.offset_id);
        history.offset_id = 50;
        history.add_offset = 0;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(60, history.offset_id);
    }

    @Test
    public void historyCursorNextToAGapMovesByOneId() {
        archive.add(CHANNEL, false, 50);
        archive.add(CHANNEL, false, 51);
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> adjacent ? 0 : 2000;
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = channelPeer(-CHANNEL);
        history.offset_id = 50;
        history.add_offset = -1;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(52, history.offset_id);
        assertEquals(0, history.add_offset);
        history.offset_id = 51;
        history.add_offset = -31;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(49, history.offset_id);
        assertEquals(-30, history.add_offset);
    }

    @Test
    public void expiredMediaIsStillOnTheServer() {
        archive.add(USER, 1 | DeletedArchive.MEDIA_ONLY, 5);
        assertTrue(archive.isKept(USER, 5));
        assertFalse(archive.isDeleted(USER, 5));
        TLMethod_messages_deleteMessages delete = new TLMethod_messages_deleteMessages();
        delete.id = ids(5);
        assertTrue(DeletedShield.allows(ACCOUNT, delete));
        assertEquals(ids(5), delete.id);
        archive.add(USER, true, 5);
        assertTrue(archive.isDeleted(USER, 5));
        assertFalse(DeletedShield.allows(ACCOUNT, delete));
    }

    @Test
    public void messagesLostWithTheirChatStayHiddenAfterTheReturn() {
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT, 5);
        archive.markChatGone(CHANNEL);
        archive.markChatBack(CHANNEL);
        assertTrue(archive.isLostWithChat(CHANNEL, 5));
        assertTrue(archive.isDeleted(CHANNEL, 5));
        assertFalse(archive.isDeleted(CHANNEL, 6));
    }

    @Test
    public void savedMessagesFromALostChatStayReachable() {
        archive.markChatGone(CHANNEL);
        TLMethod_messages_getSavedHistory saved = new TLMethod_messages_getSavedHistory();
        saved.peer = channelPeer(-CHANNEL);
        saved.offset_id = 9;
        assertTrue(DeletedShield.allows(ACCOUNT, saved));
        assertEquals(9, saved.offset_id);
        saved.parent_peer = channelPeer(-CHANNEL);
        assertFalse(DeletedShield.allows(ACCOUNT, saved));

        TLMethod_messages_search search = new TLMethod_messages_search();
        search.peer = userPeer(USER);
        search.saved_peer_id = channelPeer(-CHANNEL);
        assertTrue(DeletedShield.allows(ACCOUNT, search));
    }

    @Test
    public void forwardingIntoATopicChecksTheTopicInItsOwnChat() {
        archive.add(CHANNEL, false, 7);
        TLMethod_messages_forwardMessages forward = new TLMethod_messages_forwardMessages();
        forward.from_peer = channelPeer(-CHANNEL);
        forward.to_peer = channelPeer(2000);
        forward.id = ids(1);
        forward.top_msg_id = 7;
        assertTrue(DeletedShield.allows(ACCOUNT, forward));
        archive.add(-2000, false, 7);
        assertFalse(DeletedShield.allows(ACCOUNT, forward));
    }

    @Test
    public void afterTheReturnTheServerDecidesWhatStillExists() {
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT, 950);
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = channelPeer(-CHANNEL);
        history.offset_id = 950;
        history.add_offset = -10;
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> 0;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(950, history.offset_id);
        assertEquals(-10, history.add_offset);

        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> 5005;
        history.add_offset = -1;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(5005, history.offset_id);
        assertEquals(-1, history.add_offset);
    }

    @Test
    public void aMessageDeletedWhileTheChatWasLostIsNotNamedAfterTheReturn() {
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT | DeletedArchive.DELETED_WHILE_LOST, 950);
        DeletedShield.liveMessages = (account, dialogId, topicId, messageId, older, adjacent) -> 0;
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = channelPeer(-CHANNEL);
        history.offset_id = 950;
        assertTrue(DeletedShield.allows(ACCOUNT, history));
        assertEquals(951, history.offset_id);
    }

    @Test
    public void onlyAMessageDeletedOnItsOwnIsDeletedForGood() {
        archive.add(CHANNEL, false, 1);
        archive.add(CHANNEL, true, 2);
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT | DeletedArchive.DELETED_WHILE_LOST, 3);
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT, 4);
        archive.add(CHANNEL, DeletedArchive.MEDIA_ONLY, 5);
        archive.markChatGone(CHANNEL);
        ArrayList<Integer> deleted = new ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            if (archive.isDeletedForGood(CHANNEL, id)) {
                deleted.add(id);
            }
        }
        assertEquals(ids(1, 2, 3), deleted);
    }

    @Test
    public void threadsWorkAgainAfterTheReturn() {
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT, 7);
        archive.add(CHANNEL, false, 8);
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT | DeletedArchive.DELETED_WHILE_LOST, 9);
        for (int root = 7; root <= 9; root++) {
            boolean back = root == 7;
            TLMethod_messages_getReplies replies = new TLMethod_messages_getReplies();
            replies.peer = channelPeer(-CHANNEL);
            replies.msg_id = root;
            assertEquals(back, DeletedShield.allows(ACCOUNT, replies));
            TLMethod_messages_readDiscussion read = new TLMethod_messages_readDiscussion();
            read.peer = channelPeer(-CHANNEL);
            read.msg_id = root;
            read.read_max_id = 100;
            assertEquals(back, DeletedShield.allows(ACCOUNT, read));

            TLRPC.TL_messages_sendMessage comment = new TLRPC.TL_messages_sendMessage();
            comment.peer = channelPeer(-CHANNEL);
            comment.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
            comment.reply_to.reply_to_msg_id = root;
            assertTrue(DeletedShield.allows(ACCOUNT, comment));
            assertEquals(back, comment.reply_to != null);
            comment.reply_to = new TLGen_InputReplyTo_inputReplyToMessage();
            comment.reply_to.reply_to_msg_id = 100;
            ((TLGen_InputReplyTo_inputReplyToMessage) comment.reply_to).top_msg_id = root;
            assertEquals(back, DeletedShield.allows(ACCOUNT, comment));
        }
        TLMethod_messages_sendReaction reaction = new TLMethod_messages_sendReaction();
        reaction.peer = channelPeer(-CHANNEL);
        reaction.msg_id = 7;
        assertFalse(DeletedShield.allows(ACCOUNT, reaction));
    }

    @Test
    public void anUpgradedGroupIsLostWithItsSupergroup() {
        archive.noteUpgrade(-300, CHANNEL);
        assertFalse(archive.isChatGone(-300));
        archive.markChatGone(CHANNEL);
        TLGen_InputPeer_inputPeerChat group = new TLGen_InputPeer_inputPeerChat();
        group.chat_id = 300;
        TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
        history.peer = group;
        assertFalse(DeletedShield.allows(ACCOUNT, history));
        archive.markChatBack(CHANNEL);
        assertTrue(DeletedShield.allows(ACCOUNT, history));
    }

    @Test
    public void onlyWhatIsGoneForGoodIsKeptWholeAfterTheReturn() {
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT, 5);
        archive.add(CHANNEL, false, 6);
        archive.markChatGone(CHANNEL);
        assertTrue(archive.isGoneWithChat(CHANNEL, 5));
        assertTrue(archive.isGoneWithChat(CHANNEL, 99));
        archive.markChatBack(CHANNEL);
        assertFalse(archive.isGoneWithChat(CHANNEL, 5));
        assertTrue(archive.isGoneWithChat(CHANNEL, 6));
        assertFalse(archive.isGoneWithChat(CHANNEL, 99));
        archive.add(CHANNEL, DeletedArchive.WITH_CHAT | DeletedArchive.DELETED_WHILE_LOST, 7);
        assertTrue(archive.isGoneWithChat(CHANNEL, 7));
        assertTrue(archive.isLostWithChat(CHANNEL, 7));
        assertTrue(archive.mayStillExist(CHANNEL, 5));
        assertFalse(archive.mayStillExist(CHANNEL, 6));
        assertFalse(archive.mayStillExist(CHANNEL, 7));
        assertTrue(archive.hasLostBefore(CHANNEL, 6));
        assertFalse(archive.hasLostBefore(CHANNEL, 5));
        archive.reset();
        archive.add(CHANNEL, false, 5);
        assertFalse(archive.hasLostBefore(CHANNEL, 6));
    }
}
