"""Render the offline demo library or selected tracks. Run with --help for options."""

import argparse
from functools import partial
from pathlib import Path

from arrangements import make, pieces
from engine import Score
from featured import band, night
from final_pair import amber, echo


def asset_directory(project_root):
    assets = project_root / "app" / "assets"
    if not assets.is_dir():
        raise FileNotFoundError("Android assets directory missing. Pass --output to select a destination.")
    return assets / "audio"


def main():
    composers = {"night": night, "band": band}
    composers.update({piece["name"]: partial(make, piece) for piece in pieces})
    composers.update({"amber": amber, "echo": echo})
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--soundfont", type=Path, default=Path("/usr/share/sounds/sf2/TimGM6mb.sf2"),
                        help="TimGM6mb.sf2 or another General MIDI SoundFont")
    parser.add_argument("--output", type=Path, help="destination; defaults to the Android app's assets/audio directory")
    parser.add_argument("tracks", nargs="*", metavar="TRACK", help="short file names; default: all twelve")
    args = parser.parse_args()
    unknown = [name for name in args.tracks if name not in composers]
    if unknown:
        parser.error(f"unknown track {unknown[0]!r}. Available: {', '.join(composers)}")
    output = args.output if args.output is not None else asset_directory(Path(__file__).resolve().parents[2])
    Score.configure(args.soundfont.expanduser(), output.expanduser())
    for name in args.tracks or composers:
        composers[name]()


if __name__ == "__main__":
    main()
