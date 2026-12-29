# 事故复盘：悬浮层/底部弹窗 Activity 识别反复失败（R34–R41，2026-12-29）

## 术语更正（官方名称）

此前口语里一直叫的“悬浮层”，官方术语不是系统悬浮窗：

- **窗口层级**：它是一个 **Dialog 窗口**（`WindowManager.LayoutParams.TYPE_APPLICATION`，带 `DIM_BEHIND`，属于宿主 Activity 的 `ActivityRecord` 与 token），不是 `TYPE_APPLICATION_OVERLAY` 的系统悬浮窗（`SYSTEM_ALERT_WINDOW` / Display over other apps）。
- **UI 组件**：`DesignLabMorePanelBottomSheetDialog` 这类是 Material Components 的 **Modal bottom sheet**（模态底部面板/底部弹窗），实现基类通常为 `BottomSheetDialogFragment` / `BottomSheetDialog`，本质仍是 `Dialog` 子类。
- **无障碍事件**：其页面身份来自 Dialog `DecorView` 的 `TYPE_WINDOW_STATE_CHANGED` 事件，`className` 即为该 Dialog 子类名。
- 我们自己的 `SkipFeedbackOverlay` 才属于无障碍悬浮窗，窗口类型是 `TYPE_ACCESSIBILITY_OVERLAY`（Accessibility overlay window）。
## 一句话结论

悬浮层/底部弹窗的真实类名只存在于无障碍事件 `TYPE_WINDOW_STATE_CHANGED` 的 `className` 里（AOSP `Dialog.dispatchPopulateAccessibilityEvent` 设置）；此前显示缓存刷新代码放在 `READY_FOR_DEVICE` 提前 `return` 之后，事件永远走不到；只能靠 dumpsys 特权探测，而本机 dumpsys 的窗口标题只有宿主 `MainActivity`，解析不出 Dialog 类，于是长期失败、还因为每 500ms 起 shell 进程而变慢。

## 设备与实测证据

- 设备：`M098FE`，Xiaomi HyperOS，Android 17（SDK 37），通过 USB adb 连接。
- 被识别应用：`com.luna.music`（汽水音乐），主 Activity `com.luna.biz.main.main.MainActivity`。
- 目标弹窗：`com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog`。

### 1. 无障碍事件（真正的页面身份来源）

诊断构建在 `SkipService.dispatchAccessibilityEvent` 入口打印窗口事件，真机 logcat 实测：

```
12-29 17:57:15.410  5751  5751 D SheepSkipA11y: evt t=32 pkg=com.luna.music cls=com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog win=21379 changes=0 full=true
```

`t=32` 即 `AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED`。同一时刻 `evPkg=com.luna.music`，事件 className 是跨包前缀的真实 Dialog 子类名，并且 `full=true`。

AOSP 依据（`aosp-mirror/platform_frameworks_base` master，`core/java/android/app/Dialog.java:979-990`）：

```java
@Override
public boolean dispatchPopulateAccessibilityEvent(@NonNull AccessibilityEvent event) {
    event.setClassName(getClass().getName());
    event.setPackageName(mContext.getPackageName());
    ...
}
```

### 2. dumpsys 拿不到 Dialog 类（错误方向持续数小时的根源）

弹窗打开时执行：

```
$ adb shell "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'"
  mCurrentFocus=Window{75113d4 u0 com.luna.music/com.luna.biz.main.main.MainActivity}
  mFocusedApp=ActivityRecord{32696368 u0 com.luna.music/com.luna.biz.main.main.MainActivity t7012}

$ adb shell "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 3"
    topResumedActivity=ActivityRecord{32696368 u0 com.luna.music/com.luna.biz.main.main.MainActivity t7012}
```

`dumpsys window windows` 显示两个窗口同属一个 ActivityRecord 且标题相同：

```
Window #11 Window{75113d4 u0 com.luna.music/com.luna.biz.main.main.MainActivity}:
  mAttrs={(0,0)(fillxfill) gr=CENTER ... ty=APPLICATION ... DIM_BEHIND ...}
Window #12 Window{8197b4d u0 com.luna.music/com.luna.biz.main.main.MainActivity}:
  mAttrs={(0,0)(fillxfill) ... ty=BASE_APPLICATION ...}
```

即 `#11` 是 Dialog 窗口（`ty=APPLICATION`、`DIM_BEHIND`），`#12` 是宿主窗口（`ty=BASE_APPLICATION`），但两者的窗口标题、`mCurrentFocus`、`mFocusedApp`、`topResumedActivity` 全都是宿主 `MainActivity`。

### 3. 为什么 R33 曾经“成功”，之后全失败

- `READY_FOR_DEVICE` 为真时，`SkipService.dispatchAccessibilityEvent` 对窗口事件走：

  ```kotlin
  e.enqueueNativeEvent(event) { pkg, cls -> ... }
  return
  ```

  处理后直接 `return`，**不会进入** `when (event.eventType)` 分支。
- R33 加的显示缓存刷新（`displayEventPage(...) -> rememberDisplayActivity(...)`）写在 `when` 的 `TYPE_WINDOW_STATE_CHANGED` / `TYPE_WINDOWS_CHANGED` 分支里，因此在本机永远不执行。
- 当时能显示弹窗类，是恰好由 R33 的 `TopActivityProbe`（通过 dumpsys）提供；之后 Shizuku/ADB 通道状态变化、或探测返回过期的 `com.miui.home.launcher.Launcher`（实测 `probe top=Top(pkg=com.miui.home, ...)`）就不再出现正确结果。
- 于是 R34→R41 一路在 dumpsys 上做文章（主引擎同步、topResumedActivity、Active fragments、快慢通道拆分、Shizuku 优先）都建立在“dumpsys 能给出 Dialog 类”的错误前提上，全部无效。

### 4. 为什么“响应速度很慢”

- `resolveWindowActivity()` 每次被调用（悬浮条每 300ms 刷新显示调用一次 `displayActivity()`）都会调用 `requestPrivilegedActivityProbe()`，节流 500ms 后起一条线程执行两条 `dumpsys` 命令（1.5s 超时）。
- 本机实测 logcat 有 `libbinder.BpBinder: PerfMonitor binderTransact: time=201ms interface=moe.shizuku.server.IRemoteProcess code=8`，即每次探测都在新建 Shizuku shell 进程，单次就 ~200ms 起步，还每 0.5 秒重复；且返回结果滞后、错误。
- 这部分探测已从运行期完全移除；`TopActivityProbe` 对象只保留给单测做解析行为记录，不再被 `SkipService`/`RuleEngine` 调用。

## R42 修复内容

1. `SkipService.dispatchAccessibilityEvent`：在 `instance/AutomationRuntime` 检查之后、`READY_FOR_DEVICE` 提前返回之前，对 `TYPE_WINDOW_STATE_CHANGED` 调用 `recordDisplayFromEvent(evPkg, event.className?.toString())`。
2. `recordDisplayFromEvent(pkg, cls)`：过滤本身份、`com.android.systemui`、输入法后，调用 `displayEventPage(pkg, cls, null)` 并 `rememberDisplayActivity(pkg, page)`。
3. 删除 `SkipService` 中 `requestPrivilegedActivityProbe()`、`privilegedPage/privilegedPageAt/privilegedRequestAt/privilegedProbeInFlight` 与所有调用点。
4. `newestResolvedActivity()` 只返回事件缓存 `displayPageActivity`；`RuleEngine.displayActivity()` 顺序为：事件缓存 → 无障碍窗口栈 → 快照提示 → 旧字段。
5. `resolveWindowActivity()` 纯无障碍窗口栈兜底：focused/active 窗口标题无效时优先返回事件缓存 `displayPageActivity`（同包），再回退 `lastRealActivity[pkg]`。
6. 保留 R41 的 `displayEventPage` 对宿主包内 `...Dialog` 子类放行与 `acceptableTitle` 对 Dialog 类放行。

## 验证

- 真机 logcat 已拿到 `t=32 pkg=com.luna.music cls=com.luna.common...DesignLabMorePanelBottomSheetDialog` 事件（诊断构建）。
- 用户真机确认（关闭 Shizuku/ADB/root 特权）：“这次是对的 并且我没有开启特权就可以”。
- 回归护栏单测：`ActivityDialogDisplayRegressionTest`（5 项）锁定：
  - `recordDisplayFromEvent` 必须位于 `enqueueNativeEvent` 提前返回之前；
  - 事件缓存必须优先于窗口栈标题；
  - `SkipService` 运行期不得再出现 `requestPrivilegedActivityProbe(`、`TopActivityProbe.query`、`sheepskip-top-activity`；
  - 窗口栈兜底优先事件确认的 Dialog 再退回 `lastRealActivity`。

## 防复发清单

1. **页面身份只认信息来源**：Activity/Dialog 身份取无障碍事件 `className`（Dialog 子类由 AOSP 保证）；窗口标题、`mCurrentFocus` 只是弱兜底，不能优先于事件。
2. **改 `dispatchAccessibilityEvent` 先画分支图**：注意 `READY_FOR_DEVICE` 分支的提前 `return`；任何“事件入口缓存”必须放在提前返回之前。`ActivityDialogDisplayRegressionTest` 会直接拦住。
3. **禁止在高频显示/事件路径启动 shell/dumpsys 探测**：要探测必须低频、按需、可超时取消，且不得成为唯一识别来源。
4. **先真机取证再改代码**：`adb logcat` 抓事件、`dumpsys window/activity` 抓窗口结构，拿到事实再决定方案；不要凭猜测认为某 ROM 的 dumpsys 会给出 Dialog 类。
5. **验证基线固定**：每次修复先确认 `adb devices` 可用，用 logcat 核对事件里的 `cls=` 与最终显示一致；没有真机证据前不要声称修复。
6. **保留失败版本记录**：本地 git 分支 `local/custom-modifications`，每次改动单独 commit；回退用 `git reset --hard <sha>`。本轮最终提交见下。

## 关键耗时回顾（供警醒）

- 16:54 R33 成功 → 17:00 R34 起在主引擎同步、dumpsys 解析、Shizuku 通道上反复试错至 17:50（R41），约 1 小时无效改动。
- 17:51 接入 `adb` 真机取证，17:54 一眼看到事件 className 与提前 return 问题，17:57 安装 R42 即成功。
- 教训：有真机可用时，第一步永远是打开 logcat/dumpsys 取证，而不是在代码里猜 ROM 行为。
