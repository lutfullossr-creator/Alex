(function () {
  if (window.__daftarShim || !window.DaftarNative) return;
  window.__daftarShim = true;
  var N = window.DaftarNative;

  function fireOn(o, name, extra) {
    var ev;
    try { ev = new Event(name); } catch (e) { ev = { type: name }; }
    if (extra) for (var k in extra) { try { ev[k] = extra[k]; } catch (e) {} }
    if (typeof EventTarget !== 'undefined' && o instanceof EventTarget) {
      try { o.dispatchEvent(ev); } catch (e) {}
    } else {
      var h = o['on' + name];
      if (typeof h === 'function') { try { h.call(o, ev); } catch (e) {} }
      var ls = o.__l && o.__l[name];
      if (ls) ls.slice().forEach(function (f) { try { f.call(o, ev); } catch (e) {} });
    }
  }

  /* ===== OVOZLI O'QISH (TTS) ===== */
  if (typeof window.SpeechSynthesisUtterance === 'undefined') {
    window.SpeechSynthesisUtterance = function (t) {
      this.text = t || ''; this.lang = ''; this.rate = 1; this.pitch = 1; this.volume = 1; this.voice = null;
      this.onstart = this.onend = this.onerror = null; this.__l = {};
    };
    window.SpeechSynthesisUtterance.prototype.addEventListener = function (t, f) {
      (this.__l[t] = this.__l[t] || []).push(f);
    };
    window.SpeechSynthesisUtterance.prototype.removeEventListener = function (t, f) {
      var a = this.__l[t] || []; var i = a.indexOf(f); if (i >= 0) a.splice(i, 1);
    };
  }

  var seq = 0, map = {};
  function count() { return Object.keys(map).length; }

  var synth = {
    speaking: false, pending: false, paused: false, onvoiceschanged: null,
    getVoices: function () { return []; },
    speak: function (u) {
      var id = 'u' + (++seq);
      map[id] = u;
      synth.speaking = true;
      try {
        N.speak(id, String(u.text || ''), u.lang || 'en-US', Number(u.rate) || 1, Number(u.pitch) || 1);
      } catch (e) {
        delete map[id];
        setTimeout(function () { fireOn(u, 'error', { error: 'synthesis-failed' }); }, 0);
      }
    },
    cancel: function () {
      var list = Object.keys(map).map(function (k) { return map[k]; });
      map = {};
      synth.speaking = false;
      try { N.cancel(); } catch (e) {}
      list.forEach(function (u) {
        setTimeout(function () { fireOn(u, 'error', { error: 'canceled' }); }, 0);
      });
    },
    pause: function () {}, resume: function () {},
    addEventListener: function () {}, removeEventListener: function () {}
  };
  try {
    Object.defineProperty(window, 'speechSynthesis', { value: synth, configurable: true, writable: true });
  } catch (e) { window.speechSynthesis = synth; }

  window.__tts = {
    start: function (id) { var u = map[id]; if (u) fireOn(u, 'start'); },
    end: function (id) {
      var u = map[id]; if (!u) return;
      delete map[id];
      if (!count()) synth.speaking = false;
      fireOn(u, 'end');
    },
    error: function (id) {
      var u = map[id]; if (!u) return;
      delete map[id];
      if (!count()) synth.speaking = false;
      fireOn(u, 'error', { error: 'synthesis-failed' });
    }
  };

  /* ===== MIKROFON (STT) ===== */
  var active = null;
  function call(o, name, extra) {
    var ev = { type: name, target: o };
    if (extra) for (var k in extra) ev[k] = extra[k];
    var h = o['on' + name];
    if (typeof h === 'function') { try { h.call(o, ev); } catch (e) {} }
    var ls = o.__l[name];
    if (ls) ls.slice().forEach(function (f) { try { f.call(o, ev); } catch (e) {} });
  }

  function SR() {
    this.lang = ''; this.continuous = false; this.interimResults = false; this.maxAlternatives = 1;
    this.grammars = null; this.__l = {};
    this.onstart = this.onresult = this.onerror = this.onend = this.onnomatch =
      this.onspeechstart = this.onspeechend = this.onaudiostart = this.onaudioend = null;
  }
  SR.prototype.addEventListener = function (t, f) { (this.__l[t] = this.__l[t] || []).push(f); };
  SR.prototype.removeEventListener = function (t, f) {
    var a = this.__l[t] || []; var i = a.indexOf(f); if (i >= 0) a.splice(i, 1);
  };
  SR.prototype.start = function () {
    if (active) { try { N.sttAbort(); } catch (e) {} }
    active = this;
    call(this, 'start'); call(this, 'audiostart');
    try { N.sttStart(this.lang || 'en-US', !!this.interimResults); }
    catch (e) { window.__stt.error('service-not-allowed'); window.__stt.end(); }
  };
  SR.prototype.stop = function () { try { N.sttStop(); } catch (e) {} };
  SR.prototype.abort = function () {
    try { N.sttAbort(); } catch (e) {}
    if (active === this) window.__stt.end();
  };
  window.SpeechRecognition = SR;
  window.webkitSpeechRecognition = SR;

  window.__stt = {
    result: function (isFinal, text) {
      if (!active) return;
      var res = [{ transcript: text, confidence: 0.9 }];
      res.isFinal = !!isFinal;
      res.item = function (i) { return this[i]; };
      var results = [res];
      results.item = function (i) { return this[i]; };
      call(active, 'result', { resultIndex: 0, results: results });
    },
    error: function (name) { if (active) call(active, 'error', { error: name, message: name }); },
    end: function () {
      var r = active; active = null;
      if (r) { call(r, 'audioend'); call(r, 'end'); }
    }
  };
})();
