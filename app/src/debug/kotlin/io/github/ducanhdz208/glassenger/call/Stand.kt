package io.github.ducanhdz208.glassenger.call

/**
 * Pages that stand in for Facebook's, for trying out how CallBrowser gets along with one that is late, off, covered or stubborn. The
 * [ways] are words with spaces between them: `late` its scripts come after four seconds, `off` its button is off for as long again, `finger` it
 * only takes real touches, `question` something lies over it, `deaf` it never takes anything, `silent` nobody answers, `declines` the other one says no after
 * three seconds, `leaves` the other one hangs up after four, `slow` it connects late, `lags` its switches show half a second late what they do, `lapses` a ring
 * is answered elsewhere after three seconds,
 * `eager` it wants the microphone before anybody has called, `moans` it complains when it is pressed for nothing. Where the
 * page of a call is `deaf` that of the chat can still make one, and with `lost` neither does. `shy` a call works only once the chat was open, which has no button.
 * A ring that names its room (see [listenForTries]) has a page for that too, which lets in at once: with `shut` it has no button, with `stuck` nothing comes of
 * pressing it, and with `selfish` it goes in by itself, before anybody has answered.
 * A video call has the camera of the phone and somebody made up who moves. The log says how many pictures of each went through, and `blinks` turns the camera off
 * while the page is out of sight, `misses` loses the first press that should turn it on again, and `dark` begins with its button at off although it has the camera.
 */
object Stand {
    fun page(ways: String, incoming: Boolean, chat: Boolean, video: Boolean = false): String {
        if (chat && !incoming) return chat(page(if ("lost" in ways) ways else ways.replace("deaf", ""), incoming = false, chat = false, video), late = "late" in ways, shy = "shy" in ways)
        val room = incoming && !chat
        val script = "var ways='${(if (room) "$ways room" else ways).filter { it.isLetter() || it == ' ' }}',film=$video;$SCRIPT"
        val call = "<!DOCTYPE html><html lang=vi><link rel=icon href='data:,'><meta name=viewport content='width=device-width'><body style='background:#222;color:#fff'>$BODY<script>$script</script>"
        if (!incoming || room) return call
        return "<!DOCTYPE html><html lang=en><link rel=icon href='data:,'><body><button>Accept</button><div id=ring></div><script>new BroadcastChannel('stand').onmessage=function(){console.log('stand: the ring is answered');ring.innerHTML=''};var call=atob('${java.util.Base64.getEncoder().encodeToString(call.toByteArray())}');" +
            "setTimeout(function(){ring.innerHTML='<div role=dialog><div role=button aria-label=Decline onclick=\"console.log(&quot;stand: Glassenger declined&quot;);ring.innerHTML=&quot;&quot;\">x</div><div role=button aria-label=Accept id=yes>v</div></div>';" +
            "setTimeout(function(){yes.__reactFiber={};yes.onclick=function(){ring.innerHTML='';var w=window.open('');w.document.write(call);w.document.close()}},${if ("late" in ways) 4_000 else 0})${if ("lapses" in ways) ";setTimeout(function(){ring.innerHTML=''},3000)" else ""}},2500)</script>"
    }

    /** Messenger's own page of a chat, from which [call] opens in a window. */
    private fun chat(call: String, late: Boolean, shy: Boolean) = if (shy) "<!DOCTYPE html><html lang=en><link rel=icon href='data:,'><body><button aria-label='Continue'>c</button><button aria-label='Mia Parker'>m</button><button aria-label='Search chats'>s</button><script>console.log('stand: the chat has no button');localStorage.known='1'</script>" else "<!DOCTYPE html><html lang=en><link rel=icon href='data:,'><body><div role=button aria-label='Start a voice call' id=dial>c</div>" +
        "<div role=button aria-label='Start a video call' id=film>v</div><button>Audio call</button><script>console.log('stand: the chat is there');var call=atob('${java.util.Base64.getEncoder().encodeToString(call.toByteArray())}');" +
        "setTimeout(function(){[dial,film].forEach(function(b){b.__reactFiber={};b.onclick=function(){console.log('stand: the chat calls');var w=window.open('');w.document.write(call);w.document.close()}})},${if (late) 4_000 else 300})</script>"

    /** A low tone, unlike Glassenger's own. */
    private fun wav(): ByteArray {
        val length = 12_000
        val head = java.nio.ByteBuffer.allocate(44 + length).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        head.put("RIFF".toByteArray()).putInt(36 + length).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(8_000).putShort(1).putShort(8).put("data".toByteArray()).putInt(length)
        repeat(length) { head.put((128 + 60 * kotlin.math.sin(it * 0.2)).toInt().toByte()) }
        return head.array()
    }

    private val BODY = "<audio id=tune loop src='data:audio/wav;base64,${java.util.Base64.getEncoder().encodeToString(wav())}'></audio><p>Ready to call?</p><div style='height:500px'></div>" +
        "<div id=place><div role=button aria-label='Start call' id=go style='background:#2a4;padding:20px;width:200px'>Start call</div></div>"

    private const val SCRIPT = """
var go = document.getElementById('go'), place = document.getElementById('place'), rung = 0;
function has(way) { return ways.split(' ').indexOf(way) >= 0; }
function ring() {
  console.log('stand: ' + (has('room') ? 'the room is entered ' : 'rings ') + ++rung);
  if (has('room') && has('stuck')) return place.innerHTML = '<div role=button aria-label="End call">End</div>';
  go.setAttribute('aria-disabled', 'true');
  navigator.mediaDevices.getUserMedia({audio: true, video: film}).then(function (mic) {
    eye = !has('dark') && mic.getVideoTracks()[0] || null;
    setTimeout(function () {
      place.innerHTML = '<div role=button aria-label="End call" id=bye>End</div><div role=button aria-label="Mute mic" id=mute>Mute</div><div role=button id=see>Camera</div>';
      name();
      see.onclick = function () { if (!eye && has('misses') && !missed) { missed = true; return console.log('stand: the camera button missed a press'); } turn(!eye); };
      document.getElementById('tune').play();
      bye.onclick = function () { console.log('stand: ended by Glassenger'); over('Call ended'); };
      mute.onclick = function () {
        var on = /^mute/i.test(mute.getAttribute('aria-label'));
        console.log('stand: microphone ' + (on ? 'off' : 'on'));
        setTimeout(function () { mute.setAttribute('aria-label', on ? 'Unmute mic' : 'Mute mic'); }, has('lags') ? 500 : 0);
      };
      if (has('silent')) return setTimeout(function () { over('No answer'); }, 6000);
      if (has('declines')) return setTimeout(function () { console.log('stand: declined over there'); over('No answer'); }, 3000);
      if (has('leaves')) setTimeout(function () { console.log('stand: hung up over there'); over('Call ended'); }, 9000);
      setTimeout(function () { talk(mic); }, has('room') ? 500 : 5000);
    }, has('slow') ? 12000 : 700);
  }, function (e) { console.log('stand: no microphone ' + e.name); go.removeAttribute('aria-disabled'); });
}
var a, b, missed = false, eye = null, seen = null, sent = 0, got = 0;
function name() { see.setAttribute('aria-label', eye ? 'Turn off camera' : 'Turn on camera'); }
function turn(on) {
  console.log('stand: camera ' + (on ? 'on' : 'off'));
  if (!on) {
    if (eye) { eye.enabled = false; eye.stop(); }
    eye = null;
    if (seen) seen.replaceTrack(null);
    return name();
  }
  navigator.mediaDevices.getUserMedia({video: true}).then(function (more) { eye = more.getVideoTracks()[0]; if (seen) seen.replaceTrack(eye); name(); }, function (e) { console.log('stand: no camera ' + e.name); });
}
document.addEventListener('visibilitychange', function () {
  console.log('stand: the page is ' + document.visibilityState);
  if (has('blinks') && a) turn(!document.hidden);
});
// Somebody who moves, so that a picture that stands still is seen at once.
function somebody() {
  var ground = document.createElement('canvas'), pen = ground.getContext('2d'), n = 0;
  ground.width = 480; ground.height = 640;
  setInterval(function () {
    n++;
    pen.fillStyle = 'hsl(' + (n * 2 % 360) + ',55%,42%)'; pen.fillRect(0, 0, 480, 640);
    pen.fillStyle = '#fff'; pen.beginPath(); pen.arc(240 + 90 * Math.sin(n / 12), 250, 90, 0, 7); pen.fill(); pen.fillRect(110 + 90 * Math.sin(n / 12), 380, 260, 260);
    pen.fillStyle = '#000'; pen.font = '56px sans-serif'; pen.fillText(n, 200, 480);
  }, 50);
  return ground.captureStream(20).getVideoTracks()[0];
}
function count() {
  a.getStats().then(function (all) {
    var out = 0, into = 0;
    all.forEach(function (one) { if (one.kind === 'video' && one.type === 'outbound-rtp') out += one.framesSent || 0; if (one.kind === 'video' && one.type === 'inbound-rtp') into += one.framesReceived || 0; });
    console.log('stand: pictures sent ' + (out - sent) + ', got ' + (into - got) + ', ' + document.visibilityState + ', ' + innerWidth + ' x ' + innerHeight);
    sent = out; got = into;
  });
}
function talk(mic) {
  // The other end is not one of the page's own connections.
  a = new RTCPeerConnection(); b = new ((Object.getPrototypeOf(RTCPeerConnection).prototype || {}).createOffer ? Object.getPrototypeOf(RTCPeerConnection) : RTCPeerConnection)();
  if (film) {
    seen = a.addTransceiver('video', {direction: 'sendrecv'}).sender;
    seen.replaceTrack(eye);
    var them = somebody();
    b.ontrack = function (e) { if (e.track.kind === 'video') { e.transceiver.direction = 'sendrecv'; e.transceiver.sender.replaceTrack(them); } };
    setInterval(count, 2000);
  }
  a.onicecandidate = function (e) { b.addIceCandidate(e.candidate); };
  b.onicecandidate = function (e) { a.addIceCandidate(e.candidate); };
  mic.getAudioTracks().forEach(function (t) { a.addTrack(t, mic); });
  if (has('room')) {
    a.createDataChannel('x');
    a.onconnectionstatechange = function () {
      console.log('stand: the room is ' + a.connectionState);
      if (a.connectionState === 'connected') new BroadcastChannel('stand').postMessage('in');
    };
  }
  a.createOffer().then(function (o) { return a.setLocalDescription(o); }).then(function () { return b.setRemoteDescription(a.localDescription); })
    .then(function () { return b.createAnswer(); }).then(function (o) { return b.setLocalDescription(o); }).then(function () { return a.setRemoteDescription(b.localDescription); });
}
function over(why) {
  if (a) { a.close(); b.close(); }
  place.innerHTML = '<p>' + why + '</p><div role=button aria-label=Redial>Redial</div>';
}
function wake() {
  go.__reactFiber = {};
  if (has('off')) { go.setAttribute('aria-disabled', 'true'); setTimeout(function () { go.removeAttribute('aria-disabled'); ready(); }, 4000); } else ready();
}
function ready() {
  if (has('question')) {
    var box = document.createElement('div');
    box.innerHTML = '<div role=dialog style="position:fixed;inset:0;background:#555">Say something<div role=button aria-label=Close id=shut>x</div></div>';
    document.body.appendChild(box);
    shut.onclick = function () { console.log('stand: question gone'); box.remove(); };
  }
  var shy = has('shy') && localStorage.known !== '1';
  if (has('moans') && (shy || has('deaf'))) go.addEventListener('click', function () { console.error('ErrorUtils caught an error: Could not find thread for Mia Pham 100012345678901 in ZenonCallsManager, code 1357'); });
  if (!has('deaf') && !shy) go.addEventListener('click', function (e) {
    console.log('stand: click, real: ' + e.isTrusted);
    if (go.getAttribute('aria-disabled') || has('finger') && !e.isTrusted || has('question') && document.querySelector('[role=dialog]')) return;
    ring();
  });
}
navigator.permissions.query({name: 'microphone'}).then(function (p) { console.log('stand: microphone is ' + p.state + ', brands ' + JSON.stringify(navigator.userAgentData || null) + ', width ' + innerWidth); });
if (has('eager')) navigator.mediaDevices.getUserMedia({audio: true}).then(function () { console.log('stand: the early microphone came'); }, function (e) { console.log('stand: the early microphone did not come, ' + e.name); });
if (has('room') && has('shut')) place.innerHTML = '';
else if (has('room') && has('selfish')) {
  console.log('stand: the room lets itself in');
  place.innerHTML = '<div role=button aria-label="End call">End</div><div role=button aria-label="Mute mic">Mute</div>';
  setTimeout(function () { talk(new MediaStream()); }, 500);
} else setTimeout(wake, has('late') ? 4000 : 0);
"""
}
