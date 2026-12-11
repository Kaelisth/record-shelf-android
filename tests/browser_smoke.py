"""Exercise the offline player UI against the actual packaged assets."""

import argparse
import json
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


def install_library_host(page, imports, active):
    """Provide the Activity bridge with a small, durable, mixed test library."""
    config = json.dumps({"imports": imports, "active": active})
    page.add_init_script("""(() => {
        const config = CONFIG;
        const albums = [
            {id:'z', title:'Zebra', playCount:10, addedAt:1710000000000},
            {id:'g', title:'Gamma'}, // An older import with no statistics.
            {id:'b', title:'Beta', playCount:11, addedAt:1690000000000},
            {id:'a', title:'Alpha', playCount:9, addedAt:1700000000000}
        ];
        const key = name => 'fixture.' + name;
        const load = (name, initial) => JSON.parse(localStorage.getItem(key(name))) ?? initial;
        const save = (name, value) => localStorage.setItem(key(name), JSON.stringify(value));
        let playback = load('audio', {trackId:config.active, position:13, duration:42, playing:true, volume:.6});
        const library = () => {
            const removed = load('removed', false);
            const result = {complete:true, samplesRemoved:removed, lyricsOverrides:{},
                albums:removed ? [] : [...collection.albums], tracks:removed ? [] : [...collection.tracks]};
            if (config.imports) for (const album of albums) {
                const id = 'own-' + album.id, trackId = 'local-' + album.id;
                const data = {artist:'测试艺人', cover:'art/record.png', ...album};
                const count = load('plays-' + trackId, album.playCount ?? 0);
                if (count) data.playCount = count;
                result.albums.push({...data, id, tracks:[trackId]});
                result.tracks.push({...data, id:trackId, albumId:id, title:album.title + ' 录音',
                    uri:'content://test/' + trackId, duration:42, demo:false});
            }
            return result;
        };
        window.AndroidHost = {
            library() { return JSON.stringify(library()); },
            status() { return JSON.stringify(playback); },
            clientState() { return JSON.stringify(load('session', {favorites:['demo-moon', ...(config.imports ? ['local-b'] : [])]})); },
            saveClientState(raw) { save('session', JSON.parse(raw)); },
            albumSort() { return load('sort', 'title'); },
            setAlbumSort(mode) { save('sort', mode); },
            setVolume(value) { playback.volume=value; },
            setPlaying(playing) { playback.playing=playing; save('audio',playback); },
            playTrack(raw, position, playing) {
                const track = JSON.parse(raw);
                if (!library().tracks.some(t => t.id === track.id)) throw Error('Tried to load removed track: ' + track.id);
                playback = {...playback, trackId:track.id, position, duration:track.duration, playing};
                save('audio', playback);
                if (playing) {
                    save('plays-' + track.id, (Number(track.playCount) || 0) + 1);
                    setTimeout(() => App.playCountsChanged(), 0);
                }
            },
            removeSamples() {
                save('removeCalls', load('removeCalls', 0) + 1);
                save('removed', true);
                if (playback.trackId.startsWith('demo-')) {
                    playback = {...playback, trackId:'', playing:false, position:0, duration:0};
                    save('audio', playback);
                }
                setTimeout(() => App.libraryChanged(), 0);
            }
        };
    })()""".replace("CONFIG", config))


def open_logo_menu(page):
    page.locator('#library [aria-label="音乐库菜单"]:visible').click()


def remove_examples(page):
    open_logo_menu(page)
    page.get_by_role("button", name="删除全部示例音乐", exact=True).click()
    page.wait_for_function("App.tracks.every(t => !t.demo)")
    if page.evaluate("Boolean(window.AndroidHost)"):
        assert page.evaluate("JSON.parse(localStorage.getItem('fixture.removeCalls'))") == 1


def local_album_order(page):
    return page.locator(".shelf-book[data-album^=own-]").evaluate_all(
        "books => books.map(b => b.dataset.album.slice(4))"
    )


def library_sort_flow(page):
    tools = page.locator(".shelf-tools")
    modes = tools.locator("button").filter(has_text=re.compile(r"\S"))
    expect(modes).to_have_text(["标题 A-Z", "常听音乐", "最近添加"])
    assert local_album_order(page) == ["a", "b", "g", "z"]
    tools.locator("[data-shelf=recentSort]").click()
    assert local_album_order(page) == ["z", "a", "b", "g"]
    tools.locator("[data-shelf=frequentSort]").click()
    assert local_album_order(page) == ["b", "z", "a", "g"]
    page.reload()
    expect(page.locator(".shelf-book")).to_have_count(16)
    assert local_album_order(page) == ["b", "z", "a", "g"], "Sort mode should survive a restart"

    # Start Alpha three times through the UI, with a different track between starts.
    page.locator(".m-info").click()
    for track_id in ("local-a", "demo-moon", "local-a", "demo-moon", "local-a"):
        page.locator(".np-actions [data-np=queue]").click()
        page.locator(f'.sheet-row[data-track="{track_id}"]').click()
        expect(page.locator("#sheet")).to_be_hidden()
    page.locator(".np-handle").click()
    expect(page.locator(".shelf-book[data-album^=own-]").first).to_have_attribute("data-album", "own-a")
    assert local_album_order(page) == ["a", "b", "z", "g"]


def mixed_removal_flow(page):
    expect(page.locator(".shelf-book")).to_have_count(16)
    before = page.evaluate("({...App.state})")
    assert before["playing"] and before["trackId"] == page.evaluate("JSON.parse(AndroidHost.status()).trackId")
    remove_examples(page)
    expect(page.locator(".shelf-book")).to_have_count(4)
    assert set(local_album_order(page)) == {"a", "b", "g", "z"}
    state = page.evaluate("({...App.state})")
    if before["trackId"] == "local-b":
        assert state["trackId"] == "local-b" and state["playing"] and state["position"] == 13, state
    else:
        assert before["trackId"] == "demo-moon" and not state["playing"], state
        assert not state["trackId"].startswith("demo-"), state
    expect(page.locator(".m-meta strong")).to_have_text(re.compile(r"录音$"))
    assert state["favorites"] == ["local-b"]
    page.locator('#mini [data-act="queue"]').click()
    rows = page.locator(".sheet-row")
    expect(rows).to_have_count(4)
    assert set(rows.evaluate_all("rows => rows.map(r => r.dataset.track)")) == {"local-a", "local-b", "local-g", "local-z"}
    page.locator(".sheet-close").click()
    page.reload()
    expect(page.locator(".shelf-book")).to_have_count(4)
    open_logo_menu(page)
    expect(page.get_by_role("button", name="删除全部示例音乐", exact=True)).to_have_count(0)


def empty_removal_flow(page):
    expect(page.locator(".shelf-book")).to_have_count(12)
    remove_examples(page)
    for attempt in range(2):
        if attempt:
            page.reload()
        expect(page.locator(".shelf-empty [data-shelf=import]")).to_be_visible()
        expect(page.locator(".shelf-book")).to_have_count(0)
        expect(page.locator(".m-info")).to_be_hidden()
        assert page.evaluate("App.albums.length === 0 && App.tracks.length === 0 && !App.state.playing")
        assert not page.evaluate("App.state.trackId")
    open_logo_menu(page)
    expect(page.get_by_role("button", name="删除全部示例音乐", exact=True)).to_have_count(0)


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
            mixed_demo = partial(install_library_host, imports=True, active="demo-moon")
            checks = [
                (cutout_flow, (390, 844), install_cutout_host),
                (cutout_flow, (820, 393), install_cutout_host),
                (player_flow, (390, 844), None),
                (library_sort_flow, (390, 844), mixed_demo),
                (mixed_removal_flow, (390, 844), mixed_demo),
                (mixed_removal_flow, (820, 393), partial(install_library_host, imports=True, active="local-b")),
                (empty_removal_flow, (390, 844), partial(install_library_host, imports=False, active="demo-moon")),
                (empty_removal_flow, (820, 393), None),
            ]
            checks.extend((shelf_flow, size, None) for size in sizes)
            for check, (width, height), install_host in checks:
                page = browser.new_page(
                    viewport={"width": width, "height": height}, locale="zh-CN", is_mobile=True, has_touch=True
                )
                errors = []
                page.on("pageerror", lambda error: errors.append(str(error)))
                try:
                    if install_host:
                        install_host(page)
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
