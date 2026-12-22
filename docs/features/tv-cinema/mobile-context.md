# Cinema Android mobile — 2026-11-13

## Goal and agreed scope
- User requests a phone version of this project and chooses the existing touch UI with Cinema capabilities, rather than redesigning the phone homepage/detail/player.
- Deliver a signed, installable Android ARM64 mobile APK; support an explicit ARMv7 build through the same production entry point.
- Preserve existing touch navigation, search, detail/episodes, fullscreen playback, history, favorites and ordinary subtitles. Keep the shipped TV edition's interaction unchanged.
- No new commit, push, release or signing-secret operation is authorized by this development request.

## Acceptance
- Reproducible mobile build from the pinned TV/Media3 pair and reviewed patch/copy manifest; the preserved root application is not the shipping source.
- Cinema launcher icon, splash and label. The package is now `com.mjnhmd.tvcinema`, identical to the television edition, so one Bugly product accepts both builds; the trade-off is that the phone and TV APKs can no longer coexist on one device, and reinstall replaces user data of the other edition.
- Same preset catalog/default rules as TV, without replacing an existing user configuration. Explicit source selection and manual discovery are reachable from phone settings.
- Discovery only starts after the user taps Start; fetching does not execute plugins or automatically activate a merged candidate; failure preserves the old candidate/current source.
- Update checks/downloads use this project's mobile manifest and immutable mobile assets, with package/flavor/ABI/size/hash/signer checks retained. Reject TV assets and upstream-edition metadata.
- Online wallpapers use the same six reviewed providers as TV: the refresh action re-fetches one reachable provider, replaces the cached snapshot atomically and keeps the current wallpaper when every provider fails. Startup reuses an existing cached provider snapshot instead of re-downloading.
- Cinema defaults (amber accent, danmaku on by default, next-episode preload off) apply to the phone too, without changing the existing phone layout.
- Assemble and inspect the real signed APK; run phone UI and controlled playback/source/update checks on an ARM64 emulator when available. Distinguish emulator evidence from physical-phone acceptance.
- TV production preparation and focused update/source tests still pass; mobile output never replaces the TV APK.

## Current state and findings
- Delivered local signed ARM64/ARMv7 APKs, `0.1.0+20261113.103519` /217729319, 75,213,759B /72,404,975B. Original signer/package/minSdk/ABI/packaging guards pass; exact hashes and commands are in `mobile-verification.md`.
- Final controlled API36 ARM64 suite passes8 tests in30.279s (wallpaper included); the 6-test core run with actual system Back passes24.658s: settings/catalog/explicit activation, manual fetch/failure/refetch preservation, update dialog cancellation and real H.264/AAC play/pause/seek/fullscreen/Back. A focused real-system-Back test also passes9.312s; prior immediate synthetic Back reruns were intermittent, so no broader playback claim follows from them. Debug probe runtime remains separate from signed Release inspection.
- Initial production mobile compile passes (37s / 229 tasks); 29 build-tool tests and 110 shared update/source tests pass with zero failures/errors.
- Wired mobile preset installation, Cinema icon/splash/shortcut and settings catalog/discovery/installer permission into the production patch; update routing accepts only matching Cinema mobile assets for ARM64/ARMv7.
- Bugly monitoring is shared, not mobile-specific: the same `App.onCreate()` call, Gradle dependency and proguard rules cover `mobile`, and `CinemaMonitoring` tags the report channel with `BuildConfig.FLAVOR_mode`. Verified by rebuilding the mobile ARM64 Release (`cinema-mobile-arm64.apk`), the packaged `libBugly_Native.so`, the dex Bugly classes and the compiled `setAppChannel`/`initCrashReport` calls.
- The package was unified to `com.mjnhmd.tvcinema` on 2026-11-14 so the existing `TVCinema` Bugly product accepts phone reports without a second product. `UpdateSources.CINEMA_MOBILE_PACKAGE` now aliases `CINEMA_PACKAGE`; OTA separation relies on the `mobile-*`/`leanback-*` manifest and asset names plus ABI, not on the package. `CinemaUpdateTest` was updated accordingly and still passes. Bugly console receipt is still not verified.
- Existing shared Android test sources contain TV-only tests, so mobile runtime tests need an explicitly isolated source set. Do not modify/remove existing TV tests.
- Branch `fongmi`, initial HEAD `e219421023ca6a3b7b7c1e833ba45c72adcd8637`; root worktree clean at start.
- Final work remains uncommitted on the same branch/HEAD. Mobile source fingerprint `800edeb54205126c29a2e580978c3a5ca0c5e2c1243f27c414e64fbd5f7460b8`; source list/hash evidence is `build/logs/cinema-mobile-final-inputs.sha256`.
- Actual signed ARM64 APK installed, cold-started in1854ms and exposed both Cinema settings rows in an offline emulator smoke. Task-owned emulator stopped; no existing AVD data removed.
- Paired production sources under `build/reference/wobuhui-tv` differ from the preserved root `app/`; edit the production patch/overlays, not the root mobile classes.
- Before this increment, shared `VodConfig`, `WallConfig` and playback code referenced Cinema classes/strings copied only to leanback. Explicit mobile copies fix that compilation failure without changing TV UI.
- The production wrapper builds either mode with distinct outputs. CI now builds TV ARMv7 and phone ARM64, stages both manifests and publishes them in one Release, so neither edition's `latest` URL breaks. Actual cloud publication still requires explicit authorization.
- ppm read-only search succeeded; historical source snapshots date to 2026-11-09. This checkout is outside the four managed project roots, so no project/item writes.
- No Android device connected at start. Physical-phone testing remains `not_tested`.

## Decisions and reasons
- Use the existing touch screens; the user selected a usable first release without a UI redesign.
- Keep separate package/output identities to avoid replacing the TV app or mixing OTA artifacts.
- Reuse the same reviewed source catalog and icon bytes; do not copy the TV-only animation/profile/navigation code into the phone.
- Cinema wallpaper providers, cache/snapshot handling and Cinema defaults are shared behavior, not TV-only UI, so they are enabled on mobile. Leanback-only pieces stay on TV: cached hero rotation (`CinemaHeroSnapshot`/`DiscoverHeroPresenter`), remote-focused search cards (`CinemaSearchCard`), the natural-width episode grid (`JetStreamEpisodeGrid`) and D-pad motion tuning.

## 2026-12-21 手机端全量修复（0.2.3）
- **核心问题与根因**：
  - 进度条缺失与无法拖动：`PlaybackActivity` 在首次播放 `mPlayerCallback.onPrepare()` / `onPlayerRebuild()` 中仅绑定了 `PlayerView` 而未绑定 `getSeekView().setPlayer(mController)`，导致 `PlayerSeekView` 持续停留在 `player == null` 状态（`00:00`、不画滑块、触摸被忽略）。
  - 手机端控制栏与横竖屏交互：竖屏无可见全屏切换按钮、无顶底渐变压暗遮罩、`DefaultTimeBar` 触控高度过小、横屏自动旋转 2 秒后回弹、手势快进松手后残留重拖、`LiveActivity` 锁屏误弹频道列表、竖屏单集误滑切集、刘海/挖孔屏避让用按位或 `|` 算错且缺失手势区避让。
  - UI/导航/搜索/稳定性：换主题色 `recreate()` 误清空单例子系统并触发 `VodFragment.PageAdapter` 恢复已释放分片闪退（`Fragment no longer exists for key f0`）；搜索聚合修改原站点对象且多源数量变化不触发 `AsyncListDiffer` 重绑，搜索全程无加载/空态；`CinemaSources.activate()` 失败也污染当前源；亮色壁纸下白字发白；预加载页开关未卡片化；API 24–25 百分比 inset 闪退；扫码/文件管理/弹窗重建空指针。
- **关键决策**：
  - 保持 Media3 源码只读，通过 `app/src/mobile/res/layout/exo_player_seek_view.xml` 与 `app/src/mobile/res/layout/view_wall.xml` 手机专属覆盖实现 44dp 琥珀金进度条与壁纸暗化遮罩，零影响 TV 端。
  - 保留 `SourceAggregator.mergeInto()` 原地语义以兼容既有单测；在 `Vod` 新增 `copy()` 并在 `isSameContent()` 纳入 `getSourceCount()`，`CollectFragment` 聚合与提交时传入浅拷贝。
  - `distribution/cinema-mobile-test.init.gradle` 同步隔离 AGP 9 `androidTest.kotlin` 源码集，并在 `CinemaMobilePlaybackAndroidTest` 中改为真实点击视频打开控制栏、断言 `PlayerSeekView` 实时时长与触控拖动进度条、点击可见竖屏全屏按钮并截屏复核。
- **当前状态**：
  - 所有改动已同步至 `distribution/cinema.patch`（SHA-256 `02e7999014fea209d2fe94e5c4a7ffa647f105f2f3eac050ffab1b24e9da82c8`）、`distribution/baseline.json` 与 `distribution/overlay/`。
  - 已产出本地签名 ARM64 Release APK `build/outputs/cinema-mobile-arm64.apk`（`0.2.3` / `220950726`，75,680,444 字节）并通过离线冷启动冒烟与全套 9 项 API 36 模拟器测试；待小帅确认后推送分支并触发 CI 发布正式 Release。

## 2026-12-22 手机端与 TV 端双通道崩溃与诊断日志上报（Bugly + 局域网 NAS，`0.2.5`）
- **核心问题与根因**：
  - Bugly 侧：Bugly Android SDK `4.1.9.7` 未调用 `setCollectPrivacyInfo(true)` / `setDeviceModel(Build.MODEL)`，默认上报设备型号为 `"fail"`；未注册 `CrashHandleCallback` 附带最近操作轨迹；ProGuard 仅保留 `public class com.tencent.bugly.**`，可能误混淆包级可见的 `com.tencent.bugly.proguard.c`（JCE 序列化基类）；且手动上报入口未直达 Bugly + NAS 双通道。
  - 局域网 NAS 侧：`.github/workflows/cinema-armv7.yml` 此前仅把 `CINEMA_LOG_UPLOAD_URL`（`http://192.168.31.236:1906/events`）与 `CINEMA_LOG_TOKEN` 注入 TV 构建步骤，**未注入手机 ARM64 构建步骤**；且缺少崩溃本地队列，手机不在家或主进程崩溃被 `CrashActivity` 接管时日志直接丢失，NAS 侧也无法区分 `mobile` 与 `leanback` 来源。
- **关键决策与实现**：
  - **Bugly 规范化与上下文补齐**（`distribution/overlay/CinemaMonitoring.java`、`CinemaEventLog.java`、`app/proguard-rules.pro`）：初始化前调用 `setCollectPrivacyInfo(true)` 与 `setDeviceModel(Build.MODEL)`；设置 `appChannel = BuildConfig.FLAVOR_mode`、`appVersion = BuildConfig.VERSION_NAME`、`setUploadProcess(true)`、`setBuglyLogUpload(true)`；将 `CinemaEventLog` 镜像写入 `BuglyLog.i("CinemaEvent", ...)`；注册 `CrashHandleCallback` 在崩溃/ANR 时附带最近事件轨迹（`onCrashHandleStart` + `onCrashHandleStart2GetExtraDatas` 上限 24 KiB）并同步落盘到 NAS 待传队列；ProGuard 收紧为 `-keep class com.tencent.bugly.** { *; }` 完整保留 `com.tencent.bugly.proguard.c`。
  - **局域网 NAS 手机接入与离线崩溃队列**（`distribution/overlay/CinemaCrashStore.java`、`CinemaEventUpload.java`、`App.java`、`CrashActivity.java`、`.github/workflows/cinema-armv7.yml`）：
    - 手机 Release CI 构建步骤与 TV 同步注入 `CINEMA_LOG_UPLOAD_URL` 与 `CINEMA_LOG_TOKEN`（沿用现有仓库变量/密钥，无需改动 `scripts/cinema-event-sink/server.py`）。
    - `X-Cinema-Version` 改为 `<flavor>/<versionName>/<versionCode>`（如 `mobile/0.2.5/221030000`），NAS `YYYYMMDD.log` 直接按端区分。
    - 新增有界磁盘崩溃队列 `CinemaCrashStore`（`files/cinema_pending_crashes/`，最多 20 份、单份 ≤ 32 KiB、跨进程 `FileLock`、10 秒去重、仅 HTTP 2xx 删除），由 `CrashHandleCallback` 主路径 + `CrashActivity`（`:error_activity`）兜底写入，并在崩溃页立即尝试发送，离线时留盘待回到局域网/下次切前台自动补传。
  - **一键双通道手动上传**（`MaintenanceDialog.java`、`cinema.xml`）：`设置 → 维护 → 上传诊断日志（Bugly / NAS）` 在后台线程同时推送 `CinemaDiagnosticReport` 到 Bugly 与全量刷盘环形事件日志+待传崩溃到 NAS，并按双通道实际结果反馈提示。
- **Bugly 控制台服务端现状（重要边界）**：
  - 实测客户端上报已 100% 端到端打通（HTTP 200、`Status from server is 0`、真实 `Build.MODEL`、附带 765B+ 用户日志），Bugly `/v4/api/old/get-summary-stat` 与 `get-app-info` 均确认收到 `0.2.4-diag2`/`0.2.5` 会话及 `crashNum=1` / `errorNum=1` 计数。
  - 但该 Bugly 账号下 `c06d8f73d2` 的 `/v4/api/bugly/.../blackList` 返回 `isblack: true`，`/v4/api/old/get-issue-list` 控制台列表接口对所有时间范围与版本均返回 `numFound: 0`（属 Bugly 免费版服务端账号侧限制，非客户端上报失败）。因此日常排查以**局域网 NAS 通道**为首要可靠日志来源，Bugly 保持规范接入作为辅助通道。
- **当前状态**：
  - 所有改动已同步至 `distribution/cinema.patch`（SHA-256 `8ab6585f37176d17ee7343a271a7166404caf614aa1e25a2d557b7119de8b333`）、`distribution/baseline.json`、`distribution/overlay/`、`.github/workflows/cinema-armv7.yml` 与 `scripts/tests/test_cinema_ci.py`。
  - 已产出本地签名 ARM64 Release APK `build/outputs/cinema-mobile-arm64.apk`（`0.2.5` / `221030000`，75,687,044 字节）并完成全量单测、本地回环 NAS + 真实 Bugly E2E、Release R8 DEX 校验、冷启动与 `CinemaMobileUiAndroidTest` 回归；待小帅明确确认后推送并发布正式版。

## 2026-12-22 手机端退出页 Glide 崩溃、非首页崩溃致首页空白、Android 17 局域网权限修复（`0.2.6`）
- **真机问题与根因（`OPPO PLG110` / Android 17 SDK 37 / `0.2.5`）**：
  1. **退出文件夹/搜索/分类页必现崩溃**：`FolderActivity.onDestroy()` → `TypeFragment.onDestroyView()` → `mBinding.recycler.setAdapter(null)` → `VodAdapter.onViewRecycled()` → `VodListHolder.unbind()` 调用 `Glide.with(binding.image).clear(binding.image)`，此时 `Activity.isDestroyed()` 已为 `true`，触发 `IllegalArgumentException: You cannot start a load for a destroyed activity`。手机端全部 5 处持有者/适配器（`VodListHolder`、`VodOvalHolder`、`VodRectHolder`、`SearchAdapter`、`ChannelAdapter`）均遗留此旧写法（TV `leanback` 早已统一改为 `ImgUtil.clear(...)`）。
  2. **崩溃重启后首页空白**：`CrashActivity.setCrash()` 倒序扫描整个 Activity 历史但未在最后一条非空记录处 `break`，导致任意页面（如 `FolderActivity`）崩溃都会命中历史开头的 `HomeActivity created` 并写入 `Prefers.put("crash", true)`；重启后 `SiteApi.homeContent()` 读到 `crash=true` 主动跳过 `spider.homeContent()` 返回空结果，表现为首页完全无内容。
  3. **Android 17 局域网 NAS 日志被静默丢弃**：应用 `targetSdk=37`，而 `OPPO PLG110` 运行 Android 17（API 37）；Android 17 强制实施 Local Network Protection，未声明且未授予 `android.permission.ACCESS_LOCAL_NETWORK` 时发往 `192.168.31.236:1906` 的局域网连接被系统静默丢包（验证 NAS `/sata11/my/data/docker/cinema-sink/data/20261222.log` 仅收到 Android 9 TV 记录、未收到手机 `0.2.5` 记录，而公开包 DEX 内已正确内置 `192.168.31.236:1906/events`）。
- **修复内容**：
  - 手机端全部 5 处 `onViewRecycled` / `unbind` 统一改为 `ImgUtil.clear(...)`（走 `GlideWarmup.cancel` + `Glide.with(App.get()).clear(view)`，与 TV 端对齐）。
  - `CrashActivity.setCrash()` 拆出 `shouldSuppressNextHomeLoad(String)` 仅检查最后一条非空 Activity 记录，非首页崩溃不再触发首页安全模式空载。
  - `AndroidManifest.xml` 声明 `android.permission.ACCESS_LOCAL_NETWORK`；`PermissionUtil` 新增 `hasLocalNetwork` / `requestLocalNetwork` 并在 API 37+ 启动权限请求中合并申请（获批后立即 `CinemaEventUpload.flushNow(false)`）；`MaintenanceDialog` 手动上传前若 API 37+ 未授本地网络权限则主动申请，拒绝时明确提示需授「本地网络」权限（`cinema_monitor_upload_bugly_nas_perm`）。
- **当前状态**：
  - 所有改动已同步至 `distribution/cinema.patch`（SHA-256 `b9e5c8eda02bf0c463bba705b83672731e401e64d43d481cc83da5aad9896948`）、`distribution/baseline.json`、`distribution/overlay/cinema.xml`、`CinemaCrashStoreTest.java` 与 `CinemaMobileUiAndroidTest.java`。
  - 回归测试已验证先复现失败后通过；待本地 `0.2.6` Release 验完后本地提交并由小帅确认推送发版。

## 2026-12-22 搜索进详情失败保留页面（一键换源）+ 源与播放失败诊断埋点（`0.2.7`）
- **真机日志分析（`OPPO PLG110` / `0.2.6` / NAS `20261222.log` 520 行）**：
  - `ACCESS_LOCAL_NETWORK` 在 Android 17 上验证生效，凌晨 `01:29` 的离线崩溃队列与 `07:46`–`07:51` 全量事件均已直达极空间 NAS；进出 `FolderActivity` 零崩溃。
  - 发现「从搜索页点进详情页立刻退出」（0.58s–1.50s 内连续 3 次秒退回 `SearchActivity`）的根因：`CollectFragment` 传入 `collect=true` 且默认 `LEGACY` 模式，站点 `detailContent()` 返回空或异常被 `SiteViewModel` 转为 `Result.empty()` 后，`VodPlaybackController.detailEmpty()` 执行 `if (host.isFromCollect() || finish) host.finishVod()` 无提示直接关闭页面。
  - 同时日志里 `detailContent` / `playerContent` 失败与 `MPV播放失败: error` 缺少 `siteKey`、流域名（脱敏）与底层错误码，无法直接定位失败站点或超时媒体流域名。
- **修复与增强**：
  - **1A 详情失败留页与一键换源**：
    - `VodPlaybackController.detailEmpty()` 不再对 `isFromCollect() || finish` 静默 `finishVod()`，改为先透传 `showDetailMessage` 再调用 `renderEmptyDetail()`；`VodFallbackPolicy.search(..., true)` 同步挂上 10s 回退超时并防止空片名搜索。
    - `ProgressLayout` 新增 `setEmptyView(View)`；新增手机专属暗色影院风空态卡片 `distribution/overlay/view_detail_empty.xml`（片名 + 失败源提示 + **一键换源** / **重试** / **返回搜索**）；`mobile/VideoActivity` 接入该卡片及 4 参 `searchContent(..., onComplete)`，无其他可用源时立刻提示 `未找到其他可用片源` 而不干等 10s。
  - **脱敏诊断埋点（零改动 `cinema-danmaku.patch` 7 文件）**：
    - `CinemaEventLog` 新增 `safeHost(url)`（仅保留 `scheme://host[:port]`，剥离凭证/路径/查询串）与 `safeError(Throwable)`（脱敏异常类+摘要）。
    - `SiteViewModel` 补齐 `source detail empty/fail` 与 `source playurl empty/fail`；`PlaybackActivity.startPlayer` 记录 `play start`（`flag`/`parse`/`host`/`fmt`）；`MpvPlayer` 记录 `play mpv fail`（`code`/`err`/`host`/`hwdec`）。
- **当前状态**：
  - 所有改动已同步至 `distribution/cinema.patch`（SHA-256 `c14794271bf029ddd791e061fed5d3c817695c60dce6d6eddb496bf9d462cc6e`）、`distribution/baseline.json`、`distribution/overlay/view_detail_empty.xml`、`CinemaEventLog.java`、`cinema.xml`、`CinemaCrashStoreTest.java` 与 `CinemaMobileUiAndroidTest.java`。
  - 双端单测（手机 70/70、TV 68/68）与 5 项 API 36 模拟器 UI 回归全部通过（已截图核验失败卡片与点击「一键换源」切换备用源成功）。

## Next steps
1. 经小帅明确确认后执行 `git push` 并通过 `.github/workflows/cinema-armv7.yml`（`publish=true`）发布 `TV Cinema 0.2.7`（TV ARMv7 + 手机 ARM64）。
2. 真机升级 `0.2.7` 验证搜索点击失败源不再秒退、可一键换源，并在 NAS 日志里查看新补齐的 `source detail fail` / `play start` / `play mpv fail` 诊断明细。
3. Real phone ARMv7 runtime and public GitHub OTA round trip remain `not_tested`. Optional inherited ARM32 `mitv:` vendor support is not proven on ARM64-only phones.
