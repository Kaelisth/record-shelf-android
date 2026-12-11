"""Exercise the offline player UI against the actual packaged assets."""

import argparse
import re
from base64 import b64encode
from contextlib import contextmanager
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread

from playwright.sync_api import expect, sync_playwright


class AssetHandler(SimpleHTTPRequestHandler):
    def log_message(self, format, *args):
        pass


@contextmanager
def serve_assets(directory):
    handler = partial(AssetHandler, directory=str(directory))
    with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}/"
        finally:
            server.shutdown()
            thread.join()


def player_flow(page):
    library = page.locator("#library")
    expect(library.locator(".shelf-book.is-selected")).to_have_attribute("data-album", "shikai")
    expect(library.locator(".shelf-book")).to_have_count(12)
    page.locator(".m-info").click()
    expect(page.locator(".np-title")).to_have_text("四季ノ唄")
    if not page.evaluate("""new Audio().canPlayType('audio/mp4; codecs="mp4a.40.2"')"""):
        raise RuntimeError("The playback test requires a Chromium browser with AAC support.")

    page.locator(".np-toggle").click()
    page.wait_for_function("App.state.playing && App.state.position > 0.2")
    expect(page.locator(".np-duration")).to_have_text("0:48")
    page.locator(".np-line").nth(1).click()
    page.wait_for_function("App.state.position >= 16 && App.state.position < 19")
    page.locator(".np-fave").click()
    page.wait_for_function("App.state.favorites.includes('demo-moon')")
    page.locator(".np-more").click()
    expect(page.locator(".sheet-note")).to_contain_text("Moonlit Window")
    page.locator(".sheet-close").click()
    page.locator(".np-level").fill("44")
    page.wait_for_function("Math.abs(App.state.volume - 0.44) < 0.01")

    page.locator(".np-actions [data-np=queue]").click()
    expect(page.locator(".sheet-row")).to_have_count(12)
    page.locator(".sheet-row[data-track=demo-shikai]").click()
    expect(page.locator(".np-title")).to_contain_text("視界")
    expect(page.locator(".np-blank")).to_be_visible()
    page.locator(".np-handle").click()
    library.locator("[data-shelf=tab][data-id=lists]").click()
    library.locator("[data-shelf=favorites]").click()
    expect(library.locator(".shelf-row")).to_have_count(1)
    library.locator(".shelf-row").click()
    expect(page.locator(".np-title")).to_have_text("四季ノ唄")

    page.locator(".np-toggle").click()
    page.wait_for_function("!App.state.playing")
    page.evaluate("App.seek(23.5)")
    page.reload()
    page.wait_for_function("App.state.position > 20 && App.state.duration > 47")
    page.wait_for_function("!App.state.playing && App.state.favorites.length === 1")
    page.locator(".m-info").click()
    page.locator(".np-more").click()
    assert page.evaluate("App.back()"), "Back should close the track menu"
    expect(page.locator("#sheet")).to_be_hidden()
    assert page.evaluate("App.back()"), "Back should return to the shelf"
    expect(page.locator("#player")).to_be_hidden()
    page.set_viewport_size({"width": 945, "height": 559})
    expect(library).to_be_in_viewport()
    expect(page.locator(".m-info")).to_be_in_viewport()


def shelf_flow(page):
    library = page.locator("#library")
    for selector in (".shelf-book.is-selected .shelf-album-name", ".shelf-timeline", "#mini"):
        expect(page.locator(selector)).to_be_in_viewport()
    album = library.locator('.shelf-book[data-album="thorn"]')
    album.locator(".shelf-spine").click()
    expect(album).to_have_class(re.compile(r"\bis-selected\b"))
    album.locator(".shelf-album-name").click()
    expect(page.locator("#sheet")).to_be_visible()
    page.locator(".sheet-close").click()
    library.locator('.shelf-tabs [data-id="artists"]').click()
    library.locator(".shelf-row.shelf-artist").first.click()
    expect(library.locator(".shelf-list-header")).to_be_visible()


def install_cutout_host(page):
    # The APK adds its JavascriptInterface before loading index.html.
    page.add_init_script("""(() => {
        let trackId = 'demo-moon';
        window.AndroidHost = {
            cutoutInsets() {
                return JSON.stringify(innerWidth < innerHeight ? [0, 32, 0, 20] : [0, 0, 36, 0]);
            },
            library() { return '{}'; },
            status() { return JSON.stringify({trackId, volume: .78}); },
            playTrack(json) { trackId = JSON.parse(json).id; }
        };
    })()""")


def set_cutout(page, *, top=0, right=0, bottom=0, left=0):
    insets = dict(top=top, right=right, bottom=bottom, left=left)
    page.evaluate("""async insets => {
        window.applyCutoutInsets([insets.left, insets.top, insets.right, insets.bottom]);
        await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    }""", insets)
    return insets


def safe_controls(page, selectors, insets):
    width, height = page.viewport_size["width"], page.viewport_size["height"]
    for selector in selectors:
        box = page.locator(selector).bounding_box()
        assert box is not None, f"{selector} is missing at {width}x{height}"
        x, y = box["x"], box["y"]
        assert (x >= insets["left"] - 1 and y >= insets["top"] - 1
                and x + box["width"] <= width - insets["right"] + 1
                and y + box["height"] <= height - insets["bottom"] + 1), (
            f"{selector} hit target {box} crosses safe bounds {insets} at {width}x{height}"
        )


def screenshot_rgb(page, points):
    # Decode the rendered PNG using Chromium's own image decoder.
    png = b64encode(page.screenshot()).decode("ascii")
    return page.evaluate("""async ([png, points]) => {
        const image = new Image();
        image.src = 'data:image/png;base64,' + png;
        await image.decode();
        const canvas = document.createElement('canvas');
        canvas.width = image.naturalWidth;
        canvas.height = image.naturalHeight;
        const ctx = canvas.getContext('2d');
        ctx.drawImage(image, 0, 0);
        return points.map(([x, y]) => Array.from(ctx.getImageData(x, y, 1, 1).data).slice(0, 3));
    }""", [png, points])


def cutout_flow(page):
    width, height = page.viewport_size["width"], page.viewport_size["height"]
    portrait = width < height
    player_controls = [".np-handle", ".np-toggle", ".np-level", ".np-actions [data-np=queue]"]
    shelf_controls = [".shelf-tabs [data-id=albums]", ".shelf-tools button:last-child", ".m-info", ".m-play"]
    if not portrait:
        player_controls.append(".np-rail [data-np=settings]")
        shelf_controls.append(".shelf-rail > button")
    # Sample both ends of each camera strip, outside a possible central camera mask.
    if portrait:
        strips = [({"top": 32, "bottom": 20}, [(x, y) for x in (width // 8, width * 7 // 8) for y in (2, 24)])]
    else:
        strips = [
            ({"left": 36}, [(x, y) for x in (2, 28) for y in (height // 5, height * 4 // 5)]),
            ({"right": 36}, [(width - x, y) for x in (3, 29) for y in (height // 5, height * 4 // 5)]),
        ]

    cold = dict(top=32 if portrait else 0, right=0 if portrait else 36, bottom=20 if portrait else 0, left=0)
    page.locator(".m-info").click()
    safe_controls(page, player_controls, cold)
    page.locator(".np-handle").click()
    safe_controls(page, shelf_controls, cold)

    baseline = set_cutout(page)
    safe_controls(page, shelf_controls, baseline)
    page.locator(".m-info").click()
    safe_controls(page, player_controls, baseline)
    original = page.locator(".np-handle").bounding_box()
    baseline_colors = [screenshot_rgb(page, probes) for _, probes in strips]
    for (cutout, probes), expected_colors in zip(strips, baseline_colors):
        insets = set_cutout(page, **cutout)
        assert page.locator("#player").bounding_box() == dict(x=0, y=0, width=width, height=height)
        safe_controls(page, player_controls, insets)
        colors = screenshot_rgb(page, probes)
        # Even the darkest navy stop has blue >= 80. A black/near-black chrome strip fails here.
        assert all(max(rgb) >= 55 for rgb in colors), f"Player background lost at {probes}: {colors}"
        for pixel, expected in zip(colors, expected_colors):
            assert max(abs(a - b) for a, b in zip(pixel, expected)) <= 6, (
                f"Cutout {cutout} changed the full-screen gradient from {expected} to {pixel}"
            )
        page.locator(".np-handle").click()
        safe_controls(page, shelf_controls, insets)
        page.locator(".m-info").click()

    # Keep the player open as Android reports that its cutout has disappeared.
    safe_controls(page, player_controls, set_cutout(page))
    restored = page.locator(".np-handle").bounding_box()
    assert all(abs(original[key] - restored[key]) < 1 for key in original), (original, restored)

    if portrait:
        # The album image itself has black corners. Rendering to the edges must preserve them.
        set_cutout(page, top=32)
        page.locator(".np-actions [data-np=queue]").click()
        page.locator(".sheet-row[data-track=demo-dark]").click()
        image = page.locator(".np-image")
        expect(image).to_have_attribute("src", "art/dark.jpg")
        image.evaluate("img => img.decode()")
        cover = image.bounding_box()
        inside = [int(cover["x"] + cover["width"] * .12), int(cover["y"] + cover["height"] * .12)]
        edge, corner = screenshot_rgb(page, [(width // 6, 3), inside])
        assert max(edge) >= 55 and max(corner) < 30, f"Top strip {edge}, album corner {corner}"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assets", type=Path, default=Path(__file__).resolve().parents[1] / "app" / "assets")
    parser.add_argument("--chromium", type=Path, help="Use an installed Chromium or Chrome executable")
    args = parser.parse_args()
    if not (args.assets / "index.html").is_file():
        parser.error("--assets must point to the directory containing the player index.html")

    sizes = [(945, 560), (393, 820), (320, 600), (820, 393)]
    with serve_assets(args.assets) as url, sync_playwright() as playwright:
        browser = playwright.chromium.launch(executable_path=args.chromium)
        try:
            checks = [(cutout_flow, (390, 844)), (cutout_flow, (820, 393)), (player_flow, (390, 844))]
            checks.extend((shelf_flow, size) for size in sizes)
            for check, (width, height) in checks:
                page = browser.new_page(
                    viewport={"width": width, "height": height}, locale="zh-CN", is_mobile=True, has_touch=True
                )
                errors = []
                page.on("pageerror", lambda error: errors.append(str(error)))
                try:
                    if check is cutout_flow:
                        install_cutout_host(page)
                    page.goto(url)
                    check(page)
                    if errors:
                        raise AssertionError("\n".join(errors))
                    print(f"PASS {check.__name__} {width}x{height}")
                finally:
                    page.close()
        finally:
            browser.close()


if __name__ == "__main__":
    main()
