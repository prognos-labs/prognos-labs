/* Early registration landing. Countdown to cutoff, then reload.
   Server serves the main site at and after cutoff. */
(function () {
  var cutoff = new Date('2026-12-24T00:00:00+01:00').getTime();
  var form = document.getElementById('earlyForm');
  if (!form) return;
  var btn = document.getElementById('earlyBtn');
  var msg = document.getElementById('earlyMsg');
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function tick() {
    var s = Math.floor((cutoff - Date.now()) / 1000);
    if (s <= 0) { window.location.reload(); return; }
    document.getElementById('earlyD').textContent = pad(Math.floor(s / 86400));
    document.getElementById('earlyH').textContent = pad(Math.floor(s % 86400 / 3600));
    document.getElementById('earlyM').textContent = pad(Math.floor(s % 3600 / 60));
    document.getElementById('earlyS').textContent = pad(s % 60);
  }
  tick();
  setInterval(tick, 1000);
  function show(text, ok) {
    msg.textContent = text;
    msg.className = 'msg ' + (ok ? 'ok' : 'err');
    msg.style.display = 'block';
  }
  form.addEventListener('submit', function (e) {
    e.preventDefault();
    var email = document.getElementById('earlyEmail').value.trim();
    var wallet = document.getElementById('earlyWallet').value.trim();
    if (!email) { show('Enter a valid email.', false); return; }
    if (!wallet) { show('Enter a valid wallet.', false); return; }
    btn.disabled = true;
    btn.textContent = 'Registering';
    fetch('api.php?action=early_register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: email, wallet: wallet })
    }).then(function (r) {
      return r.json().then(function (d) { return { ok: r.ok, d: d }; });
    }).then(function (res) {
      if (res.ok && res.d && res.d.ok) {
        form.innerHTML = '<p class="msg ok" style="display:block;font-size:20px">Thanks for registering.</p><p class="note" style="text-align:left">You are on the list. We will email you first.</p>';
      } else {
        btn.disabled = false;
        btn.textContent = 'Register for your merry gift';
        show((res.d && res.d.error) || 'Could not register. Try again.', false);
      }
    }).catch(function () {
      btn.disabled = false;
      btn.textContent = 'Register for your merry gift';
      show('Could not register. Try again.', false);
    });
  });
})();
