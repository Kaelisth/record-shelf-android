# 离线试听配乐

这里保留了播放器内 12 段器乐试听的音符、和声、配器、节奏与渲染程序。每段都有独立的随机种子，用于重现演奏中的细微力度和时值差异。已经编码的 M4A 随 Android 工程一起提供。只有重新生成配乐时才需要以下工具。

## 依赖与运行

需要 Python 3、NumPy、FluidSynth 运行库、TimGM6mb.sf2 通用 MIDI 音色库，以及带 AAC 编码器和 loudnorm 滤镜的 FFmpeg。用于制作随附音频的版本为 NumPy 2.3.5、FluidSynth 2.4.4 和 FFmpeg 7.1.5。TimGM6mb 的作者为 Tim Brechbill 和 David Bolton。Debian 将该音色库作为 GPL-2 软件包分发。[Debian 音色库页面](https://packages.debian.org/trixie/timgm6mb-soundfont)

在 Debian 上可以安装依赖，然后从项目根目录生成全部曲目。

```sh
sudo apt install python3 python3-numpy libfluidsynth3 timgm6mb-soundfont ffmpeg
python3 tools/audio/render.py
```

若只需试听修改结果，可以选择曲目和临时输出目录。例如，以下命令会生成爵士和乐队两首。macOS 或 Windows 上可通过 `--soundfont` 指定音色库路径，并将 FFmpeg 放入 PATH。如果 Python 无法定位 FluidSynth，可以用环境变量 `FLUIDSYNTH_LIB` 指定其动态库文件。

```sh
python3 tools/audio/render.py --soundfont /path/to/TimGM6mb.sf2 --output ./audio-preview night band
```

默认输出目录为 Android 应用内的 `assets/audio/`。每首曲目生成后覆盖同名 M4A，临时 WAV 会自动清理。编码格式为 44.1 kHz 双声道 AAC，目标码率 128 kb/s，响度目标 −16 LUFS。

## 曲目与源文件

| 源文件 | 曲目标识 |
| --- | --- |
| `featured.py` | night、band |
| `arrangements.py` | neon、paper、drift、coast、glass、prism、spring、orbit |
| `final_pair.py` | amber、echo |

`engine.py` 将各声部的音符事件按采样位置交给 FluidSynth 合成，再调用 FFmpeg 编码和写入曲名。
