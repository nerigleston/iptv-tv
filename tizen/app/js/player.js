// Player: AVPlay na TV Samsung, <video> no navegador (para testar no Mac).
'use strict';

var Player = (function () {
  var av = window.webapis && window.webapis.avplay;
  var video = document.getElementById('html5video');
  var listener = {};
  var current = null, startMs = 0, muted = false;

  function emit(name, arg) { if (listener[name]) listener[name](arg); }

  function closeAv() { try { av.stop(); } catch (e) {} try { av.close(); } catch (e) {} }

  function play(url, opts) {
    opts = opts || {};
    current = url; startMs = opts.startMs || 0;
    document.body.classList.add('playing');
    emit('buffering', true);
    if (av) {
      closeAv();
      try {
        av.open(url);
        av.setDisplayRect(0, 0, 1920, 1080);
        av.setDisplayMethod('PLAYER_DISPLAY_MODE_LETTER_BOX');
        av.setListener({
          onbufferingstart: function () { emit('buffering', true); },
          onbufferingcomplete: function () { emit('buffering', false); },
          onstreamcompleted: function () { emit('ended'); },
          onerror: function (e) { emit('error', String(e)); },
          oncurrentplaytime: function () {}
        });
        // Buffer maior ajuda em servidor IPTV instável.
        try { av.setBufferingParam('PLAYER_BUFFER_FOR_PLAY', 'PLAYER_BUFFER_SIZE_IN_SECOND', 4); } catch (e) {}
        av.prepareAsync(function () {
          if (url !== current) return;
          if (startMs > 0) { try { av.seekTo(startMs); } catch (e) {} }
          av.play();
          emit('buffering', false);
          emit('started');
        }, function (e) { if (url === current) emit('error', String(e)); });
      } catch (e) { emit('error', String(e)); }
    } else {
      video.src = url;
      video.muted = muted;
      video.onwaiting = function () { emit('buffering', true); };
      video.onplaying = function () { emit('buffering', false); };
      video.onended = function () { emit('ended'); };
      video.onerror = function () { emit('error', 'não foi possível abrir'); };
      video.onloadedmetadata = function () { if (startMs > 0) video.currentTime = startMs / 1000; emit('started'); };
      video.play().catch(function () {});
    }
  }

  function stop() {
    current = null;
    if (av) closeAv(); else { video.pause(); video.removeAttribute('src'); video.load(); }
    document.body.classList.remove('playing');
  }

  function state() { try { return av ? av.getState() : (video.paused ? 'PAUSED' : 'PLAYING'); } catch (e) { return 'NONE'; } }

  return {
    play: play,
    stop: stop,
    on: function (name, fn) { listener[name] = fn; },
    isPlaying: function () { return state() === 'PLAYING'; },
    isPaused: function () { return state() === 'PAUSED'; },
    togglePause: function () {
      if (av) { if (state() === 'PLAYING') av.pause(); else if (state() === 'PAUSED') av.play(); }
      else if (video.paused) video.play(); else video.pause();
    },
    position: function () { try { return av ? av.getCurrentTime() : video.currentTime * 1000; } catch (e) { return 0; } },
    duration: function () { try { return av ? av.getDuration() : (video.duration || 0) * 1000; } catch (e) { return 0; } },
    seekTo: function (ms) {
      ms = Math.max(0, ms);
      if (av) { try { av.seekTo(ms); } catch (e) {} } else video.currentTime = ms / 1000;
    },
    toggleMute: function () {
      muted = !muted;
      if (av) { try { webapis.audiocontrol && webapis.audiocontrol.setMute(muted); } catch (e) {} } else video.muted = muted;
      return muted;
    },
    // App em segundo plano: a TV exige liberar o player.
    suspend: function () { if (av) { try { av.suspend(); } catch (e) {} } },
    restore: function () { if (av) { try { av.restore(); } catch (e) { if (current) play(current); } } },
    url: function () { return current; }
  };
})();
