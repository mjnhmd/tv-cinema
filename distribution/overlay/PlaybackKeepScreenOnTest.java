package com.fongmi.android.tv.ui.activity;

import androidx.media3.common.Player;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlaybackKeepScreenOnTest {

    @Test
    public void keepsScreenOnWhilePlayingOrBufferingAndReleasesWhenPausedOrEnded() {
        assertTrue(PlaybackActivity.shouldKeepScreenOn(true, Player.STATE_READY));
        assertTrue(PlaybackActivity.shouldKeepScreenOn(false, Player.STATE_BUFFERING));
        assertTrue(PlaybackActivity.shouldKeepScreenOn(true, Player.STATE_BUFFERING));
        assertFalse(PlaybackActivity.shouldKeepScreenOn(false, Player.STATE_READY));
        assertFalse(PlaybackActivity.shouldKeepScreenOn(false, Player.STATE_IDLE));
        assertFalse(PlaybackActivity.shouldKeepScreenOn(false, Player.STATE_ENDED));
    }
}
