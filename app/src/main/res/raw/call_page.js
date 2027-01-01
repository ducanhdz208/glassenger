// Runs in Facebook's web call page, for CallBrowser, as soon as a page opens and before call_video.js. It says what the page
// shows, in words that are all known beforehand, and presses its buttons. CallPage has the labels and reads the answer.
// Remembering the connections, and finding buttons by their labels, is from Pigeon (github.com/DavidScann/pigeon), GNU AGPL 3.0.
(function () {
  if (window.glassengerPage) return;

  // Tells CallBrowser that something has changed, so that it need not wait for its next look. At once, but not all the time.
  var told = 0, telling = null;
  function tell() { telling = null; told = Date.now(); try { glassengerStir.stir(); } catch (e) {} }
  var stir = window.glassengerStirs = function () {
    if (telling) return;
    var wait = 60 - (Date.now() - told);
    if (wait <= 0) tell(); else telling = setTimeout(tell, wait);
  };
  new MutationObserver(stir).observe(document, {childList: true, subtree: true, attributes: true, attributeFilter: ['aria-label', 'aria-disabled', 'aria-busy', 'disabled', 'role']});
  addEventListener('load', stir);

  // The page's connections, whose state no language changes.
  var calls = window.glassengerCalls = [], Own = window.RTCPeerConnection;
  if (Own) {
    var Kept = function (a, b) {
      var call = new Own(a, b);
      calls.push(call);
      ['connectionstatechange', 'track'].forEach(function (news) { call.addEventListener(news, stir); });
      return call;
    };
    Kept.prototype = Own.prototype;
    Object.setPrototypeOf(Kept, Own);
    window.RTCPeerConnection = Kept;
  }

  // How many files came in tells whether the page still gets on. The browser stops counting at 250 by itself.
  try { performance.setResourceTimingBufferSize(4000); } catch (e) {}
  function fetched() { try { return performance.getEntriesByType('resource').length; } catch (e) { return 0; } }

  // Whether the page asked for the microphone, and what came of it.
  var mic = {asked: 0, given: 0, refused: 0, why: ''}, media = navigator.mediaDevices;
  if (media && media.getUserMedia) {
    var ask = media.getUserMedia.bind(media);
    media.getUserMedia = function (wanted) {
      var answer = ask(wanted);
      if (!wanted || !wanted.audio) return answer;
      mic.asked++;
      return answer.then(function (stream) {
        mic.given++;
        mic.why = '';
        stir();
        return stream;
      }, function (problem) {
        mic.refused++;
        mic.why = String(problem && problem.name || 'Error');
        stir();
        throw problem;
      });
    };
  }

  // Glassenger rings with a sound of its own, where the call is heard. The page's files are silent, the other person never is.
  var heard = [], play = HTMLMediaElement.prototype.play;
  // The one that goes on and on is what Messenger plays while it rings over there. Glassenger plays it itself, where the call is heard.
  var tune = '', asked = '';
  function sung(one) {
    var from = one.currentSrc || one.src;
    if (!from || one.srcObject || asked === from || !(one.loop || one.duration > 2)) return;
    asked = from;
    // Only from where Facebook keeps its files, or what the page has made itself, and only a sound of a size that such a one has.
    var may = window.glassengerSaid && glassengerSaid.sounds;
    if (!may || !may.test(from)) return;
    fetch(from).then(function (answer) {
      var kind = answer.headers.get('content-type') || '', size = +answer.headers.get('content-length') || 0;
      if (!answer.ok || !may.test(answer.url || from) || size > 3000000 || !/^($|audio\/|video\/|application\/(ogg|octet-stream))/i.test(kind)) return null;
      return answer.blob();
    }).then(function (file) {
      if (!file || file.size > 3000000) return;
      var reader = new FileReader();
      reader.onload = function () { tune = String(reader.result).split(',')[1] || ''; stir(); };
      reader.readAsDataURL(file);
    }).catch(function () {});
  }
  function hush(one) {
    if (one.srcObject) { if (one.glassengerHushed) { one.glassengerHushed = false; one.muted = false; } }
    else if (!one.muted) { one.glassengerHushed = true; one.muted = true; }
  }
  HTMLMediaElement.prototype.play = function () {
    if (this instanceof HTMLAudioElement) {
      if (heard.indexOf(this) < 0) heard.push(this);
      hush(this);
      sung(this);
    }
    return play.apply(this, arguments);
  };

  function buttons() { return [].slice.call(document.querySelectorAll('[role=button],button')); }
  function label(one) { return (one.getAttribute('aria-label') || one.innerText || '').trim(); }
  function size(one) { var box = one.getBoundingClientRect(); return box.width * box.height; }
  function dialog(one) { return one.closest('[role=dialog],[role=alertdialog]'); }

  // Of several with the same label the one that is seen. With [asked] only those of a question: a chat of its own can have "Accept" too.
  function find(all, said, asked) {
    var those = all.filter(function (one) { return said.test(label(one)) && (!asked || dialog(one)); });
    return those.find(size) || those[0] || null;
  }

  // The server draws the page before its scripts take the buttons over. Until then a click is lost.
  function taken(one) {
    for (var at = one; at; at = at.parentElement) if (Object.keys(at).some(function (key) { return key.indexOf('__react') === 0; })) return true;
    return false;
  }

  // The one button that has to be pressed for the call to go on.
  function door(one) {
    if (!one) return null;
    var box = one.getBoundingClientRect(), x = box.left + box.width / 2, y = box.top + box.height / 2, top = document.elementFromPoint(x, y);
    return {
      ready: !one.disabled && !one.closest('[aria-disabled=true],[aria-busy=true],[inert],[disabled]'),
      taken: taken(one),
      free: !!top && (one.contains(top) || top.contains(one)),
      x: x / innerWidth, y: y / innerWidth
    };
  }

  // A question in front of the call that can be put away: never one that has a button of the call, or wants something typed.
  function aside(all, said) {
    return all.find(function (one) {
      var box = dialog(one), words = label(one);
      if (!box || !size(one) || box.querySelector('input,textarea') || !said.close.test(words) && !said.noted.test(words)) return false;
      var others = all.filter(function (other) { return other !== one && box.contains(other); }).map(label);
      if (others.some(function (other) { return said.call.test(other); })) return false;
      return said.close.test(words) || others.every(function (other) { return said.close.test(other); });
    }) || null;
  }

  // Whether the camera is on for the other side. They go by the page's button, so a camera that only runs here does not count where there is one.
  function films(at) {
    return !!at('cameraOff') || !at('cameraOn') && !!(window.glassengerVideo && glassengerVideo.active && glassengerVideo.active());
  }

  function states() {
    var count = {};
    calls.forEach(function (call) { count[call.connectionState] = (count[call.connectionState] || 0) + 1; });
    return count;
  }

  window.glassengerPage = {
    // [said] has the labels, as CallPage knows them. [name] is the button that counts in a page of Messenger, a whole chat with buttons of
    // older calls, and null in the page of the call. [asked] is whether that button is part of a question.
    look: function (said, name, asked) {
      var all = buttons(), at = function (name, asked) { return find(all, said[name], asked); }, start = at('start'), rings = at('accept', true);
      heard.concat([].slice.call(document.querySelectorAll('audio'))).forEach(hush);
      if (!name) heard.forEach(function (one) { if (!one.paused) sung(one); });
      var signs = [], strange = 0, labels = [];
      all.forEach(function (one) {
        var words = label(one), known = false;
        for (var name in said.signs) if (said.signs[name].test(words)) { known = true; if (signs.indexOf(name) < 0) signs.push(name); }
        if (!known && size(one)) { strange++; if (one.getAttribute('aria-label') && labels.length < 40) labels.push(words.slice(0, 41)); }
      });
      return {
        start: !!start, end: !!at('end'), redial: !!at('redial'), rings: !!rings,
        muted: !!at('unmute'), camera: films(at), cameraReady: !!(at('cameraOn') || at('cameraOff')),
        login: !!document.querySelector('input[type=password][name=pass],input[type=password]#pass'),
        on: calls.some(function (call) { return call.connectionState === 'connected'; }),
        text: document.body && !name ? document.body.innerText.slice(0, 400) : '',
        video: window.glassengerVideo ? glassengerVideo.look() : {},
        door: door(name ? at(name, asked) : start), aside: !!aside(all, said),
        live: calls.filter(function (call) { return call.connectionState !== 'closed'; }).length, states: states(), mic: mic,
        host: location.hostname, lang: document.documentElement.lang || '', loaded: document.readyState === 'complete', fetched: fetched(),
        dialogs: document.querySelectorAll('[role=dialog],[role=alertdialog]').length, signs: signs, strange: strange, labels: labels, tune: !!tune
      };
    },
    tune: function () { return tune; },
    tap: function (said, asked) {
      var one = find(buttons(), said, asked);
      if (one) { if (one.scrollIntoViewIfNeeded) one.scrollIntoViewIfNeeded(); one.click(); }
      return !!one;
    },
    // Puts the question away that is in front.
    clear: function (said) {
      var one = aside(buttons(), said);
      if (one) one.click();
      return !!one;
    }
  };
})();
