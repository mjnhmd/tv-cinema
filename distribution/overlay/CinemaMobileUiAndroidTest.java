package com.fongmi.android.tv.api.config;

import android.content.Intent;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodOvalBinding;
import com.fongmi.android.tv.databinding.AdapterVodRectBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.UpdateListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.FolderActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.ChannelAdapter;
import com.fongmi.android.tv.ui.adapter.SearchAdapter;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.dialog.UpdateDialog;
import com.fongmi.android.tv.ui.holder.VodOvalHolder;
import com.fongmi.android.tv.ui.holder.VodRectHolder;
import com.github.catvod.utils.Prefers;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CinemaMobileUiAndroidTest {
    private final CinemaMobileTestSupport support = new CinemaMobileTestSupport();
    private final UiDevice device = UiDevice.getInstance(support.instrumentation);

    @Before public void setup() throws Exception { support.start(); }
    @After public void cleanup() throws Exception {
        support.main(() -> Setting.putThemeColor(Setting.THEME_DEFAULT));
        support.close();
    }

    @Test public void phoneSettingsCatalogAndCancelledDiscoveryPreserveCurrentSource() throws Exception {
        String pkg = support.instrumentation.getTargetContext().getPackageName();
        assertEquals("TV Cinema", support.activity.getApplicationInfo().loadLabel(support.activity.getPackageManager()).toString());
        support.await(() -> support.activity.findViewById(R.id.setting).isShown(), "Phone navigation is ready");
        assertTrue(device.hasObject(By.res(pkg, "navigation")));
        device.findObject(By.res(pkg, "setting")).click();
        support.await(() -> support.activity.findViewById(R.id.builtinSources) != null
                && support.activity.findViewById(R.id.builtinSources).isShown(), "Cinema settings rows appear");
        assertTrue(device.hasObject(By.res(pkg, "discoverSources")));
        device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-settings.png"));
        device.findObject(By.res(pkg, "builtinSources")).click();
        support.instrumentation.waitForIdleSync();
        assertTrue(CinemaSources.catalogEntries().size() >= 6);
        assertTrue(device.hasObject(By.textContains("饭太硬")));
        assertEquals(support.configUrl, Config.vod().getUrl());
        device.pressBack();
        String before = CinemaDiscovery.hasCandidate()
                ? CinemaDiscovery.candidateContent(CinemaDiscovery.candidateUrl()) : "";
        device.findObject(By.res(pkg, "discoverSources")).click();
        support.instrumentation.waitForIdleSync();
        assertTrue(device.hasObject(By.text(support.activity.getString(R.string.cinema_discover_start))));
        device.pressBack();
        assertEquals(before, CinemaDiscovery.hasCandidate()
                ? CinemaDiscovery.candidateContent(CinemaDiscovery.candidateUrl()) : "");
        assertEquals(support.configUrl, Config.vod().getUrl());
        support.main(() -> {
            Prefers.getPrefers().edit().remove("cinema_sources_seeded_version").commit();
            CinemaSources.install();
        });
        assertEquals("Existing phone subscription is preserved", support.configUrl, Config.vod().getUrl());
    }

    @Test public void phoneUpdateTelemetryAndBackCancellationWork() {
        AtomicInteger cancelled = new AtomicInteger();
        UpdateDialog dialog = UpdateDialog.create().title("Cinema 更新").desc("手机更新线路测试")
                .listener(new UpdateListener() {
                    @Override public void onConfirm(View view) { view.setEnabled(false); }
                    @Override public void onCancel(View view) { cancelled.incrementAndGet(); }
                });
        support.main(() -> {
            dialog.show(support.activity);
            support.activity.getSupportFragmentManager().executePendingTransactions();
            dialog.setTesting();
            dialog.setSource(2, 3);
            dialog.setProgress(37);
            dialog.setTransfer(1572864, 125);
        });
        support.instrumentation.waitForIdleSync();
        TextView status = support.read(() -> dialog.getDialog().findViewById(R.id.updateStatus));
        assertTrue(support.read(() -> status.getText().toString().contains("1.5 MB/s")));
        assertTrue(support.read(() -> status.getText().toString().contains("2:05")));
        device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-update.png"));
        device.pressBack();
        support.instrumentation.waitForIdleSync();
        assertEquals(1, cancelled.get());
    }

    @Test public void phoneThemeChangeAndPreloadSettingsPreserveConfigAndNav() throws Exception {
        String pkg = support.instrumentation.getTargetContext().getPackageName();
        support.await(() -> support.activity.findViewById(R.id.setting).isShown(), "Phone navigation is ready");
        device.findObject(By.res(pkg, "setting")).click();
        support.await(() -> support.activity.findViewById(R.id.builtinSources) != null
                && support.activity.findViewById(R.id.builtinSources).isShown(), "Cinema settings rows appear");

        // Open Preload settings and verify MaterialSwitch has visible card styling.
        support.main(() -> support.activity.change(4));
        support.await(() -> support.activity.findViewById(R.id.preloadNext) != null
                && support.activity.findViewById(R.id.preloadNext).isShown(), "Preload settings page opens");
        device.waitForIdle(1000);
        device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-preload.png"));

        // Trigger theme change recreate and verify VodConfig & bottom nav stay intact.
        support.main(() -> {
            Setting.putThemeColor(Setting.THEME_AMBER_GOLD);
            RefreshEvent.theme();
        });
        support.await(() -> device.hasObject(By.res(pkg, "vod")) && device.hasObject(By.res(pkg, "setting")),
                "Bottom navigation stays visible after theme recreation");
        assertEquals("Theme recreate must preserve VodConfig URL", support.configUrl, VodConfig.get().getConfig().getUrl());
        assertFalse("Theme recreate must not clear VodConfig sites", VodConfig.get().getSites().isEmpty());
    }

    @Test public void phoneFolderDestroyAndRecycledHoldersSurviveDestroyedActivity() throws Exception {
        byte[] png = Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==", Base64.DEFAULT);
        String posterUrl = support.url("/poster.png");
        support.server.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath();
                if (path != null && path.startsWith("/poster.png")) {
                    return new MockResponse().setHeader("Content-Type", "image/png").setBody(new Buffer().write(png));
                }
                if (path != null && path.startsWith("/api")) {
                    String json = "{\"page\":1,\"pagecount\":1,\"limit\":20,\"total\":2,\"list\":["
                            + "{\"vod_id\":\"f1\",\"vod_name\":\"文件夹测试1\",\"vod_pic\":\"" + posterUrl + "\",\"vod_remarks\":\"HD\"},"
                            + "{\"vod_id\":\"f2\",\"vod_name\":\"文件夹测试2\",\"vod_pic\":\"" + posterUrl + "\",\"vod_remarks\":\"4K\"}"
                            + "]}";
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody(json);
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        Vod root = new Vod();
        root.setId("folder-root");
        root.setName("测试文件夹");
        Intent intent = new Intent(support.instrumentation.getTargetContext(), FolderActivity.class)
                .putExtra("key", "mobile-fixture")
                .putExtra("result", Result.folder(root))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        FolderActivity folder = (FolderActivity) support.instrumentation.startActivitySync(intent);
        support.await(() -> device.hasObject(By.text("文件夹测试1")), "Folder list renders VodListHolder items");
        support.instrumentation.waitForIdleSync();

        // Closing FolderActivity triggers TypeFragment.onDestroyView -> recycler.setAdapter(null) -> VodListHolder.unbind().
        support.main(folder::finish);
        support.await(folder::isDestroyed, "FolderActivity finishes and destroys without Glide destroyed-activity crash");

        // Verify the remaining mobile view holders/adapters also clear safely on a destroyed Activity context.
        support.main(() -> {
            LayoutInflater inflater = LayoutInflater.from(folder);
            FrameLayout parent = new FrameLayout(folder);
            VodAdapter.OnClickListener vodListener = new VodAdapter.OnClickListener() {
                @Override public void onItemClick(Vod item) { }
                @Override public boolean onLongClick(Vod item) { return false; }
            };
            VodOvalHolder ovalHolder = new VodOvalHolder(AdapterVodOvalBinding.inflate(inflater, parent, false), vodListener);
            ovalHolder.unbind();
            VodRectHolder rectHolder = new VodRectHolder(AdapterVodRectBinding.inflate(inflater, parent, false), vodListener);
            rectHolder.unbind();
            SearchAdapter searchAdapter = new SearchAdapter(item -> { });
            SearchAdapter.ViewHolder searchHolder = searchAdapter.onCreateViewHolder(parent, 0);
            searchAdapter.onViewRecycled(searchHolder);
            ChannelAdapter channelAdapter = new ChannelAdapter(new ChannelAdapter.OnClickListener() {
                @Override public void onItemClick(Channel item) { }
                @Override public boolean onLongClick(Channel item) { return false; }
            });
            ChannelAdapter.ViewHolder channelHolder = channelAdapter.onCreateViewHolder(parent, 0);
            channelAdapter.onViewRecycled(channelHolder);
        });
    }

    @Test public void phoneCollectDetailFailureStaysOnDetailWithSwitchSourceAction() throws Exception {
        String pkg = support.instrumentation.getTargetContext().getPackageName();
        support.server.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath();
                if (path != null && path.contains("ids=broken-1")) {
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody("{\"list\":[]}");
                }
                if (path != null && path.contains("ids=working-2")) {
                    String detail = "{\"list\":[{\"vod_id\":\"working-2\",\"vod_name\":\"备用源测试片\","
                            + "\"vod_play_from\":\"测试线路\",\"vod_play_url\":\"第1集$http://127.0.0.1:1/test.mp4\"}]}";
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody(detail);
                }
                return new MockResponse().setHeader("Content-Type", "application/json").setBody("{\"list\":[]}");
            }
        });
        Vod fallback = new Vod();
        fallback.setSite(VodConfig.get().getSite("mobile-fixture"));
        fallback.setId("working-2");
        fallback.setName("备用源测试片");
        java.util.ArrayList<Vod> candidates = new java.util.ArrayList<>();
        candidates.add(fallback);

        Intent intent = new Intent(support.instrumentation.getTargetContext(), VideoActivity.class)
                .putExtra("key", "mobile-fixture")
                .putExtra("id", "broken-1")
                .putExtra("name", "备用源测试片")
                .putExtra("collect", true)
                .putParcelableArrayListExtra("sources", candidates)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        VideoActivity video = (VideoActivity) support.instrumentation.startActivitySync(intent);
        try {
            support.await(() -> device.hasObject(By.res(pkg, "detailEmptySwitch")),
                    "Empty detail failure card with switch-source button must stay visible instead of finishing");
            assertFalse("VideoActivity must NOT finish silently on collect detail failure",
                    support.read(() -> video.isFinishing() || video.isDestroyed()));
            assertTrue(device.hasObject(By.res(pkg, "detailEmptyRetry")));
            assertTrue(device.hasObject(By.res(pkg, "detailEmptyBack")));
            device.takeScreenshot(new File(support.activity.getExternalFilesDir(null), "cinema-mobile-detail-empty.png"));

            device.findObject(By.res(pkg, "detailEmptySwitch")).click();
            support.await(() -> device.hasObject(By.text("测试线路")),
                    "Tapping 一键换源 switches to candidate source and renders detail flags");
        } finally {
            support.main(video::finish);
            support.instrumentation.waitForIdleSync();
        }
    }
}
