package io.github.ducanhdz208.orbit.call

/**
 * Pages that stand in for Facebook's, for trying out how CallBrowser gets along with one that is late, off, covered or stubborn. The
 * [ways] are words with spaces between them: `late` its scripts come after four seconds, `off` its button is off for as long again, `finger` it
 * only takes real touches, `question` something lies over it, `deaf` it never takes anything, `silent` nobody answers, `slow` it connects late,
 * `eager` it wants the microphone before anybody has called, `web` it leads to Facebook's other address first. Where the
 * page of a call is `deaf` that of the chat can still make one, and with `lost` neither does.
 */
object Stand {
    fun page(ways: String, incoming: Boolean, chat: Boolean): String {
        if (chat && !incoming) return chat(page(if ("lost" in ways) ways else ways.replace("deaf", ""), incoming = false, chat = false), late = "late" in ways)
        if ("web" in ways) return "<!DOCTYPE html><body><script>console.log('stand: goes to the other address');location.replace('https://web.facebook.com/groupcall/ROOM:/?call_id=1&has_video=false')</script>"
        val script = "var ways='${ways.filter { it.isLetter() || it == ' ' }}';$SCRIPT"
        val call = "<!DOCTYPE html><html lang=vi><link rel=icon href='data:,'><meta name=viewport content='width=device-width'><body style='background:#222;color:#fff'>$BODY<script>$script</script>"
        if (!incoming) return call
        return "<!DOCTYPE html><html lang=en><link rel=icon href='data:,'><body><button>Accept</button><div id=ring></div><script>var call=atob('${java.util.Base64.getEncoder().encodeToString(call.toByteArray())}');" +
            "setTimeout(function(){ring.innerHTML='<div role=dialog><div role=button aria-label=Decline>x</div><div role=button aria-label=Accept id=yes>v</div></div>';" +
            "setTimeout(function(){yes.onclick=function(){ring.innerHTML='';var w=window.open('');w.document.write(call);w.document.close()}},${if ("late" in ways) 4_000 else 0})},2500)</script>"
    }

    /** Messenger's own page of a chat, from which [call] opens in a window. */
    private fun chat(call: String, late: Boolean) = "<!DOCTYPE html><html lang=en><link rel=icon href='data:,'><body><div role=button aria-label='Start a voice call' id=dial>c</div>" +
        "<div role=button aria-label='Start a video call' id=film>v</div><button>Audio call</button><script>console.log('stand: the chat is there');var call=atob('${java.util.Base64.getEncoder().encodeToString(call.toByteArray())}');" +
        "setTimeout(function(){[dial,film].forEach(function(b){b.__reactFiber={};b.onclick=function(){console.log('stand: the chat calls');var w=window.open('');w.document.write(call);w.document.close()}})},${if (late) 4_000 else 300})</script>"

    private const val BODY = "<audio id=tune loop src='data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YQAAAAA='></audio><p>Ready to call?</p><div style='height:500px'></div>" +
        "<div id=place><div role=button aria-label='Start call' id=go style='background:#2a4;padding:20px;width:200px'>Start call</div></div>"

    private const val SCRIPT = """
var go = document.getElementById('go'), place = document.getElementById('place'), rung = 0;
function has(way) { return ways.split(' ').indexOf(way) >= 0; }
function ring() {
  console.log('stand: rings ' + ++rung);
  go.setAttribute('aria-disabled', 'true');
  navigator.mediaDevices.getUserMedia({audio: true}).then(function (mic) {
    setTimeout(function () {
      place.innerHTML = '<div role=button aria-label="End call" id=bye>End</div><div role=button aria-label="Mute mic" id=mute>Mute</div>';
      document.getElementById('tune').play();
      bye.onclick = function () { console.log('stand: ended by Orbit'); over('Call ended'); };
      mute.onclick = function () { mute.setAttribute('aria-label', /^mute/i.test(mute.getAttribute('aria-label')) ? 'Unmute mic' : 'Mute mic'); };
      if (has('silent')) return setTimeout(function () { over('No answer'); }, 6000);
      setTimeout(function () { talk(mic); }, 5000);
    }, has('slow') ? 12000 : 700);
  }, function (e) { console.log('stand: no microphone ' + e.name); go.removeAttribute('aria-disabled'); });
}
var a, b;
function talk(mic) {
  a = new RTCPeerConnection(); b = new RTCPeerConnection();
  a.onicecandidate = function (e) { b.addIceCandidate(e.candidate); };
  b.onicecandidate = function (e) { a.addIceCandidate(e.candidate); };
  mic.getTracks().forEach(function (t) { a.addTrack(t, mic); });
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
  if (!has('deaf')) go.addEventListener('click', function (e) {
    console.log('stand: click, real: ' + e.isTrusted);
    if (go.getAttribute('aria-disabled') || has('finger') && !e.isTrusted || has('question') && document.querySelector('[role=dialog]')) return;
    ring();
  });
}
navigator.permissions.query({name: 'microphone'}).then(function (p) { console.log('stand: microphone is ' + p.state + ', brands ' + JSON.stringify(navigator.userAgentData || null) + ', width ' + innerWidth); });
if (has('eager')) navigator.mediaDevices.getUserMedia({audio: true}).then(function () { console.log('stand: the early microphone came'); }, function (e) { console.log('stand: the early microphone did not come, ' + e.name); });
setTimeout(wake, has('late') ? 4000 : 0);
"""
}
