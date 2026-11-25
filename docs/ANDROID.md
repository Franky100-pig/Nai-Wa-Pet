# Android 悬浮窗方案

先把设计钉死，再写 Kotlin。可玩的原型在 `mobile/harness.html`（`npm run mobile` 用手机打开），
里面那套状态机就是要 1:1 翻成 Kotlin 的东西。

## 形态

**悬浮窗**：`WindowManager` + `TYPE_APPLICATION_OVERLAY`，盖在所有 App 上面，透明背景。

```
OverlayService (前台服务，带常驻通知)
  └─ WindowManager.addView(WebView, overlayParams)
       窗口 = 正方形，边长 S = 屏宽 × 比例 × 1.3
       WebView 里装的就是 renderer/index.html，一行不用改
       Kotlin 每帧 updateViewLayout 移动窗口
```

## 为什么窗口是正方形

角色渲染区是 200×260（4:3 竖长条）。如果窗口跟着做成长方形，贴墙旋转 90° 之后
视觉框会变成横向长条，位置得整体平移 `(h−w)/2`，贴墙那一下会"啪"地跳一下。

改成正方形（边长 = 角色高度），旋转前后视觉框完全一致，位置不用重算，少一堆换算。

代价：左右各多出约 11% 的透明区域，会多挡手指。单侧 16px 左右，可接受。

## 尺寸

按**屏宽比例**，不用固定像素（现在桌面版中号 240pt 在 390pt 屏上占 61%，走两步就撞墙）：

| 档位 | 角色宽 | 390pt 屏 | 窗口边长 S |
|---|---|---|---|
| 小 | 22% | 86pt | 112 |
| 中 | 28% | 109pt | 142 |
| 大 | 36% | 140pt | 182 |

`S = 屏宽 × 比例 × 1.3`（1.3 = 260/200）

## 状态机

```
idle ──(1.6~4s)──> walk
walk ──(到角落, 62%)──> 上墙 walk（rot = ∓90）
walk ──(到角落, 38%)──> 掉头
上墙 walk ──(到顶)──> peek（0.45s，探头）
peek ──> fall（重力 + 横向初速 + 自旋）
fall ──(落地, |vy|>300 且 bounce<3)──> 弹起（v = -v×0.44）
fall ──(落地)──> dizzy（0.7s，回正 + 摆头）
dizzy ──> idle
```

**物理参数**

| 参数 | 值 | 说明 |
|---|---|---|
| 重力 | 2600 px/s² | 竖屏 844 高，从顶落到底约 0.7s |
| 弹性 | 0.44 | 弹 2~3 下停住 |
| 最大弹跳 | 3 次 | |
| 横向初速 | 40~110 px/s，朝屏幕内侧 | 别贴着墙直直掉 |
| 自旋 | 220~400 °/s，随机方向 | 一次下落转 1~1.5 圈 |
| 走路速度 | S × 0.62 × 0.78 / s | |

**搞笑点**（都在状态机里，不用额外美术）

1. 爬到顶先 `peek` 0.45s —— 像"啊，没路了"
2. 掉落时自旋 + 渲染层越掉越长（`fallStretch`）、眼睛睁大、嘴张开
3. 落地弹性回弹 2~3 次，每次触发压扁动画
4. 停稳后 `dizzy`：角度回正 + 正弦摆头，像摔懵了

## 权限

```xml
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
```

`SYSTEM_ALERT_WINDOW` 不能用运行时请求，只能 `ACTION_MANAGE_OVERLAY_PERMISSION` 跳设置页。
国产 ROM 还要额外引导：

- MIUI：设置 → 应用设置 → 权限管理 → 显示悬浮窗 + 后台弹出界面
- ColorOS / realme：悬浮窗 + 允许后台运行
- 鸿蒙：悬浮窗 + 关联启动

需要做一个带截图的分机型引导页，否则通过率会很低。

## 触摸

窗口就是宠物本身，点到窗口就点到它 —— **不需要做透明区域穿透**（比桌面版简单）。
点击 → 笑；长按拖 → 但拖会跟"窗口移动"冲突，得在 `onTouch` 里区分：

- `ACTION_DOWN` 记录起点和时间
- 移动超过 8dp → 进入拖动，直接跟手
- 抬手时位移 < 8dp 且 < 300ms → 当作点击

## 待办

- [ ] Kotlin 工程骨架（OverlayService + WebView + 权限引导）
- [ ] `assets/renderer/` 打进 APK，走 `file:///android_asset/`
- [ ] JS 桥：`window.petDrive()` 已经有了，Kotlin 用 `evaluateJavascript` 驱动状态
- [ ] 尺寸设置界面（小/中/大 + 保存）
- [ ] GitHub Actions 出 APK（本机没有 Android SDK）
