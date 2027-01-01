package com.comicjunction.app.ui.screens

/**
 * Shared constants and injected JS snippets split out of `ReaderScreen.kt`.
 */
internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

internal const val FORCE_MUTE_JS = """
(function() {
  if (window.__cjForceMuteInstalled) {
    document.querySelectorAll('video,audio').forEach(function(el){ el.muted = true; el.volume = 0; });
    return;
  }
  window.__cjForceMuteInstalled = true;
  function silence(el) {
    try { el.muted = true; el.defaultMuted = true; el.volume = 0; } catch(e){}
  }
  var origPlay = HTMLMediaElement.prototype.play;
  HTMLMediaElement.prototype.play = function() {
    silence(this);
    return origPlay.apply(this, arguments);
  };
  try {
    var volDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');
    if (volDesc && volDesc.configurable) {
      Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
        get: function(){ return 0; },
        set: function(){ try { volDesc.set.call(this, 0); } catch(e){} },
        configurable: true
      });
    }
    var muteDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'muted');
    if (muteDesc && muteDesc.configurable) {
      Object.defineProperty(HTMLMediaElement.prototype, 'muted', {
        get: function(){ return true; },
        set: function(){ try { muteDesc.set.call(this, true); } catch(e){} },
        configurable: true
      });
    }
  } catch(e){}
  if (window.AudioContext || window.webkitAudioContext) {
    var AC = window.AudioContext || window.webkitAudioContext;
    var origResume = AC.prototype.resume;
    AC.prototype.resume = function() {
      try { this.suspend(); } catch(e){}
      return Promise.resolve();
    };
  }
  setInterval(function(){
    document.querySelectorAll('video,audio').forEach(silence);
  }, 800);
  document.querySelectorAll('video,audio').forEach(silence);
})();
"""
