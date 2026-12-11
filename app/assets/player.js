(function () {
  'use strict';

  let root;
  let trackKey = '';
  let shownLyrics;
  let lines = [];
  let active = -1;
  let lastCentered = -1;
  let seekPreview = null;
  let browsingUntil = 0;
  let centerOnFrame = false;
  let observedWidth = 0;
  let observedHeight = 0;
  let returnVolume = .75;
  const preferences = readPreferences();

  function readPreferences() {
    let saved = {};
    try { saved = JSON.parse(localStorage.getItem('player.lyricDisplay.v1') || '{}') || {}; } catch (_) {}
    return {
      font: Math.max(.8, Math.min(1.35, Number(saved.font) || 1)),
      translation: saved.translation !== false,
      romanization: saved.romanization !== false,
      visible: saved.visible !== false,
      offsets: saved.offsets && typeof saved.offsets === 'object' ? saved.offsets : {}
    };
  }

  function savePreferences() {
    try { localStorage.setItem('player.lyricDisplay.v1', JSON.stringify(preferences)); } catch (_) {}
  }

  function icon(name, size) { return App.icon(name, size || 21); }
  function el(className) { return root.querySelector('.np-' + className); }
  function button(action, label, symbol, classes, size) {
    return '<button type="button" class="np-icon ' + (classes || '') +
      '" data-np="' + action + '" aria-label="' + label + '" title="' + label + '">' +
      (symbol ? icon(symbol, size) : '') + '</button>';
  }

  function attach() {
    root = document.getElementById('player');
    root.innerHTML = [
      '<div class="cutout-safe-area"><div class="np-layout"><div class="np-left">',
      '<div class="np-cover"><img class="np-image" alt="专辑封面" draggable="false"></div>',
      '<div class="np-caption"><div class="np-meta"><div class="np-title"></div><div class="np-artist"></div></div>',
      button('favorite','收藏歌曲','star','np-fave',14),
      button('menu','更多歌曲选项','more','np-more',15), '</div>',
      '<div class="np-seek"><input class="np-range np-scrubber" aria-label="播放进度" type="range" min="0" step=".1" value="0">',
      '<div class="np-times"><span class="np-elapsed">0:00</span><span class="np-format">',
      '<svg viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true"><path d="M1 8V5m2.5 4V3m2.5 6V1m2.5 8V4M11 9V6"/></svg>',
      '<span class="np-quality"></span></span><span class="np-duration">0:00</span></div></div>',
      '<div class="np-transport">', button('shuffle','随机播放','shuffle','np-mode np-shuffle'),
      button('prev','上一首','prev'), button('toggle','播放','play','np-toggle',32),
      button('next','下一首','next'), button('repeat','切换循环模式','repeat','np-mode np-repeat'), '</div>',
      '<div class="np-volume">', button('mute','静音','mute','np-mute',13),
      '<input aria-label="播放音量" class="np-range np-level" type="range" min="0" max="100" value="100">',
      button('loud','最大音量','volume','np-loud',16), '</div></div>',
      '<section class="np-text" aria-label="同步歌词"><div class="np-lyrics"></div>',
      '<div class="np-blank" hidden><span>暂无歌词</span><button type="button" data-np="import">导入 LRC 歌词</button></div></section>',
      '<div class="np-rail"><button type="button" class="np-icon np-copy" data-np="copy" aria-label="复制当前歌词" title="复制当前歌词">',
      '<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M6 16H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h11a1 1 0 0 1 1 1v2"/><rect x="8" y="8" width="13" height="13" rx="1.5"/></svg></button>',
      button('tr','显示或隐藏译文','lyrics','np-translation',16),
      button('later','歌词时间延后 0.5 秒','plus'),
      '<button type="button" data-np="resetOffset" class="np-icon np-offset" aria-label="还原歌词时间"><span></span></button>',
      button('earlier','歌词时间提前 0.5 秒','minus','np-timing-end'),
      button('settings','歌词设置','sliders','np-config'), '</div>',
      '<div class="np-actions">', button('settings','歌词设置','sliders','np-portrait-config'),
      button('lyrics','显示或隐藏歌词','lyrics','np-lyrics-btn'), button('queue','播放队列','queue'), '</div>',
      '<div class="np-settings" hidden role="dialog" aria-label="歌词设置">',
      '<div class="np-setrow"><span>歌词字号</span><div class="np-setrow-group">',
      button('smaller','减小歌词字号','minus','',15), button('larger','增大歌词字号','plus','',15), '</div></div>',
      '<div class="np-setrow"><span>歌词时间</span><div class="np-setrow-group">',
      button('earlier','歌词提前 0.5 秒','minus','',15),
      '<button data-np="resetOffset" type="button" class="np-setting-offset" aria-label="还原歌词时间"></button>',
      button('later','歌词延后 0.5 秒','plus','',15), '</div></div>',
      '<button type="button" class="np-setrow np-choice" data-np="tr"><span>译文</span><span class="np-tr-state"></span></button>',
      '<button type="button" class="np-setrow np-choice" data-np="ro"><span>罗马音</span><span class="np-ro-state"></span></button>',
      '<button type="button" class="np-setrow np-choice" data-np="import">导入 LRC 歌词</button></div></div>',
      '<button class="np-handle" type="button" data-np="close" aria-label="返回音乐库" title="返回音乐库"></button></div>'
    ].join('');

    root.addEventListener('click', handleClick);
    root.addEventListener('input', handleInput);
    el('scrubber').addEventListener('change', function () {
      const target = Number(this.value);
      seekPreview = null;
      App.seek(target);
      tick();
    });
    el('scrubber').addEventListener('pointercancel', function () { seekPreview = null; tick(); });
    el('image').addEventListener('error', function () {
      this.hidden = true;
      el('cover').classList.add('np-art-missing');
    });
    const lyricBox = el('lyrics');
    lyricBox.addEventListener('pointerdown', startBrowsing, {passive:true});
    lyricBox.addEventListener('touchmove', startBrowsing, {passive:true});
    lyricBox.addEventListener('wheel', startBrowsing, {passive:true});
    const handle = el('handle');
    let downY = null;
    handle.addEventListener('pointerdown', function (event) {
      downY = event.clientY;
      if (this.setPointerCapture) this.setPointerCapture(event.pointerId);
    });
    handle.addEventListener('pointerup', function (event) {
      if (downY !== null && event.clientY - downY > 32) {
        closeSettings();
        App.closePlayer();
      }
      downY = null;
    });
    window.addEventListener('resize', scheduleCenter);
    if (window.ResizeObserver) {
      const observer = new ResizeObserver(function (entries) {
        const rect = entries[0].contentRect;
        if (observedWidth !== rect.width || observedHeight !== rect.height) {
          observedWidth = rect.width;
          observedHeight = rect.height;
          scheduleCenter();
        }
      });
      observer.observe(el('text'));
    }
  }

  function startBrowsing() {
    browsingUntil = Date.now() + 4100;
    lastCentered = -2;
  }

  function offset() {
    const value = Number(preferences.offsets[trackKey]);
    return Number.isFinite(value) ? value : 0;
  }

  function offsetText() {
    const value = offset();
    return (value > 0 ? '+' : '') + value + ' s';
  }

  function refreshPreferences() {
    root.style.setProperty('--np-scale', String(preferences.font));
    root.classList.toggle('np-no-tr', !preferences.translation);
    root.classList.toggle('np-no-ro', !preferences.romanization);
    root.classList.toggle('np-lyrics-off', !preferences.visible);
    el('text').hidden = !preferences.visible;
    el('lyrics-btn').setAttribute('aria-pressed', String(preferences.visible));
    el('translation').setAttribute('aria-pressed', String(preferences.translation));
    el('tr-state').textContent = preferences.translation ? '显示' : '隐藏';
    el('ro-state').textContent = preferences.romanization ? '显示' : '隐藏';
    el('offset').firstElementChild.textContent = offsetText();
    el('setting-offset').textContent = offsetText();
  }

  function closeSettings() {
    if (!root || el('settings').hidden) return false;
    el('settings').hidden = true;
    return true;
  }

  async function copyLine() {
    const line = lines[active];
    if (!line) return;
    const lyric = line[1];
    if (navigator.clipboard && navigator.clipboard.writeText) {
      try {
        await navigator.clipboard.writeText(lyric);
        App.notify('已复制当前歌词');
        return;
      } catch (_) { /* Use the native WebView selection clipboard path below. */ }
    }
    const field = document.createElement('textarea');
    field.className = 'np-clipboard';
    field.value = lyric;
    field.readOnly = true;
    const previousFocus = document.activeElement;
    root.appendChild(field);
    let copied = false;
    try {
      field.focus();
      field.select();
      field.setSelectionRange(0, field.value.length);
      copied = document.execCommand('copy');
    } catch (_) {}
    field.remove();
    if (previousFocus && previousFocus.focus) previousFocus.focus();
    App.notify(copied ? '已复制当前歌词' : '未能写入剪贴板');
  }

  function handleClick(event) {
    const item = event.target.closest('button');
    const action = item && item.dataset.np;
    if (!el('settings').contains(event.target) && action !== 'settings') closeSettings();
    if (!item) return;
    if (item.hasAttribute('data-line')) {
      const line = lines[Number(item.dataset.line)];
      if (line) {
        browsingUntil = 0;
        lastCentered = -1;
        App.seek(Math.max(0, line[0] + offset()));
        tick();
      }
      return;
    }
    switch (action) {
      case 'close': App.closePlayer(); break;
      case 'queue': App.showQueue(); break;
      case 'copy': copyLine(); break;
      case 'menu': App.trackMenu(); break;
      case 'prev': App.prev(); break;
      case 'next': App.next(); break;
      case 'toggle': App.toggle(); break;
      case 'favorite': App.toggleFavorite(); break;
      case 'shuffle': App.toggleShuffle(); break;
      case 'repeat': App.cycleRepeat(); break;
      case 'mute':
        if (App.state.volume > .005) {
          returnVolume = App.state.volume;
          App.setVolume(0);
        } else { App.setVolume(returnVolume); }
        break;
      case 'loud': App.setVolume(1); break;
      case 'import': closeSettings(); App.importLyrics(); break;
      case 'settings': el('settings').hidden = !el('settings').hidden; break;
      case 'lyrics': preferences.visible = !preferences.visible; break;
      case 'tr': preferences.translation = !preferences.translation; break;
      case 'ro': preferences.romanization = !preferences.romanization; break;
      case 'smaller': preferences.font = Math.max(.8, +(preferences.font - .1).toFixed(2)); break;
      case 'larger': preferences.font = Math.min(1.35, +(preferences.font + .1).toFixed(2)); break;
      case 'earlier': preferences.offsets[trackKey] = Math.max(-30, offset() - .5); break;
      case 'later': preferences.offsets[trackKey] = Math.min(30, offset() + .5); break;
      case 'resetOffset': delete preferences.offsets[trackKey]; break;
    }
    if (['lyrics','tr','ro','smaller','larger','earlier','later','resetOffset'].includes(action)) {
      savePreferences();
      refreshPreferences();
      scheduleCenter();
    }
    tick();
  }

  function handleInput(event) {
    if (event.target.classList.contains('np-scrubber')) {
      seekPreview = Number(event.target.value);
      displayTime(seekPreview, App.state.duration);
    } else if (event.target.classList.contains('np-level')) {
      const fraction = Number(event.target.value) / 100;
      updateRange(event.target, fraction * 100, 100);
      App.setVolume(fraction);
    }
  }

  function render() {
    if (!root) attach();
    const song = App.track();
    if (!song) return;
    const changed = trackKey !== song.id;
    if (changed) {
      trackKey = song.id;
      seekPreview = null;
      browsingUntil = 0;
      closeSettings();
    }
    el('title').textContent = song.title || '';
    el('artist').textContent = song.artist || '';
    const img = el('image');
    const cover = song.cover || '';
    if (img.getAttribute('src') !== cover) {
      el('cover').classList.toggle('np-art-missing', !cover);
      img.hidden = !cover;
      if (cover) img.src = cover; else img.removeAttribute('src');
    }
    const quality = song.demo ? '界面试听' : (song.format || '本地音频');
    el('quality').textContent = quality;
    if (changed || shownLyrics !== song.lyrics) {
      shownLyrics = song.lyrics;
      lines = (Array.isArray(shownLyrics) ? shownLyrics : [])
        .filter(function (line) { return Array.isArray(line) && Number.isFinite(Number(line[0])) && line[1]; })
        .map(function(line) {return [Number(line[0]), line[1], line[2], line[3]];})
        .sort(function (a,b) {return a[0] - b[0];});
      const box = el('lyrics');
      const fragment = document.createDocumentFragment();
      lines.forEach(function (line, index) {
        const row = document.createElement('button');
        row.type = 'button';
        row.className = 'np-line';
        row.dataset.line = String(index);
        row.setAttribute('aria-label', '跳至 ' + App.time(line[0]) + '，' + line[1]);
        ['np-original', 'np-tr', 'np-ro'].forEach(function (style, column) {
          if (!line[column + 1]) return;
          const part = document.createElement('span');
          part.className = style;
          part.textContent = line[column + 1];
          row.appendChild(part);
        });
        fragment.appendChild(row);
      });
      box.textContent = '';
      box.appendChild(fragment);
      box.hidden = !lines.length;
      el('blank').hidden = !!lines.length;
      el('copy').hidden = !lines.length;
      active = -1;
      lastCentered = -1;
    }
    refreshPreferences();
    tick();
    scheduleCenter();
  }

  function scheduleCenter() {
    if (!root || centerOnFrame) return;
    centerOnFrame = true;
    requestAnimationFrame(function () {
      centerOnFrame = false;
      if (!preferences.visible || root.hidden || !lines.length) return;
      const box = el('lyrics');
      const portrait = matchMedia('(orientation: portrait)').matches;
      const anchor = Math.round(box.clientHeight * (portrait ? .20 : .345));
      box.style.setProperty('--np-anchor', anchor + 'px');
      if (Date.now() >= browsingUntil) centerLine(false);
    });
  }

  function centerLine(animated) {
    const box = el('lyrics');
    const row = box.children[active];
    if (!row || !box.clientHeight) return;
    const anchor = parseInt(box.style.getPropertyValue('--np-anchor'),10) || 0;
    const target = Math.max(0, row.offsetTop - anchor);
    if (animated && box.scrollTo && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
      box.scrollTo({top: target, behavior:'smooth'});
    } else { box.scrollTop = target; }
    lastCentered = active;
  }

  function tickLyrics(position) {
    if (!lines.length || !preferences.visible) return;
    const time = position - offset();
    let low = 0;
    let high = lines.length;
    while (low < high) {
      const mid = (low + high) >>> 1;
      if (lines[mid][0] <= time) low = mid + 1;
      else high = mid;
    }
    const current = Math.max(0,low - 1);
    if (active !== current) {
      const rows = el('lyrics').children;
      [active-1, active, active+1, current-1, current, current+1].forEach(function(index) {
        const row = rows[index];
        if (!row) return;
        row.classList.toggle('live', index === current);
        row.classList.toggle('near', Math.abs(index-current) === 1);
        if (index === current) row.setAttribute('aria-current','true'); else row.removeAttribute('aria-current');
      });
      active = current;
    }
    if (lastCentered !== active && Date.now() >= browsingUntil) centerLine(true);
  }

  function updateRange(range, value, max) {
    const safeMax = Math.max(0, Number(max) || 0);
    const safeValue = Math.max(0, Math.min(safeMax, Number(value) || 0));
    if (Number(range.max) !== safeMax) range.max = String(safeMax);
    if (Number(range.value) !== safeValue) range.value = String(safeValue);
    range.style.setProperty('--np-pct', (safeMax ? (100 * safeValue/safeMax) : 0).toFixed(2) + '%');
  }

  function displayTime(current, duration) {
    updateRange(el('scrubber'), current, duration);
    el('elapsed').textContent = App.time(current || 0);
    el('duration').textContent = App.time(duration || 0);
    el('scrubber').setAttribute('aria-valuetext', App.time(current || 0));
  }

  function tick() {
    if (!root || root.hidden) return;
    const s = App.state;
    const current = seekPreview == null ? (Number(s.position) || 0) : seekPreview;
    displayTime(current, s.duration);
    updateRange(el('level'), (Number(s.volume) || 0) * 100, 100);
    const toggle = el('toggle');
    if (toggle.dataset.playing !== String(!!s.playing)) {
      toggle.dataset.playing = String(!!s.playing);
      toggle.innerHTML = icon(s.playing ? 'pause' : 'play',32);
      toggle.setAttribute('aria-label', s.playing ? '暂停' : '播放');
      toggle.title = toggle.getAttribute('aria-label');
    }
    const favorite = (s.favorites || []).includes(s.trackId);
    el('fave').setAttribute('aria-pressed', String(favorite));
    el('fave').setAttribute('aria-label', favorite ? '取消收藏' : '收藏歌曲');
    el('shuffle').setAttribute('aria-pressed', String(!!s.shuffle));
    el('repeat').setAttribute('aria-pressed', String(!!s.repeat));
    el('repeat').classList.toggle('np-one', s.repeat === 2);
    el('repeat').setAttribute('aria-label', ['顺序播放，切换循环模式','列表循环，切换循环模式','单曲循环，切换循环模式'][s.repeat] || '切换循环模式');
    el('mute').setAttribute('aria-label', s.volume > .005 ? '静音' : '恢复音量');
    tickLyrics(current);
  }

  window.NowPlaying = {render:render, tick:tick, back:closeSettings};
})();
