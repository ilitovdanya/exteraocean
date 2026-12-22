package org.telegram.ui.Stars;

import com.exteragram.messenger.player.rhythm.RhythmTap;

import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

/**
 * ExteraOcean "Profile v2": makes the profile gifts jump to the beat while the music of this very profile is playing.
 * Beats come from {@link RhythmTap}, which reports them at the moment they are heard.
 */
final class GiftsBeat {

    /** One gift: a ball on the floor. Every beat throws it up, a spring brings it back. */
    static final class Jump {
        private float x, v;    // height (1 = a full jump) and speed
        private float punch;   // 1 on the hit, fades quickly
        private float side = 1f;

        /** 0 on the floor, 1 at the top of a full jump. */
        float height() {
            return Math.max(0f, x);
        }

        /** How hard the ball is pressed into the floor after landing. */
        float squash() {
            return Math.min(1f, Math.max(0f, -x) * 2.5f);
        }

        float punch() {
            return punch;
        }

        /** -1..1, the gift leans to the other side on every jump. */
        float lean() {
            return side * height();
        }

        void copy(Jump b) {
            x = b.x;
            v = b.v;
            punch = b.punch;
            side = b.side;
        }

        private void hit(float strength) {
            v = Math.max(v, strength * LAUNCH);
            punch = Math.max(punch, strength);
            if (x < 0.15f) side = -side;
        }

        private void step(float dt) {
            for (float left = dt; left > 0f; left -= MAX_STEP) {
                final float h = Math.min(left, MAX_STEP);
                v += (-OMEGA * OMEGA * x - 2f * DAMPING * OMEGA * v) * h;
                x += v * h;
            }
            if (x > MAX_HEIGHT) {
                x = MAX_HEIGHT;
                v = Math.min(v, 0f);
            }
            punch *= (float) Math.exp(-dt / PUNCH_DECAY_S);
        }
    }

    private static final float OMEGA = (float) (2 * Math.PI * 2.4f); // up in ~0.08 s, down in ~0.23 s: fits even 180 bpm
    private static final float DAMPING = 0.42f;
    private static final float LAUNCH = OMEGA / 0.59f;               // start speed that reaches the height of 1
    private static final float MAX_HEIGHT = 1.3f;
    private static final float MAX_STEP = 1f / 240f;
    private static final float PUNCH_DECAY_S = 0.16f;
    private static final float MIN_JUMP = 0.45f;                     // quiet beats are still seen
    private static final float OFFBEAT = 0.45f;                      // half of the gifts jump lower, the halves take turns
    private static final float DROP_JUMP = 1.3f;
    private static final float MIN_HAT = 0.25f;

    private final int currentAccount;
    private final long dialogId;
    private final RhythmTap.State state = new RhythmTap.State();
    private boolean listening;
    private int beats;

    /** Smoothed bass, 0..1. */
    float bass;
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
        float targetBass = 0f;
        if (tap != null) {
            state.clearEvents();
            tap.read(state);
            targetBass = state.bass;
            if (state.hat > MIN_HAT) {
                shimmer = Math.max(shimmer, Math.min(1f, state.hat));
            }
            if (state.beat > 0f || state.drop) {
                if (state.downbeat) beats = 0;
                final float strength = MIN_JUMP + (1f - MIN_JUMP) * Math.min(1f, state.beat);
                for (int i = 0; i < gifts.size(); ++i) {
                    final float jump;
                    if (state.drop) {
                        jump = DROP_JUMP;
                    } else if (state.downbeat || (i + beats) % 2 == 0) {
                        jump = strength; // the first beat of a bar throws everything up
                    } else {
                        jump = strength * OFFBEAT;
                    }
                    gifts.get(i).jump.hit(jump);
                }
                beats++;
            }
        }
        bass += (targetBass - bass) * (1f - (float) Math.exp(-dt / (targetBass > bass ? 0.04f : 0.2f)));
        shimmer *= (float) Math.exp(-dt / 0.18f);
        for (int i = 0; i < gifts.size(); ++i) {
            gifts.get(i).jump.step(dt);
        }
    }
}
