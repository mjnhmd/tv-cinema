package com.fongmi.android.tv.api.config;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.ui.PlayerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.github.catvod.utils.Prefers;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CinemaMobilePlaybackAndroidTest {
    private final CinemaMobileTestSupport support = new CinemaMobileTestSupport();

    @Test public void phoneVideoPlaysPausesSeeksAndReturnsFromFullscreen() throws Exception {
        support.start();
        VideoActivity video = null;
        try {
            File fixture = new File(support.activity.getExternalFilesDir(null), "cinema-window-render-fixture.mp4");
            assertTrue("Install the generated local H.264/AAC fixture", fixture.isFile());
            support.main(() -> {
                Prefers.put("player_engine", PlayerSetting.ENGINE_EXO);
                Prefers.put("render", PlayerSetting.RENDER_SURFACE);
                Prefers.put("background", 0);
            });
            video = (VideoActivity) support.instrumentation.startActivitySync(new Intent(
                    support.activity, VideoActivity.class).putExtra("key", "push_agent")
                    .putExtra("id", Uri.fromFile(fixture).toString()).putExtra("name", "手机播放测试")
                    .putExtra("pic", "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            VideoActivity activity = video;
            PlayerView view = support.read(() -> activity.findViewById(R.id.player));
            support.await(() -> view.getPlayer() != null && view.getPlayer().getPlaybackState() == Player.STATE_READY
                    && view.getPlayer().isPlaying() && activity.getPlayerPosition() > 500, "Local video plays");
            Player player = support.read(view::getPlayer);
            support.main(() -> player.setVolume(0));
            assertTrue(support.read(() -> player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_AUDIO)));
            assertVideo((SurfaceView) support.read(view::getVideoSurfaceView));

            UiDevice device = UiDevice.getInstance(support.instrumentation);
            View control = support.read(() -> activity.findViewById(R.id.control));
            View seek = support.read(() -> control.findViewById(R.id.seek));
            View timeBar = support.read(() -> seek.findViewById(androidx.media3.ui.R.id.exo_progress));
            TextView durationView = support.read(() -> seek.findViewById(androidx.media3.ui.R.id.exo_duration));
            TextView positionView = support.read(() -> seek.findViewById(androidx.media3.ui.R.id.exo_position));
            View fullscreenButton = support.read(() -> control.findViewById(R.id.fullscreen));

            // Tap video surface to open portrait HUD and verify seek bar is visible and bound.
            int[] vidCoords = screenCenterAndWidth(support.read(() -> activity.findViewById(R.id.video)));
            device.click(vidCoords[0], vidCoords[1]);
            try {
                support.await(() -> control.getVisibility() == View.VISIBLE
                        && seek.getVisibility() == View.VISIBLE
                        && timeBar.getVisibility() == View.VISIBLE
                        && fullscreenButton.getVisibility() == View.VISIBLE
                        && isValidDuration(durationView.getText().toString()),
                        "Portrait HUD shows live bound progress bar and fullscreen button");
            } catch (AssertionError err) {
                String diag = support.read(() -> "vid=(" + vidCoords[0] + "," + vidCoords[1] + ")"
                        + " controlVis=" + control.getVisibility()
                        + " seekVis=" + seek.getVisibility()
                        + " timeBarVis=" + timeBar.getVisibility()
                        + " timeBarH=" + timeBar.getHeight()
                        + " fsVis=" + fullscreenButton.getVisibility()
                        + " durText=" + durationView.getText()
                        + " posText=" + positionView.getText()
                        + " playerDur=" + player.getDuration()
                        + " isOwner=" + (activity.getPlayerPosition() >= 0));
                throw new AssertionError(err.getMessage() + " | " + diag, err);
            }
            int minBarHeightPx = Math.round(36 * support.read(() -> activity.getResources().getDisplayMetrics().density));
            assertTrue("DefaultTimeBar must have >=36dp touch height", support.read(timeBar::getHeight) >= minBarHeightPx);
            assertFalse("Position label must not stay blank", support.read(() -> positionView.getText().toString().trim().isEmpty()));
            device.waitForIdle(1000);
            device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-portrait-controls.png"));

            // Real touch scrub on the visible progress bar must seek the player.
            long duration = support.read(player::getDuration);
            assertTrue("Fixture must report positive duration", duration >= 20000);
            if (support.read(control::getVisibility) != View.VISIBLE) {
                tapCenter(device, support.read(() -> activity.findViewById(R.id.video)));
                support.await(() -> control.getVisibility() == View.VISIBLE, "Re-show portrait HUD before scrubbing");
            }
            int[] barLoc = screenCenterAndWidth(timeBar);
            int startX = barLoc[2] + Math.round(barLoc[3] * 0.15f);
            int targetX = barLoc[2] + Math.round(barLoc[3] * 0.65f);
            device.drag(startX, barLoc[1], targetX, barLoc[1], 18);
            long minExpected = Math.round(duration * 0.45);
            support.await(() -> activity.getPlayerPosition() >= minExpected,
                    "Dragging visible DefaultTimeBar seeks playback forward");

            // Pause and resume via HUD play button.
            support.main(() -> activity.findViewById(R.id.play).performClick());
            support.await(() -> !player.isPlaying(), "Touch pause action pauses playback");
            support.main(() -> activity.findViewById(R.id.play).performClick());
            support.await(player::isPlaying, "Touch play action resumes playback");

            // Enter fullscreen via the visible portrait fullscreen button (not just double-tap).
            if (support.read(control::getVisibility) != View.VISIBLE) {
                tapCenter(device, support.read(() -> activity.findViewById(R.id.video)));
                support.await(() -> control.getVisibility() == View.VISIBLE, "Show HUD before tapping fullscreen");
            }
            tapCenter(device, fullscreenButton);
            support.await(() -> activity.isFullscreenForPlayback()
                    && activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                    && activity.findViewById(R.id.video).getWidth() > activity.findViewById(R.id.video).getHeight()
                    && activity.findViewById(R.id.video).getHeight() >= activity.getWindow().getDecorView().getHeight() - 10,
                    "Fullscreen fills the landscape phone display");
            assertVideo((SurfaceView) support.read(view::getVideoSurfaceView));

            // Wait past the old 2s auto-rotate sensor timer to ensure fullscreen does not bounce back.
            SystemClock.sleep(2500);
            assertTrue("Fullscreen must remain locked without bouncing back", support.read(activity::isFullscreenForPlayback));

            // Show fullscreen HUD, verify seek bar + fullscreen exit + controls, and capture screenshot.
            if (support.read(control::getVisibility) != View.VISIBLE) {
                tapCenter(device, support.read(() -> activity.findViewById(R.id.video)));
            }
            support.await(() -> control.getVisibility() == View.VISIBLE
                    && seek.getVisibility() == View.VISIBLE
                    && fullscreenButton.getVisibility() == View.VISIBLE
                    && isValidDuration(durationView.getText().toString()),
                    "Fullscreen HUD shows bound progress bar and controls");
            SystemClock.sleep(300);
            device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-fullscreen-controls.png"));

            // Exit fullscreen via the fullscreen button and confirm detail view stays open & playing.
            if (support.read(control::getVisibility) != View.VISIBLE) {
                tapCenter(device, support.read(() -> activity.findViewById(R.id.video)));
                support.await(() -> control.getVisibility() == View.VISIBLE, "Re-show fullscreen HUD");
            }
            tapCenter(device, fullscreenButton);
            support.await(() -> !activity.isFullscreenForPlayback(), "Fullscreen toggle returns to phone detail");
            assertFalse("Exiting fullscreen must keep the phone detail activity open", support.read(activity::isFinishing));
            assertSame(player, support.read(view::getPlayer));
            support.await(player::isPlaying, "Video continues after fullscreen exit");
        } finally {
            VideoActivity activity = video;
            support.main(() -> { if (activity != null) activity.finish(); });
            support.close();
        }
    }

    private boolean isValidDuration(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        return !trimmed.isEmpty() && !"00:00".equals(trimmed) && !"0:00".equals(trimmed) && !"--:--".equals(trimmed);
    }

    private void tapCenter(UiDevice device, View view) {
        int[] coords = screenCenterAndWidth(view);
        device.click(coords[0], coords[1]);
    }

    private int[] screenCenterAndWidth(View view) {
        return support.read(() -> {
            int[] loc = new int[2];
            view.getLocationOnScreen(loc);
            int width = view.getWidth();
            int height = view.getHeight();
            return new int[]{loc[0] + width / 2, loc[1] + height / 2, loc[0], width};
        });
    }

    private void assertVideo(SurfaceView surface) throws Exception {
        Bitmap frame = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888);
        CountDownLatch copied = new CountDownLatch(1);
        AtomicInteger result = new AtomicInteger(-1);
        support.main(() -> PixelCopy.request(surface, frame, code -> {
            result.set(code);
            copied.countDown();
        }, new Handler(Looper.getMainLooper())));
        assertTrue(copied.await(5, TimeUnit.SECONDS));
        assertEquals(PixelCopy.SUCCESS, result.get());
        Set<Integer> colors = new HashSet<>();
        for (int row = 0; row < 36; row++) for (int column = 0; column < 64; column++) colors.add(frame.getPixel(column, row));
        frame.recycle();
        assertTrue("Actual decoded video must not be a solid black/green frame", colors.size() > 8);
    }
}
