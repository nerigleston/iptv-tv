// Peças de interface: teclas do controle, ícones, listas e grades virtuais.
'use strict';

var K = {
  LEFT: 37, UP: 38, RIGHT: 39, DOWN: 40, ENTER: 13, BACK: 10009, ESC: 27, BACKSPACE: 8,
  PLAYPAUSE: 10252, PLAY: 415, PAUSE: 19, STOP: 413, FF: 417, RW: 412,
  CH_UP: 427, CH_DOWN: 428, INFO: 457, RED: 403, GREEN: 404, YELLOW: 405, BLUE: 406,
  IME_DONE: 65376, IME_CANCEL: 65385, BACK_LG: 461, PAGE_UP: 33, PAGE_DOWN: 34
};

// Mesmo código roda na Samsung (Tizen), na LG (webOS) e no navegador.
var PLATFORM = window.tizen ? 'tizen' : (/web0s|webos/i.test(navigator.userAgent) || window.PalmSystem ? 'webos' : 'browser');

(function registerKeys() {
  if (PLATFORM !== 'tizen') return;
  try {
    ['MediaPlayPause', 'MediaPlay', 'MediaPause', 'MediaStop', 'MediaFastForward', 'MediaRewind',
      'ChannelUp', 'ChannelDown', 'Info', 'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue']
      .forEach(function (k) { try { tizen.tvinputdevice.registerKey(k); } catch (e) {} });
  } catch (e) {}
})();

function esc(s) {
  return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
  });
}

var ICON = {
  home: '<svg viewBox="0 0 24 24"><path d="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"/></svg>',
  play: '<svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>',
  heart: '<svg viewBox="0 0 24 24"><path d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54z"/></svg>',
  gear: '<svg viewBox="0 0 24 24"><path d="M19.14 12.94a7.07 7.07 0 000-1.88l2.03-1.58a.49.49 0 00.12-.61l-1.92-3.32a.49.49 0 00-.59-.22l-2.39.96a7.03 7.03 0 00-1.62-.94l-.36-2.54A.48.48 0 0013.93 2h-3.84a.48.48 0 00-.48.41l-.36 2.54c-.59.24-1.13.56-1.62.94l-2.39-.96a.49.49 0 00-.59.22L2.73 8.47a.48.48 0 00.12.61l2.03 1.58a7.07 7.07 0 000 1.88l-2.03 1.58a.49.49 0 00-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.48.48 0 00-.12-.61zM12 15.6A3.6 3.6 0 1112 8.4a3.6 3.6 0 010 7.2z"/></svg>',
  list: '<svg viewBox="0 0 24 24"><path d="M3 13h2v-2H3zm0 4h2v-2H3zm0-8h2V7H3zm4 4h14v-2H7zm0 4h14v-2H7zM7 7v2h14V7z"/></svg>',
  star: '<svg viewBox="0 0 24 24"><path d="M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"/></svg>',
  search: '<svg viewBox="0 0 24 24"><path d="M15.5 14h-.79l-.28-.27A6.47 6.47 0 0016 9.5 6.5 6.5 0 109.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"/></svg>'
};

var toastTimer = null;
function toast(msg) {
  var t = document.getElementById('toast');
  t.textContent = msg;
  t.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(function () { t.classList.remove('show'); }, 2600);
}

function pad2(n) { return (n < 10 ? '0' : '') + n; }
function hhmm(ms) { var d = new Date(ms); return pad2(d.getHours()) + ':' + pad2(d.getMinutes()); }
function clock(ms) {
  var s = Math.max(0, Math.floor(ms / 1000)), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60;
  return (h ? h + ':' + pad2(m) : m) + ':' + pad2(s % 60);
}
var WEEK = ['domingo', 'segunda-feira', 'terça-feira', 'quarta-feira', 'quinta-feira', 'sexta-feira', 'sábado'];
var MONTH = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
function longDate(d) { var s = WEEK[d.getDay()] + ', ' + d.getDate() + ' de ' + MONTH[d.getMonth()]; return s.charAt(0).toUpperCase() + s.slice(1); }

// Lista vertical virtual: só desenha as linhas visíveis (listas de 700+ canais).
function VList(el, opts) {
  this.el = el;
  this.items = opts.items || [];
  this.rowH = opts.rowH;
  this.render = opts.render;
  this.onSelect = opts.onSelect;
  this.onMove = opts.onMove;
  this.idx = Math.min(opts.index || 0, Math.max(0, this.items.length - 1));
  this.top = 0;
  this.active = opts.active !== false;
  this.draw();
}
VList.prototype.setItems = function (items, index) {
  this.items = items;
  this.idx = Math.min(index || 0, Math.max(0, items.length - 1));
  this.top = 0;
  this.draw();
};
VList.prototype.visible = function () { return Math.max(1, Math.floor(this.el.clientHeight / this.rowH)); };
VList.prototype.draw = function () {
  var n = this.visible(), html = '';
  if (this.idx < this.top + 1) this.top = Math.max(0, this.idx - 1);
  if (this.idx > this.top + n - 2) this.top = Math.min(Math.max(0, this.items.length - n), this.idx - n + 2);
  if (this.top < 0) this.top = 0;
  for (var i = this.top; i < Math.min(this.items.length, this.top + n); i++) {
    var cls = 'row' + (i === this.idx ? (this.active ? ' focus' : ' sel') : '');
    html += '<div class="' + cls + '" style="top:' + ((i - this.top) * this.rowH) + 'px;height:' + this.rowH + 'px">' +
      this.render(this.items[i], i) + '</div>';
  }
  if (!this.items.length) html = '<div class="empty">Nada por aqui</div>';
  this.el.innerHTML = html;
};
VList.prototype.setActive = function (a) { this.active = a; this.draw(); };
VList.prototype.current = function () { return this.items[this.idx]; };
VList.prototype.move = function (d) {
  if (!this.items.length) return;
  var n = this.idx + d;
  // Dá a volta nas pontas, como no app Android.
  if (n < 0) n = d === -1 ? this.items.length - 1 : 0;
  if (n >= this.items.length) n = d === 1 ? 0 : this.items.length - 1;
  this.idx = n;
  this.draw();
  if (this.onMove) this.onMove(this.current(), n);
};
VList.prototype.key = function (k) {
  if (k === K.UP) { this.move(-1); return true; }
  if (k === K.DOWN) { this.move(1); return true; }
  if (k === K.CH_UP) { this.move(-this.visible()); return true; }
  if (k === K.CH_DOWN) { this.move(this.visible()); return true; }
  if (k === K.ENTER) { if (this.current() && this.onSelect) this.onSelect(this.current(), this.idx); return true; }
  return false;
};

// Grade virtual de pôsteres (filmes e séries).
function Grid(el, opts) {
  this.el = el;
  this.items = opts.items || [];
  this.cols = opts.cols;
  this.cellW = opts.cellW;
  this.cellH = opts.cellH;
  this.render = opts.render;
  this.onSelect = opts.onSelect;
  this.idx = 0;
  this.topRow = 0;
  this.active = false;
  this.draw();
}
Grid.prototype.setItems = function (items) { this.items = items; this.idx = 0; this.topRow = 0; this.draw(); };
Grid.prototype.draw = function () {
  var rows = Math.max(1, Math.floor(this.el.clientHeight / this.cellH)), row = Math.floor(this.idx / this.cols), html = '';
  if (row < this.topRow) this.topRow = row;
  if (row > this.topRow + rows - 1) this.topRow = row - rows + 1;
  var from = this.topRow * this.cols, to = Math.min(this.items.length, from + (rows + 1) * this.cols);
  for (var i = from; i < to; i++) {
    var r = Math.floor(i / this.cols) - this.topRow, c = i % this.cols;
    html += '<div class="cell' + (i === this.idx && this.active ? ' focus' : '') + '" style="left:' + (c * this.cellW) + 'px;top:' + (r * this.cellH) + 'px">' +
      this.render(this.items[i], i) + '</div>';
  }
  if (!this.items.length) html = '<div class="empty">Nada por aqui</div>';
  this.el.innerHTML = html;
};
Grid.prototype.setActive = function (a) { this.active = a; this.draw(); };
Grid.prototype.current = function () { return this.items[this.idx]; };
// Devolve false quando sai pela esquerda (para o painel de categorias).
Grid.prototype.key = function (k) {
  var n = this.items.length, i = this.idx;
  if (k === K.LEFT) { if (i % this.cols === 0) return false; this.idx--; }
  else if (k === K.RIGHT) { if (i + 1 < n && (i + 1) % this.cols !== 0) this.idx++; }
  else if (k === K.UP) { if (i - this.cols >= 0) this.idx -= this.cols; else return 'up'; }
  else if (k === K.DOWN) { if (i + this.cols < n) this.idx += this.cols; else if (Math.floor(i / this.cols) < Math.floor((n - 1) / this.cols)) this.idx = n - 1; }
  else if (k === K.CH_UP) { this.idx = Math.max(0, i - this.cols * 3); }
  else if (k === K.CH_DOWN) { this.idx = Math.min(n - 1, i + this.cols * 3); }
  else if (k === K.ENTER) { if (this.current()) this.onSelect(this.current(), i); return true; }
  else return true;
  this.draw();
  return true;
};

// Imagem com fallback silencioso (logos quebrados são comuns em listas IPTV).
function img(src, cls) {
  if (!src) return '';
  return '<img class="' + (cls || '') + '" src="' + esc(src) + '" onerror="this.style.visibility=\'hidden\'">';
}
