"""Exercise the offline player UI against the actual packaged assets."""

import argparse
import re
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
            for check, (width, height) in [(player_flow, (390, 844)), *((shelf_flow, size) for size in sizes)]:
                page = browser.new_page(
                    viewport={"width": width, "height": height}, locale="zh-CN", is_mobile=True, has_touch=True
                )
                errors = []
                page.on("pageerror", lambda error: errors.append(str(error)))
                try:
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
