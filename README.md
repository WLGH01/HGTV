# HGTV · 黄果解析（原生 Android / Android TV）

仓库包含两部分：

| 目录 | 内容 |
|---|---|
| `web/` | 修好后的黄果解析网页（原 `huangguo-web`），用于网页版/参考 |
| `android/` | **原生** Android 工程：手机和 Android TV 两套独立 Compose UI，不再使用 WebView 套壳 |

## 原生版特性

### 数据源与播放（v2.4.0）

- 首次打开默认使用黄果短剧。手机进入「我的 → 设置 · 数据源」，电视进入「设置 → 数据源」。选择后立即回到新站首页，重启保留选择。原有收藏、历史归入黄果，三个站点分别保存收藏和播放进度。
- 黄果短剧保留原有频道。91成人短剧提供官方推荐、追剧日历、热播榜、成人短剧、成人漫剧、真人剧、成人视频、漫画、小说和标签。黄桃短剧提供热播推荐、最近更新、AI短剧、AI漫剧、AI魔改、AI美女、小说、榜单、专题和标签，手机还提供社区。
- 三个源均支持手机横竖屏在画面上上滑下一集、下滑上一集。锁屏或打开弹层时暂停手势切集，左右滑动仍调节进度。
- 手机和 TV 默认开启「预加载下一集」，起播后按实际选集顺序预缓冲下一集开头约 3 秒，使用移动网络时也会产生流量。可在数据源下方关闭。

以下列出黄果的原有功能。

### 手机端（phone flavor）

- 首页分区：精选推荐 / 最近上新 / 黄果原创 / 热播短剧 / 热门标签 / 专题推荐
- 短剧 / 漫剧顶部切换 最近更新 / 当前热播 / 精选推荐；原创顶部切换 全部原创 / 原创短剧 / 原创漫剧（列表与网页排序一致）
- 排行榜 / 专题 / 吃瓜 / 博客 / 我的
- 标签筛选、搜索、分页、详情页、选集、猜你喜欢
- 本地收藏与观看历史
- ExoPlayer 播放 HLS；控制层自动隐藏
- 手势：左右滑动调进度、长按 2 倍速、点击显示/隐藏控制层
- **倍速：0.5x / 0.75x / 1.0x / 1.25x / 1.5x / 1.75x / 2.0x**（播放器底部「倍速」）
- **横屏/竖屏切换**：播放器右上角按钮，横屏时自动隐藏系统栏

### TV 端（tv flavor）

- 独立设计的大屏界面：左侧图标导航 + 横向海报卡片，无大幅 Banner
- 短剧 / 漫剧 / 原创均为**上下滚动的海报网格**；短剧/漫剧顶部切换 最近更新 / 当前热播 / 精选推荐，原创顶部切换 全部原创 / 原创短剧 / 原创漫剧
- 分类列表直接解析黄果网页的分类页，**排序与网页一致**
- 详情页完整信息（评分、年份、作者、热度、标签、简介、选集、猜你喜欢）
- 遥控器方向键空间导航、焦点高亮/缩放、自动滚动到可视区域
- 首页接口并行加载、封面内存 + 磁盘缓存，减少电视端卡顿
- 播放器默认只显示画面：左右键快进/快退 10 秒，底部仅显示细进度条与时间
- **按中键暂停后才弹出设置面板**：继续播放 / 快退快进 30 秒 / 上一集下一集 / 倍速（收起状态，按需展开）/ 选集
- **设置里可调整整体 UI 比例：60%–150%**，默认 120%，保存到本机
- TV 版不包含吃瓜/博客

### 网页版（web/）

- 新增 `home.html` 首页分区、`original.html` 黄果原创、`tag.html` 标签筛选、`blog.html` 博客
- 全站共用导航与搜索，窄屏可横向滑动。首页各分区独立加载，可单独重试。
- 播放页宽屏并排显示播放器和选集，窄屏可展开全部剧集。进度条获得焦点后用左右键跳转 5 秒。
- 导航统一为：首页 / 全部剧集 / 排行榜 / 专题 / 黄果原创 / 吃瓜 / 博客 / 接口

### 共用能力

- 源站 JSON API：分类、详情、榜单、专题、搜索、吃瓜
- 封面 AES-CBC 解密（与网页版同一套 key/iv）
- 原生播放器直连各站播放接口，黄果沿用分集会话，91 和黄桃使用各自的分集播放地址
- HLS 由 Media3 ExoPlayer 直接播放，支持 AES-128 分片
- 无 WebView、无内嵌网页资源

## 包名

| 版本 | applicationId |
|---|---|
| 手机 | `com.wlgh.hgtv` |
| TV | `com.wlgh.hgtv.tv` |

## 构建

本地调试需要 JDK 17 和 Android SDK 35。

```bash
cd android
./gradlew :app:assemblePhoneDebug :app:assembleTvDebug
```

本地调试包位于以下目录。

```
android/app/build/outputs/apk/phone/debug/app-phone-debug.apk
android/app/build/outputs/apk/tv/debug/app-tv-debug.apk
```

## GitHub Actions

向 `main` 推送 `android/` 下的改动会触发 [Android 构建](.github/workflows/android.yml)。工作流使用 JDK 17、Gradle 8.9 和 Node 22 运行 TV 分页、更新清单和网页测试，执行 `:app:assemblePhoneRelease` 和 `:app:assembleTvRelease`，版本号为 1000 加运行序号。两份 APK 使用同一份项目签名，校验通过后再生成清单并上传 Actions 构建产物。

- 默认在首次运行成功后更新滚动发布 [latest](https://github.com/WLGH01/HGTV/releases/tag/latest)，并从公开地址回读 [更新清单](https://github.com/WLGH01/HGTV/releases/download/latest/updates.json)、[手机版](https://github.com/WLGH01/HGTV/releases/download/latest/HGTV-phone-release.apk) 和 [TV 版](https://github.com/WLGH01/HGTV/releases/download/latest/HGTV-tv-release.apk)，核对内容、大小及 SHA-256。
- 从 2.3.1 起，客户端使用 `-release.apk` 地址。滚动发布另提供同一份正式包的 `-debug.apk` 副本，用于兼容 2.3.0 写死的文件名。旧版安装包另存为 `HGTV-phone-2.3.0-build30.apk` 和 `HGTV-tv-2.3.0-build30.apk`。
- 只需构建产物时，在推送的最后一条提交信息中加入 `[build-only]`。手动运行和重跑也仅生成构建产物。推送 `v*` 标签会发布到相应标签，已存在的版本发布保持不变。

## 应用更新

- 手机进入「我的」，TV 进入「设置」。启动时自动查询，成功检查后 24 小时内复用本地版本信息。手动检查随时可用。
- 客户端直接读取 GitHub 固定标签 `latest` 下的 `updates.json`，按设备和版本号选择 APK。用户点击下载后可以离开设置页。安装前核对大小、SHA-256、包名、版本号与签名。
- v2.4.1 起，TV 优先用系统打开 APK，再尝试备用安装器。两个入口都不可用时再检查安装会话权限。返回后如果未完成安装，已校验的包会保留，可选「其他安装方式」重试、授权或保存到 Download 目录。在旧版上始终无法弹出安装器时，需先手动覆盖安装本版。
- 手机保留原有系统安装会话与「兼容安装」。手机上下滑动切集时画面跟手移动，松手后滑入相邻集，短距离拖动会回弹。
- Worker 部署后访问 `/admin/updates` 查看两个版本的下载信息，JSON 接口为 `/api/updates`。这是公开只读页面，不提供上传或修改发布的操作。缺少清单时页面提供现有发布包链接，客户端无法判定新版本。

### 签名与首次迁移

- 在 GitHub Actions 仓库密钥中配置 `HGTV_KEYSTORE_BASE64`（PKCS#12 文件的 Base64 内容，别名 `hgtv`）和 `HGTV_KEYSTORE_PASSWORD`（密钥库与私钥共用的口令）。妥善离线备份，切勿提交到仓库。若密钥缺失或证书指纹与 [签名脚本](.github/scripts/sign.mjs) 不符，构建会中止。
- 临时签名版无法直接覆盖安装项目签名版。请在卸载旧版前保存重要的收藏和历史，卸载将清除本地数据。首次手动安装项目签名版后，后续同签名、版本号更高的构建可通过应用内检查更新安装。
- 如需网页管理页，在 `web/` 运行 `npx wrangler deploy` 部署 Worker。客户端检查更新独立于 Worker。

在仓库根目录运行 `node --test .github/scripts/updates.test.mjs .github/scripts/web.test.mjs`（Node 22）验证清单生成、Worker 接口、网页卡片跳转及筛选分页。

## 说明

- 下载安装时请选择对应设备的 `-release.apk` 正式签名包。
- 内容来自第三方公开站点，本项目仅作技术演示。请遵守当地法律法规与版权规则。
