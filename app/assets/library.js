/* Album shelf and library navigation. */
window.Shelf = (() => {
  'use strict';

  const tabs = [['songs', '歌曲'], ['albums', '专辑'], ['lists', '歌单'], ['artists', '艺人']];
  const symbols = {
    home: '<path d="m3.5 10 8.5-7 8.5 7v9a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 19Z"/><path d="M9.5 20v-6h5v6"/>',
    compass: '<circle cx="12" cy="12" r="8.5"/><path d="m15.8 8.2-2.4 5.2-5.2 2.4 2.4-5.2Z"/>',
    library: '<path d="M4 4v16M9 4v16m4-16 5.5 16"/>',
    sliders: '<path d="M5.5 4v4m0 4v8m6.5-16v9m0 4v3m6.5-16v2m0 4v10"/><path d="M3.5 8v4h4V8Zm6.5 5v4h4v-4Zm6.5-7v4h4V6Z" fill="currentColor" stroke="none"/>',
    settings: '<path d="m8 3.8 8-.1 4.6 7.4-4 8.1-8.7.7-4.6-7.7Z"/><circle cx="12" cy="12" r="2.6"/>',
    play: '<path d="M7 4.7a.9.9 0 0 1 1.4-.8l12 7.3a.9.9 0 0 1 0 1.6l-12 7.3a.9.9 0 0 1-1.4-.8Z" fill="currentColor" stroke="none"/>',
    pause: '<path d="M7 5h3.5v14H7zm7 0h3.5v14H14z" fill="currentColor" stroke="none"/>',
    more: '<g fill="currentColor" stroke="none"><circle cx="5" cy="12" r="1.45"/><circle cx="12" cy="12" r="1.45"/><circle cx="19" cy="12" r="1.45"/></g>',
    search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.5 15.5 4.8 4.8"/>',
    import: '<path d="M4 8V6a1.5 1.5 0 0 1 1.5-1.5H10l2 2h6.5A1.5 1.5 0 0 1 20 8v10.5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z"/><path d="M12 10v6m-3-3h6"/>',
    queue: '<path d="M4 6h16M4 11h16M4 16h8m4-1v5l4-2.5Z"/>',
    back: '<path d="m14.5 5.5-6 6.5 6 6.5"/>',
    forward: '<path d="m9.5 5.5 6 6.5-6 6.5"/>',
    heart: '<path d="M12 20S3.5 14.5 3.5 8.8c0-4.5 5.5-6.2 8.5-2.4 3-3.8 8.5-2.1 8.5 2.4 0 5.7-8.5 11.2-8.5 11.2Z"/>',
    remove: '<path d="M4 6h16M9 6V3.8h6V6M6.2 6l.9 14h9.8l.9-14M10 9v7m4-7v7"/>',
    arrow: '<path d="M12 19V5m-5 5 5-5 5 5"/>'
  };
  const root = () => document.getElementById('library');
  const data = () => window.App;
  const esc = value => String(value == null ? '' : value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const svg = (name, size = 19) => '<svg aria-hidden="true" width="' + size + '" height="' + size + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round">' + symbols[name] + '</svg>';
  const logo = '<svg width="29" height="29" viewBox="0 0 30 30" aria-hidden="true"><rect x="1.2" y="1.2" width="27.6" height="27.6" rx="8.4" fill="#efefef"/><path d="M7.2 7.6c2 .4 4.6 2.3 7.9 5.4 2.5-2.7 5-4.5 7.6-5.4v10.6c0 3.3-2.3 5.1-7.7 5.1s-7.8-1.8-7.8-5.1Z" fill="#0b0b0d"/></svg>';
  let selected = 'shikai';
  let tab = 'albums';
  let detail = '';
  const sortOptions = [
    {mode:'title',action:'titleSort',label:'标题 A-Z'},
    {mode:'frequent',action:'frequentSort',label:'常听音乐'},
    {mode:'recent',action:'recentSort',label:'最近添加'}
  ];
  const collator = new Intl.Collator('zh-CN',{numeric:true,sensitivity:'base'});
  let sort = 'title';
  const collectionSpines = {
    pink: [.108, '#fff4f8'], thorn: [.108, '#fffaff'], bonds: [.147, '#17151a'],
    aimer: [.110, '#14171b'], omokage: [.112, '#fffbf5'], psycho: [.115, '#fffafa'],
    dark: [.116, '#fffaf4'], band: [.128, '#fff5f9'], green: [.149, '#202416']
  };
  let reversed = false;
  let query = '';
  let overlay = '';
  let albums = [];
  let viewSignature = '';
  let resizeObserver;
  let gesture;
  let swallowClick = false;
  let wheelUntil = 0;
  let lastFocus;
  let activeBook = 0;
  let bookWidth = 230;
  let bookOffsets = [0];

  function control(action, label, content, attrs = '') {
    return '<button type="button" class="shelf-control" data-shelf="' + action + '" aria-label="' + esc(label) + '" ' + attrs + '>' + content + '</button>';
  }

  function shelfColor(value) {
    return /^(#[\da-f]{3,8}|[a-z]+)$/i.test(value || '') ? value : '#cebdb0';
  }

  function image(url, className = '', eager = false) {
    return url ? '<img class="' + className + '" src="' + esc(url) + '" alt="" draggable="false" decoding="async" loading="' + (eager ? 'eager' : 'lazy') + '">' : '<span class="shelf-fallback ' + className + '">' + svg('library', 25) + '</span>';
  }

  function foregroundFor(color) {
    if (!/^#[a-f\d]{6}$/i.test(color)) return '#19191c';
    const rgb = [1, 3, 5].map(n => parseInt(color.slice(n, n + 2), 16) / 255);
    const luminance = rgb.reduce((sum, v, i) => sum + [0.2126, 0.7152, 0.0722][i] * (v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4)), 0);
    return luminance > .23 ? '#151418' : '#fff9f6';
  }

  function favoriteIds() {
    const list = data().state.favorites;
    return list instanceof Set ? Array.from(list) : (Array.isArray(list) ? list : []);
  }

  function sortedAlbums() {
    const result = data().albums.slice();
    result.sort((a,b) => {
      if (sort === 'frequent') {
        const byCount = (Number(b.playCount)||0) - (Number(a.playCount)||0);
        if (byCount) return byCount;
      }
      if (sort !== 'title') {
        const byDate = (Number(b.addedAt)||0) - (Number(a.addedAt)||0);
        if (byDate) return byDate;
      }
      const byTitle = collator.compare(a.title || '',b.title || '');
      return byTitle || String(a.id).localeCompare(String(b.id));
    });
    return reversed ? result.reverse() : result;
  }

  function render() {
    const host = root();
    if (!host) return;
    sort=data().state.albumSort;reversed=!!data().state.albumSortReversed;
    host.classList.add('shelf-root');
    host.innerHTML =
      '<aside class="shelf-rail">' +
        control('menu', '音乐库菜单', logo) +
        '<nav aria-label="侧边导航">' +
          control('home', '返回专辑架', svg('home')) + control('search', '搜索音乐', svg('compass')) +
          control('songs', '查看所有歌曲', svg('library'), 'data-active="true"') + '</nav>' +
        '<div class="shelf-rail-foot">' + control('menu','音乐库选项',svg('settings')) + control('player','打开播放页', '<span class="shelf-rail-art"></span>') + '</div></aside>' +
      '<div class="shelf-main"><header class="shelf-header">' +
        '<div class="shelf-heading-row">' + control('menu','音乐库菜单',logo, 'data-mobile-logo="true"') +
        '<nav class="shelf-tabs" aria-label="音乐库分类"></nav></div>' +
        '<div class="shelf-tools">' + sortOptions.map(o=>control(o.action,o.label,o.label)).join('') +
        control('menu','排序与音乐库选项',svg('sliders',16)) + '</div></header>' +
      '<div class="shelf-content"></div></div><div class="shelf-overlay" hidden></div>';
    host.onclick = onClick;
    host.oninput = e => {
      if (e.target.matches('.shelf-search-input')) {
        query = e.target.value;
        showSearchResults();
      }
    };
    host.onkeydown = onKey;
    host.onpointerdown = onDown;
    host.onpointermove = onMove;
    host.onpointerup = onUp;
    host.onpointercancel = cancelGesture;
    host.onwheel = onWheel;
    if (resizeObserver) resizeObserver.disconnect();
    if ('ResizeObserver' in window) {
      resizeObserver = new ResizeObserver(layout);
      resizeObserver.observe(host);
    } else window.addEventListener('resize', layout);
    overlay = '';
    updateView(true);
  }

  function refresh() {
    if (!root()?.querySelector('.shelf-content')) return render();
    updateView(false);
  }

  function updateView(force) {
    const d = data();
    albums = sortedAlbums();
    if (!albums.some(a => a.id === selected)) selected = albums[0]?.id || '';
    const artists = new Set(d.albums.map(a => a.artist));
    if(tab==='artists' && detail && !artists.has(detail)) detail='';
    const counts = [d.tracks.length, d.albums.length, d.tracks.length ? 2 : 0, artists.size];
    const signature = [tab, detail, sort, reversed, ...counts, albums.map(a => a.id).join(','), tab === 'lists' ? favoriteIds().join(',') : ''].join('|');
    if (force || signature !== viewSignature) {
      viewSignature = signature;
      root().querySelector('.shelf-tabs').innerHTML = tabs.map(([k, name], i) => control('tab',name, esc(name) + '<small>' + counts[i].toLocaleString('en-US') + '</small>','data-id="' + k + '" aria-pressed="' + (tab === k) + '"')).join('');
      root().querySelector('.shelf-tools').hidden = tab !== 'albums';
      if (tab === 'albums') drawDeck();
      else drawList();
      if (overlay === 'search') showSearchResults();
    }
    for (const o of sortOptions) {
      const button = root().querySelector('[data-shelf="'+o.action+'"]');
      button.classList.toggle('shelf-sort-selected',sort === o.mode);
      button.setAttribute('aria-pressed',String(sort === o.mode));
    }
    root().querySelector('[data-shelf="player"]').hidden = !d.tracks.length;
    const visible = root().querySelector('.shelf-book.is-selected [data-shelf="albumPlay"]');
    if (visible) {
      const active = albums[activeBook]?.tracks?.includes(d.state.trackId) && d.state.playing;
      if (visible.dataset.active !== String(!!active)) {
        visible.dataset.active = String(!!active);
        visible.innerHTML = svg(active ? 'pause' : 'play', 16);
        visible.setAttribute('aria-label', active ? '暂停播放' : '播放专辑');
      }
    }
    const track = d.tracks.find(t => t.id === d.state.trackId);
    const railCover = root().querySelector('.shelf-rail-art');
    const cover = track?.cover || d.albums.find(a => a.id === track?.albumId)?.cover || '';
    if (railCover && railCover.dataset.cover !== cover) {
      railCover.dataset.cover = cover;
      railCover.innerHTML = image(cover);
    }
  }

  function bookMarkup(a) {
    const id = esc(a.id), color = shelfColor(a.color);
    const [thickness, ink] = collectionSpines[a.id] || [.127, foregroundFor(color)];
    return '<article class="shelf-book' + (a.id === selected ? ' is-selected' : '') + '" data-album="' + id + '" style="--paper:' + color + ';--ink:' + (a.id === 'shikai' ? '#17171a' : foregroundFor(color)) + ';--spine-ink:' + ink + ';--spine-scale:' + thickness + '">' +
      '<button class="shelf-spine" type="button" data-shelf="select" data-id="' + id + '" aria-label="选择专辑 ' + esc(a.title) + '">' +
        '<span class="shelf-spine-text"><b>' + esc(a.title) + '</b><small>' + esc(a.artist) + '</small></span>' + image(a.cover, 'shelf-thumb') + '</button>' +
      '<div class="shelf-face">' +
        '<button type="button" class="shelf-art-button" data-shelf="album" data-id="' + id + '" aria-label="查看专辑 ' + esc(a.title) + '">' + image(a.cover, 'shelf-cover', a.id === selected) + '</button>' +
        '<button class="shelf-album-name" type="button" data-shelf="album" data-id="' + id + '">' + esc(a.title) + '</button>' +
        '<div class="shelf-credit"><span>' + esc(a.artist) + '</span><small>' + esc(a.year || '') + '</small></div>' +
        '<div class="shelf-card-actions">' + control('albumPlay','播放专辑',svg('play',16),'data-id="' + id + '"') + control('album','专辑曲目',svg('more',14),'data-id="' + id + '"') + '</div></div></article>';
  }

  function emptyLibrary() {
    return '<div class="shelf-empty"><div><p>暂无音乐</p>' +
      control('import','导入本地音乐',svg('import') + '导入本地音乐') + '</div></div>';
  }

  function drawDeck() {
    const content = root().querySelector('.shelf-content');
    if (!albums.length) {
      content.innerHTML = emptyLibrary();
      return;
    }
    content.innerHTML = '<section class="shelf-stage" aria-label="专辑架"><div class="shelf-band"><div class="shelf-books">' + albums.map(bookMarkup).join('') + '</div></div>' +
      '<div class="shelf-timeline" role="slider" tabindex="0" aria-label="浏览专辑" aria-valuemin="1" aria-valuemax="' + albums.length + '"><svg class="shelf-ticks" aria-hidden="true"></svg></div></section>';
    activeBook = Math.max(0, albums.findIndex(a => a.id === selected));
    layout();
  }

  function layout() {
    if (overlay === 'menu') positionMenu();
    const host = root(), content = host?.querySelector('.shelf-content');
    const stage = content?.querySelector('.shelf-stage');
    if (!stage || content.clientWidth < 2 || content.clientHeight < 2) return;
    const w = content.clientWidth, h = content.clientHeight;
    const portrait = host.getBoundingClientRect().width < host.getBoundingClientRect().height * 1.12;
    host.classList.toggle('shelf-portrait',portrait);
    const maxW = w * (portrait ? .635 : .297);
    const rulerH = portrait ? 63 : Math.min(57, Math.max(35, h * .13));
    bookWidth = Math.max(64, Math.floor(Math.min(400, maxW, (h - rulerH - 17) / 1.31)));
    stage.classList.toggle('shelf-compact-book',bookWidth < 175);
    const spineWidth = Math.max(16, Math.round(bookWidth * .127));
    const gap = Math.max(3, Math.round(bookWidth * .016));
    let offset = 0;
    bookOffsets = albums.map(a => {
      const start = offset;
      const factor = collectionSpines[a.id]?.[0] || .127;
      offset += Math.max(16, bookWidth * factor) + gap;
      return start;
    });
    stage.style.setProperty('--book-w',bookWidth + 'px');
    stage.style.setProperty('--book-h',Math.round(bookWidth * 1.306) + 'px');
    stage.style.setProperty('--spine-w',spineWidth + 'px');
    stage.style.setProperty('--book-gap',gap + 'px');
    stage.style.setProperty('--ruler-h',rulerH + 'px');
    stage.style.setProperty('--pad',Math.max(5,Math.round(bookWidth * .048)) + 'px');
    stage.style.setProperty('--title-size',Math.max(11,bookWidth * .071) + 'px');
    stage.style.setProperty('--meta-size',Math.max(8,bookWidth * .0365) + 'px');
    stage.style.setProperty('--action-h',Math.max(20,bookWidth * .115) + 'px');
    stage.style.setProperty('--nudge',(-bookOffsets[activeBook]) + 'px');
    drawRuler();
  }

  function selectIndex(index) {
    index = Math.min(albums.length - 1, Math.max(0, index));
    if (!albums[index] || albums[index].id === selected) return;
    root().querySelectorAll('.shelf-book')[activeBook]?.classList.remove('is-selected');
    activeBook = index;
    selected = albums[index].id;
    root().querySelectorAll('.shelf-book')[index]?.classList.add('is-selected');
    const stage = root().querySelector('.shelf-stage');
    if (!stage) return;
    stage.style.setProperty('--nudge',(-bookOffsets[activeBook]) + 'px');
    drawRuler();
    updateView(false);
  }

  function drawRuler() {
    const line = root().querySelector('.shelf-timeline'), ticks = line?.firstElementChild;
    if (!ticks || !albums.length) return;
    const width = line.clientWidth, height = 38;
    if (!width) return;
    const pos = i => 2 + i * (width - 4) / Math.max(1,albums.length - 1);
    const currentX = pos(activeBook);
    const count = Math.max(2, Math.floor(width / 6.5));
    let marks = '';
    for (let i=0; i<=count; i++) {
      const x = 2 + (width - 4) * i / count;
      const delta = (x - currentX) / 20;
      const weight = Math.exp(-delta * delta / 2);
      const length = (i % 5 ? 2.6 : 4.1) + weight * 8.4;
      marks += '<path d="M' + x.toFixed(1) + ' 19.6v-' + length.toFixed(1) + '" stroke="rgba(235,233,238,' + (.23 + weight * .47).toFixed(2) + ')" stroke-width="' + (i % 5 ? 1.2 : 1.55) + '" stroke-linecap="round"/>';
    }
    const side = Math.max(4,Math.min(width - 4,currentX));
    marks += '<path d="m' + (side-3) + ' 1h6l-3 3.7Z" fill="#bfbcc1"/>';
    let previous, lastX = -60;
    albums.forEach((a,i) => {
      const val = sort === 'title' ? String(a.title || '').slice(0,1).toUpperCase() : String(a.year || '—');
      const x = Math.max(2, Math.min(width - 26, pos(i)));
      if (val !== previous && x > lastX + 39) {
        marks += '<text x="' + x + '" y="33" fill="' + (i === 0 || (i === activeBook) ? '#ccc9cf' : '#66646a') + '" font-size="8" font-weight="600">' + esc(val) + '</text>';
        lastX = x;
      }
      previous = val;
    });
    ticks.setAttribute('viewBox','0 0 ' + width + ' ' + height);
    ticks.innerHTML = marks;
    line.setAttribute('aria-valuenow',String(activeBook+1));
    line.setAttribute('aria-valuetext',albums[activeBook].title);
  }

  function trackRows(tracks) {
    return tracks.map(t => {
      const album = data().albums.find(a => a.id === t.albumId);
      return '<button class="shelf-row" type="button" data-shelf="track" data-id="' + esc(t.id) + '">' + image(t.cover || album?.cover,'shelf-row-art') + '<span><b>' + esc(t.title) + '</b><small>' + esc(t.artist) + '</small></span>' + svg('play',13) + '</button>';
    }).join('');
  }

  function drawList() {
    const content = root().querySelector('.shelf-content'), d = data();
    if(!d.tracks.length) {content.innerHTML=emptyLibrary();return;}
    let html = '';
    if (tab === 'songs') html = trackRows(d.tracks);
    if (tab === 'artists') {
      if (detail) html = listHeader(detail) + trackRows(d.tracks.filter(t => t.artist === detail || d.albums.some(a => a.artist === detail && a.id === t.albumId)));
      else {
        const artists = [...new Set(d.albums.map(a=>a.artist))];
        html = artists.map(name => {
          const group = d.albums.filter(a=>a.artist===name);
          return '<button class="shelf-row shelf-artist" data-shelf="artist" data-id="' + esc(name) + '">' + image(group[0]?.cover,'shelf-row-art') + '<span><b>' + esc(name) + '</b><small>' + group.length + ' 张专辑</small></span>' + svg('forward',15) + '</button>';
        }).join('');
      }
    }
    if (tab === 'lists') {
      if (detail === 'fav') {
        const favs = d.tracks.filter(t=>favoriteIds().includes(t.id));
        html = listHeader('我喜欢的音乐') + (trackRows(favs) || '<p class="shelf-no-results">还没有收藏的歌曲</p>');
      } else {
        html = '<button class="shelf-row" data-shelf="favorites"><i class="shelf-list-symbol">' + svg('heart',21) + '</i><span><b>我喜欢的音乐</b><small>' + favoriteIds().length + ' 首歌曲</small></span>' + svg('forward',15) + '</button>' +
          '<button class="shelf-row" data-shelf="queue"><i class="shelf-list-symbol">' + svg('queue',21) + '</i><span><b>播放队列</b></span>' + svg('forward',15) + '</button>';
      }
    }
    content.innerHTML = '<div class="shelf-list-scroll">' + html + '</div>';
  }
  function listHeader(name) { return '<div class="shelf-list-header">' + control('up','返回',svg('back')) + '<b>' + esc(name) + '</b></div>'; }

  function showOverlay(type, trigger) {
    lastFocus = trigger;
    const el = root().querySelector('.shelf-overlay');
    overlay = type;
    el.hidden = false;
    el.innerHTML = '<button type="button" class="shelf-scrim" data-shelf="close" aria-label="关闭"></button>' +
      (type === 'search'
        ? '<section class="shelf-search-panel" role="dialog" aria-label="搜索音乐"><div class="shelf-search-box">' + svg('search',19) + '<input class="shelf-search-input" aria-label="搜索音乐" placeholder="搜索歌曲、专辑或艺人" type="search" autocomplete="off">' + control('close','取消搜索','取消') + '</div><div class="shelf-search-results"></div></section>'
        : '<section role="dialog" aria-label="音乐库选项" class="shelf-menu">' +
        control('import','导入本地音乐',svg('import') + '导入本地音乐') +
        (data().tracks.some(t=>t.demo) ? control('removeDemos','删除全部示例音乐',svg('remove') + '删除全部示例音乐') : '') +
        control('search','搜索音乐',svg('search') + '搜索音乐') +
        (data().tracks.length ? control('queue','播放队列',svg('queue') + '播放队列') : '') +
        (tab === 'albums' ? '<div class="shelf-menu-line"></div>' + control('reverse','切换排列方向','<i class="shelf-sort-arrow' + (reversed ? ' reversed' : '') + '">' + svg('arrow') + '</i>' + (reversed ? '恢复默认顺序' : '反向排列')) : '') + '</section>');
    if (type === 'search') {
      query = '';
      showSearchResults();
      el.querySelector('input').focus();
    } else {
      positionMenu();
      el.querySelector('.shelf-menu button')?.focus({preventScroll:true});
    }
  }

  function positionMenu() {
    const panel = root().querySelector('.shelf-menu');
    if(!panel || !lastFocus?.isConnected) return;
    const bounds=root().getBoundingClientRect(), trigger=lastFocus.getBoundingClientRect(), gap=6;
    panel.style.maxHeight = Math.max(1,bounds.height-2*gap)+'px';
    const left = Math.max(gap, Math.min(trigger.left-bounds.left,bounds.width-panel.offsetWidth-gap));
    const top = Math.max(gap, Math.min(trigger.bottom-bounds.top+gap,bounds.height-panel.offsetHeight-gap));
    panel.style.left=left+'px';panel.style.right='auto';panel.style.top=top+'px';
  }

  function showSearchResults() {
    const list = root().querySelector('.shelf-search-results');
    if (!list) return;
    const q = query.trim().toLocaleLowerCase(), d = data();
    const results = d.tracks.filter(t => {
      const album = d.albums.find(a=>a.id===t.albumId);
      return !q || [t.title,t.artist,album?.title].some(s=>String(s||'').toLocaleLowerCase().includes(q));
    });
    list.innerHTML = trackRows(results) || '<p class="shelf-no-results">没有找到匹配的音乐</p>';
  }

  function closeOverlay() {
    overlay = '';
    const el = root().querySelector('.shelf-overlay');
    if (el) { el.hidden = true; el.innerHTML = ''; }
    if (lastFocus?.isConnected) lastFocus.focus({preventScroll:true});
    lastFocus = null;
  }

  function navigate(category) {
    tab = category; detail = '';
    if (overlay) closeOverlay();
    updateView(true);
  }

  function onClick(e) {
    const button = e.target.closest('[data-shelf]');
    if (!button || !root().contains(button)) return;
    if (swallowClick && button.closest('.shelf-band')) { e.preventDefault(); return; }
    const action = button.dataset.shelf, id = button.dataset.id, d = data();
    if (action === 'select') selectIndex(albums.findIndex(a=>a.id===id));
    if (action === 'tab') navigate(id);
    if (action === 'home') { selected = d.albums.find(a=>a.id==='shikai')?.id || d.albums[0]?.id; navigate('albums'); }
    if (action === 'songs') navigate('songs');
    const option = sortOptions.find(o=>o.action===action);
    if (option || action==='reverse') {
      if (overlay) closeOverlay();
      sort = option ? option.mode : sort;
      reversed = option ? false : !reversed;
      selected = '';
      d.setAlbumSort(sort,reversed);
      updateView(true);
    }
    if(action==='removeDemos') {closeOverlay();d.removeSamples();}
    if (action === 'menu' || action === 'search') showOverlay(action,button);
    if (action === 'close') closeOverlay();
    if (action === 'import') { closeOverlay(); d.importAudio(); }
    if (action === 'queue') { if (overlay) closeOverlay(); d.showQueue(); }
    if (action === 'album') d.openAlbum(id);
    if (action === 'albumPlay') {
      const a = d.albums.find(a => a.id === id);
      if (a?.tracks?.length) {
        if (a.tracks.includes(d.state.trackId) && typeof d.toggle === 'function') d.toggle();
        else d.play(a.tracks[0]);
      }
    }
    if (action === 'player') d.openPlayer();
    if (action === 'track') { if (overlay) closeOverlay(); d.play(id); d.openPlayer(); }
    if (action === 'artist' || action === 'favorites') { detail=action==='artist'?id:'fav'; updateView(true); }
    if (action === 'up') { detail=''; updateView(true); }
  }

  function back() {
    if (overlay) { closeOverlay(); return true; }
    if (detail) { detail=''; updateView(true); return true; }
    if (tab !== 'albums') { navigate('albums'); return true; }
    return false;
  }

  function rulerAt(el, x) {
    const bounds = el.getBoundingClientRect();
    if (!bounds.width) return;
    selectIndex(Math.round((x-bounds.left) / bounds.width * (albums.length - 1)));
  }
  function onDown(e) {
    const ruler = e.target.closest('.shelf-timeline');
    const band = e.target.closest('.shelf-band');
    if ((!ruler && !band) || !e.isPrimary || e.button !== 0) return;
    gesture = { x:e.clientX, y:e.clientY, index:activeBook, ruler, band, dragging:false, pointerId:e.pointerId };
    if (ruler) {
      ruler.setPointerCapture(e.pointerId);
      rulerAt(ruler,e.clientX);
    }
  }
  function onMove(e) {
    if (!gesture || e.pointerId !== gesture.pointerId) return;
    if (gesture.ruler) { rulerAt(gesture.ruler, e.clientX); return; }
    const dx = e.clientX - gesture.x;
    const dy = e.clientY - gesture.y;
    if (!gesture.dragging) {
      if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 12) { cancelGesture(); return; }
      if (Math.abs(dx) < 10) return;
      gesture.dragging = true;
      gesture.band.setPointerCapture(e.pointerId);
      swallowClick = true;
    }
    const step = Math.max(56,Math.min(100,bookWidth *.34));
    const offset = Math.sign(dx) * Math.floor((Math.abs(dx) + step * .59) / step);
    selectIndex(gesture.index - offset);
  }
  function onUp(e) {
    if (!gesture || e.pointerId!==gesture.pointerId) return;
    if (gesture.dragging) { e.preventDefault(); setTimeout(()=>{swallowClick=false;},80); }
    gesture=null;
  }
  function cancelGesture() { gesture=null; swallowClick=false; }
  function onWheel(e) {
    if (!e.target.closest('.shelf-band')) return;
    const delta = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
    if (Math.abs(delta) < 1) return;
    e.preventDefault();
    if (performance.now() < wheelUntil) return;
    wheelUntil = performance.now() + 200;
    selectIndex(activeBook + Math.sign(delta));
  }
  function onKey(e) {
    if (e.key === 'Escape' && overlay) { closeOverlay(); e.preventDefault(); return; }
    if (tab !== 'albums' || overlay || !e.target.closest('.shelf-stage')) return;
    if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
      e.preventDefault(); selectIndex(activeBook + (e.key === 'ArrowRight' ? 1 : -1));
    }
    if (e.key === 'Home' || e.key === 'End') {
      e.preventDefault(); selectIndex(e.key === 'Home' ? 0 : albums.length-1);
    }
  }

  return {render, refresh, back};
})();
