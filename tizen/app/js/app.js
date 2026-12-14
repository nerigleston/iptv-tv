// Telvo para Samsung Tizen: telas, navegação pelo controle e estado do app.
'use strict';

var root = document.getElementById('root');

var S = {
  playlist: null, xtream: null,
  channels: [], groups: [],
  movies: null, series: null,
  favorites: {}, recents: [],
  loading: null, error: null,
  now: Date.now()
};

function favKey(ch) { return ch.url; }
function isFav(ch) { return !!S.favorites[favKey(ch)]; }
function toggleFav(ch) {
  if (isFav(ch)) delete S.favorites[favKey(ch)]; else S.favorites[favKey(ch)] = 1;
  Store.saveFavorites(Object.keys(S.favorites));
  toast(isFav(ch) ? '★ ' + ch.name + ' nos favoritos' : ch.name + ' saiu dos favoritos');
}

// ---------- Navegação entre telas ----------

var screen = null;
function go(next, args) {
  if (screen && screen.unmount) screen.unmount();
  screen = next;
  root.innerHTML = '';
  root.className = next.name || '';
  next.mount(args || {});
}

document.addEventListener('keydown', function (e) {
  var k = e.keyCode;
  if (k === K.BACK_LG) k = K.BACK;
  else if (k === K.PAGE_UP) k = K.CH_UP;
  else if (k === K.PAGE_DOWN) k = K.CH_DOWN;
  if (k === K.ESC || k === K.BACKSPACE) {
    if (document.activeElement && document.activeElement.tagName === 'INPUT') return;
    k = K.BACK;
  }
  if (screen && screen.key && screen.key(k, e) !== false) e.preventDefault();
});

document.addEventListener('visibilitychange', function () {
  if (document.hidden) Player.suspend(); else Player.restore();
});

setInterval(function () { S.now = Date.now(); if (screen && screen.tick) screen.tick(); }, 15000);

function exitApp() {
  Player.stop();
  if (PLATFORM === 'tizen') { try { return tizen.application.getCurrentApplication().exit(); } catch (e) {} }
  if (PLATFORM === 'webos' && window.webOS && webOS.platformBack) return webOS.platformBack();
  window.close();
}

// ---------- Carregar lista ----------

function groupsOf(channels) {
  var seen = {}, out = [];
  channels.forEach(function (c) { if (!seen[c.group]) { seen[c.group] = 1; out.push(c.group); } });
  return out;
}

function loadPlaylist(p, force) {
  S.playlist = p; S.movies = null; S.series = null; S.error = null;
  S.xtream = Store.xtream(p);
  S.recents = Store.recents(p.id);
  Store.setLastPlaylistId(p.id);
  S.loading = 'Carregando canais…';
  if (screen && screen.refresh) screen.refresh();
  var job = S.xtream
    ? (force ? S.xtream.check() : Promise.resolve()).then(function () { return S.xtream.live(force); })
    : Store.m3u(p, force).then(function (m) {
        var live = m.channels.filter(function (c) { return c.kind === 'live'; });
        var vod = m.channels.filter(function (c) { return c.kind !== 'live'; });
        if (vod.length) {
          S.movies = m3uVod(vod.filter(function (c) { return c.kind === 'movie'; }));
          S.series = m3uVod(vod.filter(function (c) { return c.kind === 'series'; }));
        }
        return live;
      });
  return job.then(function (channels) {
    S.channels = channels;
    S.groups = groupsOf(channels);
    S.loading = null;
    var list = Store.playlists().map(function (o) {
      if (o.id === p.id) { o.channelCount = channels.length; if (force) o.updatedAt = Date.now(); }
      return o;
    });
    Store.savePlaylists(list);
    if (screen && screen.refresh) screen.refresh();
  }).catch(function (e) {
    S.loading = null;
    S.error = 'Não deu para carregar: ' + e.message;
    toast(S.error);
    if (screen && screen.refresh) screen.refresh();
  });
}

// Em listas M3U, filmes e episódios soltos viram um catálogo simples por grupo.
function m3uVod(list) {
  var cats = groupsOf(list).map(function (g) { return { id: g, name: g }; });
  return {
    categories: cats,
    items: list.map(function (c, i) { return { id: 'm' + i, name: c.name, poster: c.logo, categoryId: c.group, url: c.url }; })
  };
}

function hasVod() { return !!S.xtream || !!(S.movies && S.movies.items.length); }

function ensureVod(kind) {
  if (S[kind]) return Promise.resolve(S[kind]);
  if (!S.xtream) return Promise.resolve({ categories: [], items: [] });
  return S.xtream[kind]().then(function (r) { S[kind] = r; return r; });
}

// ---------- Recentes (continuar assistindo) ----------

function saveProgress(item, pos, dur) {
  if (!S.playlist || !item || !dur) return;
  var list = S.recents.filter(function (r) { return r.url !== item.url; });
  if (pos / dur < 0.95 && pos > 30000) {
    list.unshift({ title: item.title, subtitle: item.subtitle || null, url: item.url, poster: item.poster || null, position: pos, duration: dur, updatedAt: Date.now() });
  }
  S.recents = list.slice(0, 30);
  Store.saveRecents(S.playlist.id, S.recents);
}
function progressOf(url) { for (var i = 0; i < S.recents.length; i++) if (S.recents[i].url === url) return S.recents[i]; return null; }

// Abre o player de filmes/séries perguntando se continua de onde parou.
function playVod(queue, index, back) {
  var p = progressOf(queue[index].url);
  if (!p) return go(VodPlayer, { queue: queue, index: index, startMs: 0, back: back });
  Modal.open(queue[index].title, 'Você parou em ' + clock(p.position) + ' de ' + clock(p.duration) + '.', [
    { label: 'Continuar', run: function () { go(VodPlayer, { queue: queue, index: index, startMs: p.position, back: back }); } },
    { label: 'Começar do início', run: function () { go(VodPlayer, { queue: queue, index: index, startMs: 0, back: back }); } }
  ]);
}

// ---------- Janela de opções ----------

var Modal = {
  el: null, idx: 0, actions: [], prev: null,
  open: function (title, text, actions) {
    Modal.close();
    Modal.actions = actions; Modal.idx = 0;
    Modal.el = document.createElement('div');
    Modal.el.className = 'modal';
    document.body.appendChild(Modal.el);
    Modal.prev = screen.key;
    screen.key = Modal.key;
    Modal.title = title; Modal.text = text;
    Modal.draw();
  },
  draw: function () {
    Modal.el.innerHTML = '<div class="box"><h2>' + esc(Modal.title) + '</h2>' + (Modal.text ? '<p>' + esc(Modal.text) + '</p>' : '') +
      '<div class="actions">' + Modal.actions.map(function (a, i) {
        return '<div class="btn' + (i === Modal.idx ? ' focus' : '') + '">' + esc(a.label) + '</div>';
      }).join('') + '</div></div>';
  },
  key: function (k) {
    if (k === K.LEFT || k === K.UP) { Modal.idx = Math.max(0, Modal.idx - 1); Modal.draw(); }
    else if (k === K.RIGHT || k === K.DOWN) { Modal.idx = Math.min(Modal.actions.length - 1, Modal.idx + 1); Modal.draw(); }
    else if (k === K.ENTER) { var a = Modal.actions[Modal.idx]; Modal.close(); a.run(); }
    else if (k === K.BACK) Modal.close();
  },
  close: function () {
    if (!Modal.el) return;
    Modal.el.remove(); Modal.el = null;
    if (screen && Modal.prev) screen.key = Modal.prev;
    Modal.prev = null;
  }
};

// ---------- Início ----------

var RAIL = [
  { icon: 'home', label: 'Início', run: function () {} },
  { icon: 'play', label: 'TV ao vivo', run: function () { go(Live, {}); } },
  { icon: 'heart', label: 'Favoritos', run: function () { go(Live, { group: '★ Favoritos', panel: true }); } },
  { icon: 'gear', label: 'Listas', run: function () { go(Settings, {}); } }
];

function railHtml(active, focusIdx) {
  return '<nav class="rail">' + RAIL.map(function (r, i) {
    return '<div class="rbtn' + (i === active ? ' active' : '') + (i === focusIdx ? ' focus' : '') + '">' + ICON[r.icon] + '</div>';
  }).join('') + '</nav>';
}

function statusHtml() {
  if (S.loading) return '<div class="status"><span class="spin"></span>' + esc(S.loading) + '</div>';
  if (S.error) return '<div class="status err">' + esc(S.error) + '</div>';
  if (S.playlist) return '<div class="status"><span class="dot"></span>' + esc(S.playlist.name) + ' · ' + S.channels.length + ' canais</div>';
  return '';
}

var Home = {
  name: 'home', zone: 'cards', idx: 0,
  cards: function () {
    return [
      { title: 'TV ao vivo', sub: S.channels.length + ' canais', icon: 'play', badge: 'Ao vivo', on: S.channels.length > 0, run: function () { go(Live, {}); } },
      { title: 'Séries', sub: S.series ? S.series.items.length + ' séries' : 'Temporadas e episódios', icon: 'list', badge: 'Séries', on: hasVod(), run: function () { go(Vod, { kind: 'series' }); } },
      { title: 'Filmes', sub: S.movies ? S.movies.items.length + ' filmes' : 'Catálogo completo', icon: 'star', badge: 'Filmes', on: hasVod(), run: function () { go(Vod, { kind: 'movies' }); } }
    ];
  },
  mount: function (a) {
    if (a.zone) { Home.zone = a.zone; Home.idx = a.idx || 0; }
    Home.draw();
  },
  refresh: function () { Home.draw(); },
  tick: function () { Home.draw(); },
  draw: function () {
    var d = new Date(), cards = Home.cards(), z = Home.zone, i = Home.idx;
    if (z === 'recents' && !S.recents.length) { Home.zone = z = 'cards'; Home.idx = i = 0; }
    root.innerHTML = '<div class="glow"></div>' + railHtml(0, z === 'rail' ? i : -1) +
      '<main class="hub">' +
      '<header><img class="brand" src="logo.png" alt="Telvo">' + statusHtml() + '</header>' +
      '<div class="hubmid"><div class="cards">' + cards.map(function (c, n) {
        var f = z === 'cards' && n === i;
        return '<div class="cardwrap"><div class="hcard' + (f ? ' focus' : '') + (c.on ? '' : ' off') + '">' +
          (f ? '<span class="badge">' + c.badge + '</span>' : '') +
          '<div class="hc-body">' + ICON[c.icon] + '<b>' + c.title + '</b><small>' + esc(c.sub) + '</small></div></div><i class="bar' + (f ? ' on' : '') + '"></i></div>';
      }).join('') + '</div>' +
      '<div class="clock"><div class="time">' + pad2(d.getHours()) + ':' + pad2(d.getMinutes()) + '</div><div class="date">' + longDate(d) + '</div></div></div>' +
      (S.recents.length ? '<h3>Continuar assistindo</h3><div class="recents">' + S.recents.slice(0, 10).map(function (r, n) {
        return '<div class="rcard' + (z === 'recents' && n === i ? ' focus' : '') + '"><div class="poster">' + img(r.poster) +
          '<div class="pbar"><i style="width:' + Math.round(100 * r.position / r.duration) + '%"></i></div></div><span>' + esc(r.title) + '</span></div>';
      }).join('') + '</div>' : '') +
      (!S.playlist ? '<p class="hint">Nenhuma lista ainda. Vá em <b>Listas</b> (engrenagem) para adicionar.</p>' : '') +
      '</main>';
  },
  key: function (k) {
    var cards = Home.cards();
    if (Home.zone === 'rail') {
      if (k === K.UP) Home.idx = Math.max(0, Home.idx - 1);
      else if (k === K.DOWN) Home.idx = Math.min(RAIL.length - 1, Home.idx + 1);
      else if (k === K.RIGHT) { Home.zone = 'cards'; Home.idx = 0; }
      else if (k === K.ENTER) { if (Home.idx === 0) { Home.zone = 'cards'; Home.idx = 0; } else if (S.playlist || Home.idx === 3) return RAIL[Home.idx].run(); }
      else if (k === K.BACK) return exitApp();
    } else if (Home.zone === 'cards') {
      if (k === K.LEFT) { if (Home.idx === 0) { Home.zone = 'rail'; Home.idx = 0; } else Home.idx--; }
      else if (k === K.RIGHT) Home.idx = Math.min(cards.length - 1, Home.idx + 1);
      else if (k === K.DOWN && S.recents.length) { Home.zone = 'recents'; Home.idx = 0; }
      else if (k === K.ENTER) { if (cards[Home.idx].on) return cards[Home.idx].run(); }
      else if (k === K.BACK) return exitApp();
    } else {
      if (k === K.LEFT) Home.idx = Math.max(0, Home.idx - 1);
      else if (k === K.RIGHT) Home.idx = Math.min(Math.min(10, S.recents.length) - 1, Home.idx + 1);
      else if (k === K.UP || k === K.BACK) { Home.zone = 'cards'; Home.idx = 0; }
      else if (k === K.ENTER) {
        var r = S.recents[Home.idx];
        return playVod([{ title: r.title, subtitle: r.subtitle, url: r.url, poster: r.poster }], 0, { screen: Home, args: { zone: 'recents', idx: Home.idx } });
      }
    }
    Home.draw();
  }
};

// ---------- TV ao vivo ----------

var FAV_GROUP = '★ Favoritos', ALL_GROUP = 'Todos os canais';

var Live = {
  name: 'live', panel: null, group: ALL_GROUP, current: null, epg: {}, bannerTimer: null,
  mount: function (a) {
    Live.group = a.group || Live.group || ALL_GROUP;
    root.innerHTML = '<div class="buffer"><span class="spin big"></span></div>' +
      '<div class="lpanel"><div class="lgroups"><h4>Grupos</h4><div class="vl" id="gl"></div></div>' +
      '<div class="lchannels"><h4 id="gtitle"></h4><div class="vl" id="cl"></div><p class="tip">OK assiste · → favorita · ← grupos</p></div></div>' +
      '<div class="banner"></div>';
    Player.on('buffering', function (b) { root.classList.toggle('buffering', b); });
    Player.on('error', function () { root.classList.remove('buffering'); toast('Canal fora do ar ou sem sinal'); });
    Player.on('ended', function () {});
    Player.on('started', function () {});
    Live.groupList = new VList(document.getElementById('gl'), {
      items: Live.groupItems(), rowH: 64, active: false,
      render: function (g) { return '<span class="gname">' + esc(g) + '</span>'; },
      onSelect: function (g) { Live.setGroup(g); Live.show('channels'); }
    });
    Live.chList = new VList(document.getElementById('cl'), {
      items: [], rowH: 84,
      render: function (c, i) { return Live.rowHtml(c, i); },
      onSelect: function (c) { Live.play(c); Live.show(null); },
      onMove: function (c) { Live.loadEpg(c, function () { Live.chList.draw(); }); }
    });
    Live.setGroup(Live.group);
    var last = S.playlist && Store.lastChannel(S.playlist.id), ch = null;
    for (var i = 0; last && i < S.channels.length; i++) if (S.channels[i].url === last) { ch = S.channels[i]; break; }
    if (ch && !a.panel) { Live.play(ch); Live.show(null); }
    else { if (ch) Live.play(ch); Live.show('channels'); }
  },
  unmount: function () { Player.stop(); clearTimeout(Live.bannerTimer); },
  groupItems: function () { return [ALL_GROUP, FAV_GROUP].concat(S.groups); },
  channelsOf: function (g) {
    if (g === ALL_GROUP) return S.channels;
    if (g === FAV_GROUP) return S.channels.filter(isFav);
    return S.channels.filter(function (c) { return c.group === g; });
  },
  setGroup: function (g) {
    Live.group = g;
    var list = Live.channelsOf(g), idx = Math.max(0, list.indexOf(Live.current));
    Live.chList.setItems(list, idx);
    var gi = Live.groupItems().indexOf(g);
    Live.groupList.setItems(Live.groupItems(), gi < 0 ? 0 : gi);
    document.getElementById('gtitle').textContent = g + ' · ' + list.length;
  },
  numberOf: function (c) { return S.channels.indexOf(c) + 1; },
  rowHtml: function (c) {
    var now = Live.nowOf(c);
    return '<div class="chlogo">' + (c.logo ? img(c.logo) : '<b>' + Live.numberOf(c) + '</b>') + '</div>' +
      '<div class="chtext"><span class="chname">' + (c === Live.current ? '<i class="live">●</i> ' : '') + esc(c.name) + (isFav(c) ? ' <i class="fav">★</i>' : '') + '</span>' +
      (now ? '<small>' + esc(now.title) + '</small>' : '') + '</div>';
  },
  show: function (panel) {
    Live.panel = panel;
    root.classList.toggle('panel', !!panel);
    Live.groupList.setActive(panel === 'groups');
    Live.chList.setActive(panel === 'channels');
    if (panel) Live.hideBanner();
  },
  play: function (c) {
    Live.current = c;
    Player.play(c.url);
    if (S.playlist) Store.setLastChannel(S.playlist.id, c.url);
    Live.chList.draw();
    Live.loadEpg(c, function () { if (Live.current === c) Live.banner(); });
    Live.banner();
  },
  zap: function (d) {
    var list = Live.channelsOf(Live.group);
    if (!list.length) return;
    var i = list.indexOf(Live.current);
    i = (i + d + list.length) % list.length;
    Live.chList.idx = i;
    Live.play(list[i]);
  },
  loadEpg: function (c, done) {
    if (!S.xtream || !c.streamId) return;
    var e = Live.epg[c.streamId];
    if (e && (e.loading || Date.now() - e.at < 10 * 60000)) return;
    Live.epg[c.streamId] = { loading: true };
    S.xtream.shortEpg(c.streamId).then(function (list) {
      Live.epg[c.streamId] = { at: Date.now(), list: list };
      done();
    }).catch(function () { Live.epg[c.streamId] = { at: Date.now(), list: [] }; });
  },
  nowOf: function (c) {
    var e = c.streamId && Live.epg[c.streamId], t = Date.now();
    if (!e || !e.list) return null;
    for (var i = 0; i < e.list.length; i++) if (t >= e.list[i].start && t < e.list[i].stop) return e.list[i];
    return null;
  },
  nextOf: function (c) {
    var e = c.streamId && Live.epg[c.streamId], t = Date.now();
    if (!e || !e.list) return null;
    for (var i = 0; i < e.list.length; i++) if (e.list[i].start >= t) return e.list[i];
    return null;
  },
  banner: function () {
    var c = Live.current, el = root.querySelector('.banner');
    if (!c || !el || Live.panel) return;
    var now = Live.nowOf(c), next = Live.nextOf(c), t = Date.now();
    el.innerHTML = '<div class="chlogo big">' + (c.logo ? img(c.logo) : '<b>' + Live.numberOf(c) + '</b>') + '</div>' +
      '<div class="btext"><div class="bnum">' + Live.numberOf(c) + ' · ' + esc(c.group) + (isFav(c) ? ' · ★' : '') + '</div>' +
      '<div class="bname">' + esc(c.name) + ' <span class="livetag">AO VIVO</span></div>' +
      (now ? '<div class="bnow">' + hhmm(now.start) + ' – ' + hhmm(now.stop) + '  ' + esc(now.title) + '</div>' +
        '<div class="pbar"><i style="width:' + Math.round(100 * (t - now.start) / (now.stop - now.start)) + '%"></i></div>' : '') +
      (next ? '<div class="bnext">A seguir ' + hhmm(next.start) + '  ' + esc(next.title) + '</div>' : '') + '</div>' +
      '<div class="bclock">' + hhmm(t) + '</div>';
    root.classList.add('showbanner');
    clearTimeout(Live.bannerTimer);
    Live.bannerTimer = setTimeout(Live.hideBanner, 5000);
  },
  hideBanner: function () { root.classList.remove('showbanner'); },
  key: function (k) {
    if (Live.panel === 'channels') {
      if (Live.chList.key(k)) return;
      if (k === K.LEFT) Live.show('groups');
      else if (k === K.RIGHT) { var c = Live.chList.current(); if (c) { toggleFav(c); Live.chList.draw(); } }
      else if (k === K.BACK) { if (Live.current) Live.show(null); else go(Home, {}); }
      return;
    }
    if (Live.panel === 'groups') {
      if (Live.groupList.key(k)) return;
      if (k === K.RIGHT) Live.show('channels');
      else if (k === K.BACK || k === K.LEFT) Live.show('channels');
      return;
    }
    if (k === K.UP || k === K.CH_UP) Live.zap(-1);
    else if (k === K.DOWN || k === K.CH_DOWN) Live.zap(1);
    else if (k === K.LEFT) Live.show('groups');
    else if (k === K.ENTER) Live.show('channels');
    else if (k === K.RIGHT || k === K.INFO) { if (root.classList.contains('showbanner')) Live.hideBanner(); else Live.banner(); }
    else if (k === K.PLAYPAUSE || k === K.PLAY || k === K.PAUSE) Player.togglePause();
    else if (k === K.BACK || k === K.STOP) go(Home, {});
  }
};

// ---------- Filmes e séries ----------

var Vod = {
  name: 'vod', kind: 'movies', zone: 'cats', memo: {},
  mount: function (a) {
    Vod.kind = a.kind || Vod.kind;
    var title = Vod.kind === 'movies' ? 'Filmes' : 'Séries';
    root.innerHTML = '<div class="glow"></div><header class="top"><div class="back">‹ Início</div><h2>' + title + '</h2>' + statusHtml() + '</header>' +
      '<div class="vodwrap"><div class="cats"><div class="vl" id="vc"></div></div><div class="grid" id="vg"><div class="empty"><span class="spin"></span> Carregando catálogo…</div></div></div>';
    ensureVod(Vod.kind).then(function (data) {
      if (screen !== Vod) return;
      Vod.data = data;
      var cats = [{ id: '*', name: 'Todos' }].concat(data.categories.filter(function (c) {
        return data.items.some(function (it) { return it.categoryId === c.id; });
      }));
      var m = Vod.memo[Vod.kind] || {};
      Vod.cats = new VList(document.getElementById('vc'), {
        items: cats, rowH: 60, index: m.cat || 0, active: !m.inGrid,
        render: function (c) { return '<span class="gname">' + esc(c.name) + '</span>'; },
        onMove: function () { Vod.fill(); },
        onSelect: function () { Vod.focusGrid(); }
      });
      Vod.grid = new Grid(document.getElementById('vg'), {
        items: [], cols: 6, cellW: 236, cellH: 400,
        render: function (it) {
          return '<div class="poster">' + img(it.poster) + (it.rating ? '<span class="rate">★ ' + it.rating + '</span>' : '') +
            (progressOf(it.url) ? '<div class="pbar"><i style="width:' + Math.round(100 * progressOf(it.url).position / progressOf(it.url).duration) + '%"></i></div>' : '') +
            '</div><span class="ptitle">' + esc(it.name) + '</span>';
        },
        onSelect: function (it, i) {
          Vod.memo[Vod.kind] = { cat: Vod.cats.idx, inGrid: true, idx: i };
          if (Vod.kind === 'series' && !it.url) return go(SeriesScreen, { item: it });
          var back = { screen: Vod, args: { kind: Vod.kind } };
          playVod([{ title: it.name, url: it.url, poster: it.poster }], 0, back);
        }
      });
      Vod.fill();
      if (m.inGrid) { Vod.grid.idx = Math.min(m.idx || 0, Vod.grid.items.length - 1); Vod.focusGrid(); }
    }).catch(function (e) {
      document.getElementById('vg').innerHTML = '<div class="empty">Não deu para carregar: ' + esc(e.message) + '</div>';
    });
  },
  fill: function () {
    var c = Vod.cats.current();
    Vod.grid.setItems(c.id === '*' ? Vod.data.items : Vod.data.items.filter(function (it) { return it.categoryId === c.id; }));
  },
  focusGrid: function () { if (!Vod.grid.items.length) return; Vod.zone = 'grid'; Vod.cats.setActive(false); Vod.grid.setActive(true); },
  focusCats: function () { Vod.zone = 'cats'; Vod.grid.setActive(false); Vod.cats.setActive(true); },
  key: function (k) {
    if (!Vod.cats) { if (k === K.BACK) go(Home, { zone: 'cards', idx: Vod.kind === 'movies' ? 2 : 1 }); return; }
    if (k === K.BACK) {
      if (Vod.zone === 'grid') return Vod.focusCats();
      Vod.memo[Vod.kind] = null;
      return go(Home, { zone: 'cards', idx: Vod.kind === 'movies' ? 2 : 1 });
    }
    if (Vod.zone === 'cats') {
      if (k === K.RIGHT) return Vod.focusGrid();
      Vod.cats.key(k);
    } else {
      var r = Vod.grid.key(k);
      if (r === false) Vod.focusCats();
    }
  }
};

var SeriesScreen = {
  name: 'series', zone: 'seasons',
  mount: function (a) {
    var it = SeriesScreen.item = a.item;
    root.innerHTML = '<div class="hero">' + img(it.poster, 'heroimg') + '</div><div class="herofade"></div>' +
      '<div class="sdetail"><div class="sposter">' + img(it.poster) + '</div><div class="sinfo"><h1>' + esc(it.name) + '</h1>' +
      '<div class="meta">' + [it.year, it.genre, it.rating ? '★ ' + it.rating : null].filter(Boolean).map(esc).join(' · ') + '</div>' +
      '<p class="plot">' + esc(it.plot || '') + '</p></div></div>' +
      '<div class="seasons" id="ss"><span class="spin"></span></div><div class="episodes vl" id="el"></div>';
    S.xtream.seriesInfo(it.id).then(function (info) {
      if (screen !== SeriesScreen) return;
      SeriesScreen.info = info;
      SeriesScreen.season = a.seasonIdx || 0;
      SeriesScreen.eps = new VList(document.getElementById('el'), {
        items: [], rowH: 90, active: false,
        render: function (e) {
          var p = progressOf(e.url);
          return '<span class="epn">' + e.number + '</span><div class="eptext"><b>' + esc(e.title) + '</b>' +
            '<small>' + esc([e.duration, p ? 'parou em ' + clock(p.position) : null].filter(Boolean).join(' · ')) + '</small></div>';
        },
        onSelect: function (e, i) {
          var list = SeriesScreen.eps.items;
          var queue = list.map(function (x) { return { title: it.name, subtitle: 'T' + x.season + ' E' + x.number + ' · ' + x.title, url: x.url, poster: it.poster }; });
          playVod(queue, i, { screen: SeriesScreen, args: { item: it, seasonIdx: SeriesScreen.season, epIdx: i } });
        }
      });
      SeriesScreen.drawSeasons();
      if (a.epIdx != null) { SeriesScreen.eps.idx = a.epIdx; SeriesScreen.zone = 'eps'; SeriesScreen.eps.setActive(true); SeriesScreen.drawSeasons(); }
    }).catch(function (e) { document.getElementById('ss').textContent = 'Não deu para carregar: ' + e.message; });
  },
  drawSeasons: function () {
    var info = SeriesScreen.info;
    document.getElementById('ss').innerHTML = info.seasons.length ? info.seasons.map(function (s, i) {
      return '<div class="pill' + (i === SeriesScreen.season ? (SeriesScreen.zone === 'seasons' ? ' focus' : ' sel') : '') + '">Temporada ' + s + '</div>';
    }).join('') : 'Sem episódios';
    var s = info.seasons[SeriesScreen.season], eps = info.episodes[s] || [];
    if (SeriesScreen.eps.items !== eps) SeriesScreen.eps.setItems(eps, SeriesScreen.eps.items === eps ? SeriesScreen.eps.idx : 0);
  },
  key: function (k) {
    if (k === K.BACK) return go(Vod, { kind: 'series' });
    if (!SeriesScreen.info) return;
    if (SeriesScreen.zone === 'seasons') {
      var n = SeriesScreen.info.seasons.length;
      if (k === K.LEFT) SeriesScreen.season = Math.max(0, SeriesScreen.season - 1);
      else if (k === K.RIGHT) SeriesScreen.season = Math.min(n - 1, SeriesScreen.season + 1);
      else if ((k === K.DOWN || k === K.ENTER) && SeriesScreen.eps.items.length) { SeriesScreen.zone = 'eps'; SeriesScreen.eps.setActive(true); }
      SeriesScreen.drawSeasons();
    } else {
      if (k === K.UP && SeriesScreen.eps.idx === 0) { SeriesScreen.zone = 'seasons'; SeriesScreen.eps.setActive(false); SeriesScreen.drawSeasons(); return; }
      SeriesScreen.eps.key(k);
    }
  }
};

// ---------- Player de filmes e episódios ----------

var VodPlayer = {
  name: 'vodplayer', timer: null, saveTimer: null, seekTarget: null, seekTimer: null,
  mount: function (a) {
    VodPlayer.a = a;
    root.innerHTML = '<div class="buffer"><span class="spin big"></span></div><div class="vbar"></div>';
    Player.on('buffering', function (b) { root.classList.toggle('buffering', b); });
    Player.on('error', function (e) { root.classList.remove('buffering'); toast('Não foi possível reproduzir'); });
    Player.on('started', function () { VodPlayer.show(); });
    Player.on('ended', function () {
      VodPlayer.save(true);
      if (a.index + 1 < a.queue.length) { a.index++; a.startMs = 0; VodPlayer.start(); }
      else VodPlayer.leave();
    });
    VodPlayer.start();
    VodPlayer.saveTimer = setInterval(function () { VodPlayer.save(false); }, 15000);
    VodPlayer.ui = setInterval(function () { if (root.classList.contains('showbar')) VodPlayer.draw(); }, 1000);
  },
  start: function () {
    var a = VodPlayer.a;
    Player.play(a.queue[a.index].url, { startMs: a.startMs });
    VodPlayer.show();
  },
  unmount: function () {
    clearInterval(VodPlayer.saveTimer); clearInterval(VodPlayer.ui); clearTimeout(VodPlayer.timer);
    Player.stop();
  },
  save: function (finished) {
    var a = VodPlayer.a, it = a.queue[a.index], d = Player.duration();
    saveProgress(it, finished ? d : Player.position(), d);
  },
  leave: function () {
    var b = VodPlayer.a.back;
    go(b ? b.screen : Home, b ? b.args : {});
  },
  draw: function () {
    var a = VodPlayer.a, it = a.queue[a.index], pos = VodPlayer.seekTarget != null ? VodPlayer.seekTarget : Player.position(), dur = Player.duration();
    root.querySelector('.vbar').innerHTML = '<div class="vtitle">' + esc(it.title) + '</div>' + (it.subtitle ? '<div class="vsub">' + esc(it.subtitle) + '</div>' : '') +
      '<div class="vrow"><span class="vstate">' + (Player.isPaused() ? '❚❚' : '▶') + '</span><span>' + clock(pos) + '</span>' +
      '<div class="pbar wide"><i style="width:' + (dur ? Math.min(100, 100 * pos / dur) : 0) + '%"></i></div><span>' + clock(dur) + '</span></div>' +
      '<div class="vtip">OK pausa · ← → volta/avança 10 s' + (a.index + 1 < a.queue.length ? ' · ↓ próximo episódio' : '') + '</div>';
  },
  show: function () {
    root.classList.add('showbar');
    VodPlayer.draw();
    clearTimeout(VodPlayer.timer);
    VodPlayer.timer = setTimeout(function () { if (!Player.isPaused()) root.classList.remove('showbar'); }, 4000);
  },
  seek: function (deltaMs) {
    var base = VodPlayer.seekTarget != null ? VodPlayer.seekTarget : Player.position();
    VodPlayer.seekTarget = Math.max(0, Math.min(Player.duration() - 2000, base + deltaMs));
    VodPlayer.show();
    // Junta vários toques num só pulo, o AVPlay não gosta de seeks seguidos.
    clearTimeout(VodPlayer.seekTimer);
    VodPlayer.seekTimer = setTimeout(function () { Player.seekTo(VodPlayer.seekTarget); VodPlayer.seekTarget = null; }, 700);
  },
  key: function (k) {
    var a = VodPlayer.a;
    if (k === K.BACK || k === K.STOP) { VodPlayer.save(false); return VodPlayer.leave(); }
    if (k === K.ENTER || k === K.PLAYPAUSE || k === K.PLAY || k === K.PAUSE) { Player.togglePause(); return VodPlayer.show(); }
    if (k === K.LEFT) return VodPlayer.seek(-10000);
    if (k === K.RIGHT) return VodPlayer.seek(10000);
    if (k === K.RW) return VodPlayer.seek(-60000);
    if (k === K.FF) return VodPlayer.seek(60000);
    if (k === K.DOWN && a.index + 1 < a.queue.length) { VodPlayer.save(false); a.index++; a.startMs = 0; return VodPlayer.start(); }
    VodPlayer.show();
  }
};

// ---------- Listas (configurações) ----------

var Settings = {
  name: 'settings',
  mount: function () {
    root.innerHTML = '<div class="glow"></div><header class="top"><div class="back">‹ Início</div><h2>Listas</h2>' + statusHtml() + '</header>' +
      '<div class="setwrap"><div class="vl" id="pl"></div><p class="tip">OK abre as opções da lista</p></div>';
    var items = Store.playlists().concat([{ add: true }]);
    Settings.list = new VList(document.getElementById('pl'), {
      items: items, rowH: 100,
      render: function (p) {
        if (p.add) return '<div class="padd">+ Adicionar lista</div>';
        var up = p.updatedAt ? new Date(p.updatedAt) : null;
        return '<div class="ptext"><b>' + (S.playlist && S.playlist.id === p.id ? '<i class="live">●</i> ' : '') + esc(p.name) + '</b>' +
          '<small>' + (Store.xtream(p) ? 'Xtream' : 'M3U') + ' · ' + (p.channelCount || 0) + ' canais' + (up ? ' · atualizada ' + pad2(up.getDate()) + '/' + pad2(up.getMonth() + 1) : '') + '</small></div>';
      },
      onSelect: function (p) {
        if (p.add) return go(AddPlaylist, {});
        Modal.open(p.name, null, [
          { label: 'Usar esta lista', run: function () { loadPlaylist(p, false); go(Home, {}); } },
          { label: 'Atualizar', run: function () { loadPlaylist(p, true); go(Home, {}); } },
          { label: 'Remover', run: function () {
            Store.remove(p);
            if (S.playlist && S.playlist.id === p.id) { S.playlist = null; S.channels = []; S.groups = []; S.recents = []; S.movies = S.series = null; }
            go(Settings, {});
          } }
        ]);
      }
    });
  },
  refresh: function () {},
  key: function (k) {
    if (k === K.BACK || k === K.LEFT) return go(Home, { zone: 'rail', idx: 3 });
    Settings.list.key(k);
  }
};

// Formulário: servidor + usuário + senha (Xtream) ou só a URL da lista M3U.
var AddPlaylist = {
  name: 'add', idx: 0,
  fields: [
    { id: 'name', label: 'Nome', ph: 'Minha lista' },
    { id: 'server', label: 'Servidor Xtream ou URL M3U', ph: 'http://servidor:porta  ou  http://…/lista.m3u' },
    { id: 'user', label: 'Usuário (só Xtream)', ph: '' },
    { id: 'pass', label: 'Senha (só Xtream)', ph: '' }
  ],
  first: false,
  mount: function (a) {
    AddPlaylist.idx = 0;
    AddPlaylist.first = !!a.first;
    root.innerHTML = '<div class="glow"></div><header class="top">' + (AddPlaylist.first ? '<div class="logo">▶</div><h2>Bem-vindo ao Telvo</h2>' : '<div class="back">‹ Listas</div><h2>Adicionar lista</h2>') + '</header>' +
      '<p class="about">O Telvo é um player de IPTV: ele não vem com canais nem conteúdo. Adicione a lista M3U ou a conta Xtream que você recebeu do seu provedor.</p>' +
      '<form class="form" onsubmit="return false">' +
      AddPlaylist.fields.map(function (f) {
        return '<label><span>' + f.label + '</span><input id="f_' + f.id + '" type="text" placeholder="' + esc(f.ph) + '" autocomplete="off"></label>';
      }).join('') + '<div class="btn" id="f_save">Salvar e carregar</div></form>';
    AddPlaylist.draw();
  },
  els: function () { return AddPlaylist.fields.map(function (f) { return document.getElementById('f_' + f.id); }).concat([document.getElementById('f_save')]); },
  draw: function () {
    AddPlaylist.els().forEach(function (el, i) {
      (el.tagName === 'INPUT' ? el.parentNode : el).classList.toggle('focus', i === AddPlaylist.idx);
    });
  },
  save: function () {
    var v = {};
    AddPlaylist.fields.forEach(function (f) { v[f.id] = document.getElementById('f_' + f.id).value.trim(); });
    if (!v.server) return toast('Preencha o servidor ou a URL da lista');
    var url = v.user && v.pass ? xtreamUrl(v.server, v.user, v.pass) : (/^https?:\/\//i.test(v.server) ? v.server : 'http://' + v.server);
    var p = { id: 'p' + Date.now(), name: v.name || (v.user ? 'Xtream ' + v.user : 'Minha lista'), url: url, addedAt: Date.now(), updatedAt: Date.now(), channelCount: 0 };
    Store.savePlaylists(Store.playlists().concat([p]));
    loadPlaylist(p, true);
    go(Home, {});
  },
  key: function (k, e) {
    var els = AddPlaylist.els(), cur = els[AddPlaylist.idx];
    if (document.activeElement === cur && cur.tagName === 'INPUT') {
      // Teclado da TV aberto: Done/Cancel/Enter devolvem o controle para o formulário.
      if (k === K.IME_DONE || k === K.IME_CANCEL || k === K.ENTER || k === K.BACK || k === K.UP || k === K.DOWN) {
        cur.blur();
        if (k === K.UP) AddPlaylist.idx = Math.max(0, AddPlaylist.idx - 1);
        if (k === K.DOWN || k === K.IME_DONE || k === K.ENTER) AddPlaylist.idx = Math.min(els.length - 1, AddPlaylist.idx + 1);
        AddPlaylist.draw();
        return;
      }
      return false;
    }
    if (k === K.UP) AddPlaylist.idx = Math.max(0, AddPlaylist.idx - 1);
    else if (k === K.DOWN) AddPlaylist.idx = Math.min(els.length - 1, AddPlaylist.idx + 1);
    else if (k === K.ENTER) { if (cur.tagName === 'INPUT') cur.focus(); else AddPlaylist.save(); }
    else if (k === K.BACK) return AddPlaylist.first && !Store.playlists().length ? exitApp() : go(Settings, {});
    AddPlaylist.draw();
  }
};

// ---------- Início do app ----------

(function boot() {
  S.favorites = {};
  Store.favorites().forEach(function (u) { S.favorites[u] = 1; });
  var lists = Store.playlists();
  if (!lists.length && window.TELVO_PRESET && TELVO_PRESET.length) {
    lists = TELVO_PRESET.map(function (p, i) {
      return { id: 'preset' + i, name: p.name, url: p.url, addedAt: Date.now(), updatedAt: Date.now(), channelCount: 0 };
    });
    Store.savePlaylists(lists);
  }
  var lastId = Store.lastPlaylistId(), p = null;
  lists.forEach(function (o) { if (o.id === lastId) p = o; });
  p = p || lists[0];
  if (!p) return go(AddPlaylist, { first: true });
  go(Home, {});
  loadPlaylist(p, false);
})();
