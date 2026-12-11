# 唱片架 · Record Shelf

唱片架是一款离线 Android 本地音乐播放器。左右滑动彩色书脊即可翻阅专辑，点底部封面进入播放页。横屏时，封面与同步歌词左右并列。竖屏时，歌词和播放控件排在封面下方。

**[下载 v1.1.0 安卓安装包](https://github.com/Kaelisth/record-shelf-android/releases/download/v1.1.0/RecordShelf-1.1.0.apk)** · [v1.1.0 发布说明](https://github.com/Kaelisth/record-shelf-android/releases/tag/v1.1.0) · [APK 校验值](downloads/SHA256SUMS.txt)

适用于 Android 7.0 及以上版本。在手机的文件管理器中打开 APK 即可安装，v1.0 和 v1.0.1 用户可直接覆盖安装。

## 在哪里批量删除示例音乐

在**专辑架左上角**点唱片架 Logo，打开菜单，再点**「删除全部示例音乐」**。点一次就会从曲库和播放队列移除全部 12 首内置试听，重新打开应用后仍然生效。自己导入的音乐、歌词和收藏会保留。如果曲库里只剩示例，清空后可以从同一菜单选择「导入本地音乐」，支持多选。

<img src="docs/images/library-menu.png" width="320" alt="专辑架左上角 Logo 展开的菜单中，可以点「删除全部示例音乐」">

## 专辑排序

在「专辑」页选择排序方式，应用会记住上次的选择。

| 选项 | 排列方式 |
| --- | --- |
| 标题 A-Z | 按专辑标题升序排列 |
| 常听音乐 | 专辑中所有曲目的播放次数相加，次数多的排在前面 |
| 最近添加 | 按专辑中最近一首加入曲库的时间排列，新加入的排在前面 |

播放次数从 v1.1.0 开始记录。暂停后继续播放同一首歌只算一次。升级时，旧曲目的添加时间会优先从原有文件授权或导入副本恢复。

## 界面

![横屏专辑架，中间的专辑展开，两侧显示彩色书脊](docs/images/shelf-landscape.png)

![横屏播放页，左侧为月亮封面，右侧高亮显示当前歌词](docs/images/lyrics-landscape.png)

[查看竖屏专辑架](docs/images/shelf-portrait.png) · [查看竖屏播放页](docs/images/lyrics-portrait.png)

## 播放自己的音乐

1. 点专辑架左上角的图标，选择「导入本地音乐」。支持多选，会读取音频的曲名、艺人、专辑和内嵌封面。
2. 点底部迷你播放器的封面，打开播放页。点「⋯」选择「导入 LRC 歌词」，为当前曲目载入带时间戳的歌词文件。
3. 点某行歌词即可跳到对应位置。播放页支持收藏、随机播放、列表循环和单曲循环，切到后台后仍可通过系统媒体控件暂停或切歌。

首次打开即可体验 12 段原创器乐试听。《四季ノ唄》展示了日文、译文和罗马音三行歌词的排版。试听曲名、专辑封面和其他素材的来源见[素材说明](ATTRIBUTIONS.md)。

## 从源码构建

使用 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。在 Android Studio 中打开仓库根目录，或在终端运行以下命令。

```sh
./gradlew assembleDebug
```

Windows 使用 `gradlew.bat assembleDebug`。调试安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。已签名的分发版本随 [GitHub Release](https://github.com/Kaelisth/record-shelf-android/releases/tag/v1.1.0) 提供。

| 路径 | 内容 |
| --- | --- |
| `app/src/` | Android 界面、音频播放服务、文件导入与媒体会话 |
| `app/assets/` | 专辑架与歌词界面、曲库元数据、封面及试听音频 |
| `app/res/` | Android 图标和主题资源 |
| `tools/audio/` | 原创试听曲的编曲和渲染脚本 |
| `tests/` | 验证步骤和浏览器测试 |
| `downloads/` | v1.1.0 已签名 APK 和 SHA-256 校验值 |

项目代码采用仓库的 [MIT 许可证](LICENSE)。第三方封面的权利归各自权利人所有。[素材说明](ATTRIBUTIONS.md)
