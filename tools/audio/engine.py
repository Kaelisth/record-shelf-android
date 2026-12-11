"""Sample-accurate offline score rendering with FluidSynth and FFmpeg."""

import ctypes
import ctypes.util
import os
from pathlib import Path
from random import Random
import shutil
import subprocess
from tempfile import TemporaryDirectory
import wave

import numpy as np


SAMPLE_RATE = 44100


class _SynthLibrary:
    def __init__(self):
        library = os.environ.get("FLUIDSYNTH_LIB") or ctypes.util.find_library("fluidsynth")
        if not library:
            raise RuntimeError("Install the FluidSynth runtime or set FLUIDSYNTH_LIB to its library file.")
        self.dll = ctypes.CDLL(library)
        ptr, integer = ctypes.c_void_p, ctypes.c_int
        self.new_settings = self.bind("new_fluid_settings", ptr)
        self.setnum = self.bind("fluid_settings_setnum", integer, ptr, ctypes.c_char_p, ctypes.c_double)
        self.new_synth = self.bind("new_fluid_synth", ptr, ptr)
        self.loadfont = self.bind("fluid_synth_sfload", integer, ptr, ctypes.c_char_p, integer)
        self.choose = self.bind("fluid_synth_program_select", integer, ptr, integer, integer, integer, integer)
        self.noteon = self.bind("fluid_synth_noteon", integer, ptr, integer, integer, integer)
        self.noteoff = self.bind("fluid_synth_noteoff", integer, ptr, integer, integer)
        self.setcc = self.bind("fluid_synth_cc", integer, ptr, integer, integer, integer)
        self.samples = self.bind("fluid_synth_write_float", integer, ptr, integer, ptr, integer, integer, ptr, integer, integer)
        self.destroy = self.bind("delete_fluid_synth", None, ptr)
        self.destroy_settings = self.bind("delete_fluid_settings", None, ptr)

    def bind(self, name, result, *arguments):
        function = getattr(self.dll, name)
        function.argtypes = arguments
        function.restype = result
        return function


class Score:
    """Schedule MIDI note events in beats, render stereo PCM, then encode AAC."""

    soundfont = None
    output_directory = None
    library = None

    @classmethod
    def configure(cls, soundfont, output_directory):
        if not soundfont.is_file():
            raise FileNotFoundError(f"SoundFont missing: {soundfont}. Pass --soundfont /path/to/TimGM6mb.sf2")
        if not shutil.which("ffmpeg"):
            raise RuntimeError("Install FFmpeg and add ffmpeg to PATH.")
        output_directory.mkdir(parents=True, exist_ok=True)
        cls.soundfont = os.fsencode(soundfont)
        cls.output_directory = output_directory
        cls.library = _SynthLibrary()

    def __init__(self, bpm, seed):
        lib = self.library
        self.settings = lib.new_settings()
        for name, value in [
            (b"synth.sample-rate", SAMPLE_RATE),
            (b"synth.gain", .5),
            (b"synth.reverb.room-size", .35),
            (b"synth.reverb.level", .33),
            (b"synth.chorus.level", .45),
        ]:
            lib.setnum(self.settings, name, value)
        self.synth = lib.new_synth(self.settings)
        self.font = lib.loadfont(self.synth, self.soundfont, 1)
        if self.font < 0:
            self.close()
            raise RuntimeError("FluidSynth could not load the supplied soundfont.")
        self.events = []
        self.beat = 60 / bpm
        self.rng = Random(seed)

    def close(self):
        self.library.destroy(self.synth)
        self.library.destroy_settings(self.settings)

    def channel(self, channel, voice, pan, volume, reverb, chorus=0, bank=0):
        if self.library.choose(self.synth, channel, self.font, bank, voice) != 0:
            raise ValueError(f"Preset unavailable: bank {bank}, program {voice}")
        for controller, value in [(10, pan), (7, volume), (91, reverb), (93, chorus)]:
            self.library.setcc(self.synth, channel, controller, value)

    def note(self, c, pitch, b, dur, vel, spread=.009):
        # Each score has its own seed so microtiming survives a partial rerender.
        b += self.rng.uniform(-spread, spread)
        start = max(0, int(SAMPLE_RATE * (.035 + b * self.beat)))
        finish = max(start + 64, int(start + dur * SAMPLE_RATE * self.beat))
        velocity = max(1, min(127, vel + self.rng.randint(-3, 3)))
        self.events.append((start, 1, c, pitch, velocity))
        self.events.append((finish, 0, c, pitch, 0))

    def chord(self, c, notes, b, dur, vel, r=.014):
        for index, pitch in enumerate(notes):
            self.note(c, pitch, b + index*r, max(.06, dur - index*r), vel)

    def drum(self, pitch, b, vel, dur=.18):
        self.note(9, pitch, b, dur, vel, .006)

    def finish(self, name, beats, tail, title):
        frames = int(SAMPLE_RATE * (beats*self.beat + tail))
        audio = np.zeros((frames, 2), np.float32)
        last = 0

        def render_until(frame):
            nonlocal last
            frame = min(frames, frame)
            if frame <= last:
                return
            # Interleaved float32 stereo, with left/right offsets 0/1 and stride 2.
            ptr = ctypes.c_void_p(audio.ctypes.data + last * 8)
            self.library.samples(self.synth, frame - last, ptr, 0, 2, ptr, 1, 2)
            last = frame

        try:
            for moment, on, channel, pitch, velocity in sorted(self.events):
                render_until(moment)
                if on:
                    self.library.noteon(self.synth, channel, pitch, velocity)
                else:
                    self.library.noteoff(self.synth, channel, pitch)
            render_until(frames)
        finally:
            self.close()

        audio[-SAMPLE_RATE:] *= np.linspace(1, 0, SAMPLE_RATE, dtype="float32")[:, None]
        audio[:400] *= np.linspace(0, 1, 400, dtype="float32")[:, None]
        audio *= .90 / np.abs(audio).max()

        # Keep scratch work on the destination filesystem for an atomic final rename.
        with TemporaryDirectory(dir=self.output_directory) as temp:
            source = Path(temp) / "mix.wav"
            result = Path(temp) / f"{name}.m4a"
            with wave.open(str(source), "wb") as stream:
                stream.setparams((2, 2, SAMPLE_RATE, 0, "NONE", "not compressed"))
                stream.writeframes((audio * 32767).astype("<i2").tobytes())
            subprocess.run([
                "ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-i", str(source),
                "-af", "highpass=f=28,loudnorm=I=-16:LRA=9:TP=-1.6",
                "-ar", "44100", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                "-metadata", "title=" + title, "-metadata", "artist=Offline Sessions",
                "-metadata", "comment=Original instrumental demo", str(result),
            ], check=True)
            result.replace(self.output_directory / result.name)
        print(f"{name}.m4a  {frames / SAMPLE_RATE:.2f} s", flush=True)
