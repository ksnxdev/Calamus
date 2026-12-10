package ksnxdev.calamus.extera;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.IOException;
import java.util.Set;

public final class ExteraPluginSource {
    private static final Set<Long> TRUSTED_CHANNELS = Set.of(
            2562664432L, 2329949330L, 2554450010L, 2189715950L, 2521243181L, 2672610568L,
            2618027830L, 2467705421L, 2863704830L, 2782987927L, 2813564336L, 2443058177L,
            2475313399L, 3490813925L, 2349438816L, 2340771630L, 2882445341L);

    private ExteraPluginSource() {}

    public static boolean isTrusted(MessageObject message, File file, File downloadedAttachment) {
        if (message.getId() <= 0 || message.getDocument() == null || downloadedAttachment == null) return false;
        try {
            if (!file.getCanonicalFile().equals(downloadedAttachment.getCanonicalFile())) return false;
        } catch (IOException e) {
            return false;
        }
        TLRPC.MessageFwdHeader forward = message.messageOwner.fwd_from;
        if (forward != null) {
            return !forward.imported && forward.channel_post > 0 && isTrustedChannel(message.currentAccount, forward.from_id);
        }
        return message.messageOwner.post && isTrustedChannel(message.currentAccount, message.messageOwner.peer_id);
    }

    private static boolean isTrustedChannel(int account, TLRPC.Peer peer) {
        if (!(peer instanceof TLRPC.TL_peerChannel) || peer.channel_id <= 0) return false;
        if (TRUSTED_CHANNELS.contains(peer.channel_id)) return true;
        TLRPC.Chat chat = MessagesController.getInstance(account).getChat(peer.channel_id);
        return ChatObject.isChannel(chat) && chat.broadcast && ChatObject.hasPublicLink(chat, "CalamusPlugins");
    }
}
