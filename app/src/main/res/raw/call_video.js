// From Pigeon (github.com/DavidScann/pigeon), GNU AGPL 3.0, with the names changed.
// Runs in Meta's web call page, for CallBrowser. Shows the pictures of a call over the page, which nobody sees, and
// answers for its camera. It knows the page's connections only (CallPage.WATCH), not its layout.
(function () {
  if (window.orbitVideo || !navigator.mediaDevices) return;
  var media = navigator.mediaDevices, ask = media.getUserMedia.bind(media);
  var allowed = false, side = 'user';
  // The page's own track of the camera, and the one that is really on: another after the camera was turned around.
  var camera = null;

  function open(more) {
    return ask({video: Object.assign({}, typeof more === 'object' ? more : {}, {deviceId: undefined, facingMode: side})});
  }

  // What the page does to its track goes for the one that is on.
  function keep(track) {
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

  media.getUserMedia = function (wanted) {
    if (!wanted || !wanted.video) return ask(wanted);
    if (!allowed) return wanted.audio ? ask({audio: wanted.audio}) : Promise.reject(new DOMException('No camera', 'NotAllowedError'));
    var both = Object.assign({}, wanted, {video: Object.assign({}, typeof wanted.video === 'object' ? wanted.video : {}, {deviceId: undefined, facingMode: side})});
    return ask(both).then(function (stream) {
      stream.getVideoTracks().forEach(keep);
      return stream;
    });
  };

  var replace = RTCRtpSender.prototype.replaceTrack;
  RTCRtpSender.prototype.replaceTrack = function (track) {
    return replace.call(this, camera && track === camera.page ? camera.on : track);
  };

  function live(track) { return track && track.kind === 'video' && track.readyState === 'live' && track.enabled && !track.muted; }

  function tracks(of) {
    var found = [];
    (window.orbitCalls || []).forEach(function (call) {
      if (call.connectionState !== 'closed') call[of]().forEach(function (one) { if (live(one.track)) found.push(one.track); });
    });
    return found[found.length - 1] || null;
  }

  var ground, theirs, mine, last = null, lastAt = 0, edges = [0, 0], corner = [1, 0], held = null;

  function picture() {
    var one = document.createElement('video');
    one.autoplay = one.muted = one.playsInline = true;
    one.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;object-fit:cover;display:none';
    ground.appendChild(one);
    return one;
  }

  function build() {
    if (ground && ground.isConnected) return true;
    if (!document.body) return false;
    ground = document.createElement('div');
    ground.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#000;overflow:hidden;display:none;touch-action:none;-webkit-tap-highlight-color:transparent';
    theirs = picture();
    mine = picture();
    theirs.addEventListener('resize', fit);
    mine.addEventListener('pointerdown', function (event) {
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
      mine.addEventListener(end, function () {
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
  function mirrored() { return side === 'user' ? ' scaleX(-1)' : ''; }

  // One's own picture is small in a corner, or all there is until the other person's comes.
  function place(moves) {
    if (!mine) return;
    var tall = mine.videoHeight >= mine.videoWidth, w = tall ? 104 : 139, h = tall ? 139 : 104, style = mine.style;
    style.transition = moves ? 'transform .15s ease-out' : '';
    if (!small()) { style.width = style.height = '100%'; style.left = style.top = '0'; style.borderRadius = '0'; style.transform = mirrored(); return; }
    style.width = w + 'px';
    style.height = h + 'px';
    style.right = style.bottom = 'auto';
    style.borderRadius = '16px';
    var left = corner[0] ? innerWidth - w - 16 : 16, top = corner[1] ? innerHeight - edges[1] - h - 16 : edges[0] + 16;
    // From where it is to where it belongs, without a jump.
    if (moves) {
      var was = mine.getBoundingClientRect();
      style.left = left + 'px';
      style.top = top + 'px';
      style.transition = 'none';
      style.transform = 'translate(' + (was.left - left) + 'px,' + (was.top - top) + 'px)' + mirrored();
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
    var wide = theirs.videoWidth / Math.max(1, theirs.videoHeight), screen = innerWidth / innerHeight;
    theirs.style.objectFit = Math.max(wide / screen, screen / wide) > 1.8 ? 'contain' : 'cover';
  }

  window.orbitVideo = {
    // Whether the app may use the camera.
    allow: function (yes) { allowed = yes; },
    // The heights at the top and the bottom that the app draws over.
    edges: function (top, bottom) {
      if (edges[0] === top && edges[1] === bottom) return;
      edges = [top, bottom];
      if (ground && !held) place(true);
    },
    // To the other camera. The first goes off before, since many phones open only one.
    flip: function () {
      if (!camera || !live(camera.on)) return;
      var kept = camera, was = kept.on;
      side = side === 'user' ? 'environment' : 'user';
      if (was === kept.page) MediaStreamTrack.prototype.stop.call(was); else was.stop();
      var use = function (stream) {
        var next = stream.getVideoTracks()[0];
        next.enabled = kept.page.enabled;
        (window.orbitCalls || []).forEach(function (call) {
          call.getSenders().forEach(function (sender) { if (sender.track === was) replace.call(sender, next); });
        });
        kept.on = next;
      };
      open().then(use, function () {
        side = side === 'user' ? 'environment' : 'user';
        return open().then(use);
      });
    },
    // Brings the pictures up to date and says which there are.
    look: function () {
      if (!build()) return {};
      var other = tracks('getReceivers'), own = tracks('getSenders');
      if (!own && camera && live(camera.on)) own = camera.on;
      // On a poor connection it stops for a moment, over which nothing should jump about.
      if (other) { last = other; lastAt = Date.now(); } else if (last && last.readyState === 'live' && Date.now() - lastAt < 1500) other = last;
      var changed = show(theirs, other);
      changed = show(mine, own) || changed;
      if (!held && (changed || mine.videoWidth !== mine.orbitWidth)) { mine.orbitWidth = mine.videoWidth; place(false); }
      ground.style.display = small() || own ? 'block' : 'none';
      return {theirs: small(), mine: !!own};
    }
  };
})();
