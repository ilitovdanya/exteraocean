package org.telegram.ui.Stars;

import com.exteragram.messenger.player.rhythm.RhythmTap;

import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

/**
 * ExteraOcean "Profile v2": makes the profile gifts flash to the beat while the music of this very profile is playing.
 * Beats come from {@link RhythmTap}, which reports them at the moment they are heard.
 */
final class GiftsBeat {

    /** One gift: the whole bubble lights up white and swells a little on every beat. */
    static final class Flash {
        private float level;   // 1 on the hit, fades quickly
        private float swell;   // follows the level softly, so that the size does not jerk

        float level() {
            return level;
        }

        float swell() {
            return swell;
        }

        void copy(Flash b) {
            level = b.level;
            swell = b.swell;
        }

        private void hit(float strength) {
            level = Math.max(level, strength);
        }

        private void step(float dt) {
            swell += (level - swell) * (1f - (float) Math.exp(-dt / SWELL_S));
            level *= (float) Math.exp(-dt / FADE_S);
        }
    }

    private static final float SWELL_S = 0.035f;
    private static final float FADE_S = 0.2f;
    private static final float MIN_FLASH = 0.5f;  // quiet beats are still seen
    private static final float OFFBEAT = 0.5f;    // half of the gifts flash weaker, the halves take turns
    private static final float MIN_HAT = 0.25f;

    private final int currentAccount;
    private final long dialogId;
    private final RhythmTap.State state = new RhythmTap.State();
    private boolean listening;
    private int beats;

    /** Hi-hats, 0..1: the sparkles flash. */
    float shimmer;

    GiftsBeat(int currentAccount, long dialogId) {
        this.currentAccount = currentAccount;
        this.dialogId = dialogId;
    }

    private boolean isProfileMusicPlaying() {
        final MediaController controller = MediaController.getInstance();
        final MessageObject message = controller.getPlayingMessageObject();
        if (message == null || message.currentAccount != currentAccount || !message.isMusic() || controller.isMessagePaused()) {
            return false;
        }
        final MessagesController.SavedMusicList list = controller.currentSavedMusicList;
        if (list != null && list.currentAccount == currentAccount && list.dialogId == dialogId) {
            return true;
        }
        final TLRPC.UserFull user = dialogId > 0 ? MessagesController.getInstance(currentAccount).getUserFull(dialogId) : null;
        final TLRPC.Document document = message.getDocument();
        return user != null && user.saved_music != null && document != null && user.saved_music.id == document.id;
    }

    void stop() {
        setListening(false);
    }

    private void setListening(boolean listening) {
        if (this.listening == listening) return;
        this.listening = listening;
        RhythmTap.setEnabled(this, listening);
    }

    /** Once per frame, before the gifts are laid out. */
    void step(java.util.List<ProfileGiftsView.Gift> gifts, float dt) {
        setListening(isProfileMusicPlaying());
        final RhythmTap tap = listening ? RhythmTap.getCurrent() : null;
        if (tap != null) {
            state.clearEvents();
            tap.read(state);
            if (state.hat > MIN_HAT) {
                shimmer = Math.max(shimmer, Math.min(1f, state.hat));
            }
            if (state.beat > 0f || state.drop) {
                if (state.downbeat) beats = 0;
                final float strength = MIN_FLASH + (1f - MIN_FLASH) * Math.min(1f, state.beat);
                for (int i = 0; i < gifts.size(); ++i) {
                    final float flash;
                    if (state.drop) {
                        flash = 1f;
                    } else if (state.downbeat || (i + beats) % 2 == 0) {
                        flash = strength; // the first beat of a bar lights everything up
                    } else {
                        flash = strength * OFFBEAT;
                    }
                    gifts.get(i).flash.hit(flash);
                }
                beats++;
            }
        }
        shimmer *= (float) Math.exp(-dt / 0.18f);
        for (int i = 0; i < gifts.size(); ++i) {
            gifts.get(i).flash.step(dt);
        }
    }
}
