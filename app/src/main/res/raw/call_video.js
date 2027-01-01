// From Pigeon (github.com/DavidScann/pigeon), GNU AGPL 3.0, with the names changed.
// Runs in Meta's web call page, for CallBrowser. Shows the pictures of a call over the page, which nobody sees, and
// answers for its camera. It knows the page's connections only (call_page.js), not its layout.
(function () {
  if (window.glassengerVideo || !navigator.mediaDevices) return;
  var media = navigator.mediaDevices, ask = media.getUserMedia.bind(media);
  var allowed = false, side = 'user', offTimer = null, onTimer = null, asking = 0, reopening = false, flipping = false;
  function stir() { if (window.glassengerStirs) glassengerStirs(); }
  // The page's own track of the camera, and the one that is really on: another after the camera was turned around.
  var camera = null;

  function open(more) {
    return ask({video: Object.assign({}, typeof more === 'object' ? more : {}, {deviceId: undefined, facingMode: side})});
  }

  // What the page does to its track goes for the one that is on.
  function keep(track) {
    // One that was opened again for the page is not needed any more, and nobody else would turn it off.
    if (camera && camera.again && camera.on !== camera.page) camera.on.stop();
    var kept = camera = {page: track, on: track}, enabled = Object.getOwnPropertyDescriptor(MediaStreamTrack.prototype, 'enabled');
    Object.defineProperty(track, 'enabled', {configurable: true, get: function () { return enabled.get.call(track); }, set: function (yes) {
      enabled.set.call(track, yes);
      if (kept.on !== track) kept.on.enabled = yes;
    }});
    track.stop = function () {
      if (kept.on !== track) kept.on.stop();
      MediaStreamTrack.prototype.stop.call(track);
    };
  }

  // Gives the page its camera back, where its own button did not: off for a while it is really closed, which the page may not know.
  function again() {
    var kept = camera, was = kept && kept.on;
    if (!allowed || !kept || asking || reopening || flipping) return;
    if (was.readyState === 'live') {
      was.enabled = true;
      if (kept.page !== was) kept.page.enabled = true;
      return;
    }
    reopening = true;
    open().then(function (stream) {
      reopening = false;
      var next = stream.getVideoTracks()[0];
      // Turned off meanwhile, or the page has opened one itself.
      if (!allowed || kept !== camera) return next.stop();
      swapSenderTrack(was, next);
      if (kept.page !== was) swapSenderTrack(kept.page, next);
      kept.on = next;
      kept.again = true;
      stir();
    }, function () { reopening = false; });
  }

  function swapSenderTrack(oldTrack, nextTrack) {
    (window.glassengerCalls || []).forEach(function (call) {
      if (call.connectionState === 'closed') return;
      call.getSenders().forEach(function (sender) {
        if (sender.track === oldTrack || (oldTrack === null && sender.track && sender.track.kind === 'video')) {
          replace.call(sender, nextTrack);
        }
      });
    });
  }

  // The camera, opened before the page asks for it: whoever calls sees themselves while the page still loads, and it need not wait for it later.
  var early = null, ready = null;
  function rest() { if (ready) ready.stop(); early = ready = null; }

  // Hands the page the camera that is on already, or nothing when there is none.
  function given(wanted) {
    var one = early;
    return Promise.all([one, wanted.audio ? ask({audio: wanted.audio}) : null]).then(function (both) {
      var track = ready, sound = both[1] ? both[1].getTracks() : [];
      if (one !== early || !track || track.readyState !== 'live' || !allowed) { sound.forEach(function (t) { t.stop(); }); return null; }
      early = ready = null;
      var size = Object.assign({}, typeof wanted.video === 'object' ? wanted.video : {});
      delete size.deviceId;
      delete size.facingMode;
      if (Object.keys(size).length) track.applyConstraints(size).catch(function () {});
      keep(track);
      stir();
      return new MediaStream(sound.concat(track));
    });
  }

  media.getUserMedia = function (wanted) {
    if (!wanted || !wanted.video) return ask(wanted);
    if (!allowed) return wanted.audio ? ask({audio: wanted.audio}) : Promise.reject(new DOMException('No camera', 'NotAllowedError'));
    if (early) return given(wanted).then(function (stream) { return stream || (rest(), media.getUserMedia(wanted)); });
    var both = Object.assign({}, wanted, {video: Object.assign({}, typeof wanted.video === 'object' ? wanted.video : {}, {deviceId: undefined, facingMode: side})});
    asking++;
    return ask(both).then(function (stream) {
      asking--;
      stream.getVideoTracks().forEach(keep);
      if (!allowed) camera.page.enabled = false; // turned off while it opened
      stir();
      return stream;
    }, function (problem) {
      asking--;
      throw problem;
    });
  };

  var replace = RTCRtpSender.prototype.replaceTrack;
  RTCRtpSender.prototype.replaceTrack = function (track) {
    return replace.call(this, camera && track === camera.page ? camera.on : track);
  };

  function live(track) { return track && track.kind === 'video' && track.readyState === 'live' && track.enabled && !track.muted; }

  function tracks(of) {
    var found = [];
    (window.glassengerCalls || []).forEach(function (call) {
      if (call.connectionState !== 'closed') call[of]().forEach(function (one) {
        if (one.track && one.track.kind === 'video' && !one.track.glassengerHeard) {
          one.track.glassengerHeard = true;
          ['mute', 'unmute', 'ended'].forEach(function (news) { one.track.addEventListener(news, stir); });
        }
        if (live(one.track)) found.push(one.track);
      });
    });
    return found[found.length - 1] || null;
  }

  var ground, frame, theirs, mine, last = null, lastAt = 0, edges = [0, 0], corner = [1, 0], held = null, part = 0;
  var lastTapAt = 0, tapStart = null;

  function picture() {
    var one = document.createElement('video');
    one.autoplay = one.muted = one.playsInline = true;
    one.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;object-fit:cover;display:none;backface-visibility:hidden';
    frame.appendChild(one);
    return one;
  }

  function handleTapUp(x, y) {
    if (!tapStart) return;
    var dx = x - tapStart[0], dy = y - tapStart[1];
    tapStart = null;
    if (dx * dx + dy * dy > 196) return; // dragged, not tapped
    var now = Date.now();
    if (now - lastTapAt < 320) {
      lastTapAt = 0;
      if (window.glassengerVideo && glassengerVideo.active()) glassengerVideo.flip();
    } else {
      lastTapAt = now;
    }
  }

  function build() {
    if (ground && ground.isConnected) return true;
    if (!document.body) return false;
    ground = document.createElement('div');
    ground.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#000;overflow:hidden;display:none;touch-action:none;-webkit-tap-highlight-color:transparent';
    frame = document.createElement('div');
    frame.style.cssText = 'position:absolute;left:0;width:100%;overflow:hidden';
    ground.appendChild(frame);
    cut();
    theirs = picture();
    mine = picture();
    theirs.addEventListener('resize', function () { fit(); stir(); });
    ground.addEventListener('pointerdown', function (event) {
      if (small() && event.target === mine) return;
      if (!small()) tapStart = [event.clientX, event.clientY];
    });
    ground.addEventListener('pointerup', function (event) {
      if (!small()) handleTapUp(event.clientX, event.clientY);
    });
    mine.addEventListener('pointerdown', function (event) {
      tapStart = [event.clientX, event.clientY];
      if (!small()) return;
      held = [event.clientX, event.clientY, 0, 0];
      mine.setPointerCapture(event.pointerId);
      mine.style.transition = '';
    });
    mine.addEventListener('pointermove', function (event) {
      if (!held) return;
      held[2] = event.clientX - held[0];
      held[3] = event.clientY - held[1];
      mine.style.transform = 'translate(' + held[2] + 'px,' + held[3] + 'px)' + mirrored();
    });
    ['pointerup', 'pointercancel'].forEach(function (end) {
      mine.addEventListener(end, function (event) {
        if (end === 'pointerup') handleTapUp(event.clientX, event.clientY);
        if (!held) return;
        var at = mine.getBoundingClientRect();
        corner = [at.left + at.width / 2 > innerWidth / 2 ? 1 : 0, at.top + at.height / 2 > innerHeight / 2 ? 1 : 0];
        held = null;
        place(true);
      });
    });
    document.body.appendChild(ground);
    return true;
  }

  function small() { return theirs.style.display !== 'none'; }
  function high() { return part ? innerWidth * part : innerHeight; }
  function cut() {
    frame.style.top = part ? (innerHeight - high()) / 2 + 'px' : '0';
    frame.style.height = part ? high() + 'px' : '100%';
  }
  function shape(one) { return one.videoHeight ? one.videoWidth / one.videoHeight : 0; }
  function mirrored() { return side === 'user' ? ' scaleX(-1)' : ''; }

  function flipTransform(deg) {
    return 'perspective(700px) rotateY(' + deg + 'deg)' + mirrored();
  }

  // One's own picture is small in a corner, or all there is until the other person's comes.
  function place(moves) {
    if (!mine || flipping) return;
    var tall = mine.videoHeight >= mine.videoWidth, w = tall ? 104 : 139, h = tall ? 139 : 104, style = mine.style;
    style.transition = moves ? 'transform .15s ease-out' : '';
    if (!small()) { style.width = style.height = '100%'; style.left = style.top = '0'; style.borderRadius = '0'; style.transform = mirrored(); return; }
    style.width = w + 'px';
    style.height = h + 'px';
    style.right = style.bottom = 'auto';
    style.borderRadius = '16px';
    var left = corner[0] ? innerWidth - w - 16 : 16, top = corner[1] ? high() - edges[1] - h - 16 : edges[0] + 16;
    // From where it is to where it belongs, without a jump.
    if (moves) {
      var was = mine.getBoundingClientRect(), home = frame.getBoundingClientRect();
      style.left = left + 'px';
      style.top = top + 'px';
      style.transition = 'none';
      style.transform = 'translate(' + (was.left - home.left - left) + 'px,' + (was.top - home.top - top) + 'px)' + mirrored();
      mine.getBoundingClientRect();
      style.transition = 'transform .15s ease-out';
    } else {
      style.left = left + 'px';
      style.top = top + 'px';
    }
    style.transform = 'translate(0,0)' + mirrored();
  }

  function show(element, track) {
    var now = element.srcObject && element.srcObject.getVideoTracks()[0];
    // Theirs stays, hidden: it would come back black.
    if ((now || null) !== track && (track || element === mine)) element.srcObject = track ? new MediaStream([track]) : null;
    // Not before there is something to see, or it would be a black screen.
    var seen = track && (element === mine || element.videoWidth) ? 'block' : 'none';
    if (element.style.display === seen) return false;
    element.style.display = seen;
    return true;
  }

  function fit() {
    if (!theirs.videoWidth) return;
    // A picture of the other shape would lose too much of itself.
    var wide = theirs.videoWidth / Math.max(1, theirs.videoHeight), screen = innerWidth / high();
    theirs.style.objectFit = Math.max(wide / screen, screen / wide) > 1.8 ? 'contain' : 'cover';
  }

  window.glassengerVideo = {
    active: function () { return !!(camera ? live(camera.on) : live(ready)); },
    // Opens the camera beforehand, once.
    ahead: function () {
      if (!allowed || camera || early) return;
      var mine = early = open().then(function (stream) {
        var track = stream.getVideoTracks()[0];
        if (early !== mine || !allowed) return track.stop();
        ready = track;
        stir();
      }, function () { if (early === mine) early = null; });
    },
    // Whether the app may use the camera. Turns off the track immediately as a fallback if the page button didn't.
    allow: function (yes) {
      allowed = !!yes;
      clearTimeout(offTimer);
      clearTimeout(onTimer);
      offTimer = onTimer = null;
      if (!allowed) {
        rest();
        if (camera && camera.on) {
          camera.on.enabled = false;
          if (camera.page !== camera.on) camera.page.enabled = false;
          var kept = camera;
          // Stop the hardware camera shortly after if Facebook's own button did not already stop it.
          offTimer = setTimeout(function () {
            offTimer = null;
            if (!allowed && kept === camera && kept.on && kept.on.readyState === 'live') {
              if (kept.on === kept.page) MediaStreamTrack.prototype.stop.call(kept.on);
              else kept.on.stop();
            }
          }, 450);
        }
        return;
      }
      // The page's own button comes first. Two that open the camera at once get in each other's way.
      if (camera) onTimer = setTimeout(again, 400);
    },
    // The heights at the top and the bottom that the app draws over.
    edges: function (top, bottom) {
      if (edges[0] === top && edges[1] === bottom) return;
      edges = [top, bottom];
      if (ground && !held) place(true);
    },
    // In a small window the app shows the middle of this page only, so many times as high as it is wide. 0 is the whole page again.
    part: function (times) {
      if (part === times) return;
      part = times;
      if (!ground) return;
      cut();
      fit();
      if (!held) place(false);
    },
    // To the other camera, with a 3D perspective flip, during which it opens. The first goes off before, since many phones open only one.
    flip: function () {
      if (flipping || !camera || !live(camera.on)) return;
      flipping = true;
      var shown = mine && mine.style.display !== 'none', turned = !shown, opened = false;
      var finish = function () {
        if (!turned || !opened) return;
        stir();
        if (!mine) { flipping = false; return; }
        mine.style.transition = 'none';
        mine.style.transform = flipTransform(-90);
        mine.getBoundingClientRect();
        mine.style.transition = 'transform .2s ease-out';
        mine.style.transform = flipTransform(0);
        setTimeout(function () {
          flipping = false;
          if (!held) place(false);
        }, 220);
      };
      if (shown) {
        mine.style.transition = 'transform .15s ease-in';
        mine.style.transform = flipTransform(90);
        setTimeout(function () { turned = true; finish(); }, 160);
      }
      var kept = camera, was = kept.on, done = function () { opened = true; finish(); };
      side = side === 'user' ? 'environment' : 'user';
      if (was === kept.page) MediaStreamTrack.prototype.stop.call(was); else was.stop();
      var use = function (stream) {
        var next = stream.getVideoTracks()[0];
        next.enabled = kept.page.enabled;
        swapSenderTrack(was, next);
        kept.on = next;
        done();
      };
      open().then(use, function () {
        side = side === 'user' ? 'environment' : 'user';
        return open().then(use, done);
      });
    },
    // Brings the pictures up to date and says which there are.
    look: function () {
      if (!build()) return {};
      var other = tracks('getReceivers'), own = tracks('getSenders');
      if (!own) own = camera && live(camera.on) ? camera.on : live(ready) ? ready : null;
      // On a poor connection it stops for a moment, over which nothing should jump about.
      if (other) { last = other; lastAt = Date.now(); } else if (last && last.readyState === 'live' && Date.now() - lastAt < 1500) other = last;
      var changed = show(theirs, other);
      changed = show(mine, own) || changed;
      if (!held && (changed || mine.videoWidth !== mine.glassengerWidth)) { mine.glassengerWidth = mine.videoWidth; place(false); }
      ground.style.display = small() || own ? 'block' : 'none';
      return {theirs: small(), mine: !!own, shape: small() ? shape(theirs) : own ? shape(mine) : 0};
    }
  };
})();
