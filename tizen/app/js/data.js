// Camada de dados do Telvo para Tizen: listas M3U, API Xtream, cache e preferências.
// Porta de Model.kt, M3u.kt, Xtream.kt e Store.kt do app Android.
'use strict';

var NO_GROUP = 'Sem grupo';

function normalize(text) {
  return String(text || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]/g, '');
}

// ---------- M3U ----------

var ATTR = /([\w-]+)="([^"]*)"/g;
var VOD_EXT = { mp4: 1, mkv: 1, avi: 1, mov: 1, m4v: 1 };
var EPISODE = /\bS\d{1,2}\s?E\d{1,3}\b/i;

function attributes(line) {
  var out = {}, m, last = 0;
  ATTR.lastIndex = 0;
  while ((m = ATTR.exec(line))) { out[m[1].toLowerCase()] = m[2]; last = ATTR.lastIndex; }
  out.__end = last;
  return out;
}

function kindOf(url, name) {
  var path = url.split('?')[0].toLowerCase();
  if (path.indexOf('/series/') >= 0) return 'series';
  if (path.indexOf('/movie/') >= 0) return 'movie';
  var ext = path.lastIndexOf('.') >= 0 ? path.slice(path.lastIndexOf('.') + 1) : '';
  if (VOD_EXT[ext]) return EPISODE.test(name) ? 'series' : 'movie';
  return 'live';
}

function parseM3u(text) {
  var lines = text.split(/\r?\n/), channels = [], epgUrl = null, info = null, extGroup = null;
  for (var i = 0; i < lines.length; i++) {
    var line = lines[i].trim();
    if (!line) continue;
    var up = line.slice(0, 8).toUpperCase();
    if (up.indexOf('#EXTM3U') === 0) {
      var a = attributes(line), u = a['url-tvg'] || a['x-tvg-url'];
      if (u) epgUrl = u.split(',')[0].trim() || null;
    } else if (up.indexOf('#EXTINF') === 0) { info = line; extGroup = null; }
    else if (up === '#EXTGRP:') { extGroup = line.slice(8).trim(); }
    else if (line.charAt(0) === '#') { /* ignora */ }
    else {
      channels.push(toChannel(info, extGroup, line));
      info = null; extGroup = null;
    }
  }
  return { channels: channels, epgUrl: epgUrl };
}

function toChannel(info, extGroup, url) {
  if (!info) return { name: url, url: url, group: extGroup || NO_GROUP, logo: null, kind: 'live' };
  var a = attributes(info), tail = info.slice(a.__end), comma = tail.indexOf(',');
  var name = (comma >= 0 ? tail.slice(comma + 1).trim() : '') || a['tvg-name'] || url;
  return {
    name: name, url: url,
    group: (a['group-title'] && a['group-title'].trim()) || extGroup || NO_GROUP,
    logo: a['tvg-logo'] || null, tvgId: a['tvg-id'] || null, tvgName: a['tvg-name'] || null,
    kind: kindOf(url, name)
  };
}

// ---------- HTTP ----------

function httpText(url, timeoutMs) {
  return new Promise(function (resolve, reject) {
    var xhr = new XMLHttpRequest();
    xhr.open('GET', url, true);
    xhr.timeout = timeoutMs || 60000;
    xhr.onload = function () {
      if (xhr.status >= 200 && xhr.status < 300) resolve(xhr.responseText);
      else reject(new Error('o servidor respondeu HTTP ' + xhr.status));
    };
    xhr.onerror = function () { reject(new Error('sem conexão com o servidor')); };
    xhr.ontimeout = function () { reject(new Error('o servidor demorou demais')); };
    xhr.send();
  });
}

// Servidor IPTV às vezes derruba a conexão sem responder; tenta de novo.
function httpRetry(url, tries) {
  tries = tries || 3;
  return httpText(url).catch(function (e) {
    if (tries <= 1) throw e;
    return new Promise(function (r) { setTimeout(r, 1000); }).then(function () { return httpRetry(url, tries - 1); });
  });
}

function httpJson(url) {
  return httpRetry(url).then(function (t) {
    try { return JSON.parse(t); } catch (e) { throw new Error('resposta inválida do servidor'); }
  });
}

// ---------- Cache (IndexedDB) ----------

var Cache = (function () {
  var dbp = null;
  function db() {
    if (!dbp) dbp = new Promise(function (resolve, reject) {
      var req = indexedDB.open('telvo', 1);
      req.onupgradeneeded = function () { req.result.createObjectStore('kv'); };
      req.onsuccess = function () { resolve(req.result); };
      req.onerror = function () { reject(req.error); };
    });
    return dbp;
  }
  function tx(mode, fn) {
    return db().then(function (d) {
      return new Promise(function (resolve, reject) {
        var t = d.transaction('kv', mode), r = fn(t.objectStore('kv'));
        t.oncomplete = function () { resolve(r && r.result); };
        t.onerror = function () { reject(t.error); };
      });
    });
  }
  return {
    get: function (k) { return tx('readonly', function (s) { return s.get(k); }).catch(function () { return null; }); },
    set: function (k, v) { return tx('readwrite', function (s) { return s.put(v, k); }).catch(function () {}); },
    del: function (k) { return tx('readwrite', function (s) { return s.delete(k); }).catch(function () {}); }
  };
})();

// ---------- Xtream ----------

function xtreamAccount(url) {
  var m = /^(https?:\/\/[^\/?#]+)(\/[^?#]*)?\?(.*)$/i.exec(String(url).trim());
  if (!m) return null;
  var path = m[2] || '';
  if (!/get\.php$|player_api\.php$/.test(path)) return null;
  var q = {};
  m[3].split('&').forEach(function (p) {
    var i = p.indexOf('=');
    if (i > 0) q[decodeURIComponent(p.slice(0, i))] = decodeURIComponent(p.slice(i + 1).replace(/\+/g, ' '));
  });
  if (!q.username || !q.password) return null;
  return { base: m[1], username: q.username, password: q.password, ext: q.output === 'ts' ? 'ts' : 'm3u8' };
}

function xtreamUrl(server, user, pass) {
  var base = server.trim().replace(/\/+$/, '');
  if (!/^https?:\/\//i.test(base)) base = 'http://' + base;
  return base + '/get.php?username=' + encodeURIComponent(user.trim()) + '&password=' + encodeURIComponent(pass.trim()) + '&type=m3u_plus&output=m3u8';
}

function decodeB64(v) {
  if (!v || v.length % 4 !== 0 || !/^[A-Za-z0-9+\/]+={0,2}$/.test(v)) return v || '';
  try { return decodeURIComponent(escape(atob(v))); } catch (e) { return v; }
}

function formatRating(v) {
  var n = parseFloat(v);
  if (!(n > 0)) return null;
  return n % 1 === 0 ? String(n) : n.toFixed(1);
}

var CACHE_MAX_AGE = 12 * 3600 * 1000;

function Xtream(acc, playlistId) {
  var user = encodeURIComponent(acc.username), pass = encodeURIComponent(acc.password);
  var api = acc.base + '/player_api.php?username=' + user + '&password=' + pass;
  var self = this;

  this.check = function () {
    return httpJson(api).then(function (j) {
      var info = j && j.user_info;
      if (!info) throw new Error('o servidor não respondeu como Xtream');
      if (+info.auth !== 1) throw new Error('usuário ou senha recusados');
      if (info.status && info.status !== 'Active') throw new Error('conta ' + info.status);
      return info;
    });
  };

  // Respostas grandes ficam no IndexedDB por 12 h.
  function cached(action, force) {
    var key = playlistId + ':' + action;
    return Cache.get(key).then(function (c) {
      if (!force && c && Date.now() - c.at < CACHE_MAX_AGE) return c.data;
      return httpJson(api + '&action=' + action).then(function (data) {
        if (!Array.isArray(data)) data = [];
        Cache.set(key, { at: Date.now(), data: data });
        return data;
      }).catch(function (e) { if (c) return c.data; throw e; });
    });
  }

  function categories(action, force) {
    return cached(action, force).then(function (arr) {
      return arr.filter(function (o) { return o && o.category_id != null; })
        .map(function (o) { return { id: String(o.category_id), name: String(o.category_name || '').trim() }; });
    });
  }

  this.live = function (force) {
    return Promise.all([categories('get_live_categories', force), cached('get_live_streams', force)]).then(function (r) {
      var names = {};
      r[0].forEach(function (c) { names[c.id] = c.name; });
      var order = {};
      r[0].forEach(function (c, i) { order[c.name] = i; });
      return r[1].filter(function (o) { return o && o.stream_id != null; }).map(function (o) {
        return {
          name: String(o.name || '').trim(),
          url: acc.base + '/live/' + user + '/' + pass + '/' + o.stream_id + '.' + acc.ext,
          group: names[o.category_id] || NO_GROUP,
          logo: o.stream_icon || null, tvgId: o.epg_channel_id || null, streamId: String(o.stream_id), kind: 'live'
        };
      });
    });
  };

  this.movies = function (force) {
    return Promise.all([categories('get_vod_categories', force), cached('get_vod_streams', force)]).then(function (r) {
      return {
        categories: r[0],
        items: r[1].filter(function (o) { return o && o.stream_id != null; }).map(function (o) {
          return {
            id: String(o.stream_id), name: String(o.name || '').trim(), poster: o.stream_icon || null,
            categoryId: String(o.category_id || ''), rating: formatRating(o.rating),
            url: acc.base + '/movie/' + user + '/' + pass + '/' + o.stream_id + '.' + (o.container_extension || 'mp4')
          };
        })
      };
    });
  };

  this.series = function (force) {
    return Promise.all([categories('get_series_categories', force), cached('get_series', force)]).then(function (r) {
      return {
        categories: r[0],
        items: r[1].filter(function (o) { return o && o.series_id != null; }).map(function (o) {
          return {
            id: String(o.series_id), name: String(o.name || '').trim(), poster: o.cover || null,
            categoryId: String(o.category_id || ''), rating: formatRating(o.rating),
            year: o.releaseDate ? String(o.releaseDate).slice(0, 4) : null, plot: o.plot || null, genre: o.genre || null
          };
        })
      };
    });
  };

  this.seriesInfo = function (id) {
    return httpJson(api + '&action=get_series_info&series_id=' + id).then(function (root) {
      var bySeason = {};
      function add(arr) {
        (arr || []).forEach(function (e, i) {
          if (!e || !e.id) return;
          var s = parseInt(e.season, 10) || 0, info = e.info || {};
          (bySeason[s] = bySeason[s] || []).push({
            id: String(e.id), season: s, number: parseInt(e.episode_num, 10) || (i + 1),
            title: e.title || ('Episódio ' + (i + 1)),
            url: acc.base + '/series/' + user + '/' + pass + '/' + e.id + '.' + (e.container_extension || 'mp4'),
            plot: info.plot || null, duration: info.duration || null
          });
        });
      }
      var eps = root && root.episodes;
      if (Array.isArray(eps)) eps.forEach(add);
      else if (eps && typeof eps === 'object') Object.keys(eps).forEach(function (k) { add(eps[k]); });
      var seasons = Object.keys(bySeason).map(Number).sort(function (a, b) { return a - b; });
      seasons.forEach(function (s) { bySeason[s].sort(function (a, b) { return a.number - b.number; }); });
      return { seasons: seasons, episodes: bySeason, info: (root && root.info) || {} };
    });
  };

  this.shortEpg = function (streamId) {
    return httpRetry(api + '&action=get_short_epg&stream_id=' + streamId + '&limit=10', 2).then(function (t) {
      var root;
      try { root = JSON.parse(t.trim()); } catch (e) { return []; }
      if (typeof root === 'string') { try { root = JSON.parse(decodeB64(root)); } catch (e) { return []; } }
      return ((root && root.epg_listings) || []).map(function (l) {
        var start = parseInt(l.start_timestamp, 10), stop = parseInt(l.stop_timestamp, 10);
        if (!start || !stop) return null;
        return { start: start * 1000, stop: stop * 1000, title: decodeB64(l.title) || 'Sem título', description: decodeB64(l.description) || null };
      }).filter(Boolean).sort(function (a, b) { return a.start - b.start; });
    });
  };

  this.clearCache = function () {
    ['get_live_categories', 'get_live_streams', 'get_vod_categories', 'get_vod_streams', 'get_series_categories', 'get_series']
      .forEach(function (a) { Cache.del(playlistId + ':' + a); });
  };
}

// ---------- Preferências (localStorage) ----------

var Prefs = {
  get: function (k, def) {
    try { var v = localStorage.getItem('telvo.' + k); return v == null ? def : JSON.parse(v); } catch (e) { return def; }
  },
  set: function (k, v) { try { localStorage.setItem('telvo.' + k, JSON.stringify(v)); } catch (e) {} },
  del: function (k) { try { localStorage.removeItem('telvo.' + k); } catch (e) {} }
};

var Store = {
  playlists: function () { return Prefs.get('playlists', []); },
  savePlaylists: function (l) { Prefs.set('playlists', l); },
  favorites: function () { return Prefs.get('favorites', []); },
  saveFavorites: function (l) { Prefs.set('favorites', l); },
  lastPlaylistId: function () { return Prefs.get('last_playlist', null); },
  setLastPlaylistId: function (id) { Prefs.set('last_playlist', id); },
  lastChannel: function (pid) { return Prefs.get('last_channel_' + pid, null); },
  setLastChannel: function (pid, url) { Prefs.set('last_channel_' + pid, url); },
  recents: function (pid) { return Prefs.get('recent_' + pid, []); },
  saveRecents: function (pid, l) { Prefs.set('recent_' + pid, l); },

  xtream: function (p) { var a = xtreamAccount(p.url); return a ? new Xtream(a, p.id) : null; },

  // Lista M3U comum: baixa e guarda o texto no IndexedDB.
  m3u: function (p, force) {
    var key = p.id + ':m3u';
    return Cache.get(key).then(function (c) {
      if (!force && c) return parseM3u(c);
      return httpRetry(p.url).then(function (text) {
        var parsed = parseM3u(text);
        if (!parsed.channels.length) throw new Error('a lista não tem nenhum canal');
        Cache.set(key, text);
        return parsed;
      });
    });
  },

  remove: function (p) {
    var x = Store.xtream(p);
    if (x) x.clearCache();
    Cache.del(p.id + ':m3u');
    ['last_channel_', 'recent_'].forEach(function (k) { Prefs.del(k + p.id); });
    Store.savePlaylists(Store.playlists().filter(function (o) { return o.id !== p.id; }));
  }
};
