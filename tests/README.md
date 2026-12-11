# 播放器测试

以下命令从仓库根目录运行。

## 安卓设备

连接一台已开启 USB 调试的安卓测试机，或启动 API 24 及以上的模拟器。

```sh
./gradlew :app:connectedDebugAndroidTest
```

Gradle 使用本机的 debug 签名安装应用和测试 APK。测试会在设备上的调试版曲库中加入一首约 30 秒的测试音，导入它的 LRC，并检查以下操作。

- 读取音频标签、曲长和内嵌 JPEG 封面。
- 验证歌词文本与时间戳。
- 实际播放、暂停和跳转，使用系统媒体会话切到内置试听曲。
- 关闭 Activity 后，通过媒体会话暂停并恢复播放。

测试会根据设备实际使用的界面选择路径。运行 WebView 界面的设备还会检查展开、返回、歌词显示和内嵌封面解码。测试通过只读样本提供程序向应用交付文件选择结果，系统文件选择器的视觉交互需在设备上另行检查。

要单独运行原生音频检查，可显式指定模式。

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.mode=native
```

`app/androidTest/assets/cover.mp3` 的声音为 330 Hz 测试音，封面由 FFmpeg 测试图生成。`words.lrc` 含一个带时间戳的原创测试句。这两份样本随测试 APK 安装。

## 浏览器界面

环境需要 Python 3、Playwright 和支持 AAC 的 Chromium 浏览器。

```sh
python -m pip install playwright
python -m playwright install chromium
python tests/browser_smoke.py
```

如使用已有的浏览器，可传入其可执行文件路径。

```sh
python tests/browser_smoke.py --chromium /path/to/chromium
```

脚本通过本机临时端口加载 `app/assets`，结束后自动关闭服务。它会检查曲架展开、专辑和艺人导航、队列、播放、歌词跳转、音量、收藏、重载后的状态恢复及返回操作，并覆盖四组横竖屏尺寸。可用 `--assets` 指定另一份资源目录。
