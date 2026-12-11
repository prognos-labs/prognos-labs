<?php
/* Early registration landing gate.
 * Before 2026-12-24 00:00 Africa/Lagos: serve only the
 * registration page. Main site HTML is not sent.
 * At and after cutoff: serve the main site. Registration
 * stays closed in api.php. No manual switch. */
$cutoff = strtotime('2026-12-24T00:00:00+01:00');
header('Cache-Control: no-cache, must-revalidate');
header('Content-Type: text/html; charset=utf-8');
if (time() >= $cutoff) {
    $html = file_get_contents(__DIR__ . '/index.html');
    $html = str_replace('<html lang="en">', '<html lang="en" class="early-done">', $html);
    echo $html;
    exit;
}
?>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Prognos Labs</title>
<meta name="description" content="Prognos Labs. Trade the question. Crypto and sports. By voice." />
<style>
*{box-sizing:border-box}
body{margin:0;background:#F5F2EB;color:#111111;font-family:Inter,system-ui,-apple-system,"Segoe UI",sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px 16px}
.card{background:#111111;color:#ffffff;border-radius:20px;padding:32px;max-width:720px;width:100%}
.brand{font-weight:800;font-size:20px;margin:0 0 24px}
.pill{display:inline-block;background:#C8F542;color:#111111;font-weight:800;font-size:11px;letter-spacing:.08em;padding:6px 10px;border-radius:999px}
h1{font-size:40px;line-height:1.05;margin:16px 0 8px;letter-spacing:-.02em}
.sub{color:#dddddd;margin:0 0 20px;font-size:16px}
.count{display:flex;gap:10px;flex-wrap:wrap;margin:0 0 20px}
.count div{background:#1c1c1c;border:1px solid #333333;border-radius:12px;padding:10px 14px;min-width:72px;text-align:center}
.count b{display:block;font-size:26px;color:#C8F542;line-height:1}
.count span{display:block;font-size:11px;letter-spacing:.08em;color:#bbbbbb;margin-top:6px}
form{display:grid;grid-template-columns:1fr 1fr;gap:14px}
label{font-size:12px;font-weight:700;letter-spacing:.06em;display:block}
input{box-sizing:border-box;width:100%;padding:14px;border-radius:10px;border:0;margin-top:6px;font-size:16px;font-family:inherit}
.btn{grid-column:1/-1;background:#C8F542;color:#111111;border:0;border-radius:10px;padding:15px;font-weight:800;font-size:16px;cursor:pointer;font-family:inherit}
.btn:disabled{background:#444444;color:#bbbbbb;cursor:not-allowed}
.note{grid-column:1/-1;color:#aaaaaa;font-size:12px;text-align:center;margin:0}
.msg{grid-column:1/-1;margin:0;font-weight:700;display:none}
.msg.ok{color:#C8F542}
.msg.err{color:#ff8a80}
@media(max-width:640px){.card{padding:22px}h1{font-size:30px}form{grid-template-columns:1fr}.count div{min-width:60px;flex:1}}
</style>
</head>
<body>
<main class="card">
<p class="brand">Prognos Labs</p>
<span class="pill">MERRY CHRISTMAS</span>
<h1>Trade the question.</h1>
<p class="sub">Crypto and sports. By voice.</p>
<div class="count" aria-label="Time left to register">
<div><b id="earlyD">0</b><span>DAYS</span></div>
<div><b id="earlyH">0</b><span>HOURS</span></div>
<div><b id="earlyM">0</b><span>MINUTES</span></div>
<div><b id="earlyS">0</b><span>SECONDS</span></div>
</div>
<form id="earlyForm" novalidate>
<label>EMAIL<input type="email" id="earlyEmail" placeholder="you@email.com" autocomplete="email" required /></label>
<label>WALLET<input type="text" id="earlyWallet" placeholder="0x..." autocomplete="off" spellcheck="false" required /></label>
<button type="submit" class="btn" id="earlyBtn">Register for your merry gift</button>
<p class="msg" id="earlyMsg" role="status"></p>
<p class="note">No deposit. No trade yet.</p>
</form>
<noscript><p class="note">Enable JavaScript to register.</p></noscript>
</main>
<script src="/early.js?v=merrygift20261211"></script>
</body>
</html>
