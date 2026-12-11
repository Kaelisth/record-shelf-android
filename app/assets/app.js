(() => {
  'use strict';
  const el = id => document.getElementById(id);
  const host = window.AndroidHost;
  const media = host ? null : new Audio();
  const icon = window.playerIcon;
  const escape = value => String(value == null ? '' : value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const time = value => { const v = Math.max(0,Math.floor(Number(value)||0)); return Math.floor(v/60)+':'+String(v%60).padStart(2,'0'); };
  const clamp = (v,a,b) => Math.max(a, Math.min(b,Number(v)||0));
  const read = (raw, defaultValue) => { try { return JSON.parse(raw) || defaultValue; } catch(_) { return defaultValue; } };
  let savedState = '';
  try { savedState = host?.clientState?.() || localStorage.getItem('record-shelf.v1'); } catch(_) {}
  const pref = read(savedState, {});
  const sortModes = ['title','frequent','recent'];
  let initialSort = pref.albumSort;
  if (host?.albumSort) initialSort = host.albumSort();
  const state = {
    trackId:pref.trackId || 'demo-moon', position:Number(pref.position)||0, duration:0,
    playing:false, volume:clamp(pref.volume == null ? .78 : pref.volume,0,1),
    repeat:clamp(pref.repeat,0,2), shuffle:!!pref.shuffle,
    favorites:Array.isArray(pref.favorites)?pref.favorites:[],
    albumSort:sortModes.includes(initialSort) ? initialSort : 'title',
    albumSortReversed:!!pref.albumSortReversed,
    samplesRemoved:!!pref.samplesRemoved

  };
  const App = window.App = {state,albums:[],tracks:[],icon,escape,time};
  const track = () => App.tracks.find(t => t.id === state.trackId);
  const save = () => {
    const serialized=JSON.stringify(state);
    try {localStorage.setItem('record-shelf.v1',serialized);} catch(_) {}
    if(host?.saveClientState) host.saveClientState(serialized);
  };
  const nativeStatus = () => host ? read(host.status(),{}) : {};
  let messageTimeout, playerVisible=false, sheetKind='', miniKey='', mediaId='', refreshTimer=0;
  let albumOnSheet='', previousFocus=null, scrubActive=false, removalPending=false;
  let browserCounted=false;
  let browserPlays={};
  if(!host) {
    try {browserPlays=read(localStorage.getItem('record-shelf.play-counts'),{});} catch(_) {}
  }
  const fallbackCover = 'art/record.png';
  function loadLibrary() {
    const extra = host ? read(host.library(),{}) : {};
    const complete = extra.complete === true || typeof extra.samplesRemoved === 'boolean';
    if (complete) state.samplesRemoved = !!extra.samplesRemoved;
    const useBundled = !complete && !state.samplesRemoved;
    const catalogAlbums = useBundled ? collection.albums : [];
    const catalogTracks = useBundled ? collection.tracks : [];
    const overrides = extra.lyricsOverrides || {};
    App.tracks = [...catalogTracks,...(extra.tracks || [])].map(t => ({
      ...t, cover:t.cover || fallbackCover, lyrics:overrides[t.id] || t.lyrics || [],
      playCount:host ? Number(t.playCount)||0 : Number(browserPlays[t.id])||0
    }));
    const byId = new Map(App.tracks.map(t=>[t.id,t]));
    const inputAlbums = [...catalogAlbums,...(extra.albums || [])];
    App.albums = inputAlbums.map((a,index) => ({
      ...a, cover:a.cover || fallbackCover,
      addedAt:Number(a.addedAt) || (index < catalogAlbums.length ? catalogAlbums.length-index : 0),
      playCount:host ? Number(a.playCount)||0 : (a.tracks || []).reduce((sum,id)=>sum+(byId.get(id)?.playCount||0),0)
    }));
    state.favorites = state.favorites.filter(id=>byId.has(id));
  }
  function selectAvailable(restore) {
    const existing = nativeStatus();
    if(existing.trackId && App.tracks.some(t=>t.id===existing.trackId)) {
      state.trackId = mediaId = existing.trackId;
      state.position = +existing.position||0; state.duration = +existing.duration||0;
      state.playing = !!existing.playing;
      if(typeof existing.volume==='number') state.volume = clamp(existing.volume,0,1);
      return;
    }
    const t = track() || App.tracks[0];
    if(t) {
      load(t,restore && t.id === state.trackId ? state.position : 0,false);
      return;
    }
    mediaId = ''; miniKey = ''; state.trackId = '';
    state.position = 0; state.duration = 0; state.playing = false;
    if(media && media.getAttribute('src')) {media.pause();media.removeAttribute('src');media.load();}
    save();
  }
  function setAlbumSort(mode,reversed) {
    if(!sortModes.includes(mode)) return;
    state.albumSort = mode; state.albumSortReversed = !!reversed;
    if(host?.setAlbumSort) host.setAlbumSort(mode);
    save();
  }
  function removeSamples() {
    if(removalPending || !App.tracks.some(t=>t.demo)) return;
    removalPending = true;
    if(host?.removeSamples) {
      try {host.removeSamples();} catch(_) {removalPending=false;notify('未能删除示例音乐');}
      return;
    }
    state.samplesRemoved = true;
    save();
    libraryChanged();
  }
  function playCountsChanged() {
    loadLibrary();
    Shelf.refresh();
  }
  function syncQueue() { if (host && host.updateQueue) host.updateQueue(JSON.stringify(App.tracks.map(t=>({id:t.id,title:t.title,artist:t.artist,uri:t.uri,cover:t.cover,demo:!!t.demo,demoTitle:t.demoTitle,duration:t.duration}))), String(state.repeat), state.shuffle); }
  function notify(message) {
    el('message').textContent=message; el('message').hidden=false;
    clearTimeout(messageTimeout); messageTimeout=setTimeout(()=>el('message').hidden=true,2700);
  }
  function mini() {
    const t=track();
    document.body.classList.toggle('library-empty',!t);
    el('mini').hidden = !t || playerVisible;
    if (!t) {miniKey='';el('mini').textContent='';return;}
    const fav=state.favorites.includes(t.id);
    const key=[t.id,t.title,t.cover,state.playing,state.shuffle,state.repeat,fav,state.volume===0].join('|');
    if(key !== miniKey) {
      miniKey=key;
      const btn=(cls,act,label,sym,size=18)=>'<button type="button" class="'+cls+'" data-act="'+act+'" aria-label="'+label+'">'+icon(sym,size)+'</button>';
      el('mini').innerHTML=
        '<button class="m-group m-info" data-act="expand" aria-label="展开正在播放"><img class="m-thumb" alt="" src="'+escape(t.cover)+'"><span class="m-meta"><strong>'+escape(t.title)+'</strong><small>'+escape(t.artist)+'</small></span><span class="m-heart '+(fav?'on':'')+'">'+icon('heart',13)+'</span></button>'+
        '<label class="m-group m-range"><output class="m-pos"></output><output class="m-end"></output><input type="range" min="0" max="1000" step="1" aria-label="播放进度"></label>'+
        btn('m-group m-single m-shuffle'+(state.shuffle?' active':''),'shuffle','随机播放','shuffle',16)+
        '<div class="m-group m-controls">'+btn('m-prev','prev','上一首','prev',16)+btn('m-play','toggle',state.playing?'暂停':'播放',state.playing?'pause':'play',17)+btn('m-next','next','下一首','next',16)+'</div>'+
        btn('m-group m-single m-repeat'+(state.repeat?' active':''),'repeat','循环方式','repeat',17)+
        btn('m-group m-single m-vol','volume','音量',state.volume?'volume':'mute',17)+
        btn('m-group m-single','queue','播放队列','queue',18)+
        '<span class="m-phone-seek"><i></i></span>';
      if(state.repeat===2) el('mini').querySelector('.m-repeat').setAttribute('aria-label','单曲循环');
    }
    miniTime();
  }
  function miniTime() {
    const miniEl=el('mini'), ratio=clamp(state.position/(state.duration || 1),0,1);
    const range=miniEl.querySelector('.m-range');
    if(!range) return;
    if(!scrubActive) {
      range.querySelector('input').value=ratio*1000;
      range.style.setProperty('--progress',ratio*100+'%');
      range.querySelector('.m-pos').textContent=time(state.position);
    }
    range.querySelector('.m-end').textContent=time(state.duration);
    miniEl.querySelector('.m-phone-seek i').style.width=ratio*100+'%';
  }
  function redraw() {
    mini();
    if (playerVisible) NowPlaying.render(); else Shelf.refresh();
  }
  function closeSheet() {
    if(el('sheet').hidden) return false;
    el('sheet').hidden=true; sheetKind='';
    if(previousFocus && previousFocus.isConnected) previousFocus.focus({preventScroll:true});
    previousFocus=null;
    return true;
  }
  function openSheet(kind,title,content) {
    if (el('sheet').hidden) previousFocus=document.activeElement;
    sheetKind=kind; el('sheet-title').textContent=title; el('sheet-content').innerHTML=content;
    el('sheet').hidden=false;
    el('sheet').querySelector('.sheet-close').focus({preventScroll:true});
  }
  const action=(act,text,sym)=>'<button type="button" class="action-row" data-act="'+act+'">'+icon(sym,19)+'<span>'+escape(text)+'</span></button>';
  function trackRow(t) {
    if(!t) return '';
    const current=t.id===state.trackId;
    return '<button class="sheet-row '+(current?'current':'')+'" data-track="'+escape(t.id)+'"><img alt="" src="'+escape(t.cover)+'"><span><strong>'+escape(t.title)+'</strong><small>'+escape(t.artist)+(t.demo?' · 界面试听':'')+'</small></span>'+icon(current && state.playing?'pause':'play',15)+'</button>';
  }
  function openAlbum(id) {
    const a=App.albums.find(a=>a.id===id); if(!a) return;
    albumOnSheet=a.id;
    openSheet('album',a.title,'<p class="sheet-note">'+escape(a.artist)+(a.year?' · '+escape(a.year):'')+'</p>'+a.tracks.map(id=>trackRow(App.tracks.find(t=>t.id===id))).join(''));
  }
  function showQueue() {
    openSheet('queue','播放队列',App.tracks.map(trackRow).join('') || '<p class="sheet-note">队列为空</p>');
    el('sheet-content').querySelector('.current')?.scrollIntoView({block:'nearest'});
  }
  function trackMenu() {
    const t=track(); if(!t) return;
    openSheet('track',t.title,action('album','查看专辑','disc')+action('favorite',state.favorites.includes(t.id)?'取消收藏':'收藏歌曲','star')+action('lrc','导入 LRC 歌词','lyrics')+action('import','导入本地音乐','import')+(t.demo?'<p class="sheet-note">正在试听原创器乐《'+escape(t.demoTitle)+'》。此处的曲名、艺人和封面沿用参考图。</p>':''));
  }
  function openPlayer() {
    if(!track()) return;
    closeSheet(); playerVisible=true; el('library').hidden=true; el('mini').hidden=true; el('player').hidden=false; NowPlaying.render();
  }
  function closePlayer() {
    closeSheet(); playerVisible=false; el('player').hidden=true; el('library').hidden=false; el('mini').hidden=false; Shelf.refresh(); mini();
  }
  function load(t,position,shouldPlay) {
    state.trackId=t.id; state.position=Math.max(0,position||0); state.duration=Number(t.duration)||0; state.playing=!!shouldPlay;
    mediaId=t.id; browserCounted=false;
    if(host) host.playTrack(JSON.stringify(t), state.position, !!shouldPlay);
    else {
      media.src=t.uri.replace('asset:///','');
      media.volume=state.volume;
      media.addEventListener('loadedmetadata',function setPos(){ if(position) media.currentTime=Math.min(position,media.duration || position); },{once:true});
      if(shouldPlay) media.play().catch(()=>{state.playing=false;redraw();});
    }
    save();
  }
  function play(id) {
    const t=App.tracks.find(t=>t.id===id);
    if(!t) return;
    if(t.id===mediaId && t.id===state.trackId) {
      if(!state.playing) setPlaying(true);
    } else load(t,0,true);
    redraw();
  }
  function setPlaying(b) {
    if(!track()) return;
    if(!mediaId) {load(track(),state.position,b);redraw();return;}
    if (b && state.duration>0 && state.position>=state.duration-.15) seek(0);
    state.playing=b;
    if(host) host.setPlaying(b);
    else if(b) media.play().catch(()=>{state.playing=false;redraw();}); else media.pause();
    redraw();save();
  }
  function seek(pos) {
    let value=Math.max(0,Number(pos)||0);
    if(state.duration>0) value=Math.min(value,state.duration);
    state.position=value;
    if(host) host.seek(value); else if(media.readyState) media.currentTime=value;
    miniTime(); if(playerVisible) NowPlaying.tick();save();
  }
  function setVolume(v) {
    state.volume=clamp(v,0,1);
    if(host) host.setVolume(state.volume); else media.volume=state.volume;
    mini(); save();
  }
  function shift(step,ended=false) {
    const tr=App.tracks; if(!tr.length) return;
    const index=tr.findIndex(t=>t.id===state.trackId);
    if(ended && state.repeat===2) { load(track(),0,true);redraw();return; }
    if(ended && !state.repeat && !state.shuffle && index===tr.length-1) {state.playing=false;redraw();save();return;}
    const n=state.shuffle && tr.length>1 ? (index+1+Math.floor(Math.random()*(tr.length-1)))%tr.length : (index+step+tr.length)%tr.length;
    load(tr[n],0,true);redraw();
  }
  function toggleFavorite() {
    if(!track()) return;
    state.favorites=state.favorites.includes(state.trackId)?state.favorites.filter(id=>id!==state.trackId):[...state.favorites,state.trackId];
    save();redraw();
  }
  function cycleRepeat() {state.repeat=(state.repeat+1)%3;syncQueue();redraw();save();notify(['按顺序播放','列表循环','单曲循环'][state.repeat]);}
  function toggleShuffle() {state.shuffle=!state.shuffle;syncQueue();redraw();save();notify(state.shuffle?'随机播放':'顺序播放');}
  function importAudio() {closeSheet(); if(host) host.pickAudio();else notify('在安卓应用中选择本地音乐');}
  function importLyrics() {if(!track()) return;closeSheet(); if(host) host.pickLyrics(state.trackId);else notify('在安卓应用中选择 LRC 歌词');}
  function libraryChanged() {
    loadLibrary();syncQueue();
    if(!track() || mediaId!==state.trackId) selectAvailable(false);
    if(!track() && playerVisible) closePlayer();
    Shelf.render();redraw();
    if(sheetKind==='queue') showQueue();
    if(sheetKind==='album') {
      if(App.albums.some(a=>a.id===albumOnSheet)) openAlbum(albumOnSheet); else closeSheet();
    }
    if(sheetKind==='track') {if(track()) trackMenu();else closeSheet();}
    save();
    if(removalPending) {
      removalPending = false;
      if(!host) notify(App.tracks.some(t=>t.demo) ? '未能删除示例音乐' : '已删除全部示例音乐');
    }
  }
  function nativeTrack(id) {
    if(!id || !App.tracks.some(t=>t.id===id)) return;
    const s=nativeStatus();mediaId=id;state.trackId=id;state.playing=!!s.playing;state.position=+s.position||0;state.duration=+s.duration||0;
    redraw();save();
    if(sheetKind==='queue') showQueue();
  }
  function tick() {
    const s=host?nativeStatus():{playing:!media.paused,position:media.currentTime,duration:media.duration,volume:media.volume};
    if(s.trackId && s.trackId!==state.trackId && App.tracks.some(t=>t.id===s.trackId)){nativeTrack(s.trackId);return;}
    if(!track() || (host && s.trackId!==state.trackId) || s.loading) return;
    if(host && !s.trackId) return;
    let changed=state.playing!==!!s.playing;
    state.playing=!!s.playing;state.position=Number(s.position)||0;state.duration=Number(s.duration)||track()?.duration||0;
    if(typeof s.volume==='number') state.volume=clamp(s.volume,0,1);
    if(changed) redraw();else {miniTime();if(playerVisible) NowPlaying.tick();}
    if(state.playing && ++refreshTimer%12===0) save();
  }
  function back() {
    if(closeSheet()) return true;
    if(playerVisible && NowPlaying.back && NowPlaying.back()) return true;
    if(playerVisible) {closePlayer();return true;}
    return !!(Shelf.back && Shelf.back());
  }
  const toggle=()=>setPlaying(!state.playing);
  Object.assign(App,{track,openAlbum,openPlayer,closePlayer,play,toggle,prev:()=>shift(-1),next:()=>shift(1),seek,setVolume,cycleRepeat,toggleShuffle,toggleFavorite,showQueue,trackMenu,importAudio,importLyrics,libraryChanged,nativeTrack,removeSamples,playCountsChanged,setAlbumSort,
    lyricsChanged:()=>{loadLibrary();redraw();notify('歌词已更新');}, ended:()=>shift(1,true), externalAction:a=>{if(a==='next')shift(1);else if(a==='prev')shift(-1);else if(a==='play')setPlaying(true);else if(a==='pause')setPlaying(false);},mediaError:()=>{state.playing=false;redraw();notify('无法播放此音频，可以重新导入本地文件');},back,notify});
  function act(name) {
    switch(name) {
      case 'expand':openPlayer();break;case 'prev':shift(-1);break;case 'next':shift(1);break;case 'toggle':toggle();break;case 'repeat':cycleRepeat();break;case 'shuffle':toggleShuffle();break;case 'queue':showQueue();break;
      case 'volume':openSheet('volume','音量','<label class="sheet-volume">'+icon('volume',19)+'<input type="range" min="0" max="100" value="'+Math.round(state.volume*100)+'" aria-label="音量"></label>');break;
      case 'import':importAudio();break;case 'lrc':importLyrics();break;case 'favorite':toggleFavorite();closeSheet();break;case 'album':openAlbum(track().albumId);break;
    }
  }
  el('mini').addEventListener('click',e=>{const b=e.target.closest('[data-act]');if(b)act(b.dataset.act);});
  el('mini').addEventListener('input',e=>{
    if(!e.target.matches('input')) return;
    scrubActive=true;
    const range=e.target.closest('.m-range'),ratio=e.target.value/1000;
    range.style.setProperty('--progress',ratio*100+'%');range.querySelector('.m-pos').textContent=time(ratio*state.duration);
  });
  el('mini').addEventListener('change',e=>{if(e.target.matches('input')) {scrubActive=false;seek(e.target.value*state.duration/1000);}});
  el('mini').addEventListener('pointercancel',()=>{scrubActive=false;});
  el('sheet').querySelector('.sheet-close').innerHTML=icon('close',18);
  el('sheet').addEventListener('click',e=>{
    if(e.target.closest('.shade,.sheet-close')) {closeSheet();return;}
    const t=e.target.closest('[data-track]');
    if(t) {play(t.dataset.track);closeSheet();return;}
    const a=e.target.closest('[data-act]');if(a) act(a.dataset.act);
  });
  el('sheet').addEventListener('input',e=>{if(e.target.matches('.sheet-volume input')) setVolume(e.target.value/100);});
  document.addEventListener('keydown',e=>{if(e.key==='Escape')back();});
  document.addEventListener('visibilitychange',()=>{if(document.hidden) save();else tick();});
  loadLibrary();
  if(host) {
    const initial = nativeStatus();
    if(!initial.trackId) host.setVolume(state.volume);
  }
  selectAvailable(true);
  syncQueue();
  if(media) {
    media.volume=state.volume;
    media.addEventListener('ended',()=>{browserCounted=false;App.ended();});
    media.addEventListener('error',()=>{if(mediaId)App.mediaError();});
    media.addEventListener('playing',()=>{
      if(browserCounted || !track()) return;
      browserCounted = true;
      browserPlays[mediaId] = (Number(browserPlays[mediaId])||0)+1;
      try {localStorage.setItem('record-shelf.play-counts',JSON.stringify(browserPlays));} catch(_) {}
      playCountsChanged();
    });
  }
  Shelf.render();mini();if(host?.uiReady)host.uiReady();setInterval(tick,280);
})();
