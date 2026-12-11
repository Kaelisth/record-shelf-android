(() => {
  const path = d => '<path d="' + d + '"/>';
  const solid = d => '<path fill="currentColor" stroke="none" d="' + d + '"/>';
  const symbols = {
    play:solid('M7 4.8a1 1 0 0 1 1.5-.86l12 7.2a1 1 0 0 1 0 1.72l-12 7.2A1 1 0 0 1 7 19.2z'),
    pause:solid('M5 3h5v18H5zM14 3h5v18h-5z'),
    next:solid('M2 5.6q0-1 1-.45l9 5.4V5.6q0-1 1-.45l9.6 5.95q1.25.9 0 1.8L13 18.85q-1 .55-1-.45v-4.95l-9 5.4q-1 .55-1-.45z'),
    prev:solid('M22 5.6q0-1-1-.45l-9 5.4V5.6q0-1-1-.45L1.4 11.1q-1.25.9 0 1.8l9.6 5.95q1 .55 1-.45v-4.95l9 5.4q1 .55 1-.45z'),
    shuffle:path('M3 7h2c5 0 8 10 13 10h3m-3-3 3 3-3 3M3 17h2c2.3 0 4-2.5 5.7-5M14 8.5C15.5 7 17 7 18 7h3m-3-3 3 3-3 3'),
    repeat:path('m16 2.8 3.2 3.3L16 9.4M3.7 11a4.8 4.8 0 0 1 4.8-4.9H19M8 21.2l-3.2-3.3L8 14.6M20.3 13a4.8 4.8 0 0 1-4.8 4.9H5'),
    volume:path('M3 9h4l5-4v14l-5-4H3zM15 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14'),
    mute:path('M3 9h4l5-4v14l-5-4H3zM16 9l5 6m0-6-5 6'),
    heart:solid('M12 21S2 15.5 2 8.6C2 3.2 8.9 1.1 12 6.2 15.1 1.1 22 3.2 22 8.6 22 15.5 12 21 12 21z'),
    star:solid('m12 1.6 3.1 6.55 7.2.96-5.28 5.02 1.35 7.2L12 17.82l-6.37 3.51 1.35-7.2L1.7 9.11l7.2-.96z'),
    more:solid('M4 9.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zm8 0a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zm8 0a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2z'),
    queue:path('M4 6h16M4 11h16M4 16h8m4-1 5 3-5 3z'),
    lyrics:path('M6 4h12a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-5l-4.5 3v-3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3zM8 9v3l2-2m3-1v3l2-2'),
    sliders:path('M3 7h3m5 0h10M3 17h10m5 0h3')+'<circle cx="8.5" cy="7" r="2.5"/><circle cx="15.5" cy="17" r="2.5"/>',
    minus:path('M5 12h14'), plus:path('M5 12h14M12 5v14'),
    chevronDown:path('m5 9 7 7 7-7'), close:path('m6 6 12 12m0-12L6 18'),
    import:path('M12 3v12m-4-4 4 4 4-4M4 16v4h16v-4'),
    disc:'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2"/>',
    check:path('m4 12 5 5L20 6'), info:'<circle cx="12" cy="12" r="9"/>'+path('M12 10v6m0-9v.2'),
    note:path('M10 17V5l10-2v12M10 9l10-2')+'<ellipse cx="7" cy="18" rx="3" ry="2"/><ellipse cx="17" cy="16" rx="3" ry="2"/>',
    list:path('M7 6h14M7 12h14M7 18h14M3 6h.1M3 12h.1M3 18h.1')
  };
  window.playerIcon = (name, size = 20) => '<svg aria-hidden="true" width="'+ Number(size) +'" height="'+ Number(size) +'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">'+(symbols[name] || symbols.note)+'</svg>';
})();
