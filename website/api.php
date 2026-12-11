<?php
ini_set('display_errors', '0');
/* Only GET and POST are part of this API. Everything else is refused. */
if (!in_array($_SERVER['REQUEST_METHOD'], array('GET', 'POST'), true)) {
    http_response_code(405);
    header('Content-Type: application/json');
    echo json_encode(array('error' => 'Method not allowed.'));
    exit;
}
/*
 * Server-side proxy to the public market data API. The browser
 * cannot fetch it directly (no CORS origin header on the replies),
 * so this file fetches it server-side and hands JSON to the
 * frontend on the same domain.
 *
 * The public market endpoints need no key. The wallet-scoped
 * trading endpoints use a broker key and secret held server-side
 * in a config file outside the web root; the secret is never
 * logged or returned. Responses are cached on disk for 30 seconds, news
 * for 5 minutes. Learning lives in cache/learning-state.json,
 * cache/learning-samples.json and cache/learning.jsonl, all
 * denied to the web by cache/.htaccess.
 *
 * Verified under Apache 2.4 on the sandbox (21 Nov 2026): every state
 * file in cache/ (learning.jsonl, sessions.jsonl, linked-wallets.jsonl,
 * link-nonces.jsonl, history.json, price caches) returns 403 and only
 * the placeholder index.html is served. Still to confirm on the live
 * host. Note the PHP built-in server (php -S) ignores .htaccess, so
 * never serve this folder with php -S outside a sandbox.
 */

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');

$BASE = 'https://api.dexbuilder.com';
$CACHE_DIR = __DIR__ . '/cache';
$CACHE_TTL = 30; // seconds
$SPORTS_TTL = 120; // seconds, sports events and markets
$SPORTS_UPSTREAM_TIMEOUT = 12; // seconds, inside the client 15s abort; esports and soccer need it at limit 20
$SPORTS_REFRESH_FAIL_BACKOFF = 120; // seconds, circuit breaker after a failed refresh
$NEWS_TTL = 300; // seconds
$MARKETS_MAX_CACHE_AGE = 5400; // 90 minutes, named constant: 5M/15M markets, a day-old cache is never current
$MARKETS_HEALTHY_MIN = 20; // healthy live list minimum count
$MARKETS_LIVE_GRACE_SECS = 120; // seconds past end_date an item still counts as live
$HISTORY_FILE = __DIR__ . '/cache/history.json';
$HISTORY_MAX_AGE = 1800; // seconds kept (30 minutes)
$HISTORY_MAX_SNAPS = 40;
$HISTORY_MIN_GAP = 60; // seconds between snapshots
$UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36';

function fail($msg, $code = 502) {
    http_response_code($code);
    echo json_encode(array('error' => $msg));
    exit;
}

function cache_path($url) {
    global $CACHE_DIR;
    return $CACHE_DIR . '/' . md5($url) . '.json';
}

function cache_get_ttl($url, $ttl) {
    $p = cache_path($url);
    if (!is_file($p)) return null;
    if (time() - filemtime($p) > $ttl) return null;
    $body = file_get_contents($p);
    if ($body === false || $body === '') return null;
    return $body;
}

function cache_get($url) {
    global $CACHE_TTL;
    return cache_get_ttl($url, $CACHE_TTL);
}

function cache_get_stale($url) {
    $p = cache_path($url);
    if (!is_file($p)) return null;
    $body = file_get_contents($p);
    if ($body === false || $body === '') return null;
    return $body;
}

function cache_put($url, $body) {
    global $CACHE_DIR;
    if (!is_dir($CACHE_DIR)) {
        @mkdir($CACHE_DIR, 0755, true);
    }
    if (is_dir($CACHE_DIR) && is_writable($CACHE_DIR)) {
        @file_put_contents(cache_path($url), $body, LOCK_EX);
    }
    prune_cache();
}

/* prune price and response caches older than a day, temp files older than an hour. at most once an hour (marker file). learning, history and the placeholder page are never touched. */
function prune_cache() {
    global $CACHE_DIR;
    if (!is_dir($CACHE_DIR)) return;
    $marker = $CACHE_DIR . '/.prune-last';
    $now = time();
    $last = is_file($marker) ? (int) @file_get_contents($marker) : 0;
    if ($now - $last < 3600) return;
    @file_put_contents($marker, (string) $now, LOCK_EX);
    $cut = $now - 86400;
    $cutTmp = $now - 3600;
    $files = @scandir($CACHE_DIR);
    if (!is_array($files)) return;
    foreach ($files as $f) {
        if ($f === '.' || $f === '..') continue;
        $p = $CACHE_DIR . '/' . $f;
        if (!is_file($p)) continue;
        if (preg_match('/^price-[0-9a-f]{32}\.json$/', $f) || preg_match('/^[0-9a-f]{32}\.json$/', $f)) {
            if (@filemtime($p) < $cut) @unlink($p);
        } elseif (strpos($f, '.tmp.') !== false) {
            if (@filemtime($p) < $cutTmp) @unlink($p);
        }
    }
}

/* fetch several urls at once; bodies come back in the same order, null where one failed. the ticker used to take seconds on a cold cache with eight sequential calls. */
function upstream_get_multi($urls, $accept = 'application/json') {
    global $UA;
    $mh = curl_multi_init();
    $chs = array();
    foreach ($urls as $i => $url) {
        $ch = curl_init($url);
        curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
        curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
        curl_setopt($ch, CURLOPT_MAXREDIRS, 3);
        curl_setopt($ch, CURLOPT_TIMEOUT, 15);
        curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 8);
        curl_setopt($ch, CURLOPT_USERAGENT, $UA);
        curl_setopt($ch, CURLOPT_HTTPHEADER, array('Accept: ' . $accept));
        curl_setopt($ch, CURLOPT_ENCODING, '');
        curl_multi_add_handle($mh, $ch);
        $chs[$i] = $ch;
    }
    $running = null;
    do {
        $mrc = curl_multi_exec($mh, $running);
        if ($running) curl_multi_select($mh, 1);
    } while ($running && $mrc === CURLM_OK);
    $out = array();
    foreach ($chs as $i => $ch) {
        $body = curl_multi_getcontent($ch);
        $code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $out[$i] = ($body !== false && $body !== '' && $code >= 200 && $code < 300) ? $body : null;
        curl_multi_remove_handle($mh, $ch);
        }
    curl_multi_close($mh);
    return $out;
}

function upstream_get($url, $accept = 'application/json', $timeout = 15) {
    global $UA;
    /* Reuse one handle so sequential page walks keep the
     * connection alive. Reset every option on each call. */
    static $ch = null;
    if ($ch === null) $ch = curl_init();
    curl_reset($ch);
    curl_setopt($ch, CURLOPT_URL, $url);
    curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
    curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
    curl_setopt($ch, CURLOPT_MAXREDIRS, 3);
    curl_setopt($ch, CURLOPT_TIMEOUT, $timeout);
    curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, min(8, $timeout));
    curl_setopt($ch, CURLOPT_USERAGENT, $UA);
    curl_setopt($ch, CURLOPT_HTTPHEADER, array('Accept: ' . $accept));
    curl_setopt($ch, CURLOPT_ENCODING, '');
    $body = curl_exec($ch);
    $err = curl_error($ch);
    $code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
    if ($body === false || $body === '') {
        return array(null, 'Upstream request failed' . ($err ? ': ' . $err : ''));
    }
    if ($code < 200 || $code >= 300) {
        return array(null, 'Upstream returned HTTP ' . $code);
    }
    return array($body, null);
}

/* through the 30-second cache. null when there is no fresh fetch and no stale copy. */
function fetch_body($url) {
    $hit = cache_get($url);
    if ($hit !== null) return $hit;
    list($body, $err) = upstream_get($url);
    if ($body !== null) {
        cache_put($url, $body);
        return $body;
    }
    return cache_get_stale($url);
}

function serve($url) {
    $body = fetch_body($url);
    if ($body !== null) {
        echo $body;
        return;
    }
    fail('Could not reach the market data service.');
}

function clean_id($v, $max = 120, $extra = '') {
    if (!is_string($v) || $v === '') return null;
    if (strlen($v) > $max) return null;
    /* $extra adds safe characters for values that need them: the
       pagination cursor is a JWT-style token and may carry = + and . */
    if (!preg_match('/^[A-Za-z0-9_\-' . preg_quote($extra, '/') . ']+$/', $v)) return null;
    return $v;
}

function clean_int($v, $def, $min, $max) {
    if ($v === null || $v === '') return $def;
    if (!preg_match('/^\d+$/', (string) $v)) return $def;
    $n = (int) $v;
    if ($n < $min) $n = $min;
    if ($n > $max) $n = $max;
    return $n;
}


/* Sports (DexBuilder public events and markets). Staging only.
   Cache files are separate from the crypto cache: sports-events*.json
   and sports-markets-<event_id>.json. Sports data is never written
   into cache/markets-live.json. TTL 30s, same as the crypto cache. */
function sports_event_id_ok($v) {
    /* Numeric DexBuilder event id only, for example ge_1542318.
       A slug such as ge_rl-flcn-geng-2026-12-12 is rejected: the
       upstream events and markets endpoints return NOT_FOUND or an
       empty list for a slug. */
    return is_string($v) && preg_match('/^ge_[0-9]+$/', $v) === 1;
}
function sports_cache_path($name) {
    global $CACHE_DIR;
    return $CACHE_DIR . '/' . $name;
}
function sports_cache_get($name, $ttl) {
    $p = sports_cache_path($name);
    if (!is_file($p)) return null;
    if (time() - filemtime($p) > $ttl) return null;
    $body = file_get_contents($p);
    if ($body === false || $body === '') return null;
    return $body;
}
function sports_cache_get_stale($name) {
    $p = sports_cache_path($name);
    if (!is_file($p)) return null;
    $body = file_get_contents($p);
    if ($body === false || $body === '') return null;
    return $body;
}
function sports_cache_put($name, $body) {
    global $CACHE_DIR;
    if (!is_dir($CACHE_DIR)) {
        @mkdir($CACHE_DIR, 0755, true);
    }
    if (!is_dir($CACHE_DIR) || !is_writable($CACHE_DIR)) return;
    /* Never replace a fuller cached list with an empty one. */
    $old = sports_cache_get_stale($name);
    if ($old !== null) {
        $oldD = json_decode($old, true);
        $newD = json_decode($body, true);
        if (is_array($oldD) && isset($oldD['items']) && is_array($oldD['items']) && count($oldD['items']) > 0 &&
            (!is_array($newD) || !isset($newD['items']) || !is_array($newD['items']) || count($newD['items']) === 0)) {
            return;
        }
    }
    $lockFh = @fopen($CACHE_DIR . '/' . $name . '.lock', 'c');
    if ($lockFh) {
        if (flock($lockFh, LOCK_EX)) {
            @file_put_contents(sports_cache_path($name), $body, LOCK_EX);
            flock($lockFh, LOCK_UN);
        }
        fclose($lockFh);
    } else {
        @file_put_contents(sports_cache_path($name), $body, LOCK_EX);
    }
    /* The cron warmer runs as root. Files it creates must stay
       writable by the web user, or the web refresh path breaks. */
    if (function_exists('posix_geteuid') && posix_geteuid() === 0) {
        @chown(sports_cache_path($name), 'www-data');
        @chgrp(sports_cache_path($name), 'www-data');
        @chown($CACHE_DIR . '/' . $name . '.lock', 'www-data');
        @chgrp($CACHE_DIR . '/' . $name . '.lock', 'www-data');
    }
}
/* Sports refresh circuit breaker. A failed refresh is remembered
   per cache file. While the failure is recent, no new upstream
   call is started for that file. Live requests are never queued
   behind a refresh. */
function sports_refresh_failed_recently($cacheName) {
    global $CACHE_DIR, $SPORTS_REFRESH_FAIL_BACKOFF;
    $p = $CACHE_DIR . '/' . $cacheName . '.fail';
    if (!is_file($p)) return false;
    return (time() - (int) filemtime($p)) < $SPORTS_REFRESH_FAIL_BACKOFF;
}
function sports_refresh_mark_failed($cacheName) {
    global $CACHE_DIR;
    @file_put_contents($CACHE_DIR . '/' . $cacheName . '.fail', (string) time(), LOCK_EX);
    if (function_exists('posix_geteuid') && posix_geteuid() === 0) {
        @chown($CACHE_DIR . '/' . $cacheName . '.fail', 'www-data');
        @chgrp($CACHE_DIR . '/' . $cacheName . '.fail', 'www-data');
    }
}
function sports_refresh_clear_failed($cacheName) {
    global $CACHE_DIR;
    @unlink($CACHE_DIR . '/' . $cacheName . '.fail');
}
function sports_load_high() {
    if (!function_exists('sys_getloadavg')) return false;
    $load = sys_getloadavg();
    return is_array($load) && isset($load[0]) && $load[0] > 6.0;
}
/* One upstream sports fetch, capped at 8 seconds. Stores on
   success. Returns true on success. */
function sports_refresh_now($url, $cacheName) {
    global $SPORTS_UPSTREAM_TIMEOUT;
    list($body, $err) = upstream_get($url, 'application/json', $SPORTS_UPSTREAM_TIMEOUT);
    if ($body !== null) {
        sports_cache_put($cacheName, $body);
        sports_refresh_clear_failed($cacheName);
        return true;
    }
    sports_refresh_mark_failed($cacheName);
    return false;
}
/* Stale-while-revalidate fallback. The stale copy is answered at
   once. The refresh runs after the response, single flight, and
   only when load is normal and no recent failure is recorded.
   It never blocks or degrades the live request. */
function sports_schedule_refresh($url, $cacheName) {
    global $CACHE_DIR;
    if (sports_load_high()) return;
    if (sports_refresh_failed_recently($cacheName)) return;
    $lockPath = $CACHE_DIR . '/' . $cacheName . '.refresh.lock';
    register_shutdown_function(function () use ($url, $cacheName, $lockPath) {
        if (function_exists('fastcgi_finish_request')) fastcgi_finish_request();
        $fh = @fopen($lockPath, 'c');
        if ($fh === false) return;
        if (!flock($fh, LOCK_EX | LOCK_NB)) { fclose($fh); return; }
        sports_refresh_now($url, $cacheName);
        flock($fh, LOCK_UN);
        fclose($fh);
    });
}
/* Returns array($body, $stale). Fresh cache inside 120 seconds is
   served at once. A stale copy is served at once and refreshed
   after the response. With no copy at all, one fetch capped at
   8 seconds runs in the request, so the answer, stale or error,
   lands inside the client 15 second abort. Null body means no
   fetch and no cached copy. */
function sports_fetch($url, $cacheName) {
    global $SPORTS_TTL;
    $hit = sports_cache_get($cacheName, $SPORTS_TTL);
    if ($hit !== null) return array($hit, false);
    $stale = sports_cache_get_stale($cacheName);
    if ($stale !== null) {
        sports_schedule_refresh($url, $cacheName);
        return array($stale, true);
    }
    if (sports_refresh_failed_recently($cacheName)) return array(null, false);
    if (sports_refresh_now($url, $cacheName)) {
        $fresh = sports_cache_get_stale($cacheName);
        if ($fresh !== null) return array($fresh, false);
    }
    return array(null, false);
}
/* Sports warmer, CLI cron only. Tags run one at a time, sports
   then esports, at the limit the client uses. Each fetch is
   capped at 8 seconds. The run is skipped when load is high.
   A tag is skipped when its cache is under 60 seconds old or a
   refresh failed recently, so a failing upstream is not hammered
   and live requests are never degraded. The cron line also holds
   a flock, so a second run never starts while one is running. */
function sports_warm_cli() {
    global $BASE, $CACHE_DIR;
    if (sports_load_high()) return 'skipped, load high';
    $tags = array('sports', 'esports');
    $done = array();
    $started = time();
    foreach ($tags as $tag) {
        if (time() - $started > 40) { $done[] = $tag . ':skipped-time-cap'; continue; }
        $cacheName = 'sports-events' . ($tag === 'sports' ? '' : '-' . $tag) . '-l100.json';
        $p = sports_cache_path($cacheName);
        if (is_file($p) && (time() - (int) filemtime($p)) < 60) { $done[] = $tag . ':fresh'; continue; }
        if (sports_refresh_failed_recently($cacheName)) { $done[] = $tag . ':backoff'; continue; }
        $upstreamLimit = ($tag === 'esports' || $tag === 'soccer') ? 20 : 100;
        $url = $BASE . '/api/v4/prediction/events?tag_slug=' . rawurlencode($tag) . '&limit=' . $upstreamLimit;
        $ok = sports_refresh_now($url, $cacheName);
        $done[] = $tag . ':' . ($ok ? 'stored' : 'failed');
    }
    return implode(' ', $done);
}

function num_or_null($v) {
    if ($v === null || $v === '' || !is_numeric($v)) return null;
    $n = (float) $v;
    return is_finite($n) ? $n : null;
}

function utf8_truncate($s, $max) {
    if (strlen($s) <= $max) return $s;
    $t = substr($s, 0, $max);
    while ($t !== '' && (ord(substr($t, -1)) & 0xC0) === 0x80) {
        $t = substr($t, 0, -1);
    }
    if ($t !== '') {
        $last = ord(substr($t, -1));
        if ($last >= 0xC0 && $last < 0xF8) $t = substr($t, 0, -1);
    }
    return $t;
}

/* price history */

function load_history() {
    global $HISTORY_FILE;
    if (!is_file($HISTORY_FILE)) return array('snapshots' => array());
    $raw = file_get_contents($HISTORY_FILE);
    if ($raw === false || $raw === '') return array('snapshots' => array());
    $d = json_decode($raw, true);
    if (!is_array($d) || !isset($d['snapshots']) || !is_array($d['snapshots'])) {
        return array('snapshots' => array());
    }
    return $d;
}

/* one snapshot a minute at most. {t, m: {id: [price, spread]}}, prices to 3 places. no quote, left out. */
function record_snapshot($body) {
    global $HISTORY_FILE, $HISTORY_MAX_AGE, $HISTORY_MAX_SNAPS, $HISTORY_MIN_GAP, $CACHE_DIR;
    $data = json_decode($body, true);
    if (!is_array($data) || empty($data['items']) || !is_array($data['items'])) return;
    $now = time();
    $hist = load_history();
    $snaps = $hist['snapshots'];
    if (!empty($snaps)) {
        $last = end($snaps);
        if (isset($last['t']) && ($now - (int) $last['t']) < $HISTORY_MIN_GAP) return;
    }
    $m = array();
    foreach ($data['items'] as $raw) {
        if (!isset($raw['market_id']) || $raw['market_id'] === '') continue;
        $bid = num_or_null(isset($raw['best_bid']) ? $raw['best_bid'] : null);
        $ask = num_or_null(isset($raw['best_ask']) ? $raw['best_ask'] : null);
        $last = num_or_null(isset($raw['last_trade_price']) ? $raw['last_trade_price'] : null);
        $p = null;
        if ($bid !== null && $ask !== null) $p = ($bid + $ask) / 2;
        elseif ($bid !== null) $p = $bid;
        elseif ($ask !== null) $p = $ask;
        elseif ($last !== null && $last > 0) $p = $last;
        if ($p === null) continue;
        $spread = ($bid !== null && $ask !== null) ? $ask - $bid : null;
        $m[(string) $raw['market_id']] = array(round($p, 3), $spread === null ? null : round($spread, 3));
    }
    if (empty($m)) return;
    $snaps[] = array('t' => $now, 'm' => $m);
    $cut = $now - $HISTORY_MAX_AGE;
    $snaps = array_values(array_filter($snaps, function ($s) use ($cut) {
        return isset($s['t']) && (int) $s['t'] >= $cut;
    }));
    if (count($snaps) > $HISTORY_MAX_SNAPS) {
        $snaps = array_slice($snaps, -$HISTORY_MAX_SNAPS);
    }
    if (!is_dir($CACHE_DIR)) {
        @mkdir($CACHE_DIR, 0755, true);
    }
    /* temp file + rename, so a reader never sees half a file. */
    $tmp = $HISTORY_FILE . '.tmp.' . getmypid();
    if (@file_put_contents($tmp, json_encode(array('snapshots' => $snaps)), LOCK_EX) !== false) {
        @rename($tmp, $HISTORY_FILE);
    }
}

function action_watchdog() {
    global $BASE;
    $hist = load_history();
    $snaps = $hist['snapshots'];
    $now = time();
    /* baseline is the snapshot nearest 15 minutes ago, at least 10 minutes old. no baseline, nothing to compare. */
    $target = $now - 900;
    $base = null;
    foreach ($snaps as $s) {
        if (!isset($s['t']) || (int) $s['t'] > $now - 600) continue;
        if ($base === null || abs((int) $s['t'] - $target) < abs((int) $base['t'] - $target)) {
            $base = $s;
        }
    }
    $body = fetch_body($BASE . '/api/v4/prediction/markets?limit=100');
    if ($body === null) fail('Could not reach the market data service.');
    $data = json_decode($body, true);
    $items = (is_array($data) && isset($data['items']) && is_array($data['items'])) ? $data['items'] : array();
    $flags = array();
    $baselineAgeMin = null;
    if ($base !== null && isset($base['m']) && is_array($base['m'])) {
        $baselineAgeMin = (int) round(($now - (int) $base['t']) / 60);
        foreach ($items as $raw) {
            $id = isset($raw['market_id']) ? (string) $raw['market_id'] : '';
            if ($id === '' || !isset($base['m'][$id])) continue;
            $q = '';
            if (isset($raw['question'])) {
                if (is_array($raw['question']) && isset($raw['question']['en'])) $q = (string) $raw['question']['en'];
                elseif (is_string($raw['question'])) $q = $raw['question'];
            }
            $q = utf8_truncate($q, 300);
            $bid = num_or_null(isset($raw['best_bid']) ? $raw['best_bid'] : null);
            $ask = num_or_null(isset($raw['best_ask']) ? $raw['best_ask'] : null);
            $last = num_or_null(isset($raw['last_trade_price']) ? $raw['last_trade_price'] : null);
            $p = null;
            if ($bid !== null && $ask !== null) $p = ($bid + $ask) / 2;
            elseif ($bid !== null) $p = $bid;
            elseif ($ask !== null) $p = $ask;
            elseif ($last !== null && $last > 0) $p = $last;
            $spread = ($bid !== null && $ask !== null) ? $ask - $bid : null;
            $old = $base['m'][$id];
            $oldP = isset($old[0]) ? (float) $old[0] : null;
            $oldSpread = isset($old[1]) ? $old[1] : null;
            $oldSpread = $oldSpread === null ? null : (float) $oldSpread;
            $label0 = 'Up';
            if (isset($raw['outcomes'][0]['outcome'])) {
                $o0 = $raw['outcomes'][0]['outcome'];
                if (is_array($o0) && isset($o0['en'])) $label0 = (string) $o0['en'];
                elseif (is_string($o0)) $label0 = $o0;
            }
            $label1 = 'Down';
            if (isset($raw['outcomes'][1]['outcome'])) {
                $o1 = $raw['outcomes'][1]['outcome'];
                if (is_array($o1) && isset($o1['en'])) $label1 = (string) $o1['en'];
                elseif (is_string($o1)) $label1 = $o1;
            }
            /* A quote that went stale. */
            if ($p === null && $oldP !== null) {
                $flags[] = array(
                    'market_id' => $id, 'question' => $q, 'kind' => 'stale',
                    'text' => 'No live quote right now. About ' . $baselineAgeMin . ' minutes ago this market was priced at ' . number_format($oldP * 100, 1) . '% for ' . $label0 . ', and now the book is empty.',
                    'change' => null,
                );
                continue;
            }
            if ($p === null || $oldP === null) continue;
            /* A sharp price move: 5 points or more. */
            $dp = $p - $oldP;
            if (abs($dp) >= 0.05) {
                $dir = $dp > 0 ? $label0 : $label1;
                $pts = number_format(abs($dp) * 100, 1);
                $flags[] = array(
                    'market_id' => $id, 'question' => $q, 'kind' => 'move',
                    'text' => 'Moved ' . $pts . ' points towards ' . $dir . ' in about ' . $baselineAgeMin . ' minutes, from ' . number_format($oldP * 100, 1) . '% to ' . number_format($p * 100, 1) . '% for ' . $label0 . '.',
                    'change' => round($dp, 3),
                );
                continue;
            }
            /* A spread that widened sharply. */
            if ($spread !== null && $oldSpread !== null && $spread >= 0.10 && $oldSpread <= 0.05) {
                $flags[] = array(
                    'market_id' => $id, 'question' => $q, 'kind' => 'spread',
                    'text' => 'The gap between the best bid and ask widened from ' . number_format($oldSpread, 2) . ' to ' . number_format($spread, 2) . ' in about ' . $baselineAgeMin . ' minutes, so the price can move further on a single trade.',
                    'change' => round($spread - $oldSpread, 3),
                );
            }
        }
    }
    echo json_encode(array(
        'flags' => $flags,
        'baseline_age_min' => $baselineAgeMin,
        'history_snapshots' => count($snaps),
        'checked' => count($items),
        'fetched_at' => gmdate('c', $now),
    ));
}

function action_history() {
    $hist = load_history();
    $snaps = $hist['snapshots'];
    $oldest = null;
    $newest = null;
    $tracked = 0;
    foreach ($snaps as $s) {
        if (!isset($s['t'])) continue;
        $t = (int) $s['t'];
        if ($oldest === null || $t < $oldest) $oldest = $t;
        if ($newest === null || $t > $newest) $newest = $t;
    }
    if (!empty($snaps)) {
        $last = end($snaps);
        if (isset($last['m']) && is_array($last['m'])) $tracked = count($last['m']);
    }
    echo json_encode(array(
        'snapshots' => count($snaps),
        'oldest' => $oldest ? gmdate('c', $oldest) : null,
        'newest' => $newest ? gmdate('c', $newest) : null,
        'markets_tracked' => $tracked,
    ));
}

/* news */

function rss_field($block, $tag) {
    if (!preg_match('/<' . $tag . '\b[^>]*>(.*?)<\/' . $tag . '>/is', $block, $m)) return '';
    $v = trim($m[1]);
    if (preg_match('/^<!\[CDATA\[(.*)\]\]>$/s', $v, $c)) $v = $c[1];
    $v = strip_tags($v);
    $v = html_entity_decode($v, ENT_QUOTES, 'UTF-8');
    return trim($v);
}

/* parse RSS 2.0 without an xml extension: plain text match on <item> blocks. newest first. */
function parse_rss_items($xml) {
    $out = array();
    if (!preg_match_all('/<item\b[^>]*>(.*?)<\/item>/is', $xml, $m)) return $out;
    foreach ($m[1] as $block) {
        $title = rss_field($block, 'title');
        $link = clean_news_link(rss_field($block, 'link'));
        if ($title === '' || $link === '') continue;
        $pub = rss_field($block, 'pubDate');
        $ts = ($pub !== '') ? strtotime($pub) : 0;
        if ($ts === false || $ts <= 0) $ts = 0;
        $out[] = array(
            'title' => $title,
            'link' => clean_news_link($link),
            'time' => $ts ? gmdate('c', $ts) : null,
            'ts' => $ts,
        );
    }
    return $out;
}

/* only http/https links ever reach an anchor. a feed item with a javascript: or data: link, or no usable link, is dropped, so a poisoned feed cannot plant a live script link on the page. */
function clean_news_link($link) {
    $p = parse_url($link);
    if ($p === false || !isset($p['scheme']) || !isset($p['host'])) {
        return '';
    }
    $scheme = strtolower($p['scheme']);
    if ($scheme !== 'http' && $scheme !== 'https') {
        return '';
    }
    $out = $scheme . '://' . $p['host'];
    if (isset($p['port'])) $out .= ':' . (int) $p['port'];
    if (isset($p['path'])) $out .= $p['path'];
    if (isset($p['query'])) $out .= '?' . $p['query'];
    return $out;
}

function tag_assets($title) {
    $words = array(
        'BTC' => array('bitcoin', 'btc'),
        'ETH' => array('ethereum', 'ether', 'eth'),
        'XRP' => array('xrp', 'ripple'),
        'SOL' => array('solana', 'sol'),
        'DOGE' => array('dogecoin', 'doge'),
        'BNB' => array('bnb', 'binance'),
        'HYPE' => array('hyperliquid', 'hype'),
        'ZEC' => array('zcash', 'zec'),
    );
    $tags = array();
    foreach ($words as $asset => $list) {
        foreach ($list as $w) {
            if (preg_match('/\b' . preg_quote($w, '/') . '\b/i', $title)) {
                $tags[] = $asset;
                break;
            }
        }
    }
    return $tags;
}

function action_news() {
    global $NEWS_TTL;
    $cacheKey = 'news-digest-v1';
    $hit = cache_get_ttl($cacheKey, $NEWS_TTL);
    if ($hit !== null) {
        echo $hit;
        return;
    }
    $items = array();
    $source = null;
    $feeds = array(
        array('url' => 'https://cointelegraph.com/rss', 'name' => 'Cointelegraph'),
        array('url' => 'https://www.coindesk.com/arc/outboundfeeds/rss/', 'name' => 'CoinDesk'),
    );
    foreach ($feeds as $f) {
        list($body, $err) = upstream_get($f['url'], 'application/rss+xml, application/xml, text/xml');
        if ($body === null) continue;
        $parsed = parse_rss_items($body);
        if (empty($parsed)) continue;
        $items = $parsed;
        $source = $f['name'];
        break;
    }
    if (empty($items)) {
        fail('Market news is unavailable right now. Both news feeds could not be reached.');
    }
    /* mood from the live signals feed, if it answers. context only; the digest works without it. */
    $mood = null;
    list($wbody, $werr) = upstream_get('https://sabio-signals.flint00hart.workers.dev/');
    if ($wbody !== null) {
        $wd = json_decode($wbody, true);
        if (is_array($wd) && isset($wd['news']) && is_array($wd['news'])) {
            $n = $wd['news'];
            if (isset($n['scanned'])) {
                $mood = array(
                    'scanned' => (int) $n['scanned'],
                    'positive' => isset($n['positive1h']) ? (int) $n['positive1h'] : null,
                    'negative' => isset($n['negative1h']) ? (int) $n['negative1h'] : null,
                );
            }
        }
    }
    $items = array_slice($items, 0, 12);
    $out = array();
    foreach ($items as $it) {
        $out[] = array(
            'title' => $it['title'],
            'link' => $it['link'],
            'time' => $it['time'],
            'source' => $source,
            'tags' => tag_assets($it['title']),
        );
    }
    $payload = json_encode(array(
        'items' => $out,
        'source' => $source,
        'mood' => $mood,
        'fetched_at' => gmdate('c', time()),
    ));
    cache_put($cacheKey, $payload);
    echo $payload;
}

/* learning */

/* forecasts are recorded as shown; when a market ends, its outcome is worked out, first from the market itself, then from the asset price at window end against window start. a challenger is fitted from the scored forecasts and only replaces the champion when it beats it on newer markets by a clear margin. if the outcome cannot be established, the market stays unscored. */

$LEARN_LOG = __DIR__ . '/cache/learning.jsonl';
$LEARN_STATE = __DIR__ . '/cache/learning-state.json';
$LEARN_SAMPLES = __DIR__ . '/cache/learning-samples.json';
$LEARN_RECORD_GAP = 900;   /* seconds: one record per market per 15 min */
$LEARN_LOG_MAX = 4000;     /* lines kept in the raw record */
$LEARN_SAMPLES_MAX = 2000; /* scored forecasts kept */
$LEARN_MIN_SAMPLES = 30;   /* scored markets needed before training */
$LEARN_PASS_GAP = 600;     /* seconds between learn passes */
$LEARN_PROMOTE_MARGIN = 0.01; /* Brier margin the challenger must win by */

$COINBASE_MAP = array(
    'BTC' => 'BTC-USD', 'ETH' => 'ETH-USD', 'XRP' => 'XRP-USD',
    'SOL' => 'SOL-USD', 'DOGE' => 'DOGE-USD', 'BNB' => 'BNB-USD',
    'HYPE' => 'HYPE-USD', 'ZEC' => 'ZEC-USD',
);

function learn_load_state() {
    global $LEARN_STATE;
    $def = array(
        'champion' => 'formula', 'weights' => null,
        'scored' => 0, 'correct' => 0,
        'brier_champion' => null, 'brier_challenger' => null,
        'last_trained' => null, 'last_pass' => 0,
    );
    if (!is_file($LEARN_STATE)) return $def;
    $raw = file_get_contents($LEARN_STATE);
    if ($raw === false || $raw === '') return $def;
    $d = json_decode($raw, true);
    if (!is_array($d)) return $def;
    return array_merge($def, $d);
}

function learn_save_state($s) {
    global $LEARN_STATE, $CACHE_DIR;
    if (!is_dir($CACHE_DIR)) @mkdir($CACHE_DIR, 0755, true);
    $tmp = $LEARN_STATE . '.tmp.' . getmypid();
    if (@file_put_contents($tmp, json_encode($s), LOCK_EX) !== false) {
        @rename($tmp, $LEARN_STATE);
    }
}

function learn_load_samples() {
    global $LEARN_SAMPLES;
    if (!is_file($LEARN_SAMPLES)) return array();
    $raw = file_get_contents($LEARN_SAMPLES);
    if ($raw === false || $raw === '') return array();
    $d = json_decode($raw, true);
    return is_array($d) ? $d : array();
}

function learn_save_samples($arr) {
    global $LEARN_SAMPLES, $LEARN_SAMPLES_MAX, $CACHE_DIR;
    if (count($arr) > $LEARN_SAMPLES_MAX) {
        $arr = array_slice($arr, -$LEARN_SAMPLES_MAX);
    }
    if (!is_dir($CACHE_DIR)) @mkdir($CACHE_DIR, 0755, true);
    $tmp = $LEARN_SAMPLES . '.tmp.' . getmypid();
    if (@file_put_contents($tmp, json_encode(array_values($arr)), LOCK_EX) !== false) {
        @rename($tmp, $LEARN_SAMPLES);
    }
}

/* at most one record per market per 15 minutes, so the log stays small. */
function learn_append_records($recs) {
    global $LEARN_LOG, $LEARN_RECORD_GAP, $LEARN_LOG_MAX, $CACHE_DIR;
    if (empty($recs)) return 0;
    $last = array();
    if (is_file($LEARN_LOG)) {
        $lines = @file($LEARN_LOG, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
        if ($lines !== false) {
            foreach (array_slice($lines, -600) as $ln) {
                $d = json_decode($ln, true);
                if (is_array($d) && isset($d['id'], $d['t'])) $last[$d['id']] = (int) $d['t'];
            }
        }
    }
    $now = time();
    $out = array();
    foreach ($recs as $r) {
        if (isset($last[$r['id']]) && ($now - $last[$r['id']]) < $LEARN_RECORD_GAP) continue;
        $out[] = json_encode($r);
        $last[$r['id']] = $now;
    }
    if (empty($out)) return 0;
    if (!is_dir($CACHE_DIR)) @mkdir($CACHE_DIR, 0755, true);
    /* Honest count: if the log cannot be written (for example the web
     * user cannot write cache/), report 0 instead of claiming the
     * records were stored. A silent success here would make learning
     * look alive while nothing is ever persisted. */
    $wrote = @file_put_contents($LEARN_LOG, implode("\n", $out) . "\n", FILE_APPEND | LOCK_EX);
    if ($wrote === false) return 0;
    $lines = @file($LEARN_LOG, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
    if ($lines !== false && count($lines) > $LEARN_LOG_MAX) {
        $keep = array_slice($lines, -$LEARN_LOG_MAX);
        $tmp = $LEARN_LOG . '.tmp.' . getmypid();
        if (@file_put_contents($tmp, implode("\n", $keep) . "\n", LOCK_EX) !== false) {
            @rename($tmp, $LEARN_LOG);
        }
    }
    return count($out);
}

function learn_logit($p) {
    $p = max(0.01, min(0.99, (float) $p));
    return log($p / (1 - $p));
}

function learn_sigmoid($x) {
    if ($x > 30) return 1.0;
    if ($x < -30) return 0.0;
    return 1 / (1 + exp(-$x));
}

/* features: the forecast as log-odds, plus time left, volume and spread, each standardised. the frontend uses the same ones. */
function learn_feat($p, $mins, $vol, $spread, $mu, $sd) {
    $z = function ($v, $m, $s) { return $s > 0 ? ($v - $m) / $s : 0.0; };
    return array(
        1.0,
        learn_logit($p),
        $z(log($mins + 1), $mu['logmins'], $sd['logmins']),
        $z(log($vol + 1), $mu['logvol'], $sd['logvol']),
        $z($spread, $mu['spread'], $sd['spread']),
    );
}

/* small logistic model, plain gradient descent. no libraries, a few hundred samples at most. */
function learn_fit($train) {
    $lm = array(); $lv = array(); $ls = array();
    foreach ($train as $s) {
        $lm[] = log((int) $s['mins'] + 1);
        $lv[] = log((float) $s['vol'] + 1);
        $ls[] = (float) $s['spread'];
    }
    $n = count($train);
    $mu = array(
        'logmins' => array_sum($lm) / $n,
        'logvol' => array_sum($lv) / $n,
        'spread' => array_sum($ls) / $n,
    );
    $sd = array('logmins' => 0.0, 'logvol' => 0.0, 'spread' => 0.0);
    foreach ($train as $s) {
        $sd['logmins'] += pow(log((int) $s['mins'] + 1) - $mu['logmins'], 2);
        $sd['logvol'] += pow(log((float) $s['vol'] + 1) - $mu['logvol'], 2);
        $sd['spread'] += pow((float) $s['spread'] - $mu['spread'], 2);
    }
    foreach (array('logmins', 'logvol', 'spread') as $k) {
        $sd[$k] = sqrt($sd[$k] / max(1, $n));
        if ($sd[$k] <= 0) $sd[$k] = 1.0;
    }
    $b = array(0.0, 0.0, 0.0, 0.0, 0.0);
    $lr = 0.3; $l2 = 0.01; $iters = 300;
    for ($it = 0; $it < $iters; $it++) {
        $g = array(0.0, 0.0, 0.0, 0.0, 0.0);
        foreach ($train as $s) {
            $x = learn_feat((float) $s['p'], (int) $s['mins'], (float) $s['vol'], (float) $s['spread'], $mu, $sd);
            $dot = 0.0;
            for ($j = 0; $j < 5; $j++) $dot += $b[$j] * $x[$j];
            $err = learn_sigmoid($dot) - (float) $s['outcome'];
            for ($j = 0; $j < 5; $j++) $g[$j] += $err * $x[$j];
        }
        for ($j = 0; $j < 5; $j++) {
            $g[$j] = $g[$j] / $n + $l2 * $b[$j];
            $b[$j] -= $lr * $g[$j];
        }
    }
    return array('b' => $b, 'mu' => $mu, 'sd' => $sd);
}

function learn_predict($w, $p, $mins, $vol, $spread) {
    $x = learn_feat($p, $mins, $vol, $spread, $w['mu'], $w['sd']);
    $dot = 0.0;
    for ($j = 0; $j < 5; $j++) $dot += $w['b'][$j] * $x[$j];
    return learn_sigmoid($dot);
}

function learn_brier($preds, $outs) {
    $n = count($preds);
    if ($n === 0) return null;
    $s = 0.0;
    for ($i = 0; $i < $n; $i++) $s += pow($preds[$i] - $outs[$i], 2);
    return $s / $n;
}

/* one-minute candles. $ttl is how long a fetched range is cached: a day for settled history, a minute for a live chart. other public feeds were checked and are blocked from this server. */
function price_cache_path($key) {
    global $CACHE_DIR;
    return $CACHE_DIR . '/price-' . md5($key) . '.json';
}

/* cached ranges are read from disk first; only the missing ones go out, in parallel. all candles in time order, or null. */
function coinbase_candles_multi($product, $ranges, $ttl = 86400) {
    $out = array();
    $todo = array();
    foreach ($ranges as $idx => $r) {
        $start = gmdate('Y-m-d\TH:i:s\Z', $r[0]);
        $end = gmdate('Y-m-d\TH:i:s\Z', $r[1]);
        $key = $product . '|' . $start . '|' . $end;
        $p = price_cache_path($key);
        if (is_file($p) && (time() - filemtime($p) <= $ttl)) {
            $hit = file_get_contents($p);
            if ($hit !== false && $hit !== '') {
                $d = json_decode($hit, true);
                if (is_array($d)) { $out[$idx] = $d; continue; }
            }
        }
        $todo[$idx] = array(
            'url' => 'https://api.exchange.coinbase.com/products/' . rawurlencode($product) .
                '/candles?start=' . rawurlencode($start) . '&end=' . rawurlencode($end) . '&granularity=60',
            'path' => $p,
        );
    }
    if (!empty($todo)) {
        $bodies = upstream_get_multi(array_values(array_map(function ($t) { return $t['url']; }, $todo)));
        $i = 0;
        foreach ($todo as $idx => $t) {
            $body = $bodies[$i++];
            if ($body === null) return null;
            $d = json_decode($body, true);
            if (!is_array($d) || empty($d)) return null;
            global $CACHE_DIR;
            if (!is_dir($CACHE_DIR)) @mkdir($CACHE_DIR, 0755, true);
            @file_put_contents($t['path'], $body, LOCK_EX);
            $out[$idx] = $d;
        }
    }
    ksort($out);
    $all = array();
    foreach ($out as $chunk) {
        foreach ($chunk as $row) $all[] = $row;
    }
    return $all;
}

function coinbase_candles($product, $startTs, $endTs, $ttl = 86400) {
    $r = coinbase_candles_multi($product, array(array($startTs, $endTs)), $ttl);
    return $r;
}

/* window-start close against the close of the last full minute of the window. up wins on a tie, same as the market's own rule. null when a price is missing. */
function price_outcome($asset, $winStart, $winEnd) {
    global $COINBASE_MAP;
    if (!isset($COINBASE_MAP[$asset])) return null;
    $candles = coinbase_candles($COINBASE_MAP[$asset], $winStart - 60, $winEnd);
    if ($candles === null) return null;
    $startKey = (int) floor($winStart / 60) * 60;
    $endKey = (int) floor($winEnd / 60) * 60 - 60;
    $startClose = null; $endClose = null;
    foreach ($candles as $c) {
        if (!is_array($c) || count($c) < 5) continue;
        $t = (int) $c[0];
        $close = num_or_null($c[4]);
        if ($close === null) continue;
        if ($t === $startKey) $startClose = $close;
        if ($t === $endKey) $endClose = $close;
    }
    if ($startClose === null || $endClose === null) return null;
    return ($endClose >= $startClose) ? 1 : 0;
}

/* 1 when the first outcome won, 0 when the second won, null when it is not reported. */
function gate_outcome($marketId) {
    global $BASE;
    $body = fetch_body($BASE . '/api/v4/prediction/markets/' . rawurlencode($marketId));
    if ($body === null) return null;
    $d = json_decode($body, true);
    if (!is_array($d)) return null;
    $win = isset($d['winning_outcome']) ? (string) $d['winning_outcome'] : '';
    if ($win !== '') {
        $outs = isset($d['outcomes']) && is_array($d['outcomes']) ? $d['outcomes'] : array();
        $labels = array('', '');
        for ($i = 0; $i < 2; $i++) {
            if (isset($outs[$i]['outcome'])) {
                $o = $outs[$i]['outcome'];
                $labels[$i] = is_array($o) && isset($o['en']) ? (string) $o['en'] : (string) $o;
            }
        }
        if ($labels[0] !== '' && strcasecmp($win, $labels[0]) === 0) return 1;
        if ($labels[1] !== '' && strcasecmp($win, $labels[1]) === 0) return 0;
    }
    $wt = isset($d['winning_token_id']) ? (string) $d['winning_token_id'] : '';
    if ($wt !== '') {
        $outs = isset($d['outcomes']) && is_array($d['outcomes']) ? $d['outcomes'] : array();
        for ($i = 0; $i < 2; $i++) {
            if (isset($outs[$i]['token_id']) && $wt === (string) $outs[$i]['token_id']) {
                return $i === 0 ? 1 : 0;
            }
        }
    }
    return null;
}

/* chart */

/* from its tags first, then its question. same mapping as the frontend. */
function chart_asset($d) {
    $map = array(
        'bitcoin' => 'BTC', 'btc' => 'BTC',
        'ethereum' => 'ETH', 'eth' => 'ETH', 'ether' => 'ETH',
        'xrp' => 'XRP', 'ripple' => 'XRP',
        'solana' => 'SOL', 'sol' => 'SOL',
        'dogecoin' => 'DOGE', 'doge' => 'DOGE',
        'bnb' => 'BNB', 'binance' => 'BNB',
        'hyperliquid' => 'HYPE', 'hype' => 'HYPE',
        'zcash' => 'ZEC', 'zec' => 'ZEC',
    );
    $tags = isset($d['tags']) && is_array($d['tags']) ? $d['tags'] : array();
    foreach ($tags as $t) {
        $s = isset($t['slug']) ? strtolower((string) $t['slug']) : '';
        if ($s !== '' && isset($map[$s])) return $map[$s];
    }
    $q = '';
    if (isset($d['question'])) {
        $q = is_array($d['question']) && isset($d['question']['en'])
            ? (string) $d['question']['en'] : (string) $d['question'];
    }
    $ql = strtolower($q);
    $names = array(
        array('bitcoin', 'BTC'), array('ethereum', 'ETH'), array('ether', 'ETH'),
        array('xrp', 'XRP'), array('ripple', 'XRP'), array('solana', 'SOL'),
        array('dogecoin', 'DOGE'), array('doge', 'DOGE'), array('bnb', 'BNB'),
        array('hyperliquid', 'HYPE'), array('zcash', 'ZEC'),
    );
    foreach ($names as $pair) {
        if (strpos($ql, $pair[0]) !== false) return $pair[1];
    }
    return null;
}

function chart_window_secs($d) {
    $tags = isset($d['tags']) && is_array($d['tags']) ? $d['tags'] : array();
    foreach ($tags as $t) {
        $s = isset($t['slug']) ? strtoupper((string) $t['slug']) : '';
        if ($s === '5M') return 300;
        if ($s === '15M') return 900;
        if ($s === '1H') return 3600;
        if ($s === '4H') return 14400;
        if ($s === '1D') return 86400;
    }
    return 300;
}

/* asset price over the window as one-minute candles, plus the window-start price: the line the average has to end above for the first outcome to win. window not started yet: last hour, line not set. the feed answers at most 300 candles per call, so long windows are fetched in chunks. nothing invented: no feed, no chart. */
function action_chart() {
    global $BASE, $COINBASE_MAP;
    $id = clean_id(isset($_GET['market_id']) ? $_GET['market_id'] : null, 120);
    if ($id === null) fail('A valid market_id is required.', 400);
    $body = fetch_body($BASE . '/api/v4/prediction/markets/' . rawurlencode($id));
    if ($body === null) fail('Could not reach the market data service.');
    $d = json_decode($body, true);
    if (!is_array($d)) fail('Could not read the market.', 502);
    $end = isset($d['end_date']) ? (int) $d['end_date'] : 0;
    if ($end <= 0) fail('This market has no end time.', 502);
    $asset = chart_asset($d);
    if ($asset === null || !isset($COINBASE_MAP[$asset])) {
        echo json_encode(array(
            'available' => false, 'reason' => 'no_price_feed',
            'market_id' => $id, 'asset' => $asset,
        ));
        return;
    }
    $win = chart_window_secs($d);
    $winStart = $end - $win;
    $now = time();
    $started = $now >= $winStart;
    $ended = $now >= $end;
    if ($started) {
        $from = $winStart;
        $to = min($end, $now);
    } else {
        $from = $now - 3600;
        $to = $now;
    }
    $fromMin = (int) floor($from / 60) * 60;
    $toMin = (int) floor($to / 60) * 60 - 60;
    if ($toMin < $fromMin) {
        echo json_encode(array(
            'available' => false, 'reason' => 'no_prices',
            'market_id' => $id, 'asset' => $asset,
            'window_secs' => $win, 'win_start' => $winStart, 'win_end' => $end,
            'started' => $started, 'ended' => $ended,
        ));
        return;
    }
    /* 300-minute chunks, the most the feed answers. the chunks go out at once, in parallel. */
    $ranges = array();
    $chunkStart = $fromMin - 60;
    while ($chunkStart <= $toMin) {
        $chunkEnd = min($chunkStart + 300 * 60, $toMin + 60);
        $ranges[] = array($chunkStart, $chunkEnd);
        $chunkStart = $chunkEnd;
    }
    $all = coinbase_candles_multi($COINBASE_MAP[$asset], $ranges, 60);
    if ($all === null) {
        echo json_encode(array(
            'available' => false, 'reason' => 'price_feed_unavailable',
            'market_id' => $id, 'asset' => $asset,
            'window_secs' => $win, 'win_start' => $winStart, 'win_end' => $end,
            'started' => $started, 'ended' => $ended,
        ));
        return;
    }
    $pts = array();
    $seen = array();
    foreach ($all as $row) {
        if (!is_array($row) || count($row) < 5) continue;
        $t = (int) $row[0];
        $close = num_or_null($row[4]);
        if ($close === null) continue;
        if ($t < $fromMin || $t > $toMin) continue;
        $pts[$t] = $close;
    }
    ksort($pts);
    $list = array();
    foreach ($pts as $t => $close) $list[] = array($t, $close);
    if (empty($list)) {
        echo json_encode(array(
            'available' => false, 'reason' => 'no_prices',
            'market_id' => $id, 'asset' => $asset,
            'window_secs' => $win, 'win_start' => $winStart, 'win_end' => $end,
            'started' => $started, 'ended' => $ended,
        ));
        return;
    }
    /* at most 120 points, keeping the first and the last, so the chart stays light. */
    if (count($list) > 120) {
        $n = count($list);
        $step = (int) ceil($n / 120);
        $keep = array();
        for ($i = 0; $i < $n; $i += $step) $keep[] = $list[$i];
        if (end($keep) !== end($list)) $keep[] = end($list);
        $list = $keep;
    }
    /* window-start minute close. if that minute has no candle, the earliest price we have, and the reply says so. */
    $line = null;
    $lineSource = null;
    if ($started) {
        if (isset($pts[$winStart])) {
            $line = $pts[$winStart];
            $lineSource = 'window_start';
        } else {
            $line = $list[0][1];
            $lineSource = 'earliest';
        }
    }
    $closes = array_column($list, 1);
    $current = end($closes);
    $average = array_sum($closes) / count($closes);
    echo json_encode(array(
        'available' => true, 'market_id' => $id, 'asset' => $asset,
        'window_secs' => $win, 'win_start' => $winStart, 'win_end' => $end,
        'started' => $started, 'ended' => $ended,
        'line' => $line, 'line_source' => $lineSource,
        'current' => $current, 'average' => round($average, 6),
        'points' => $list,
        'fetched_at' => gmdate('c', $now),
    ));
}

/* ticker */

/* price and 24h move for the eight assets. the stats reply carries the price 24 hours ago (open) and the last price, so the move is (last - open) / open. one small request per asset, cached 30 seconds. an asset whose price cannot be read is left out; when none can be read, the reply says so. */
function coingecko_ticker($assets) {
    /* fast path: one CoinGecko call for all eight, well under a second against about 2.3s for eight parallel Coinbase calls. CoinGecko's 24h change is a percent, so it is divided by 100 to match the fraction the frontend expects. null when anything is missing, so the caller falls back to Coinbase. */
    /* TODO: CoinGecko's 24h window differs from Coinbase's by up to ~0.8pp on volatile days. live with it for now, or take the change from Coinbase and lose the speed. */
    global $UA;
    $ids = array(
        'BTC' => 'bitcoin', 'ETH' => 'ethereum', 'XRP' => 'ripple',
        'SOL' => 'solana', 'DOGE' => 'dogecoin', 'BNB' => 'binancecoin',
        'HYPE' => 'hyperliquid', 'ZEC' => 'zcash',
    );
    $url = 'https://api.coingecko.com/api/v3/simple/price?ids='
        . implode(',', array_values($ids))
        . '&vs_currencies=usd&include_24hr_change=true';
    $ch = curl_init($url);
    curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
    curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
    curl_setopt($ch, CURLOPT_MAXREDIRS, 3);
    curl_setopt($ch, CURLOPT_TIMEOUT, 6);
    curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 3);
    curl_setopt($ch, CURLOPT_USERAGENT, $UA);
    curl_setopt($ch, CURLOPT_HTTPHEADER, array('Accept: application/json'));
    $body = curl_exec($ch);
    $code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
    curl_close($ch);
    if ($body === false || $body === '' || $code < 200 || $code >= 300) return null;
    $d = json_decode($body, true);
    if (!is_array($d)) return null;
    $out = array();
    foreach ($assets as $code2 => $label) {
        if (!isset($ids[$code2]) || !isset($d[$ids[$code2]])) return null;
        $row = $d[$ids[$code2]];
        $last = num_or_null(isset($row['usd']) ? $row['usd'] : null);
        if ($last === null || $last <= 0) return null;
        $chg = num_or_null(isset($row['usd_24h_change']) ? $row['usd_24h_change'] : null);
        $out[] = array(
            'asset' => $code2, 'label' => $label,
            'price' => $last, 'chg24' => ($chg === null ? null : $chg / 100),
        );
    }
    return $out;
}

function action_ticker() {
    global $COINBASE_MAP;
    $assets = array(
        'BTC' => 'Bitcoin', 'ETH' => 'Ethereum', 'XRP' => 'XRP',
        'SOL' => 'Solana', 'DOGE' => 'Dogecoin', 'BNB' => 'BNB',
        'HYPE' => 'Hyperliquid', 'ZEC' => 'ZCash',
    );
    $hit = cache_get_ttl('ticker-v1', 30);
    if ($hit !== null) {
        echo $hit;
        return;
    }
    /* CoinGecko first; if it fails, times out, or comes back short of any asset, fall back to the parallel Coinbase fetch below. */
    $out = coingecko_ticker($assets);
    if ($out === null) {
        $out = array();
        /* the eight stats requests go out at once, in parallel: one after another, the first paint took seconds on a cold cache. */
        $urls = array();
        foreach ($assets as $code => $label) {
            $urls[$code] = 'https://api.exchange.coinbase.com/products/' . $COINBASE_MAP[$code] . '/stats';
        }
        $bodies = upstream_get_multi($urls);
        foreach ($assets as $code => $label) {
            $body = isset($bodies[$code]) ? $bodies[$code] : null;
            if ($body === null) continue;
            $d = json_decode($body, true);
            if (!is_array($d)) continue;
            $last = num_or_null(isset($d['last']) ? $d['last'] : null);
            $open = num_or_null(isset($d['open']) ? $d['open'] : null);
            if ($last === null || $last <= 0) continue;
            $chg = ($open !== null && $open > 0) ? ($last - $open) / $open : null;
            $out[] = array(
                'asset' => $code, 'label' => $label,
                'price' => $last, 'chg24' => $chg,
            );
        }
    }
    if (empty($out)) fail('The price feed could not be reached.');
    $payload = json_encode(array(
        'assets' => $out,
        'fetched_at' => gmdate('c', time()),
    ));
    cache_put('ticker-v1', $payload);
    echo $payload;
}

/* score ended markets that have not been scored yet, then train and gate the challenger. bounded, so a pass never holds a request for long. at most one pass every 10 minutes. */
function learn_pass($maxScore = 4) {
    global $LEARN_LOG, $LEARN_PASS_GAP, $LEARN_MIN_SAMPLES, $LEARN_PROMOTE_MARGIN;
    $state = learn_load_state();
    $now = time();
    if ($now - (int) $state['last_pass'] < $LEARN_PASS_GAP) return $state;
    $state['last_pass'] = $now;
    $samples = learn_load_samples();
    $scored = array();
    foreach ($samples as $s) $scored[$s['id']] = true;
    $byMarket = array();
    if (is_file($LEARN_LOG)) {
        $lines = @file($LEARN_LOG, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
        if ($lines !== false) {
            foreach ($lines as $ln) {
                $d = json_decode($ln, true);
                if (!is_array($d) || !isset($d['id'], $d['t'], $d['end'])) continue;
                if ((int) $d['end'] > $now - 60) continue;
                if (isset($scored[$d['id']])) continue;
                $id = $d['id'];
                if (!isset($byMarket[$id]) || (int) $d['t'] > (int) $byMarket[$id]['t']) {
                    $byMarket[$id] = $d;
                }
            }
        }
    }
    uasort($byMarket, function ($a, $b) { return (int) $a['end'] - (int) $b['end']; });
    $n = 0;
    foreach ($byMarket as $id => $rec) {
        if ($n >= $maxScore) break;
        $out = gate_outcome($id);
        $src = 'gate';
        if ($out === null) {
            $winStart = (int) $rec['end'] - (int) $rec['win'];
            $out = price_outcome(isset($rec['asset']) ? $rec['asset'] : '', $winStart, (int) $rec['end']);
            $src = 'price';
        }
        if ($out === null) continue;
        $samples[] = array(
            'id' => $id, 'asset' => isset($rec['asset']) ? $rec['asset'] : '',
            'p' => (float) $rec['p'], 'price' => (float) $rec['price'],
            'spread' => (float) $rec['spread'], 'mins' => (int) $rec['mins'],
            'vol' => (float) $rec['vol'], 'end' => (int) $rec['end'], 'win' => (int) $rec['win'],
            'outcome' => (int) $out, 'source' => $src, 't' => $now,
        );
        $n++;
    }
    $state['scored'] = count($samples);
    $correct = 0;
    foreach ($samples as $s) {
        $call = ($s['p'] >= 0.5) ? 1 : 0;
        if ($call === (int) $s['outcome']) $correct++;
    }
    $state['correct'] = $correct;
    if (count($samples) >= $LEARN_MIN_SAMPLES) {
        $sorted = $samples;
        usort($sorted, function ($a, $b) { return (int) $a['end'] - (int) $b['end']; });
        $total = count($sorted);
        $nTest = max(10, (int) floor($total * 0.3));
        $nTrain = $total - $nTest;
        if ($nTrain >= 10 && $nTest >= 10) {
            $train = array_slice($sorted, 0, $nTrain);
            $test = array_slice($sorted, $nTrain);
            $w = learn_fit($train);
            $outs = array(); $champPreds = array(); $challPreds = array();
            foreach ($test as $s) {
                $outs[] = (int) $s['outcome'];
                if ($state['champion'] === 'learned' && is_array($state['weights'])) {
                    $champPreds[] = learn_predict($state['weights'], (float) $s['p'], (int) $s['mins'], (float) $s['vol'], (float) $s['spread']);
                } else {
                    $champPreds[] = (float) $s['p'];
                }
                $challPreds[] = learn_predict($w, (float) $s['p'], (int) $s['mins'], (float) $s['vol'], (float) $s['spread']);
            }
            $bc = learn_brier($champPreds, $outs);
            $bl = learn_brier($challPreds, $outs);
            $state['brier_champion'] = $bc;
            $state['brier_challenger'] = $bl;
            if ($bl !== null && $bc !== null) {
                if ($bl <= $bc - $LEARN_PROMOTE_MARGIN) {
                    $state['champion'] = 'learned';
                    $state['weights'] = $w;
                } elseif ($bc <= $bl - $LEARN_PROMOTE_MARGIN) {
                    $state['champion'] = 'formula';
                    $state['weights'] = null;
                }
                /* Within the margin: keep the current champion. */
            }
            $state['last_trained'] = gmdate('c', $now);
        }
    }
    learn_save_samples($samples);
    learn_save_state($state);
    return $state;
}

function action_record_forecasts() {
    global $BASE;
    if (rate_limit_hit(rate_limit_ip_key('record_forecasts'), 3600, 3600)) {
        fail('Too many requests. Please try again later.', 429);
    }
    $raw = file_get_contents('php://input');
    $data = json_decode($raw, true);
    if (!is_array($data) || !isset($data['items']) || !is_array($data['items'])) {
        fail('A JSON body with an items list is required.', 400);
    }
    /* A record is only accepted when it matches the live market it claims
     * to describe (audit fix, 21 Nov 2026). Before this, anyone could POST
     * arbitrary p/price values for a real market id and poison the
     * self-learning training data: the latest record per id wins at
     * scoring time, so one forged record displaced the genuine forecast.
     * The browser only records markets it just rendered from this same
     * live list, so a genuine record always passes: its id is listed,
     * its price is the live mid, and its p is the mid or a calibrated
     * value near it. */
    $live = null;
    $body = fetch_body($BASE . '/api/v4/prediction/markets?limit=100');
    if ($body !== null) {
        $d = json_decode($body, true);
        if (is_array($d) && isset($d['items']) && is_array($d['items'])) {
            $live = array();
            foreach ($d['items'] as $rawm) {
                if (!isset($rawm['market_id']) || $rawm['market_id'] === '') continue;
                $bid = num_or_null(isset($rawm['best_bid']) ? $rawm['best_bid'] : null);
                $ask = num_or_null(isset($rawm['best_ask']) ? $rawm['best_ask'] : null);
                $last = num_or_null(isset($rawm['last_trade_price']) ? $rawm['last_trade_price'] : null);
                $mid = null;
                if ($bid !== null && $ask !== null) $mid = ($bid + $ask) / 2;
                elseif ($bid !== null) $mid = $bid;
                elseif ($ask !== null) $mid = $ask;
                elseif ($last !== null && $last > 0) $mid = $last;
                if ($mid !== null) $live[(string) $rawm['market_id']] = $mid;
            }
        }
    }
    if ($live === null) {
        /* No live market data at all, not even a stale cache copy: the
         * browser has nothing real to record either, so refuse the batch
         * rather than accept records that cannot be checked. */
        fail('The market data service is not available right now. Please try again later.', 502);
    }
    $items = array_slice($data['items'], 0, 200);
    $recs = array();
    $now = time();
    foreach ($items as $it) {
        if (!is_array($it)) continue;
        $id = clean_id(isset($it['id']) ? $it['id'] : null, 120);
        if ($id === null) continue;
        $asset = isset($it['asset']) ? strtoupper(trim((string) $it['asset'])) : '';
        if ($asset !== '' && !preg_match('/^[A-Z0-9]{1,10}$/', $asset)) continue;
        $p = num_or_null(isset($it['p']) ? $it['p'] : null);
        $price = num_or_null(isset($it['price']) ? $it['price'] : null);
        if ($p === null || $p < 0 || $p > 1 || $price === null || $price < 0 || $price > 1) continue;
        if (!isset($live[$id]) || abs($price - $live[$id]) > 0.05) continue;
        if (abs($p - $price) > 0.35) continue;
        $spread = num_or_null(isset($it['spread']) ? $it['spread'] : null);
        $mins = isset($it['mins']) ? (int) $it['mins'] : 0;
        if ($mins < 0) $mins = 0;
        if ($mins > 100000) $mins = 100000;
        $vol = num_or_null(isset($it['vol']) ? $it['vol'] : null);
        if ($vol === null || $vol < 0) $vol = 0;
        $end = isset($it['end']) ? (int) $it['end'] : 0;
        if ($end <= 0) continue;
        $win = isset($it['win']) ? (int) $it['win'] : 300;
        if (!in_array($win, array(300, 900, 3600, 14400, 86400), true)) $win = 300;
        $label0 = isset($it['label0']) ? substr((string) $it['label0'], 0, 20) : 'Up';
        $recs[] = array(
            't' => $now, 'id' => $id, 'asset' => $asset, 'label0' => $label0,
            'p' => round($p, 3), 'price' => round($price, 3),
            'spread' => $spread === null ? null : round($spread, 3),
            'mins' => $mins, 'vol' => round($vol, 2), 'end' => $end, 'win' => $win,
        );
    }
    $added = learn_append_records($recs);
    learn_pass(1);
    echo json_encode(array('recorded' => $added, 'received' => count($recs)));
}

function action_learning() {
    global $LEARN_MIN_SAMPLES;
    $state = learn_pass(4);
    $samples = learn_load_samples();
    $n = count($samples);
    $correct = 0;
    foreach ($samples as $s) {
        $call = ($s['p'] >= 0.5) ? 1 : 0;
        if ($call === (int) $s['outcome']) $correct++;
    }
    echo json_encode(array(
        'champion' => $state['champion'],
        'weights' => $state['weights'],
        'scored' => $n,
        'correct' => $correct,
        'brier_champion' => isset($state['brier_champion']) ? $state['brier_champion'] : null,
        'brier_challenger' => isset($state['brier_challenger']) ? $state['brier_challenger'] : null,
        'last_trained' => isset($state['last_trained']) ? $state['last_trained'] : null,
        'samples_needed' => $LEARN_MIN_SAMPLES,
    ));
}

/* broker (DexBuilder) */

/*
 * Broker trading runs through the DexBuilder Broker API, server-side only.
 * The Broker key and secret live in broker-config.php OUTSIDE the web root
 * (see the README in the private config folder). They are never in this
 * file, never in index.html, and never in the public deploy zip.
 *
 * Signing (verified live against GET /api/v4/dexbuilder/assets):
 *   SIGN = hex HMAC-SHA512(secret as UTF-8 bytes, signature string)
 *   signature string = METHOD + "\n" + PATH + "\n" + QUERY + "\n" +
 *                      BODY_HASH + "\n" + TIMESTAMP
 *   BODY_HASH = hex SHA512 of the exact request body bytes; for a request
 *   with no body it is the hex SHA512 of the empty string.
 *   TIMESTAMP is Unix seconds and must equal the Timestamp header.
 * Headers on every private call: KEY, Timestamp, SIGN.
 * User-level calls also send X-User-Wallet-Address (the end user's bound
 * wallet). Platform deposit calls also send x-perp-device-type: 3 (WEB).
 *
 * Two things must be true on the trading-service side before trading works:
 *   1. The trading-service API key must have Dexbuilder set to Read and write
 *      (deposits need dex_builder write; Read only is not enough).
 *   2. A user's wallet must be registered with the trading service
 *      before its first deposit. That happens in the link flow: the
 *      server fetches a signing message, the wallet signs it, and the
 *      server submits the registration (see action_register_message
 *      and action_register_submit). Until a wallet is registered,
 *      user-level calls answer 403 with a binding error. That is
 *      expected, not a bug in this code. On this site, a wallet is
 *      linked first by a free signature (see the wallet-linking
 *      section below), registered second, and a deposit is only needed
 *      to fund trading. A linked wallet that has not deposited yet is
 *      told to deposit, in plain language, instead of seeing the raw
 *      reply.
 */

function broker_config() {
    static $cfg = null;
    static $tried = false;
    if ($tried) return $cfg;
    $tried = true;
    $candidates = array();
    $env = getenv('BROKER_CONFIG_PATH');
    if (is_string($env) && $env !== '') $candidates[] = $env;
    $candidates[] = '/home/fruiwffh/prognos-private/broker-config.php';
    $candidates[] = dirname(__DIR__) . '/prognos-private/broker-config.php';
    $candidates[] = __DIR__ . '/../prognos-private/broker-config.php';
    /* NOTE: the config is deliberately NOT read from inside the web root
     * (__DIR__ . '/broker-config.php'). It must live outside the domain
     * folder so it can never be downloaded over the web. If it is missing
     * from every path above, trading fails closed (see
     * broker_require_config) instead of silently accepting a copy that
     * sits in a public folder. */
    foreach ($candidates as $p) {
        if (is_file($p)) {
            $c = @include $p;
            if (is_array($c) && isset($c['broker_key'], $c['broker_secret']) && $c['broker_key'] !== '' && $c['broker_secret'] !== '') {
                $cfg = $c;
                if (!isset($cfg['broker_base']) || $cfg['broker_base'] === '') $cfg['broker_base'] = 'https://api.dexbuilder.com';
                if (!isset($cfg['broker_wallet'])) $cfg['broker_wallet'] = '';
                /* Perpetual to spot transfer route. Disabled until the
                 * trading service confirms a broker route in writing.
                 * transfer_path and transfer_body_style come from the
                 * broker config so the route can change without a code
                 * deploy. */
                if (!isset($cfg['transfer_enabled'])) $cfg['transfer_enabled'] = false;
                if (!isset($cfg['transfer_path']) || $cfg['transfer_path'] === '') $cfg['transfer_path'] = '/api/v1/dex_futures/usdt/transfer';
                if (!isset($cfg['transfer_body_style']) || $cfg['transfer_body_style'] === '') $cfg['transfer_body_style'] = 'gate';
                return $cfg;
            }
        }
    }
    return null;
}

function broker_available() {
    return broker_config() !== null;
}

function broker_require_config() {
    if (!broker_available()) {
        fail('Trading access is being restored. Please try again shortly.', 503);
    }
}

/* hex SHA512 of the exact body bytes; empty string when there is no body. */
function broker_body_hash($body) {
    return hash('sha512', $body === null ? '' : $body);
}

/* returns array(timestamp, signature). the secret is used as its raw bytes. */
function broker_sign($secret, $method, $path, $query, $body) {
    $ts = time();
    $msg = $method . "\n" . $path . "\n" . $query . "\n" . broker_body_hash($body) . "\n" . $ts;
    $sig = hash_hmac('sha512', $msg, $secret);
    return array($ts, $sig);
}

/*
 * One signed Broker call. $method GET or POST. $path is the external path
 * with the /api/v4 prefix and no domain or query. $query is the raw
 * query string (unencoded values, in sent order) or ''. $body is the
 * exact JSON string to send, or null for no body. $wallet is the end
 * user's bound wallet address or null. $device is 1, 2 or 3 for
 * x-perp-device-type, or null to leave it out. $extraHeaders is an
 * optional list of extra header lines, for example the Idempotency-Key
 * a withdrawal submit requires.
 * Returns array(http_code, decoded array or null, raw body).
 * Never logs or returns the secret.
 */
function broker_call($method, $path, $query, $body, $wallet, $device, $extraHeaders = array()) {
    broker_require_config();
    $cfg = broker_config();
    $base = rtrim($cfg['broker_base'], '/');
    $url = $base . $path . ($query !== '' ? '?' . $query : '');
    list($ts, $sig) = broker_sign($cfg['broker_secret'], $method, $path, $query, $body);
    $headers = array(
        'KEY: ' . $cfg['broker_key'],
        'Timestamp: ' . $ts,
        'SIGN: ' . $sig,
        'Accept: application/json',
    );
    if ($wallet !== null && $wallet !== '') $headers[] = 'X-User-Wallet-Address: ' . $wallet;
    if ($device !== null) $headers[] = 'x-perp-device-type: ' . (int) $device;
    if (is_array($extraHeaders)) {
        foreach ($extraHeaders as $h) {
            if (is_string($h) && $h !== '') $headers[] = $h;
        }
    }
    if ($body !== null) $headers[] = 'Content-Type: application/json';
    $ch = curl_init($url);
    curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
    curl_setopt($ch, CURLOPT_FOLLOWLOCATION, false);
    curl_setopt($ch, CURLOPT_TIMEOUT, 20);
    curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 8);
    curl_setopt($ch, CURLOPT_SSL_VERIFYPEER, true);
    curl_setopt($ch, CURLOPT_SSL_VERIFYHOST, 2);
    curl_setopt($ch, CURLOPT_USERAGENT, $GLOBALS['UA']);
    curl_setopt($ch, CURLOPT_HTTPHEADER, $headers);
    if ($method === 'POST') {
        curl_setopt($ch, CURLOPT_POST, true);
        curl_setopt($ch, CURLOPT_POSTFIELDS, $body === null ? '' : $body);
    } elseif ($method !== 'GET') {
        curl_setopt($ch, CURLOPT_CUSTOMREQUEST, $method);
        if ($body !== null) curl_setopt($ch, CURLOPT_POSTFIELDS, $body);
    }
    $raw = curl_exec($ch);
    $err = curl_error($ch);
    $code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
    curl_close($ch);
    if ($raw === false || $raw === '') {
        return array(0, null, '', 'request failed' . ($err ? ': ' . $err : ''));
    }
    $dec = json_decode($raw, true);
    return array($code, is_array($dec) ? $dec : null, $raw, null);
}

/* Map a raw trading-service error to a professional user-facing message.
 * $context is 'deposit' for the deposit flow, anything else for trading
 * and balance reads. Returns array('error' => ..., 'action' => ...).
 * The raw label/message is logged server-side for debugging and never
 * shown to the user. No user-facing string here mentions the trading
 * service by its internal name. */
function broker_user_message($label, $message, $wallet, $context) {
    $text = strtolower(trim($label . ' ' . $message));
    /* A server or key problem (for example the key permission): the user
     * cannot fix this, so say trading is unavailable. */
    if (strpos($text, 'dex_builder') !== false || strpos($text, 'write permission') !== false
        || strpos($text, 'project_access_denied') !== false || strpos($text, 'product_disabled') !== false) {
        return array('error' => 'Trading is not available right now. Please try again later.', 'action' => null);
    }
    /* The wallet is not known to the trading service yet. In the deposit
     * flow this means deposits cannot start for this wallet, so do not
     * tell the user to deposit (they are already trying). Everywhere
     * else, a linked wallet only needs funding; an unlinked wallet
     * needs to be linked first. */
    if (strpos($text, 'binding') !== false || strpos($text, 'user_not_found') !== false
        || strpos($text, 'not bound') !== false || strpos($text, 'not belong') !== false) {
        if ($context === 'deposit') {
            if ($wallet !== null && $wallet !== '' && wallet_is_linked($wallet)) {
                return array('error' => 'Deposits are not available right now. Please try again later.', 'action' => null);
            }
            return array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link');
        }
        if ($wallet !== null && $wallet !== '' && wallet_is_linked($wallet)) {
            return array('error' => 'Please deposit USDT to start trading.', 'action' => 'deposit');
        }
        return array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link');
    }
    /* Not enough funds to trade. Prediction buys spend the trading
     * balance, so name it plainly. */
    if (strpos($text, 'insufficient') !== false || strpos($text, 'not enough') !== false
        || strpos($text, 'balance') !== false) {
        if ($context === 'withdraw') {
            return array('error' => 'Your available balance is too low for this withdrawal.', 'action' => null);
        }
        return array('error' => 'Your trading balance is too low for this trade. Add USDT to your trading balance and try again.', 'action' => 'deposit');
    }
    /* The market is not open for orders yet, or has closed. */
    if (strpos($text, 'supported market') !== false || strpos($text, 'not accepting') !== false
        || strpos($text, 'market closed') !== false || strpos($text, 'position_not_found') !== false) {
        if (strpos($text, 'position_not_found') !== false) {
            return array('error' => 'You have no open position to sell in this market.', 'action' => null);
        }
        return array('error' => 'This market is not open for trading. Pick a live market and try again.', 'action' => null);
    }
    return null;
}

/* Pass the trading-service reply through, or turn its error into a
 * professional user-facing error. The raw label/message is written to
 * the server error log only. $context is 'deposit' for the deposit flow,
 * 'withdraw' for the withdrawal flow. $extraHeaders is passed to
 * broker_call, for example the Idempotency-Key a withdrawal submit
 * requires. */
function broker_passthrough($method, $path, $query, $body, $wallet, $device, $context = 'trade', $extraHeaders = array()) {
    list($code, $dec, $raw, $err) = broker_call($method, $path, $query, $body, $wallet, $device, $extraHeaders);
    if ($err !== null) {
        error_log('prognos trading call failed: ' . $err);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    if ($dec === null) {
        error_log('prognos trading call returned an unreadable reply for ' . $path);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    if ($code < 200 || $code >= 300) {
        $msg = isset($dec['message']) && $dec['message'] !== '' ? (string) $dec['message'] : '';
        $label = isset($dec['label']) ? (string) $dec['label'] : '';
        error_log('prognos trading error ' . $path . ' code=' . $code . ' label=' . $label . ' message=' . $msg);
        $mapped = broker_user_message($label, $msg, $wallet, $context);
        if ($mapped !== null) {
            $out = array('error' => $mapped['error']);
            if ($mapped['action'] !== null) $out['action'] = $mapped['action'];
            http_response_code($code >= 400 && $code < 600 ? $code : 502);
            echo json_encode($out);
            exit;
        }
        http_response_code($code >= 400 && $code < 600 ? $code : 502);
        echo json_encode(array('error' => 'Something went wrong. Please try again.'));
        exit;
    }
    echo $raw;
}

/* Pure-PHP Keccak-256 (Ethereum flavour) + secp256k1 ecrecover.
 * No gmp/bcmath/openssl needed. Used to verify EIP-191 personal_sign
 * signatures for wallet linking. Test vectors are in the comments. */

/* ---------- 64-bit helpers ---------- */
/* 16 hex chars (big-endian) -> signed 64-bit int with the same bit pattern. */
function k_i64($hex) {
    $b = pack('H*', $hex);
    $v = unpack('q', strrev($b));
    return $v[1];
}
/* left rotation of a 64-bit lane, correct for signed PHP ints.
 * The bits that wrap are the top $n bits; keep only the low $n bits
 * of the right-shifted value (arithmetic shift sign-extends, so mask). */
function k_rotl64($x, $n) {
    $n = $n % 64;
    if ($n === 0) return $x;
    $mask = ($n === 63) ? PHP_INT_MAX : ((1 << $n) - 1);
    return ($x << $n) | (($x >> (64 - $n)) & $mask);
}

/* Keccak-f[1600] on 25 lanes (index x + 5*y). */
function keccak_f1600(&$s) {
    static $rc = null;
    static $rot = null;
    if ($rc === null) {
        $rcHex = array(
            '0000000000000001','0000000000008082','800000000000808a','8000000080008000',
            '000000000000808b','0000000080000001','8000000080008081','8000000000008009',
            '000000000000008a','0000000000000088','0000000080008009','000000008000000a',
            '000000008000808b','800000000000008b','8000000000008089','8000000000008003',
            '8000000000008002','8000000000000080','000000000000800a','800000008000000a',
            '8000000080008081','8000000000008080','0000000080000001','8000000080008008',
        );
        $rc = array();
        foreach ($rcHex as $h) $rc[] = k_i64($h);
        /* rotation offsets r[x][y], flattened as x + 5*y */
        $rot = array(
            0,  1, 62, 28, 27,
            36, 44,  6, 55, 20,
            3, 10, 43, 25, 39,
            41, 45, 15, 21,  8,
            18,  2, 61, 56, 14,
        );
    }
    for ($round = 0; $round < 24; $round++) {
        /* Theta */
        $c = array();
        for ($x = 0; $x < 5; $x++) {
            $c[$x] = $s[$x] ^ $s[$x + 5] ^ $s[$x + 10] ^ $s[$x + 15] ^ $s[$x + 20];
        }
        for ($x = 0; $x < 5; $x++) {
            $d = $c[($x + 4) % 5] ^ k_rotl64($c[($x + 1) % 5], 1);
            for ($y = 0; $y < 5; $y++) $s[$x + 5 * $y] ^= $d;
        }
        /* Rho + Pi */
        $b = array_fill(0, 25, 0);
        for ($x = 0; $x < 5; $x++) {
            for ($y = 0; $y < 5; $y++) {
                $nx = $y;
                $ny = (2 * $x + 3 * $y) % 5;
                $b[$nx + 5 * $ny] = k_rotl64($s[$x + 5 * $y], $rot[$x + 5 * $y]);
            }
        }
        /* Chi */
        for ($x = 0; $x < 5; $x++) {
            for ($y = 0; $y < 5; $y++) {
                $s[$x + 5 * $y] = $b[$x + 5 * $y] ^ ((~$b[(($x + 1) % 5) + 5 * $y]) & $b[(($x + 2) % 5) + 5 * $y]);
            }
        }
        /* Iota */
        $s[0] ^= $rc[$round];
    }
}

/* Keccak-256 of a binary string. Returns 32-byte binary string. */
function keccak256($data) {
    $rate = 136; /* bytes */
    $s = array_fill(0, 25, 0);
    $len = strlen($data);
    $off = 0;
    while ($len - $off >= $rate) {
        for ($i = 0; $i < $rate / 8; $i++) {
            $chunk = substr($data, $off + $i * 8, 8);
            $v = unpack('q', $chunk);
            $s[$i] ^= $v[1];
        }
        keccak_f1600($s);
        $off += $rate;
    }
    /* pad: 0x01, zeros, 0x80 in the last byte of the block */
    $rem = substr($data, $off);
    $block = $rem . "\x01" . str_repeat("\x00", $rate - strlen($rem) - 1);
    $block[strlen($block) - 1] = chr(ord($block[strlen($block) - 1]) | 0x80);
    for ($i = 0; $i < $rate / 8; $i++) {
        $chunk = substr($block, $i * 8, 8);
        $v = unpack('q', $chunk);
        $s[$i] ^= $v[1];
    }
    keccak_f1600($s);
    /* squeeze 32 bytes: first 4 lanes, little-endian */
    $out = '';
    for ($i = 0; $i < 4; $i++) $out .= pack('q', $s[$i]);
    return $out;
}
function keccak256_hex($data) {
    return bin2hex(keccak256($data));
}

/* ---------- 256-bit big ints: 16 x 16-bit limbs, little-endian ---------- */
function bn16_zero() { return array_fill(0, 16, 0); }
function bn16_one() { $a = array_fill(0, 16, 0); $a[0] = 1; return $a; }
function bn16_from_hex($hex) {
    $hex = strtolower(ltrim($hex, '0x'));
    $hex = str_pad($hex, 64, '0', STR_PAD_LEFT);
    $a = array_fill(0, 16, 0);
    for ($i = 0; $i < 16; $i++) {
        /* limb i = bits 16*i .. 16*i+15; hex chars from the right */
        $off = 64 - ($i + 1) * 4;
        $a[$i] = hexdec(substr($hex, $off, 4));
    }
    return $a;
}
function bn16_to_hex($a) {
    $s = '';
    for ($i = 15; $i >= 0; $i--) $s .= sprintf('%04x', $a[$i]);
    return $s;
}
function bn16_trim($a) {
    $n = count($a);
    while ($n > 1 && $a[$n - 1] === 0) $n--;
    return array_slice($a, 0, $n);
}
function bn16_cmp($a, $b) {
    $a = bn16_trim($a); $b = bn16_trim($b);
    $na = count($a); $nb = count($b);
    if ($na !== $nb) return $na < $nb ? -1 : 1;
    for ($i = $na - 1; $i >= 0; $i--) {
        if ($a[$i] !== $b[$i]) return $a[$i] < $b[$i] ? -1 : 1;
    }
    return 0;
}
function bn16_is_zero($a) {
    foreach ($a as $v) if ($v !== 0) return false;
    return true;
}
function bn16_is_even($a) { return ($a[0] & 1) === 0; }
function bn16_add($a, $b) {
    /* returns array (may be 17 limbs with carry) */
    $n = max(count($a), count($b));
    $out = array_fill(0, $n + 1, 0);
    $carry = 0;
    for ($i = 0; $i < $n; $i++) {
        $s = (isset($a[$i]) ? $a[$i] : 0) + (isset($b[$i]) ? $b[$i] : 0) + $carry;
        $out[$i] = $s & 0xFFFF;
        $carry = $s >> 16;
    }
    $out[$n] = $carry;
    return bn16_trim($out);
}
function bn16_sub($a, $b) {
    /* assumes a >= b. returns array. */
    $n = max(count($a), count($b));
    $out = array_fill(0, $n, 0);
    $borrow = 0;
    for ($i = 0; $i < $n; $i++) {
        $d = (isset($a[$i]) ? $a[$i] : 0) - (isset($b[$i]) ? $b[$i] : 0) - $borrow;
        if ($d < 0) { $d += 65536; $borrow = 1; } else { $borrow = 0; }
        $out[$i] = $d;
    }
    return bn16_trim($out);
}
function bn16_mul($a, $b) {
    $na = count($a); $nb = count($b);
    $out = array_fill(0, $na + $nb, 0);
    for ($i = 0; $i < $na; $i++) {
        if ($a[$i] === 0) continue;
        $carry = 0;
        for ($j = 0; $j < $nb; $j++) {
            $t = $out[$i + $j] + $a[$i] * $b[$j] + $carry;
            $out[$i + $j] = $t & 0xFFFF;
            $carry = (int)($t / 65536);
        }
        $k = $i + $nb;
        while ($carry > 0) {
            $t = $out[$k] + $carry;
            $out[$k] = $t & 0xFFFF;
            $carry = (int)($t / 65536);
            $k++;
        }
    }
    return bn16_trim($out);
}
function bn16_bitlen($a) {
    $a = bn16_trim($a);
    $top = $a[count($a) - 1];
    $bits = (count($a) - 1) * 16;
    while ($top > 0) { $bits++; $top >>= 1; }
    return $bits;
}
function bn16_shl($a, $bits) {
    if ($bits === 0) return bn16_trim($a);
    $limbShift = (int)($bits / 16);
    $bitShift = $bits % 16;
    $out = array_fill(0, $limbShift, 0);
    $carry = 0;
    foreach ($a as $v) {
        $t = ($v << $bitShift) | $carry;
        $out[] = $t & 0xFFFF;
        $carry = $t >> 16;
    }
    if ($carry) $out[] = $carry;
    return bn16_trim($out);
}
function bn16_shr1($a) {
    /* shift right by 1 bit */
    $out = array_fill(0, count($a), 0);
    $carry = 0;
    for ($i = count($a) - 1; $i >= 0; $i--) {
        $out[$i] = ($a[$i] >> 1) | ($carry << 15);
        $carry = $a[$i] & 1;
    }
    return bn16_trim($out);
}
function bn16_mod($a, $m) {
    /* $a: array (up to 32 limbs). $m: 16 limbs. binary long division. */
    $a = bn16_trim($a);
    $m = bn16_trim($m);
    if (bn16_cmp($a, $m) < 0) {
        /* pad to 16 limbs */
        $r = $a;
        while (count($r) < 16) $r[] = 0;
        return $r;
    }
    $shift = bn16_bitlen($a) - bn16_bitlen($m);
    $ms = bn16_shl($m, $shift);
    for ($i = $shift; $i >= 0; $i--) {
        if (bn16_cmp($a, $ms) >= 0) $a = bn16_sub($a, $ms);
        if ($i > 0) $ms = bn16_shr1($ms);
    }
    $r = $a;
    while (count($r) < 16) $r[] = 0;
    return $r;
}
function bn16_addmod($a, $b, $m) {
    return bn16_mod(bn16_add($a, $b), $m);
}
function bn16_submod($a, $b, $m) {
    if (bn16_cmp($a, $b) >= 0) return bn16_sub($a, $b);
    /* a - b + m */
    return bn16_sub(bn16_add($a, $m), $b);
}
function bn16_mulmod($a, $b, $m) {
    return bn16_mod(bn16_mul($a, $b), $m);
}
function bn16_powmod($base, $exp, $mod) {
    /* $exp: 16-limb array. square and multiply. */
    $result = bn16_one();
    $b = bn16_mod($base, $mod);
    $bits = bn16_bitlen($exp);
    for ($i = 0; $i < $bits; $i++) {
        $limb = (int)($i / 16);
        $bit = ($exp[$limb] >> ($i % 16)) & 1;
        if ($bit) $result = bn16_mulmod($result, $b, $mod);
        if ($i < $bits - 1) $b = bn16_mulmod($b, $b, $mod);
    }
    return $result;
}
function bn16_invmod($a, $m) {
    /* binary extended GCD. returns inv(a) mod m, or null if none. */
    $a = bn16_mod($a, $m);
    if (bn16_is_zero($a)) return null;
    $u = $a; $v = $m;
    $x1 = bn16_one(); $x2 = bn16_zero();
    $m16 = $m;
    while (!bn16_is_zero($u) && bn16_cmp($u, bn16_one()) !== 0 && !bn16_is_zero($v) && bn16_cmp($v, bn16_one()) !== 0) {
        while (bn16_is_even($u)) {
            $u = bn16_shr1($u);
            if (bn16_is_even($x1)) $x1 = bn16_shr1($x1);
            else $x1 = bn16_shr1(bn16_add($x1, $m16));
        }
        while (bn16_is_even($v)) {
            $v = bn16_shr1($v);
            if (bn16_is_even($x2)) $x2 = bn16_shr1($x2);
            else $x2 = bn16_shr1(bn16_add($x2, $m16));
        }
        if (bn16_cmp($u, $v) >= 0) {
            $u = bn16_sub($u, $v);
            if (bn16_cmp($x1, $x2) >= 0) $x1 = bn16_sub($x1, $x2);
            else $x1 = bn16_sub(bn16_add($x1, $m16), $x2);
        } else {
            $v = bn16_sub($v, $u);
            if (bn16_cmp($x2, $x1) >= 0) $x2 = bn16_sub($x2, $x1);
            else $x2 = bn16_sub(bn16_add($x2, $m16), $x1);
        }
    }
    if (bn16_cmp($u, bn16_one()) === 0) return bn16_mod($x1, $m);
    if (bn16_cmp($v, bn16_one()) === 0) return bn16_mod($x2, $m);
    return null;
}

/* ---------- secp256k1 ---------- */
function secp_p() { return bn16_from_hex('fffffffffffffffffffffffffffffffffffffffffffffffffffffffefffffc2f'); }
function secp_n() { return bn16_from_hex('fffffffffffffffffffffffffffffffebaaedce6af48a03bbfd25e8cd0364141'); }
function secp_G() {
    return array(
        bn16_from_hex('79be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798'),
        bn16_from_hex('483ada7726a3c4655da4fbfc0e1108a8fd17b448a68554199c47d08ffb10d4b8'),
    );
}
/* point add (affine). null = infinity. returns point or null. */
function ec_add($P, $Q) {
    $p = secp_p();
    if ($P === null) return $Q;
    if ($Q === null) return $P;
    if (bn16_cmp($P[0], $Q[0]) === 0) {
        if (bn16_cmp($P[1], $Q[1]) !== 0) return null; /* P + (-P) */
        return ec_double($P);
    }
    $num = bn16_submod($Q[1], $P[1], $p);
    $den = bn16_submod($Q[0], $P[0], $p);
    $inv = bn16_invmod($den, $p);
    if ($inv === null) return null;
    $s = bn16_mulmod($num, $inv, $p);
    $x3 = bn16_submod(bn16_submod(bn16_mulmod($s, $s, $p), $P[0], $p), $Q[0], $p);
    $y3 = bn16_submod(bn16_mulmod($s, bn16_submod($P[0], $x3, $p), $p), $P[1], $p);
    return array($x3, $y3);
}
function ec_double($P) {
    $p = secp_p();
    if ($P === null) return null;
    if (bn16_is_zero($P[1])) return null;
    /* s = (3x^2) / (2y) */
    $x2 = bn16_mulmod($P[0], $P[0], $p);
    $three = bn16_from_hex('3');
    $num = bn16_mulmod($three, $x2, $p);
    $two = bn16_from_hex('2');
    $den = bn16_mulmod($two, $P[1], $p);
    $inv = bn16_invmod($den, $p);
    if ($inv === null) return null;
    $s = bn16_mulmod($num, $inv, $p);
    $x3 = bn16_submod(bn16_submod(bn16_mulmod($s, $s, $p), $P[0], $p), $P[0], $p);
    $y3 = bn16_submod(bn16_mulmod($s, bn16_submod($P[0], $x3, $p), $p), $P[1], $p);
    return array($x3, $y3);
}
/* scalar multiply: k (16 limbs) * P. double and add. */
function ec_mul($k, $P) {
    $R = null;
    $bits = bn16_bitlen($k);
    for ($i = $bits - 1; $i >= 0; $i--) {
        $R = ec_double($R);
        $limb = (int)($i / 16);
        $bit = ($k[$limb] >> ($i % 16)) & 1;
        if ($bit) $R = ec_add($R, $P);
    }
    return $R;
}
/* decompress: given x and y-odd flag, return point or null. */
function ec_decompress($x, $yOdd) {
    $p = secp_p();
    /* y^2 = x^3 + 7 */
    $x3 = bn16_mulmod(bn16_mulmod($x, $x, $p), $x, $p);
    $rhs = bn16_addmod($x3, bn16_from_hex('7'), $p);
    /* sqrt: y = rhs^((p+1)/4) mod p (p = 3 mod 4) */
    $exp = ec_p_plus_one_over_4();
    $y = bn16_powmod($rhs, $exp, $p);
    /* verify y^2 == rhs */
    if (bn16_cmp(bn16_mulmod($y, $y, $p), $rhs) !== 0) return null;
    $isOdd = ($y[0] & 1) === 1;
    if ($isOdd !== $yOdd) {
        $y = bn16_submod($p, $y, $p);
    }
    return array($x, $y);
}
function ec_p_plus_one_over_4() {
    /* (p+1)/4 for secp256k1 p, computed as (p+1) >> 2 on limbs. */
    $p = secp_p();
    $pp1 = bn16_add($p, bn16_one());
    $out = array_fill(0, 16, 0);
    $carry = 0;
    for ($i = 15; $i >= 0; $i--) {
        $v = $pp1[$i];
        $out[$i] = ($v >> 2) | ($carry << 14);
        $carry = $v & 3;
    }
    return bn16_trim($out);
}

/* ---------- EIP-191 personal_sign recovery ---------- */
/* returns the recovered 0x address (lowercase) or null. */
function eth_recover_address($msgHashHex, $rHex, $sHex, $v) {
    $p = secp_p(); $n = secp_n();
    $hash = bn16_from_hex($msgHashHex);
    $r = bn16_from_hex($rHex);
    $s = bn16_from_hex($sHex);
    if (bn16_is_zero($r) || bn16_is_zero($s)) return null;
    if (bn16_cmp($r, $n) >= 0 || bn16_cmp($s, $n) >= 0) return null;
    /* Reject malleable signatures: s must be in the lower half of n.
     * Every current wallet signs low-s, so genuine signatures pass.
     * (Audit hardening, 21 Nov 2026.) */
    if (bn16_cmp($s, bn16_shr1($n)) > 0) return null;
    if ($v === 27 || $v === 28) $recid = $v - 27;
    elseif ($v === 0 || $v === 1) $recid = $v;
    else return null;
    /* x = r + (recid>>1)*n */
    $x = $r;
    if ($recid >= 2) $x = bn16_add($x, $n);
    if (bn16_cmp($x, $p) >= 0) return null;
    $R = ec_decompress($x, ($recid & 1) === 1);
    if ($R === null) return null;
    $rInv = bn16_invmod($r, $n);
    if ($rInv === null) return null;
    /* u1 = -hash * rInv mod n ; u2 = s * rInv mod n */
    $negHash = bn16_submod($n, $hash, $n);
    if (bn16_is_zero($hash)) $negHash = bn16_zero();
    $u1 = bn16_mulmod($negHash, $rInv, $n);
    $u2 = bn16_mulmod($s, $rInv, $n);
    $Q = ec_add(ec_mul($u1, secp_G()), ec_mul($u2, $R));
    if ($Q === null) return null;
    $pub = hex2bin(bn16_to_hex($Q[0]) . bn16_to_hex($Q[1]));
    $h = keccak256($pub);
    return '0x' . substr(bin2hex($h), 24);
}
/* EIP-191 personal_sign message hash (hex) for a UTF-8 message string. */
function eth_personal_hash_hex($message) {
    $prefix = "\x19Ethereum Signed Message:\n" . strlen($message) . $message;
    return bin2hex(keccak256($prefix));
}

/* ---------- wallet linking (free signature, no deposit) ---------- */
/* A wallet is linked to Prognos Labs when its owner signs the link
 * message with it. Linking is free: no onchain transaction, no gas,
 * no funds moved. A linked wallet can browse and see markets. It still
 * needs a USDT deposit before it can trade, and its first deposit is
 * what activates it with the trading service. The signature itself is
 * never stored; only the wallet address and the time it was linked. */

function link_message_text($nonce = null) {
    if ($nonce === null || $nonce === '') return 'Link this wallet to Prognos Labs';
    return "Link this wallet to Prognos Labs\nNonce: " . strtolower($nonce);
}

/* Where the wallet-linking state lives: linked wallets, link nonces and
 * session-token hashes. By default this is cache/ next to this file,
 * which cache/.htaccess denies to the web (verified under Apache 2.4 on
 * the sandbox, 21 Nov 2026: every state file returns 403, only the
 * placeholder index.html is served). Set PROGNOS_STATE_DIR to move the
 * state outside the web root entirely, the same way BROKER_CONFIG_PATH
 * moves the broker key out; on the live host that is the stronger
 * layout. The default is unchanged, so existing deploys keep working. */
function prognos_state_dir() {
    $env = getenv('PROGNOS_STATE_DIR');
    if (is_string($env) && $env !== '') return rtrim($env, '/');
    return __DIR__ . '/cache';
}

function linked_file_path() {
    return prognos_state_dir() . '/linked-wallets.jsonl';
}

function wallet_is_linked($address) {
    if (!is_string($address) || $address === '') return false;
    $want = strtolower(trim($address));
    $p = linked_file_path();
    if (!is_file($p)) return false;
    $fh = @fopen($p, 'r');
    if ($fh === false) return false;
    $found = false;
    while (($line = fgets($fh)) !== false) {
        $line = trim($line);
        if ($line === '') continue;
        $d = json_decode($line, true);
        if (is_array($d) && isset($d['address']) && strtolower((string) $d['address']) === $want) {
            $found = true;
            break;
        }
    }
    fclose($fh);
    return $found;
}

function wallet_record_linked($address) {
    $want = strtolower(trim($address));
    if (wallet_is_linked($want)) return true;
    $dir = dirname(linked_file_path());
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    $line = json_encode(array('address' => $want, 'linked_at' => time())) . "\n";
    $ok = @file_put_contents(linked_file_path(), $line, FILE_APPEND | LOCK_EX);
    return $ok !== false;
}

/* ---------- trading sessions (one signature, then a session token) ---------- */
/* Linking proves the wallet owner once (free signature). The backend then
 * issues a random session token bound to that wallet, valid 24 hours.
 * Every wallet-scoped trading call (place_order, deposit_fee,
 * deposit_sign, balance, orders, positions) must present the session
 * token for that wallet. Without it, anyone who merely knows a linked
 * wallet address could place orders and spend that wallet's funds.
 * Only the SHA-256 hash of a token is stored server-side, never the
 * token itself, so reading the sessions file does not yield a usable
 * token. Tokens are compared with hash_equals to avoid timing leaks. */

/* A link signature is only valid for a single-use nonce the backend
 * issues first (action=link_nonce). Without this, the link message
 * ("Link this wallet to Prognos Labs") is a fixed string, and a leaked
 * or phished signature could be replayed forever to mint fresh sessions
 * for that wallet. The nonce makes each signature usable exactly once
 * and only within 10 minutes of issue. */

function link_nonce_file_path() {
    return prognos_state_dir() . '/link-nonces.jsonl';
}

function link_nonce_issue() {
    $nonce = bin2hex(random_bytes(16));
    $now = time();
    $dir = dirname(link_nonce_file_path());
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    $fp = @fopen(link_nonce_file_path(), 'c+');
    if ($fp === false) return null;
    if (!flock($fp, LOCK_EX)) { fclose($fp); return null; }
    $kept = array();
    rewind($fp);
    while (($line = fgets($fp)) !== false) {
        $line = trim($line);
        if ($line === '') continue;
        $d = json_decode($line, true);
        if (is_array($d) && isset($d['nonce'], $d['expires']) && (int) $d['expires'] > $now) {
            $kept[] = $line;
        }
    }
    $kept[] = json_encode(array('nonce' => $nonce, 'created' => $now, 'expires' => $now + 600));
    ftruncate($fp, 0);
    rewind($fp);
    fwrite($fp, implode("\n", $kept) . "\n");
    fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
    return $nonce;
}

/* Consume a nonce: returns true only if the nonce exists, is unexpired
 * and has not been used before. A used nonce is removed atomically. */
function link_nonce_consume($nonce) {
    if (!is_string($nonce) || !preg_match('/^[0-9a-fA-F]{32}$/', $nonce)) return false;
    $nonce = strtolower($nonce);
    $p = link_nonce_file_path();
    if (!is_file($p)) return false;
    $fp = @fopen($p, 'c+');
    if ($fp === false) return false;
    if (!flock($fp, LOCK_EX)) { fclose($fp); return false; }
    $now = time();
    $kept = array();
    $found = false;
    rewind($fp);
    while (($line = fgets($fp)) !== false) {
        $line = trim($line);
        if ($line === '') continue;
        $d = json_decode($line, true);
        if (!is_array($d) || !isset($d['nonce'], $d['expires'])) continue;
        if ((int) $d['expires'] <= $now) continue;
        if (strtolower((string) $d['nonce']) === $nonce) { $found = true; continue; }
        $kept[] = $line;
    }
    ftruncate($fp, 0);
    rewind($fp);
    if ($kept) fwrite($fp, implode("\n", $kept) . "\n");
    fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
    return $found;
}

function link_message_nonce($message) {
    if (!is_string($message)) return null;
    if (preg_match('/^Link this wallet to Prognos Labs\nNonce: ([0-9a-fA-F]{32})$/', trim($message), $m)) {
        return strtolower($m[1]);
    }
    return null;
}

function session_file_path() {
    return prognos_state_dir() . '/sessions.jsonl';
}

function session_create($address) {
    $want = strtolower(trim($address));
    $token = bin2hex(random_bytes(32));
    $now = time();
    $rec = array(
        'token_hash' => hash('sha256', $token),
        'address' => $want,
        'created' => $now,
        'expires' => $now + 86400,
    );
    $dir = dirname(session_file_path());
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    /* append the new session, then drop expired ones in one locked pass. */
    $fp = @fopen(session_file_path(), 'c+');
    if ($fp === false) return null;
    if (!flock($fp, LOCK_EX)) { fclose($fp); return null; }
    $kept = array();
    rewind($fp);
    while (($line = fgets($fp)) !== false) {
        $line = trim($line);
        if ($line === '') continue;
        $d = json_decode($line, true);
        if (is_array($d) && isset($d['expires']) && (int) $d['expires'] > $now
            && isset($d['token_hash'], $d['address'])) {
            $kept[] = $line;
        }
    }
    $kept[] = json_encode($rec);
    ftruncate($fp, 0);
    rewind($fp);
    fwrite($fp, implode("\n", $kept) . "\n");
    fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
    return $token;
}

function session_valid($address, $token) {
    if (!is_string($address) || $address === '' || !is_string($token) || $token === '') return false;
    if (!preg_match('/^[0-9a-fA-F]{64}$/', $token)) return false;
    $wantAddr = strtolower(trim($address));
    $wantHash = hash('sha256', strtolower($token));
    $p = session_file_path();
    if (!is_file($p)) return false;
    $fh = @fopen($p, 'r');
    if ($fh === false) return false;
    $now = time();
    $ok = false;
    while (($line = fgets($fh)) !== false) {
        $line = trim($line);
        if ($line === '') continue;
        $d = json_decode($line, true);
        if (!is_array($d) || !isset($d['token_hash'], $d['address'], $d['expires'])) continue;
        if ((int) $d['expires'] <= $now) continue;
        if (strtolower((string) $d['address']) !== $wantAddr) continue;
        if (hash_equals((string) $d['token_hash'], $wantHash)) { $ok = true; break; }
    }
    fclose($fh);
    return $ok;
}

/* Read a session token from a POST body field or the
 * X-Prognos-Session header. Returns the token string or null.
 * Tokens in URLs leak through history, logs and referrers, so the
 * query string is never accepted. */
function session_token_from_request($in) {
    if (is_array($in) && isset($in['session']) && is_string($in['session']) && $in['session'] !== '') {
        return trim($in['session']);
    }
    $h = null;
    if (function_exists('getallheaders')) {
        $headers = getallheaders();
        foreach ($headers as $k => $v) {
            if (strtolower($k) === 'x-prognos-session') { $h = $v; break; }
        }
    }
    if ($h === null && isset($_SERVER['HTTP_X_PROGNOS_SESSION'])) $h = $_SERVER['HTTP_X_PROGNOS_SESSION'];
    if (is_string($h) && trim($h) !== '') return trim($h);
    return null;
}

/* Require a valid session for this wallet, or fail closed with the
 * professional link message. Call at the top of every wallet-scoped
 * trading action. */
function require_wallet_session($wallet, $in) {
    $tok = session_token_from_request($in);
    if ($tok === null || !session_valid($wallet, $tok)) {
        http_response_code(403);
        echo json_encode(array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link'));
        exit;
    }
}

/* Per-IP rate limits for the unauthenticated endpoints (audit fix,
 * 21 Nov 2026). Before this, link_nonce answered every call: 100
 * nonces in about a second on the sandbox, each one rewriting the
 * whole nonce file, so a flood grew the file without bound inside the
 * 10-minute window. The limits are generous on purpose: on the live
 * host many visitors may share one REMOTE_ADDR behind a proxy, so the
 * caps only stop floods, never normal use. Counts live in the state
 * dir next to the sessions file. */
/* Rate-limit store failure is fail open by design, but it must be
 * visible: log an ALERT and stamp a health file, so limits are
 * never silently off. */
function rate_limit_store_alert($why) {
    error_log('prognos ALERT rate limit store unavailable (' . $why . '): fail open, rate limits not enforced');
    $p = prognos_state_dir() . '/rate-limit-alert.json';
    @file_put_contents($p, json_encode(array('at' => time(), 'why' => (string) $why)));
}

function rate_limit_hit($key, $max, $windowSecs) {
    $p = prognos_state_dir() . '/rate-limits.json';
    $dir = dirname($p);
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    $fp = @fopen($p, 'c+');
    if ($fp === false) { rate_limit_store_alert('open'); return false; } /* cannot track: fail open, never block users on an IO error */
    if (!flock($fp, LOCK_EX)) { fclose($fp); rate_limit_store_alert('lock'); return false; }
    $now = time();
    $raw = '';
    rewind($fp);
    while (!feof($fp)) { $raw .= fread($fp, 8192); }
    $data = json_decode($raw, true);
    if (!is_array($data)) $data = array();
    if (!isset($data[$key]) || !is_array($data[$key])) $data[$key] = array();
    $data[$key] = array_values(array_filter($data[$key], function ($t) use ($now, $windowSecs) {
        return ($now - (int) $t) < $windowSecs;
    }));
    $hit = count($data[$key]) >= $max;
    if (!$hit) {
        $data[$key][] = $now;
        foreach ($data as $k => $v) { if (empty($v)) unset($data[$k]); }
        ftruncate($fp, 0);
        rewind($fp);
        fwrite($fp, json_encode($data));
        fflush($fp);
    }
    flock($fp, LOCK_UN);
    fclose($fp);
    return $hit;
}

function rate_limit_ip_key($action) {
    $ip = isset($_SERVER['REMOTE_ADDR']) ? (string) $_SERVER['REMOTE_ADDR'] : 'unknown';
    return $action . ':' . $ip;
}

/* Per-wallet and per-IP limits for money actions (audit fix,
 * 5 Dec 2026). Limits are generous for real users: 30 calls a
 * minute per wallet and 120 a minute per IP, per action. */
function money_rate_limit($wallet, $action) {
    $wkey = 'mw:' . $action . ':' . strtolower((string) $wallet);
    if (rate_limit_hit($wkey, 30, 60) || rate_limit_hit(rate_limit_ip_key('mip:' . $action), 120, 60)) {
        fail('Too many requests. Please wait a moment and try again.', 429);
    }
}

/* Exclusive per-wallet lock for money actions. Holding this lock
 * across the dedup check, the broker call and the record write
 * stops two concurrent requests for the same wallet from both
 * passing the dedup check. Returns the lock handle, or null when
 * the lock cannot be taken; callers fail closed on null.
 * Bounded wait: try at once, retry for up to 3 seconds, then
 * give up. A stuck holder never queues callers indefinitely.
 * flock self-releases on process death; no mtime stale-lock
 * release is used. */
function wallet_lock_acquire($scope, $wallet) {
    $dir = prognos_state_dir() . '/locks';
    if (!is_dir($dir)) @mkdir($dir, 0700, true);
    $name = $scope . '-' . substr(hash('sha256', strtolower((string) $wallet)), 0, 24) . '.lock';
    $fp = @fopen($dir . '/' . $name, 'c');
    if ($fp === false) return null;
    $deadline = microtime(true) + 3.0;
    while (true) {
        if (flock($fp, LOCK_EX | LOCK_NB)) return $fp;
        if (microtime(true) >= $deadline) {
            error_log('prognos wallet lock timeout scope=' . $scope);
            fclose($fp);
            return null;
        }
        usleep(100000);
    }
}

function wallet_lock_release($fp) {
    if ($fp !== null && $fp !== false) {
        flock($fp, LOCK_UN);
        fclose($fp);
    }
}

/* Read a jsonl state file into decoded records. A partial last
 * line from a concurrent append decodes to nothing and is
 * skipped; same-wallet appends are serialized by the wallet
 * lock, so a wallet never reads its own partial line. */
function jsonl_read_records($path) {
    $out = array();
    if (!is_file($path)) return $out;
    $lines = @file($path, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
    if (!is_array($lines)) return $out;
    foreach ($lines as $ln) {
        $d = json_decode($ln, true);
        if (is_array($d)) $out[] = $d;
    }
    return $out;
}

/* Append one record to a jsonl state file. Returns true only
 * when the full line was written and flushed. Money actions
 * fail closed when this returns false. */
function jsonl_append_record($path, $rec) {
    $dir = dirname($path);
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    $line = json_encode($rec) . "\n";
    if ($line === "\n" || $line === false) return false;
    $fp = @fopen($path, 'a');
    if ($fp === false) return false;
    if (!flock($fp, LOCK_EX)) { fclose($fp); return false; }
    fseek($fp, 0, SEEK_END);
    $written = fwrite($fp, $line);
    $ok = ($written === strlen($line)) && fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
    return $ok;
}

/* Canonical decimal form for amount comparison: 5, 5.0 and
 * 05.00 all become "5". Returns null for anything that is not
 * a plain non-negative decimal string. */
function decimal_normalize($v) {
    if (!is_string($v) && !is_int($v) && !is_float($v)) return null;
    $s = trim((string) $v);
    if (!preg_match('/^(\d+)(?:\.(\d+))?$/', $s, $m)) return null;
    $whole = ltrim($m[1], '0');
    if ($whole === '') $whole = '0';
    $frac = isset($m[2]) ? rtrim($m[2], '0') : '';
    return $frac === '' ? $whole : $whole . '.' . $frac;
}

function amounts_equal($a, $b) {
    $na = decimal_normalize($a);
    $nb = decimal_normalize($b);
    return $na !== null && $nb !== null && $na === $nb;
}

/* Strict decimal parser for fee values. Accepts an int, or a
 * string of digits with an optional fraction of at most
 * $maxDecimals digits. Rejects exponent forms, signs, spaces
 * inside the number and fractions longer than the cap, so
 * "1e3" can never silently become 1. A float is accepted only
 * when it is exactly representable at the capped precision.
 * Returns the normalized decimal string, or null. */
function parse_strict_decimal($v, $maxDecimals = 6) {
    if (is_int($v)) {
        if ($v < 0) return null;
        return (string) $v;
    }
    if (is_float($v)) {
        if (!is_finite($v) || $v < 0) return null;
        $s = sprintf('%.' . $maxDecimals . 'F', $v);
        if (abs((float) $s - $v) > 1e-9) return null;
        return decimal_normalize($s);
    }
    if (!is_string($v)) return null;
    $s = trim($v);
    if (!preg_match('/^\d+(\.\d{1,' . $maxDecimals . '})?$/', $s)) return null;
    return decimal_normalize($s);
}

/* Convert a strict decimal string to integer micro units
 * (6 decimals) without float rounding. The caller bounds the
 * magnitude first, so the result fits a 64-bit int. */
function decimal_to_micro($normalized) {
    $parts = explode('.', $normalized, 2);
    $whole = $parts[0];
    if (strlen($whole) > 12) return -1;
    if (isset($parts[1]) && strlen($parts[1]) > 6) return -1;
    $frac = isset($parts[1]) ? str_pad($parts[1], 6, '0') : '000000';
    return (int) $whole * 1000000 + (int) $frac;
}

/* An idempotency key safe to place in a header: 8 to 80
 * characters, letters, digits, hyphen and underscore. */
function valid_idem_key($k) {
    return is_string($k) && preg_match('/^[A-Za-z0-9][A-Za-z0-9\-_]{7,79}$/', $k) === 1;
}

function new_uuid() {
    $b = random_bytes(16);
    $b[6] = chr((ord($b[6]) & 0x0f) | 0x40);
    $b[8] = chr((ord($b[8]) & 0x3f) | 0x80);
    $h = bin2hex($b);
    return substr($h, 0, 8) . '-' . substr($h, 8, 4) . '-' . substr($h, 12, 4) . '-' . substr($h, 16, 4) . '-' . substr($h, 20, 12);
}

/* True only when the broker reply is a business success, not
 * merely an HTTP 2xx. A reply carrying a non-zero code, or an
 * error label without a success code, is a refusal even when
 * the HTTP status is 200. */
function broker_json_success($dec) {
    if (!is_array($dec) || empty($dec)) return false;
    if (isset($dec['code'])) {
        $c = $dec['code'];
        if (is_numeric($c)) {
            $ci = (int) $c;
            if ($ci !== 0 && $ci !== 200) return false;
        } elseif (is_string($c) && $c !== '' && strtolower($c) !== 'success' && strtolower($c) !== 'ok') {
            return false;
        }
    }
    if (isset($dec['label']) && is_string($dec['label']) && $dec['label'] !== '') {
        $hasOkCode = isset($dec['code']) && is_numeric($dec['code']) && ((int) $dec['code'] === 0 || (int) $dec['code'] === 200);
        if (!$hasOkCode) return false;
    }
    if (isset($dec['success']) && $dec['success'] === false) return false;
    return true;
}

/* Pin a client-supplied token to the known USDT contract for
 * the chain. Returns the pinned token, or fails plainly. */
function pinned_usdt_token($chain, $clientToken, $context) {
    $expected = broker_usdt_address($chain);
    if ($expected === null) fail('Choose BNB Smart Chain (BSC), Ethereum or Arbitrum.', 400);
    $token = clean_token_address($clientToken);
    if ($token === null) return $expected;
    if (strtolower($token) !== strtolower($expected)) {
        if ($context === 'withdraw') fail('That token is not supported for withdrawals on this network.', 400);
        fail('That token is not supported for deposits on this network.', 400);
    }
    return $expected;
}

/* verify a link signature and record the wallet. */
function action_link_wallet() {
    if (rate_limit_hit(rate_limit_ip_key('link_wallet'), 60, 3600)) {
        fail('Too many link attempts. Please try again later.', 429);
    }
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    $message = isset($in['message']) ? (string) $in['message'] : '';
    /* The message must carry a single-use nonce issued by action=link_nonce.
     * A fixed message would make the signature replayable forever. */
    $nonce = link_message_nonce($message);
    if ($nonce === null) fail('That link message is not recognised. Please try again.', 400);
    $sig = isset($in['signature']) ? trim((string) $in['signature']) : '';
    if (!preg_match('/^0x[0-9a-fA-F]{130}$/', $sig)) fail('A valid signature is required. Please sign the link message again.', 400);
    $sigHex = substr($sig, 2);
    $rHex = substr($sigHex, 0, 64);
    $sHex = substr($sigHex, 64, 64);
    $v = hexdec(substr($sigHex, 128, 2));
    $hash = eth_personal_hash_hex($message);
    $recovered = eth_recover_address($hash, $rHex, $sHex, $v);
    if ($recovered === null || strtolower($recovered) !== strtolower($wallet)) {
        fail('That signature does not match this wallet. Please sign the link message again.', 400);
    }
    /* Consume the nonce only after the signature is verified, so a failed
     * attempt does not burn a fresh nonce. A replayed signature fails here
     * because its nonce is already used. */
    if (!link_nonce_consume($nonce)) fail('That link has expired. Please try again.', 400);
    if (!wallet_record_linked($wallet)) fail('The wallet could not be linked. Please try again.', 500);
    $session = session_create($wallet);
    if ($session === null) fail('The wallet could not be linked. Please try again.', 500);
    echo json_encode(array('linked' => true, 'address' => strtolower($wallet), 'session' => $session));
}

/* issue a single-use link nonce (valid 10 minutes). */
function action_link_nonce() {
    if (rate_limit_hit(rate_limit_ip_key('link_nonce'), 120, 3600)) {
        fail('Too many link attempts. Please try again later.', 429);
    }
    $nonce = link_nonce_issue();
    if ($nonce === null) fail('The link could not be started. Please try again.', 500);
    echo json_encode(array('nonce' => $nonce));
}

/* whether a wallet is linked. */
function action_link_status() {
    if (rate_limit_hit(rate_limit_ip_key('link_status'), 120, 3600)) {
        fail('Too many requests. Please try again later.', 429);
    }
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    echo json_encode(array('linked' => wallet_is_linked($wallet), 'address' => strtolower($wallet)));
}

/* ---------- wallet registration with the trading service ---------- */
/* Registration must finish before a wallet's first deposit, or the
 * deposit fee call answers that the wallet is not bound. The flow is:
 *   1. register_message: server fetches the signing message and its
 *      timestamp from GET /api/v4/dexbuilder/users/sign-message.
 *   2. The wallet signs that exact message (personal_sign for EVM).
 *   3. register_submit: server posts chain, address, sign and the
 *      timestamp to POST /api/v4/dexbuilder/users/register, with a
 *      nonempty Idempotency-Key header. Registering the same address
 *      again updates the user and completes any pending binding.
 * register_status checks GET /api/v4/dexbuilder/users/resolve so a
 * wallet that is already registered skips the second signature.
 * All three need a valid link session for the wallet, and all three
 * are EVM only: the website signs through MetaMask personal_sign. */

/* Call a DexBuilder users endpoint and return its data array, or fail
 * closed with a plain message. A code of 0 is business success; the
 * HTTP status alone is not enough. */
function users_endpoint_data($method, $path, $query, $body, $wallet, $extraHeaders = array()) {
    list($code, $dec, $raw, $err) = broker_call($method, $path, $query, $body, $wallet, null, $extraHeaders);
    if ($err !== null) {
        error_log('prognos users call failed: ' . $err);
        fail('Registration is not available right now. Please try again later.', 502);
    }
    if ($dec === null) {
        error_log('prognos users call returned an unreadable reply for ' . $path);
        fail('Registration is not available right now. Please try again later.', 502);
    }
    if ($code < 200 || $code >= 300 || !isset($dec['code']) || (int) $dec['code'] !== 0) {
        $msg = isset($dec['message']) && $dec['message'] !== '' ? (string) $dec['message'] : '';
        $label = isset($dec['label']) ? (string) $dec['label'] : '';
        error_log('prognos users error ' . $path . ' code=' . $code . ' label=' . $label . ' message=' . $msg);
        fail('Registration is not available right now. Please try again later.', 502);
    }
    return isset($dec['data']) && is_array($dec['data']) ? $dec['data'] : array();
}

/* Fetch the registration signing message and timestamp for a wallet. */
function action_register_message() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    if (stripos($wallet, '0x') !== 0) fail('Registration here works for EVM wallets. Please link an EVM wallet.', 400);
    require_wallet_session($wallet, null);
    $data = users_endpoint_data('GET', '/api/v4/dexbuilder/users/sign-message', 'chain=evm&address=' . strtolower($wallet), null, $wallet);
    if (!isset($data['message']) || !is_string($data['message']) || $data['message'] === '' || !isset($data['timestamp'])) {
        error_log('prognos users sign-message reply missing message or timestamp');
        fail('Registration is not available right now. Please try again later.', 502);
    }
    echo json_encode(array('message' => $data['message'], 'timestamp' => (int) $data['timestamp']));
}

/* Submit the wallet signature for the registration message. */
function action_register_submit() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    if (stripos($wallet, '0x') !== 0) fail('Registration here works for EVM wallets. Please link an EVM wallet.', 400);
    require_wallet_session($wallet, $in);
    $sign = isset($in['sign']) ? trim((string) $in['sign']) : '';
    if (!preg_match('/^0x[0-9a-fA-F]{130}$/', $sign)) fail('A valid signature is required. Please sign the registration message again.', 400);
    $ts = isset($in['timestamp']) ? $in['timestamp'] : null;
    if ($ts === null || !is_numeric($ts) || (int) $ts <= 0) fail('A valid registration timestamp is required. Please try again.', 400);
    $body = json_encode(array('chain' => 'evm', 'address' => strtolower($wallet), 'sign' => $sign, 'timestamp' => (int) $ts));
    $data = users_endpoint_data('POST', '/api/v4/dexbuilder/users/register', '', $body, $wallet, array('Idempotency-Key: register-' . strtolower($wallet)));
    $out = array('registered' => true, 'address' => strtolower($wallet));
    if (isset($data['bound'])) $out['bound'] = (bool) $data['bound'];
    if (isset($data['broker_uid'])) $out['broker_uid'] = (string) $data['broker_uid'];
    if (isset($data['user_id'])) $out['user_id'] = (string) $data['user_id'];
    echo json_encode($out);
}

/* Check whether a wallet is already registered. An unregistered wallet
 * answers HTTP 200 with registered false, so this is not an error. */
function action_register_status() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    if (stripos($wallet, '0x') !== 0) fail('Registration here works for EVM wallets. Please link an EVM wallet.', 400);
    require_wallet_session($wallet, null);
    $data = users_endpoint_data('GET', '/api/v4/dexbuilder/users/resolve', 'chain=evm&address=' . strtolower($wallet), null, $wallet);
    $out = array('registered' => !empty($data['registered']), 'address' => strtolower($wallet));
    if (isset($data['broker_uid'])) $out['broker_uid'] = (string) $data['broker_uid'];
    if (isset($data['user_id'])) $out['user_id'] = (string) $data['user_id'];
    echo json_encode($out);
}

/* Does this session token belong to this wallet, right now? Read-only
 * and no broker call: the app uses it to check a session it was handed
 * in a redirect before storing it. A valid session for a wallet that
 * has not deposited yet still answers ok here (balance would not, so
 * balance is the wrong check for the handoff). The token may arrive
 * in the X-Prognos-Session header, the POST body, or the query. */
function action_session_status() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    $tok = session_token_from_request(null);
    if ($tok === null || !session_valid($wallet, $tok)) {
        http_response_code(403);
        echo json_encode(array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link'));
        exit;
    }
    echo json_encode(array('ok' => true, 'address' => strtolower($wallet)));
}

/* an EVM 0x address (40 hex) or a Solana base58 address. */
function clean_wallet($v) {
    if (!is_string($v) || $v === '') return null;
    $v = trim($v);
    if (preg_match('/^0x[0-9a-fA-F]{40}$/', $v)) return $v;
    if (preg_match('/^[1-9A-HJ-NP-Za-km-z]{32,44}$/', $v)) return $v;
    return null;
}

/* Deposit and withdrawal networks the trading service serves
 * for this product. Any other chain is refused plainly at the
 * action layer. */
function clean_chain($v) {
    if (!is_string($v)) return null;
    $v = strtolower(trim($v));
    if (in_array($v, array('bsc', 'ethereum', 'arbitrum'), true)) return $v;
    return null;
}

/* a decimal string amount, no exponent, at most 18 decimals, greater than zero. */
function clean_amount($v, $maxDecimals = 18) {
    if (!is_string($v) && !is_numeric($v)) return null;
    $s = trim((string) $v);
    if ($s === '' || !preg_match('/^\d+(\.\d{1,' . $maxDecimals . '})?$/', $s)) return null;
    if ((float) $s <= 0) return null;
    return $s;
}

function clean_token_address($v) {
    if (!is_string($v) || $v === '') return null;
    $v = trim($v);
    if ($v === '0x0000000000000000000000000000000000000000') return $v;
    if (preg_match('/^0x[0-9a-fA-F]{40}$/', $v)) return $v;
    if (preg_match('/^[1-9A-HJ-NP-Za-km-z]{32,44}$/', $v)) return $v;
    return null;
}

function broker_json_input() {
    $raw = file_get_contents('php://input');
    if (is_string($raw) && strlen($raw) > 65536) fail('That request was too large. Please try again.', 400);
    $data = json_decode($raw, true);
    if (!is_array($data)) fail('A JSON body is required.', 400);
    return $data;
}

/* USDT contract per chain, for the deposit form. */
function broker_usdt_address($chain) {
    $map = array(
        'bsc' => '0x55d398326f99059fF775485246999027B3197955',
        'ethereum' => '0xdAC17F958D2ee523a2206206994597C13D831ec7',
        'arbitrum' => '0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9',
    );
    return isset($map[$chain]) ? $map[$chain] : null;
}

/* fee estimate for a USDT deposit. a quote only; it moves no funds. */
function action_deposit_fee() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'deposit_fee');
    $chain = clean_chain(isset($in['chain']) ? $in['chain'] : null);
    if ($chain === null) fail('Choose BNB Smart Chain (BSC), Ethereum or Arbitrum.', 400);
    $amount = clean_amount(isset($in['token_amount']) ? $in['token_amount'] : null);
    if ($amount === null) fail('A valid USDT amount is required.', 400);
    $token = pinned_usdt_token($chain, isset($in['token_address']) ? $in['token_address'] : null, 'deposit');
    $body = json_encode(array(
        'address' => $wallet,
        'chain' => $chain,
        'token_address' => $token,
        'token_amount' => $amount,
        'token_symbol' => 'USDT',
    ));
    broker_passthrough('POST', '/api/v4/dexbuilder/deposit/fee', '', $body, $wallet, null, 'deposit');
}

/*
 * Deposit signing data: the contract address and calldata the user signs
 * in their own wallet to move USDT onchain into their Vault. This call
 * itself moves no funds; the user signs the onchain transaction after.
 * A first successful call may bind the user's account to the Broker.
 * native_fee is passed unchanged as int64; lz_fee is converted from the
 * USDT decimal string to int64 with six decimals (0.5 becomes 500000).
 */
function action_deposit_sign() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'deposit_sign');
    $chain = clean_chain(isset($in['chain']) ? $in['chain'] : null);
    if ($chain === null) fail('Choose BNB Smart Chain (BSC), Ethereum or Arbitrum.', 400);
    $amount = clean_amount(isset($in['token_amount']) ? $in['token_amount'] : null);
    if ($amount === null) fail('A valid USDT amount is required.', 400);
    $token = pinned_usdt_token($chain, isset($in['token_address']) ? $in['token_address'] : null, 'deposit');
    /* native_fee is an integer count of the native coin smallest
     * unit. Accept an int or a plain digit string only, bounded
     * to a sane deposit fee, so fractions and exponent forms
     * cannot truncate into a wrong value. */
    $nativeRaw = isset($in['native_fee']) ? $in['native_fee'] : null;
    $native_fee = null;
    if (is_int($nativeRaw) && $nativeRaw >= 0) {
        $native_fee = $nativeRaw;
    } elseif (is_string($nativeRaw) && preg_match('/^\d+$/', trim($nativeRaw))) {
        $digits = ltrim(trim($nativeRaw), '0');
        if ($digits === '') $digits = '0';
        if (strlen($digits) < 19 || (strlen($digits) === 19 && strcmp($digits, '5000000000000000000') <= 0)) {
            $native_fee = (int) $digits;
        }
    }
    if ($native_fee === null || $native_fee < 0) fail('A valid native_fee is required. Get it from the fee estimate first.', 400);
    /* lz_fee is a USDT decimal with at most 6 decimals. The
     * strict parser rejects exponent forms and longer
     * fractions instead of truncating them. */
    $lzNorm = parse_strict_decimal(isset($in['lz_fee']) ? $in['lz_fee'] : null, 6);
    if ($lzNorm === null) fail('A valid lz_fee is required. Get it from the fee estimate first.', 400);
    if ((float) $lzNorm > 1000000.0) fail('A valid lz_fee is required. Get it from the fee estimate first.', 400);
    $lz_fee = decimal_to_micro($lzNorm);
    if ($lz_fee < 0) fail('A valid lz_fee is required. Get it from the fee estimate first.', 400);
    $body = json_encode(array(
        'address' => $wallet,
        'chain' => $chain,
        'token_address' => $token,
        'token_amount' => $amount,
        'token_symbol' => 'USDT',
        'native_fee' => $native_fee,
        'lz_fee' => $lz_fee,
    ));
    list($code, $dec, $raw, $err) = broker_call('POST', '/api/v4/dexbuilder/deposit/sign_data', '', $body, $wallet, 3);
    if ($err !== null) {
        error_log('prognos deposit sign failed: ' . $err);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    if ($dec === null) {
        error_log('prognos deposit sign returned an unreadable reply');
        fail('Trading is not available right now. Please try again later.', 502);
    }
    if ($code < 200 || $code >= 300 || !broker_json_success($dec)) {
        $msg = isset($dec['message']) && $dec['message'] !== '' ? (string) $dec['message'] : '';
        $label = isset($dec['label']) ? (string) $dec['label'] : '';
        error_log('prognos deposit sign error code=' . $code . ' label=' . $label . ' message=' . $msg);
        $mapped = broker_user_message($label, $msg, $wallet, 'deposit');
        if ($mapped !== null) {
            $out = array('error' => $mapped['error']);
            if ($mapped['action'] !== null) $out['action'] = $mapped['action'];
            http_response_code($code >= 400 && $code < 600 ? $code : 502);
            echo json_encode($out);
            exit;
        }
        http_response_code($code >= 400 && $code < 600 ? $code : 502);
        echo json_encode(array('error' => 'Something went wrong. Please try again.'));
        exit;
    }
    /* When the signing data names a token, it must be the known
     * USDT contract for this chain. The deposit contract address
     * is a different field and is not checked here. */
    $respToken = null;
    $scope = (isset($dec['data']) && is_array($dec['data'])) ? $dec['data'] : $dec;
    foreach (array('token_address', 'tokenAddress', 'token') as $k) {
        if (isset($scope[$k]) && is_string($scope[$k]) && $scope[$k] !== '') { $respToken = $scope[$k]; break; }
    }
    if ($respToken !== null && strtolower($respToken) !== strtolower($token)) {
        error_log('prognos deposit sign token mismatch for chain ' . $chain);
        fail('Deposit details did not match this network. Review the deposit again.', 502);
    }
    echo $raw;
}

/* deposit status: poll after the user sends the onchain deposit
 * transaction, until the deposit is credited to the Vault. tx_hash
 * is the hash the wallet returned for the deposit transaction. */
function action_deposit_status() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $tx = isset($_GET['tx_hash']) ? trim((string) $_GET['tx_hash']) : '';
    if (!preg_match('/^0x[0-9a-fA-F]{64}$/', $tx)) fail('A valid deposit transaction hash is required.', 400);
    broker_passthrough('GET', '/api/v4/dexbuilder/deposit/status', 'tx_hash=' . $tx, null, $wallet, null, 'deposit');
}

/* deposit history: the user's past deposits, newest first. */
function action_deposit_history() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $page = clean_int(isset($_GET['page']) ? $_GET['page'] : null, 1, 1, 1000);
    $size = clean_int(isset($_GET['page_size']) ? $_GET['page_size'] : null, 20, 1, 100);
    broker_passthrough('GET', '/api/v4/dexbuilder/deposit/history', 'page=' . $page . '&page_size=' . $size, null, $wallet, null, 'deposit');
}

/* withdrawal signing data: the typed data the user signs in their own
 * wallet to request a withdrawal. Nothing is broadcast and no funds
 * move here; the signature goes to withdraw_submit next. For EVM the
 * data is EIP-712 typed data, signed with eth_signTypedData_v4, never
 * sent as an onchain transaction. to_address is the bound wallet
 * itself; third-party destinations are not supported. */

/* Move USDT from the perpetual (Vault) balance to the spot trading
 * balance. Deposits credit the perpetual account; prediction orders
 * spend the spot balance, so this transfer is the funding step.
 * Success is reported only after the spot balance rises. */
/* Read both balances for a transfer decision. Returns
 * array(vault, spot) as floats, or null when either read
 * fails. A transfer decision needs both figures. */
function transfer_read_balances($wallet) {
    list($vcode, $vdec, $vraw, $verr) = broker_call('GET', '/api/v4/dexbuilder/user/balance', '', null, $wallet, 3);
    $vault = null;
    if ($verr === null && is_array($vdec) && $vcode >= 200 && $vcode < 300 && isset($vdec['data']['available'])) $vault = (float) $vdec['data']['available'];
    list($scode, $sdec, $sraw, $serr) = broker_call('GET', '/api/v4/broker/prediction/assets', '', null, $wallet, null);
    $spot = null;
    if ($serr === null && is_array($sdec) && $scode >= 200 && $scode < 300 && isset($sdec['spot_usdt_balance'])) $spot = (float) $sdec['spot_usdt_balance'];
    if ($vault === null || $spot === null) return null;
    return array($vault, $spot);
}

/* Decide whether a processing transfer has settled, from the
 * balances recorded before it was sent. Returns one of:
 * verified (both legs moved, or the spot rise stands after
 * the settlement window), processing (funds still moving or
 * the window is still open), expired (no movement at all
 * after the window, so the attempt is treated as failed). */
function transfer_reconcile($rec, $vaultNow, $spotNow) {
    $amt = isset($rec['amount']) ? (float) $rec['amount'] : 0.0;
    $spotBefore = isset($rec['spot_before']) && $rec['spot_before'] !== '' ? (float) $rec['spot_before'] : null;
    $vaultBefore = isset($rec['vault_before']) && $rec['vault_before'] !== '' ? (float) $rec['vault_before'] : null;
    if ($spotBefore === null || $amt <= 0) return 'processing';
    $age = time() - (int) ($rec['submitted_at'] ?? 0);
    $spotRose = $spotNow >= $spotBefore + $amt - 0.005;
    if ($vaultBefore === null) {
        /* No Vault baseline: the Vault leg cannot be proven
         * either way, so the attempt never expires on time
         * alone. Only a spot rise after the window settles
         * it. Anything else stays processing and blocks. */
        return ($spotRose && $age > 900) ? 'verified' : 'processing';
    }
    $vaultFell = $vaultNow <= $vaultBefore - $amt + 0.005;
    if ($spotRose && $vaultFell) return 'verified';
    if ($spotRose && $age > 900) return 'verified';
    if (!$spotRose && !$vaultFell && $age > 900) return 'expired';
    return 'processing';
}

function action_transfer_to_trading() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'transfer_to_trading');
    $cfg = broker_config();
    /* Strict enable gate: only boolean true enables transfers.
     * A config string such as "false" must never enable them.
     * The disabled path returns before amount validation and
     * before any broker call, so no funds can move. */
    if ($cfg === null || ($cfg['transfer_enabled'] ?? false) !== true) {
        fail('Trading access is being restored. Please try again shortly.', 503);
    }
    $tfPath = isset($cfg['transfer_path']) ? (string) $cfg['transfer_path'] : '';
    if (!preg_match('#^/api/v[0-9]+/[A-Za-z0-9/_\-\.]+$#', $tfPath) || strpos($tfPath, '..') !== false) {
        error_log('prognos transfer path config rejected');
        fail('Trading access is being restored. Please try again shortly.', 503);
    }
    $amount = clean_amount(isset($in['amount']) ? $in['amount'] : null, 6);
    if ($amount === null || (float) $amount < 0.01) fail('Enter an amount of at least 0.01 USDT.', 400);
    if ((float) $amount > 1000000.0) fail('That amount is too large. Please enter a smaller amount.', 400);
    $amount = decimal_normalize($amount);
    $idemRaw = isset($in['idempotency_key']) ? trim((string) $in['idempotency_key']) : '';
    if ($idemRaw === '') {
        $idem = new_uuid();
    } elseif (valid_idem_key($idemRaw)) {
        $idem = $idemRaw;
    } else {
        fail('That request was not understood. Please try again.', 400);
    }
    /* One transfer decision at a time per wallet. The lock is
     * held across the guard read, the balance reads, the
     * broker call, the verification and the record write, so
     * two concurrent requests cannot both move funds. */
    $lock = wallet_lock_acquire('transfers', $wallet);
    if ($lock === null) fail('Trading is not available right now. Please try again later.', 503);
    $tfFile = prognos_state_dir() . '/transfers.jsonl';
    $records = jsonl_read_records($tfFile);
    $mine = array();
    foreach ($records as $r) {
        if (isset($r['address']) && strtolower((string) $r['address']) === strtolower($wallet)) $mine[] = $r;
    }
    /* A repeat of a verified key returns the stored success
     * without any broker call. */
    foreach ($mine as $r) {
        if (($r['idempotency_key'] ?? '') === $idem && ($r['status'] ?? '') === 'verified') {
            wallet_lock_release($lock);
            echo json_encode(array('code' => 0, 'message' => 'success', 'data' => array(
                'trading_balance' => (string) ($r['spot_after'] ?? ''),
                'vault_balance' => (string) ($r['vault_after'] ?? ''),
            )));
            return;
        }
    }
    $balances = transfer_read_balances($wallet);
    if ($balances === null) {
        wallet_lock_release($lock);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    list($vaultBefore, $spotBefore) = $balances;
    /* Reconcile any open processing transfer for this wallet
     * before a new one starts. Amounts compare numerically,
     * so 5 and 5.00 are the same transfer. */
    foreach ($mine as $r) {
        if (($r['status'] ?? '') !== 'processing') continue;
        $verdict = transfer_reconcile($r, $vaultBefore, $spotBefore);
        if ($verdict === 'verified') {
            $upd = $r;
            $upd['status'] = 'verified';
            $upd['spot_after'] = (string) $spotBefore;
            $upd['vault_after'] = (string) $vaultBefore;
            $upd['settled_at'] = time();
            if (!jsonl_append_record($tfFile, $upd)) {
                wallet_lock_release($lock);
                fail('We could not record the move here. Check your balance in a moment before trying again.', 502);
            }
            if (($r['idempotency_key'] ?? '') === $idem) {
                wallet_lock_release($lock);
                echo json_encode(array('code' => 0, 'message' => 'success', 'data' => array(
                    'trading_balance' => (string) $spotBefore,
                    'vault_balance' => (string) $vaultBefore,
                )));
                return;
            }
            continue;
        }
        if ($verdict === 'expired') {
            $upd = $r;
            $upd['status'] = 'expired';
            $upd['settled_at'] = time();
            jsonl_append_record($tfFile, $upd);
            continue;
        }
        wallet_lock_release($lock);
        fail('A transfer is already processing. Check your balance in a moment.', 409);
    }
    if ((float) $amount > $vaultBefore + 0.000001) {
        wallet_lock_release($lock);
        fail('Your Vault balance is $' . number_format($vaultBefore, 2) . '. Enter an amount up to that.', 400);
    }
    $style = isset($cfg['transfer_body_style']) ? (string) $cfg['transfer_body_style'] : 'gate';
    if (!in_array($style, array('gate', 'accounts', 'direction'), true)) $style = 'gate';
    if ($style === 'accounts') {
        $bodyArr = array('from_account' => 'futures', 'to_account' => 'spot', 'currency' => 'USDT', 'amount' => $amount, 'client_oid' => $idem);
    } elseif ($style === 'direction') {
        $bodyArr = array('currency' => 'USDT', 'amount' => $amount, 'direction' => 'to_spot');
    } else {
        $bodyArr = array('currency' => 'USDT', 'from' => 'futures', 'to' => 'spot', 'amount' => $amount, 'settle' => 'usdt');
    }
    $body = json_encode($bodyArr);
    $submittedAt = time();
    list($code, $dec, $raw, $err) = broker_call('POST', $tfPath, '', $body, $wallet, 3, array('Idempotency-Key: ' . $idem));
    $baseRec = array(
        'address' => strtolower($wallet),
        'amount' => $amount,
        'idempotency_key' => $idem,
        'submitted_at' => $submittedAt,
        'spot_before' => (string) $spotBefore,
        'vault_before' => (string) $vaultBefore,
        'spot_after' => '',
        'vault_after' => '',
    );
    if ($err !== null) {
        /* The outcome is unknown. Record processing so a retry
         * reconciles instead of moving funds twice. */
        error_log('prognos transfer failed: ' . $err);
        $rec = $baseRec;
        $rec['status'] = 'processing';
        jsonl_append_record($tfFile, $rec);
        wallet_lock_release($lock);
        fail('We could not confirm the move. Check your balance in a moment before trying again.', 502);
    }
    $brokerOk = $code >= 200 && $code < 300 && broker_json_success($dec);
    if (!$brokerOk && $code !== 409) {
        $label = is_array($dec) && isset($dec['label']) ? (string) $dec['label'] : '';
        $message = is_array($dec) && isset($dec['message']) ? (string) $dec['message'] : '';
        error_log('prognos transfer refused code=' . $code . ' label=' . $label . ' message=' . $message);
        if ($code >= 400 && $code < 500) {
            /* A client-side refusal moved no funds. Record it
             * so the guard lets a corrected retry proceed. */
            $rec = $baseRec;
            $rec['status'] = 'refused';
            jsonl_append_record($tfFile, $rec);
            wallet_lock_release($lock);
            $low = strtolower($label . ' ' . $message);
            if (strpos($low, 'balance') !== false || strpos($low, 'insufficient') !== false || strpos($low, 'not enough') !== false) {
                fail('Your Vault balance is too low for this transfer. Deposit USDT and try again.', 400);
            }
            fail('Trading access is being restored. Please try again shortly.', 503);
        }
        $rec = $baseRec;
        $rec['status'] = 'processing';
        jsonl_append_record($tfFile, $rec);
        wallet_lock_release($lock);
        fail('Your transfer is processing. Check your balance in a moment.', 202);
    }
    /* Verify both legs: the spot balance must rise by the
     * amount and the Vault balance must fall by the amount.
     * A 409 from the broker lands here too, so a duplicate
     * the broker already holds settles by balance proof. */
    $spotAfter = null;
    $vaultAfter = null;
    $verified = false;
    for ($i = 0; $i < 3; $i++) {
        if ($i > 0) sleep(2);
        $after = transfer_read_balances($wallet);
        if ($after === null) continue;
        list($vaultAfter, $spotAfter) = $after;
        if ($spotAfter >= $spotBefore + (float) $amount - 0.005
            && $vaultAfter <= $vaultBefore - (float) $amount + 0.005) {
            $verified = true;
            break;
        }
    }
    $rec = $baseRec;
    $rec['status'] = $verified ? 'verified' : 'processing';
    $rec['spot_after'] = $spotAfter === null ? '' : (string) $spotAfter;
    $rec['vault_after'] = $vaultAfter === null ? '' : (string) $vaultAfter;
    $written = jsonl_append_record($tfFile, $rec);
    wallet_lock_release($lock);
    if (!$written) {
        fail('We could not record the move here. Check your balance in a moment before trying again.', 502);
    }
    if (!$verified) {
        fail('Your transfer is processing. Check your balance in a moment.', 202);
    }
    echo json_encode(array('code' => 0, 'message' => 'success', 'data' => array(
        'trading_balance' => (string) $spotAfter,
        'vault_balance' => (string) $vaultAfter,
    )));
}

/* Withdrawal per-chain minimums and network fees, served from
 * the server (Gate Dec 7 figures). The frontend reads these via
 * action=withdraw_fees; it must not hardcode them. */
function withdraw_chain_fees() {
    return array(
        'bsc' => array('label' => 'BNB Smart Chain (BSC)', 'chainId' => '0x38', 'chainNum' => 56, 'decimals' => 18, 'min' => '2.2', 'fee' => '0.2', 'usdt' => '0x55d398326f99059fF775485246999027B3197955'),
        'ethereum' => array('label' => 'Ethereum', 'chainId' => '0x1', 'chainNum' => 1, 'decimals' => 6, 'min' => '4', 'fee' => '2', 'usdt' => '0xdAC17F958D2ee523a2206206994597C13D831ec7'),
        'arbitrum' => array('label' => 'Arbitrum', 'chainId' => '0xA4B1', 'chainNum' => 42161, 'decimals' => 6, 'min' => '2.5', 'fee' => '0.5', 'usdt' => '0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9'),
    );
}
function action_withdraw_fees() {
    if (rate_limit_hit(rate_limit_ip_key('withdraw_fees'), 120, 60)) fail('Too many requests. Please try again later.', 429);
    echo json_encode(array('code' => 0, 'message' => 'success', 'data' => array('chains' => withdraw_chain_fees())));
}
function withdraw_check_minimum($chain, $amount) {
    $fees = withdraw_chain_fees();
    if (!isset($fees[$chain])) return;
    if ((float) $amount < (float) $fees[$chain]['min']) fail('Minimum withdrawal on ' . $fees[$chain]['label'] . ' is ' . $fees[$chain]['min'] . ' USDT.', 400);
}

function action_withdraw_sign() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'withdraw_sign');
    $chain = clean_chain(isset($in['chain']) ? $in['chain'] : null);
    if ($chain === null) fail('Choose BNB Smart Chain (BSC), Ethereum or Arbitrum.', 400);
    $amount = clean_amount(isset($in['token_amount']) ? $in['token_amount'] : null);
    if ($amount === null) fail('A valid USDT amount is required.', 400);
    withdraw_check_minimum($chain, $amount);
    $token = pinned_usdt_token($chain, isset($in['token_address']) ? $in['token_address'] : null, 'withdraw');
    $body = json_encode(array(
        'address' => $wallet,
        'to_address' => $wallet,
        'chain' => $chain,
        'token_address' => $token,
        'token_amount' => $amount,
        'token_symbol' => 'USDT',
    ));
    broker_passthrough('POST', '/api/v4/dexbuilder/withdraw/sign_data', '', $body, $wallet, null, 'withdraw');
}

/* submit a signed withdrawal. r, v and s are the signature parts over
 * the sign-data, timestamp is the millisecond timestamp from that
 * sign-data, unchanged. A fresh idempotency key is required; the
 * frontend sends one per withdrawal so a retried request returns the
 * first answer instead of moving funds twice. */
function action_withdraw_submit() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'withdraw_submit');
    $chain = clean_chain(isset($in['chain']) ? $in['chain'] : null);
    if ($chain === null) fail('Choose BNB Smart Chain (BSC), Ethereum or Arbitrum.', 400);
    $amount = clean_amount(isset($in['token_amount']) ? $in['token_amount'] : null);
    if ($amount === null) fail('A valid USDT amount is required.', 400);
    withdraw_check_minimum($chain, $amount);
    $token = pinned_usdt_token($chain, isset($in['token_address']) ? $in['token_address'] : null, 'withdraw');
    $r = isset($in['r']) ? trim((string) $in['r']) : '';
    if (!preg_match('/^0x[0-9a-fA-F]{64}$/', $r)) fail('A valid signature is required. Please sign the withdrawal again.', 400);
    $sigS = isset($in['s']) ? trim((string) $in['s']) : '';
    if (!preg_match('/^0x[0-9a-fA-F]{64}$/', $sigS)) fail('A valid signature is required. Please sign the withdrawal again.', 400);
    $v = isset($in['v']) ? $in['v'] : null;
    if (!is_numeric($v) || ((int) $v !== 27 && (int) $v !== 28)) fail('A valid signature is required. Please sign the withdrawal again.', 400);
    $ts = isset($in['timestamp']) ? $in['timestamp'] : null;
    if (!is_numeric($ts) || (int) $ts <= 0) fail('A valid signing timestamp is required. Please request the withdrawal again.', 400);
    /* The signing timestamp must be fresh: no older than 15
     * minutes and no more than 5 minutes ahead. The value is
     * milliseconds; a seconds value is read as seconds for
     * this check only and forwarded unchanged. */
    $tsMs = (float) $ts;
    if ($tsMs < 100000000000) $tsMs = $tsMs * 1000;
    $nowMs = (float) time() * 1000;
    if ($tsMs < $nowMs - 900000 || $tsMs > $nowMs + 300000) {
        fail('This withdrawal request has expired. Please review and sign again.', 400);
    }
    $idem = isset($in['idempotency_key']) ? trim((string) $in['idempotency_key']) : '';
    if (!preg_match('/^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/', $idem)) {
        $idem = new_uuid();
    }
    /* A hash of the signature parts, stored with the record
     * so the same signed request can never submit twice,
     * even under a fresh idempotency key. */
    $sigHash = hash('sha256', strtolower($r) . '|' . strtolower($sigS) . '|' . (int) $v . '|' . (string) $ts);
    /* The dedup check, the broker submit and the record write
     * run under one per-wallet lock, so two concurrent
     * submits cannot both pass the dedup check. */
    $lock = wallet_lock_acquire('withdrawals', $wallet);
    if ($lock === null) fail('Withdrawals are not available right now. Please try again later.', 503);
    $wdFile = prognos_state_dir() . '/withdrawals.jsonl';
    $records = jsonl_read_records($wdFile);
    foreach ($records as $wdRec) {
        if (!isset($wdRec['address'])) continue;
        if (strtolower((string) $wdRec['address']) !== strtolower($wallet)) continue;
        $submitted = !empty($wdRec['event_id']) || !empty($wdRec['submitted']);
        if (!$submitted) continue;
        $sameKey = isset($wdRec['idempotency_key']) && (string) $wdRec['idempotency_key'] === $idem;
        $sameSig = isset($wdRec['sig_hash']) && is_string($wdRec['sig_hash']) && hash_equals($wdRec['sig_hash'], $sigHash);
        if ($sameKey || $sameSig) {
            $eventId = isset($wdRec['event_id']) && $wdRec['event_id'] !== null && $wdRec['event_id'] !== '' ? (string) $wdRec['event_id'] : null;
            wallet_lock_release($lock);
            $data = $eventId === null ? array() : array('event_id' => $eventId);
            echo json_encode(array('code' => 0, 'message' => 'success', 'data' => $data));
            return;
        }
    }
    /* One active withdrawal per wallet, network and amount. A
     * page refresh or a second tab mints a fresh idempotency
     * key, so the client alone cannot stop a duplicate.
     * Amounts compare numerically. */
    foreach ($records as $wdRec) {
        if (!isset($wdRec['address'])) continue;
        if (strtolower((string) $wdRec['address']) !== strtolower($wallet)) continue;
        if ((string) ($wdRec['chain'] ?? '') !== $chain) continue;
        if (!amounts_equal(isset($wdRec['token_amount']) ? (string) $wdRec['token_amount'] : '', $amount)) continue;
        if (empty($wdRec['event_id'])) continue;
        if (time() - (int) ($wdRec['submitted_at'] ?? 0) > 900) continue;
        list($stCode, $stDec, $stRaw, $stErr) = broker_call('GET', '/api/v4/dexbuilder/withdraw/status', 'event_id=' . $wdRec['event_id'], null, $wallet, null);
        $stVal = null;
        if ($stErr === null && is_array($stDec)) {
            if (isset($stDec['data']['status'])) $stVal = (int) $stDec['data']['status'];
            elseif (isset($stDec['status'])) $stVal = (int) $stDec['status'];
        }
        if ($stVal === 10 || $stVal === 11) {
            wallet_lock_release($lock);
            fail('A withdrawal of this amount is already processing. Wait for it to complete, then try again.', 409);
        }
    }
    $body = json_encode(array(
        'r' => $r,
        'v' => (int) $v,
        's' => $sigS,
        'chain' => $chain,
        'token_address' => $token,
        'address' => $wallet,
        'to_address' => $wallet,
        'token_amount' => $amount,
        'timestamp' => (int) $ts,
        'token_symbol' => 'USDT',
    ));
    /* broker_passthrough echoes the reply and exits, so the
     * submit is called directly here: the withdrawal must be
     * recorded with its submission time before the user sees
     * the answer, because the history endpoint carries no
     * timestamps. */
    list($code, $dec, $raw, $err) = broker_call('POST', '/api/v4/dexbuilder/withdraw/submit', '', $body, $wallet, 3, array('Idempotency-Key: ' . $idem));
    if ($err !== null) {
        error_log('prognos withdraw submit failed: ' . $err);
        wallet_lock_release($lock);
        fail('Withdrawals are not available right now. Please try again later.', 502);
    }
    if ($code === 202) {
        /* Accepted and processing at the broker. Record the
         * submission so a retry dedups here, then answer as
         * submitted. */
        $eventId = null;
        if (is_array($dec) && isset($dec['data']) && is_array($dec['data']) && isset($dec['data']['event_id'])) {
            $eventId = (string) $dec['data']['event_id'];
        }
        $written = withdraw_record($wallet, $eventId, $chain, $amount, $idem, $sigHash);
        wallet_lock_release($lock);
        if (!$written) {
            error_log('prognos withdraw record write failed');
            fail('Your withdrawal was sent but could not be recorded here. Check your wallet and withdrawal history before trying again.', 502);
        }
        $data = $eventId === null ? array() : array('event_id' => $eventId);
        echo json_encode(array('code' => 0, 'message' => 'success', 'data' => $data));
        return;
    }
    if ($dec === null) {
        error_log('prognos withdraw submit returned an unreadable reply');
        wallet_lock_release($lock);
        fail('Withdrawals are not available right now. Please try again later.', 502);
    }
    if ($code < 200 || $code >= 300 || !broker_json_success($dec)) {
        $msg = isset($dec['message']) && $dec['message'] !== '' ? (string) $dec['message'] : '';
        $label = isset($dec['label']) ? (string) $dec['label'] : '';
        error_log('prognos withdraw error code=' . $code . ' label=' . $label . ' message=' . $msg);
        wallet_lock_release($lock);
        $mapped = broker_user_message($label, $msg, $wallet, 'withdraw');
        if ($mapped !== null) {
            $out = array('error' => $mapped['error']);
            if ($mapped['action'] !== null) $out['action'] = $mapped['action'];
            http_response_code($code >= 400 && $code < 600 ? $code : 502);
            echo json_encode($out);
            exit;
        }
        http_response_code($code >= 400 && $code < 600 ? $code : 502);
        echo json_encode(array('error' => 'Something went wrong. Please try again.'));
        exit;
    }
    $eventId = null;
    if (isset($dec['data']) && is_array($dec['data']) && isset($dec['data']['event_id'])) {
        $eventId = (string) $dec['data']['event_id'];
    }
    /* The record write is checked. When it fails the reply
     * fails closed: no success is reported, and the user is
     * told to check before trying again. A retry with the
     * same idempotency key returns the first submission. */
    $written = withdraw_record($wallet, $eventId, $chain, $amount, $idem, $sigHash);
    wallet_lock_release($lock);
    if (!$written) {
        error_log('prognos withdraw record write failed');
        fail('Your withdrawal was sent but could not be recorded here. Check your wallet and withdrawal history before trying again.', 502);
    }
    echo $raw;
}

/* Record a submitted withdrawal with its submission time, on
 * this server only. The history endpoint carries no
 * timestamps, so without this record there is no way to say
 * when a withdrawal was asked for. Stored in the state dir
 * next to the sessions file, never served over the web.
 * Returns true only when the record was written. */
function withdraw_record($wallet, $eventId, $chain, $amount, $idem, $sigHash = '') {
    $rec = array(
        'address' => strtolower($wallet),
        'event_id' => $eventId,
        'chain' => $chain,
        'token_amount' => $amount,
        'idempotency_key' => $idem,
        'sig_hash' => $sigHash,
        'submitted' => true,
        'submitted_at' => time(),
        'submitted_iso' => gmdate('c', time()),
    );
    return jsonl_append_record(prognos_state_dir() . '/withdrawals.jsonl', $rec);
}

/* the user's withdrawal records as recorded on this server, newest
 * first, with the submission time for each. The upstream history has
 * no timestamps, so this is the only place the time is kept. */
function action_withdraw_local() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $want = strtolower($wallet);
    $out = array();
    $p = prognos_state_dir() . '/withdrawals.jsonl';
    if (is_file($p)) {
        $lines = @file($p, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
        if (is_array($lines)) {
            foreach ($lines as $ln) {
                $d = json_decode($ln, true);
                if (!is_array($d) || !isset($d['address'])) continue;
                if (strtolower((string) $d['address']) !== $want) continue;
                $out[] = array(
                    'event_id' => isset($d['event_id']) ? $d['event_id'] : null,
                    'chain' => isset($d['chain']) ? $d['chain'] : null,
                    'token_amount' => isset($d['token_amount']) ? $d['token_amount'] : null,
                    'submitted_at' => isset($d['submitted_at']) ? (int) $d['submitted_at'] : null,
                    'submitted' => isset($d['submitted_iso']) ? $d['submitted_iso'] : (isset($d['submitted']) && is_string($d['submitted']) ? $d['submitted'] : null),
                );
            }
        }
    }
    $out = array_slice(array_reverse($out), 0, 20);
    echo json_encode(array('items' => $out));
}

/* withdrawal status by the event id from the submit reply.
 * 0 not found, 10 pending, 11 confirming, 20 successful, 30 failed.
 * 20 and 30 are final. Poll every few seconds while it processes. */
function action_withdraw_status() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $ev = isset($_GET['event_id']) ? trim((string) $_GET['event_id']) : '';
    if (!preg_match('/^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/', $ev)) {
        fail('A valid withdrawal event id is required.', 400);
    }
    broker_passthrough('GET', '/api/v4/dexbuilder/withdraw/status', 'event_id=' . $ev, null, $wallet, null, 'withdraw');
}

/* withdrawal history: the user's past withdrawals, newest first. */
function action_withdraw_history() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $page = clean_int(isset($_GET['page']) ? $_GET['page'] : null, 1, 1, 1000);
    $size = clean_int(isset($_GET['page_size']) ? $_GET['page_size'] : null, 20, 1, 100);
    broker_passthrough('GET', '/api/v4/dexbuilder/withdraw/history', 'page=' . $page . '&page_size=' . $size, null, $wallet, null, 'withdraw');
}

/* the user's balances in USDT: the Vault balance deposits land in,
 * and the trading balance prediction buys spend. Both are returned so
 * the page can show the trading balance as the spendable figure. */
function action_balance() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    list($vcode, $vdec, $vraw, $verr) = broker_call('GET', '/api/v4/dexbuilder/user/balance', '', null, $wallet, 3);
    $vault = null;
    if ($verr === null && $vdec !== null && $vcode >= 200 && $vcode < 300) {
        if (isset($vdec['data']['available'])) $vault = (string) $vdec['data']['available'];
        elseif (isset($vdec['available'])) $vault = (string) $vdec['available'];
    } else {
        /* The trading balance below is the spendable figure. A Vault
         * read failure alone does not block it. */
        error_log('prognos vault balance read failed code=' . $vcode);
    }
    $spot = null;
    list($scode, $sdec, $sraw, $serr) = broker_call('GET', '/api/v4/broker/prediction/assets', '', null, $wallet, null);
    if ($serr === null && $sdec !== null && $scode >= 200 && $scode < 300 && isset($sdec['spot_usdt_balance'])) {
        $spot = (string) $sdec['spot_usdt_balance'];
    } else {
        error_log('prognos trading balance read failed code=' . $scode);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    echo json_encode(array(
        'code' => 0,
        'data' => array(
            'available' => $vault,
            'vault_balance' => $vault,
            'spot_usdt_balance' => $spot,
            'trading_balance' => $spot,
        ),
    ));
}

/* Order dedup store. A repeat request carrying the same
 * client_order_id for the same wallet returns the stored
 * result without a second broker call, so a lost response
 * followed by a retry cannot place the order twice. Records
 * older than 7 days are pruned when the file grows past
 * 1 MB; the broker orders endpoint stays the order history. */
function orders_store_find($wallet, $cid) {
    $path = prognos_state_dir() . '/orders.jsonl';
    $want = strtolower((string) $wallet);
    if (!is_file($path)) return null;
    $lines = @file($path, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
    if (!is_array($lines)) return null;
    /* Newest first: a retry follows its first attempt
     * closely, so the match is normally near the end. The
     * file is pruned past 1 MB, which bounds the scan. */
    for ($i = count($lines) - 1; $i >= 0; $i--) {
        $r = json_decode($lines[$i], true);
        if (!is_array($r) || !isset($r['address'], $r['client_order_id'])) continue;
        if (strtolower((string) $r['address']) !== $want) continue;
        if ((string) $r['client_order_id'] !== $cid) continue;
        return $r;
    }
    return null;
}

function orders_store_append($rec) {
    $path = prognos_state_dir() . '/orders.jsonl';
    $dir = dirname($path);
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    $fp = @fopen($path, 'c+');
    if ($fp === false) return false;
    if (!flock($fp, LOCK_EX)) { fclose($fp); return false; }
    $size = 0;
    $stat = fstat($fp);
    if (is_array($stat) && isset($stat['size'])) $size = (int) $stat['size'];
    $line = json_encode($rec);
    if ($line === false) { flock($fp, LOCK_UN); fclose($fp); return false; }
    if ($size > 1048576) {
        /* Prune records older than 7 days, then rewrite. */
        $kept = array();
        rewind($fp);
        $cutoff = time() - 604800;
        while (($oldLine = fgets($fp)) !== false) {
            $t = trim($oldLine);
            if ($t === '') continue;
            $d = json_decode($t, true);
            if (is_array($d) && isset($d['stored_at']) && (int) $d['stored_at'] >= $cutoff) $kept[] = $t;
        }
        $kept[] = $line;
        ftruncate($fp, 0);
        rewind($fp);
        $payload = implode("\n", $kept) . "\n";
    } else {
        fseek($fp, 0, SEEK_END);
        $payload = $line . "\n";
    }
    $written = fwrite($fp, $payload);
    $ok = ($written === strlen($payload)) && fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
    return $ok;
}

/* Best ask and best bid for one token in micro units, read
 * from the public order book the same way the market order
 * conversion below reads it: the lowest ask price with size
 * above zero, and the highest bid price with size above
 * zero. Returns array(askMicro, bidMicro, ok). ok is false
 * when the book could not be fetched or read at all; a side
 * with no orders comes back as 0 with ok true. */
function fee_book_best_micro($token) {
    global $BASE;
    $bookBody = fetch_body($BASE . '/api/v4/prediction/tokens/' . rawurlencode($token) . '/order_book?depth=10');
    $book = $bookBody === null ? null : json_decode($bookBody, true);
    if (!is_array($book)) return array(0, 0, false);
    $ask = null;
    if (!empty($book['asks']) && is_array($book['asks'])) {
        foreach ($book['asks'] as $a) {
            if (!is_array($a)) continue;
            $ap = isset($a['price']) ? (float) $a['price'] : 0.0;
            $as = isset($a['size']) ? (float) $a['size'] : 0.0;
            if ($ap > 0 && $ap < 1 && $as > 0 && ($ask === null || $ap < $ask)) $ask = $ap;
        }
    }
    $bid = null;
    if (!empty($book['bids']) && is_array($book['bids'])) {
        foreach ($book['bids'] as $b) {
            if (!is_array($b)) continue;
            $bp = isset($b['price']) ? (float) $b['price'] : 0.0;
            $bs = isset($b['size']) ? (float) $b['size'] : 0.0;
            if ($bp > 0 && $bp < 1 && $bs > 0 && ($bid === null || $bp > $bid)) $bid = $bp;
        }
    }
    return array(
        $ask === null ? 0 : fee_price_micro($ask),
        $bid === null ? 0 : fee_price_micro($bid),
        true,
    );
}

/* Fee estimate for one intended trade. A quote only; it
 * moves no funds and places no order. The estimate prices
 * the order the same way the order path would convert it,
 * from the live book. The fee shown is the fee that will
 * actually be charged: the display model behind its double
 * guard returns the flat charge until the trading service
 * confirms a formula charge, so the page never shows one
 * fee while another lands. When the book cannot support
 * an estimate the reply says so plainly and the page hides
 * the fee line rather than showing a wrong figure. No
 * reply text names the pricing model; the display_model
 * field is for the client and the audit trail only. */
function action_fee_quote() {
    if (rate_limit_hit(rate_limit_ip_key('fee_quote'), 120, 60)) {
        fail('Too many requests. Please wait a moment and try again.', 429);
    }
    $src = is_array($_GET) ? $_GET : array();
    if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'POST') {
        $raw = file_get_contents('php://input');
        if (is_string($raw) && strlen($raw) > 65536) fail('That request was too large. Please try again.', 400);
        $dec = is_string($raw) && trim($raw) !== '' ? json_decode($raw, true) : null;
        if (is_array($dec)) $src = array_merge($src, $dec);
        elseif (is_array($_POST) && !empty($_POST)) $src = array_merge($src, $_POST);
    }
    $token = clean_id(isset($src['token_id']) ? $src['token_id'] : null, 200);
    if ($token === null) fail('A valid token_id is required.', 400);
    $side = isset($src['side']) ? strtoupper(trim((string) $src['side'])) : 'BUY';
    if ($side !== 'BUY' && $side !== 'SELL') fail('Side must be BUY or SELL.', 400);
    $modeRaw = isset($src['mode']) ? (string) $src['mode']
        : (isset($src['order_mode']) ? (string) $src['order_mode'] : 'market');
    $mode = strtolower(trim($modeRaw));
    if ($mode !== 'market' && $mode !== 'limit') fail('A fee estimate is not available right now.', 400);
    $amountRaw = isset($src['amount']) ? $src['amount']
        : (isset($src['total_cost']) ? $src['total_cost'] : null);
    $amount = $amountRaw === null ? null : clean_amount($amountRaw, 6);
    if ($amountRaw !== null && $amount === null) fail('A fee estimate is not available right now.', 400);
    $priceRaw = isset($src['price']) ? $src['price'] : null;
    $price = $priceRaw === null ? null : clean_amount($priceRaw, 6);
    if ($priceRaw !== null && $price === null) fail('That price is not valid for this market.', 400);
    $sizeRaw = isset($src['size']) ? $src['size']
        : (isset($src['shares']) ? $src['shares'] : null);
    $size = $sizeRaw === null ? null : clean_amount($sizeRaw, 6);
    if ($sizeRaw !== null && $size === null) fail('A fee estimate is not available right now.', 400);
    /* The same caps the order path applies, so a quote can
     * never price an order the server would refuse. */
    $maxOrder = 1000000.0;
    if ($amount !== null && (float) $amount > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    if ($size !== null && (float) $size > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    if ($price !== null && $size !== null && (float) $price * (float) $size > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    if ($price !== null && (float) $price >= 1.0) fail('That price is not valid for this market.', 400);
    if ($mode === 'limit') {
        if ($price === null || ($size === null && $amount === null)) fail('A limit order needs a price and a size.', 400);
    } else {
        if ($amount === null && $size === null) fail('Enter an amount in USDT for this trade.', 400);
    }
    list($bestAskMicro, $bestBidMicro, $bookOk) = fee_book_best_micro($token);
    if (!$bookOk) fail('A fee estimate is not available right now.');
    if ($mode === 'market' && $side === 'BUY' && $bestAskMicro <= 0) fail('A fee estimate is not available right now.', 400);
    if ($mode === 'market' && $side === 'SELL' && $bestBidMicro <= 0) fail('A fee estimate is not available right now.', 400);
    $category = 'default';
    if (function_exists('points_market_meta')) {
        $meta = points_market_meta($token);
        if (isset($meta['title'])) $category = fee_category($meta['title']);
    }
    $quote = fee_quote_compute(
        $side, $mode,
        $price === null ? 0 : (int) fee_to_micro($price),
        $size === null ? 0 : (int) fee_to_micro($size),
        $amount === null ? 0 : (int) fee_to_micro($amount),
        $bestAskMicro, $bestBidMicro, $category
    );
    if ($quote['price_micro'] <= 0 || $quote['shares_micro'] <= 0) fail('A fee estimate is not available right now.', 400);
    echo json_encode(array(
        'fee' => $quote['fee_display'],
        'fee_micro' => $quote['fee_micro'],
        'price' => fee_micro_to_short($quote['price_micro'], 2),
        'shares' => fee_micro_to_short($quote['shares_micro'], 0),
        'is_taker' => $quote['is_taker'],
        'display_model' => $quote['display_model'],
    ));
}

/* place a Buy (Yes) or Sell (No) order on an Event Market (prediction market). */
function action_place_order() {
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    if (!wallet_is_linked($wallet)) {
        http_response_code(403);
        echo json_encode(array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link'));
        exit;
    }
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'place_order');
    $token = clean_id(isset($in['token_id']) ? $in['token_id'] : null, 200);
    if ($token === null) fail('A valid token_id is required.', 400);
    /* A malformed client_order_id fails plainly here, before
     * any market work. An absent id falls back to a server id
     * at order build time, for older clients. */
    if (isset($in['client_order_id']) && $in['client_order_id'] !== '') {
        if (!is_string($in['client_order_id']) || clean_id($in['client_order_id'], 64) === null) {
            fail('That order request was not understood. Please try again.', 400);
        }
    }
    $side = isset($in['side']) ? strtoupper(trim((string) $in['side'])) : '';
    if ($side !== 'BUY' && $side !== 'SELL') fail('Side must be BUY or SELL.', 400);
    $mode = isset($in['order_mode']) ? strtoupper(trim((string) $in['order_mode'])) : 'LIMIT';
    if ($mode !== 'LIMIT' && $mode !== 'MARKET') $mode = 'LIMIT';
    $sellAllFlag = isset($in['sell_all']) && $in['sell_all'] && $mode === 'MARKET';
    $type = isset($in['order_type']) ? strtoupper(trim((string) $in['order_type'])) : 'GTC';
    if (!in_array($type, array('GTC', 'GTD', 'FOK', 'FAK'), true)) $type = 'GTC';
    $price = isset($in['price']) ? clean_amount($in['price'], 6) : null;
    $size = isset($in['size']) ? clean_amount($in['size'], 6) : null;
    $total = isset($in['total_cost']) ? clean_amount($in['total_cost'], 6) : null;
    /* No single order may exceed 1,000,000 USDT. clean_amount only
     * checks shape, so without this an absurd value (10^21) passed
     * validation and reached the broker, which was the only gate.
     * No genuine order on this market is larger. */
    $maxOrder = 1000000.0;
    if ($total !== null && (float) $total > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    if ($size !== null && (float) $size > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    if ($price !== null && $size !== null && (float) $price * (float) $size > $maxOrder) fail('That amount is too large. Please enter a smaller amount.', 400);
    /* Outcome prices sit strictly between 0 and 1. A price at
     * or above 1 can never fill and is refused plainly. */
    if ($price !== null && (float) $price >= 1.0) fail('That price is not valid for this market.', 400);
    if ($mode === 'LIMIT') {
        if ($price === null || $size === null) fail('A limit order needs a price and a size.', 400);
        /* The total is recomputed from price times size, so an
         * inconsistent client total never reaches the broker. */
        $total = rtrim(rtrim(number_format((float) $price * (float) $size, 6, '.', ''), '0'), '.');
        if ($total === '' || $total === '0') $total = '0';
    } else {
        if ($total === null && $size === null) fail('A market order needs a total_cost or a size.', 400);
    }
    /* The minimum buy is 5 USDT. Below that the trading service
     * rejects the order with a generic error, so say it plainly
     * here. Sells are exempt: sell-all orders carry a
     * placeholder total. A market buy sized by shares alone
     * must still prove its USDT value: size times the price
     * the client sent, or a plain refusal. */
    if ($side === 'BUY') {
        $buyValue = null;
        if ($total !== null) $buyValue = (float) $total;
        elseif ($price !== null && $size !== null) $buyValue = (float) $price * (float) $size;
        if ($buyValue === null) fail('Enter an amount in USDT for this trade.', 400);
        if ($buyValue < 5.0) fail('Minimum trade is 5 USDT.', 400);
    }
    /* Fee classification, captured before the market order
     * conversion below overwrites mode and type. A market
     * order, or a fill-and-kill or fill-or-kill type, takes
     * liquidity. A resting limit type takes only when its
     * price crosses the book: a buy at or above the best
     * ask, a sell at or below the best bid. When the book
     * cannot be read the classification fails safe by
     * display model: under the formula model the order
     * counts as taker, so the ledger can never record a
     * zero maker fee against a real taker charge, and under
     * the flat model it counts as maker, which is harmless
     * there because the flat maker fee equals the flat
     * taker fee. Either way the ledger records that the
     * classification was assumed, so the audit trail never
     * claims a book read that did not happen. A resting
     * remainder that fills later keeps this first
     * classification on the reconcile path. */
    $feeIsTaker = false;
    $feeClassSource = 'order_path';
    if (!empty($in['post_only'])) {
        /* A post only order can only rest, so any fill it
         * gets is a maker fill even at a crossing price. */
        $feeIsTaker = false;
    } elseif ($mode === 'MARKET' || $type === 'FAK' || $type === 'FOK') {
        $feeIsTaker = true;
    } elseif ($mode === 'LIMIT' && ($type === 'GTC' || $type === 'GTD')) {
        list($feeBestAskMicro, $feeBestBidMicro, $feeBookOk) = fee_book_best_micro($token);
        $feePriceMicro = $price === null ? 0 : fee_price_micro((float) $price);
        $feeClass = fee_limit_classification($side, $feePriceMicro, $feeBestAskMicro, $feeBestBidMicro, $feeBookOk);
        $feeIsTaker = $feeClass['is_taker'];
        $feeClassSource = $feeClass['source'];
    }
    /* The trading service rejects MARKET orders on these markets.
     * A market buy is sent as a limit order at the best ask plus one
     * tick, sized from the amount the user entered, fill-and-kill so
     * any unfilled remainder cancels instead of resting. */
    if ($side === 'BUY' && $mode === 'MARKET') {
        global $BASE;
        $bookBody = fetch_body($BASE . '/api/v4/prediction/tokens/' . rawurlencode($token) . '/order_book?depth=10');
        $book = $bookBody === null ? null : json_decode($bookBody, true);
        $ask = null;
        if (is_array($book) && !empty($book['asks']) && is_array($book['asks'])) {
            foreach ($book['asks'] as $a) {
                if (!is_array($a)) continue;
                $ap = isset($a['price']) ? (float) $a['price'] : 0.0;
                $as = isset($a['size']) ? (float) $a['size'] : 0.0;
                if ($ap > 0 && $ap < 1 && $as > 0 && ($ask === null || $ap < $ask)) $ask = $ap;
            }
        }
        if ($ask === null) fail('No sellers are offering this outcome right now. Try again in a moment.', 400);
        $limitPrice = min(0.99, $ask + 0.01);
        $amount = $total !== null ? (float) $total : ($size !== null ? (float) $size * $limitPrice : 0.0);
        if ($amount <= 0) fail('Enter an amount in USDT, greater than zero.', 400);
        $shares = floor(($amount / $limitPrice) * 1000000) / 1000000;
        if ($shares < 6) fail('That amount is too small at the current price. Increase the amount.', 400);
        $price = rtrim(rtrim(number_format($limitPrice, 6, '.', ''), '0'), '.');
        $size = rtrim(rtrim(number_format($shares, 6, '.', ''), '0'), '.');
        /* Total is shares times price, never above the amount entered. */
        $total = rtrim(rtrim(number_format($shares * $limitPrice, 6, '.', ''), '0'), '.');
        /* Recheck the minimum on the converted order. The
         * converted total sits a fraction below the amount
         * entered because shares floor to 6 decimals, so the
         * recheck allows that rounding only. */
        if ((float) $total < 4.99) fail('Minimum trade is 5 USDT.', 400);
        $mode = 'LIMIT';
        $type = 'FAK';
    }
    /* Market sells get the same treatment: a limit order at the best
     * bid minus one tick, sized from the open position. */
    if ($side === 'SELL' && $mode === 'MARKET') {
        global $BASE;
        list($pcode, $pdec, $praw, $perr) = broker_call('GET', '/api/v4/broker/prediction/positions', 'limit=50', null, $wallet, null);
        $avail = null;
        if ($perr === null && is_array($pdec) && !empty($pdec['items']) && is_array($pdec['items'])) {
            foreach ($pdec['items'] as $pos) {
                if (!is_array($pos)) continue;
                if (isset($pos['token_id']) && (string) $pos['token_id'] === $token) {
                    $avail = isset($pos['available_size']) ? (float) $pos['available_size'] : (isset($pos['size']) ? (float) $pos['size'] : null);
                    break;
                }
            }
        }
        if ($avail === null || $avail <= 0) fail('You have no open position to sell in this market.', 400);
        $bookBody = fetch_body($BASE . '/api/v4/prediction/tokens/' . rawurlencode($token) . '/order_book?depth=10');
        $book = $bookBody === null ? null : json_decode($bookBody, true);
        $bid = null;
        if (is_array($book) && !empty($book['bids']) && is_array($book['bids'])) {
            foreach ($book['bids'] as $b) {
                if (!is_array($b)) continue;
                $bp = isset($b['price']) ? (float) $b['price'] : 0.0;
                $bs = isset($b['size']) ? (float) $b['size'] : 0.0;
                if ($bp > 0 && $bp < 1 && $bs > 0 && ($bid === null || $bp > $bid)) $bid = $bp;
            }
        }
        if ($bid === null) fail('No buyers are offering for this outcome right now. Try again in a moment.', 400);
        $sellAll = isset($in['sell_all']) && $in['sell_all'];
        $sellSize = $sellAll ? $avail : ($size !== null ? min((float) $size, $avail) : $avail);
        if ($sellSize <= 0) fail('You have no open position to sell in this market.', 400);
        $limitPrice = max(0.01, $bid - 0.01);
        $price = rtrim(rtrim(number_format($limitPrice, 6, '.', ''), '0'), '.');
        $size = rtrim(rtrim(number_format($sellSize, 6, '.', ''), '0'), '.');
        $total = rtrim(rtrim(number_format($sellSize * $limitPrice, 6, '.', ''), '0'), '.');
        $mode = 'LIMIT';
        $type = 'FAK';
    }
    $bodyArr = array(
        'token_id' => $token,
        'side' => $side,
        'order_type' => $type,
        'order_mode' => $mode,
    );
    if ($price !== null) $bodyArr['price'] = $price;
    if ($size !== null) $bodyArr['size'] = $size;
    if ($total !== null) $bodyArr['total_cost'] = $total;
    /* One client_order_id per trade intent. The client sends
     * a stable id and reuses it on retry; the server stores
     * the result under wallet plus id and returns the stored
     * result on a repeat, without a second broker call. A
     * missing or malformed id falls back to a server id, so
     * the order always carries one. */
    $cid = null;
    if (isset($in['client_order_id']) && $in['client_order_id'] !== '') {
        $cid = is_string($in['client_order_id']) ? clean_id($in['client_order_id'], 64) : null;
        if ($cid === null) fail('That order request was not understood. Please try again.', 400);
    }
    if ($cid === null) $cid = 'prognos-' . time() . '-' . bin2hex(random_bytes(4));
    $bodyArr['client_order_id'] = $cid;
    if (isset($in['post_only'])) $bodyArr['post_only'] = (bool) $in['post_only'];
    if ($sellAllFlag) $bodyArr['sell_all'] = true;
    if (isset($in['expire_time']) && is_numeric($in['expire_time']) && (int) $in['expire_time'] > 0) {
        $bodyArr['expire_time'] = (int) $in['expire_time'];
    }
    $product = isset($in['product']) ? strtolower(trim((string) $in['product'])) : 'prediction';
    $path = ($product === 'event_contracts' || $product === 'event-contracts')
        ? '/api/v4/broker/event_contracts/orders'
        : '/api/v4/broker/prediction/orders';
    $body = json_encode($bodyArr);
    /* The dedup check, the broker call and the result write
     * run under one per-wallet lock. */
    $lock = wallet_lock_acquire('orders', $wallet);
    if ($lock === null) fail('Trading is not available right now. Please try again later.', 503);
    $stored = orders_store_find($wallet, $cid);
    if ($stored !== null && isset($stored['http'], $stored['response']) && is_string($stored['response'])) {
        wallet_lock_release($lock);
        http_response_code((int) $stored['http']);
        echo $stored['response'];
        return;
    }
    list($code, $dec, $raw, $err) = broker_call('POST', $path, '', $body, $wallet, null);
    if ($err !== null) {
        error_log('prognos order failed: ' . $err);
        wallet_lock_release($lock);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    if ($dec === null) {
        error_log('prognos order returned an unreadable reply');
        wallet_lock_release($lock);
        fail('Trading is not available right now. Please try again later.', 502);
    }
    $httpOut = 200;
    $bodyOut = $raw;
    $orderOk = $code >= 200 && $code < 300 && broker_json_success($dec);
    if (!$orderOk) {
        $msg = isset($dec['message']) && $dec['message'] !== '' ? (string) $dec['message'] : '';
        $label = isset($dec['label']) ? (string) $dec['label'] : '';
        error_log('prognos order error code=' . $code . ' label=' . $label . ' message=' . $msg);
        $mapped = broker_user_message($label, $msg, $wallet, 'trade');
        $httpOut = $code >= 400 && $code < 600 ? $code : 502;
        if ($mapped !== null) {
            $out = array('error' => $mapped['error']);
            if ($mapped['action'] !== null) $out['action'] = $mapped['action'];
            $bodyOut = json_encode($out);
        } else {
            $bodyOut = json_encode(array('error' => 'Something went wrong. Please try again.'));
        }
    }
    $written = orders_store_append(array(
        'address' => strtolower($wallet),
        'client_order_id' => $cid,
        'token_id' => $token,
        'side' => $side,
        'http' => $httpOut,
        'response' => $bodyOut,
        'stored_at' => time(),
    ));
    if ($orderOk && $written) {
        /* Points credit runs inside the lock, after the order
         * record is written. It is best effort only and never
         * changes the order reply, so a points failure cannot
         * turn a placed order into an error. */
        $pointsOk = false;
        try {
            $pointsOk = points_on_order_result($wallet, $cid, $dec, $token, $side, $price, $size, $total);
        } catch (Throwable $pointsErr) {
            error_log('prognos points credit failed');
        }
        /* Fee verification follows a successful points
         * credit, still inside the lock. It records the
         * expected fee and checks it against any fee the
         * trading service reported in this reply. It is
         * best effort only and never changes the order
         * reply; the charge itself is set outside this
         * code. */
        if ($pointsOk && function_exists('fee_on_fill')) {
            try {
                $feeTitle = null;
                if (function_exists('points_market_meta')) {
                    $feeMeta = points_market_meta($token);
                    if (isset($feeMeta['title'])) $feeTitle = $feeMeta['title'];
                }
                $feeBrokerCum = function_exists('fee_parse_broker_fee_micro')
                    ? fee_parse_broker_fee_micro($dec) : null;
                fee_on_fill($wallet, $cid, $feeIsTaker, $feeTitle, $feeClassSource, $feeBrokerCum);
            } catch (Throwable $feeErr) {
                error_log('prognos fee recording failed');
            }
        }
    }
    wallet_lock_release($lock);
    if ($orderOk && !$written) {
        /* The order reached the broker but the dedup record
         * could not be written. Fail closed with a plain
         * instruction instead of reporting success. */
        error_log('prognos order record write failed');
        fail('Your order was sent but could not be recorded here. Check your positions before trading again.', 502);
    }
    http_response_code($httpOut);
    echo $bodyOut;
}

/* the user's orders on Event Markets (and Event Contracts with product=event_contracts). */
function action_orders() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $q = array();
    if (isset($_GET['status']) && $_GET['status'] !== '') {
        $st = clean_id($_GET['status'], 20);
        if ($st !== null) $q[] = 'status=' . $st;
    }
    if (isset($_GET['condition_id']) && $_GET['condition_id'] !== '') {
        $c = clean_id($_GET['condition_id'], 200);
        if ($c !== null) $q[] = 'condition_id=' . $c;
    }
    if (isset($_GET['event_id']) && $_GET['event_id'] !== '') {
        $e = clean_id($_GET['event_id'], 200);
        if ($e !== null) $q[] = 'event_id=' . $e;
    }
    $limit = clean_int(isset($_GET['limit']) ? $_GET['limit'] : null, 50, 1, 100);
    $q[] = 'limit=' . $limit;
    if (isset($_GET['cursor']) && $_GET['cursor'] !== '') {
        $cur = clean_id($_GET['cursor'], 500, '=+.');
        if ($cur !== null) $q[] = 'cursor=' . rawurlencode($cur);
    }
    $product = isset($_GET['product']) ? strtolower(trim((string) $_GET['product'])) : 'prediction';
    $path = ($product === 'event_contracts' || $product === 'event-contracts')
        ? '/api/v4/broker/event_contracts/orders'
        : '/api/v4/broker/prediction/orders';
    broker_passthrough('GET', $path, implode('&', $q), null, $wallet, null);
}

/* the user's current positions on Event Markets (and Event Contracts with product=event_contracts). */
function action_positions() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    $q = array();
    if (isset($_GET['event_id']) && $_GET['event_id'] !== '') {
        $e = clean_id($_GET['event_id'], 200);
        if ($e !== null) $q[] = 'event_id=' . $e;
    }
    if (isset($_GET['condition_id']) && $_GET['condition_id'] !== '') {
        $c = clean_id($_GET['condition_id'], 200);
        if ($c !== null) $q[] = 'condition_id=' . $c;
    }
    if (isset($_GET['settlement_status']) && $_GET['settlement_status'] !== '') {
        $s = clean_id($_GET['settlement_status'], 40);
        if ($s !== null) $q[] = 'settlement_status=' . $s;
    }
    $limit = clean_int(isset($_GET['limit']) ? $_GET['limit'] : null, 50, 1, 100);
    $q[] = 'limit=' . $limit;
    if (isset($_GET['cursor']) && $_GET['cursor'] !== '') {
        $cur = clean_id($_GET['cursor'], 500, '=+.');
        if ($cur !== null) $q[] = 'cursor=' . rawurlencode($cur);
    }
    $product = isset($_GET['product']) ? strtolower(trim((string) $_GET['product'])) : 'prediction';
    $path = ($product === 'event_contracts' || $product === 'event-contracts')
        ? '/api/v4/broker/event_contracts/positions'
        : '/api/v4/broker/prediction/positions';
    broker_passthrough('GET', $path, implode('&', $q), null, $wallet, null);
}

/* Live markets listing. The upstream first page holds only future
 * windows that are not accepting orders, so the listing walks the
 * upstream pages until the live band is collected, keeps markets
 * ending within the next hour that are still active with numeric
 * outcome tokens, and sorts them by end time.
 *
 * Serving rule: a visitor never waits for the walk. When a cached
 * list exists it is served at once, with windows that have already
 * ended filtered out, and the refresh runs after the response is
 * sent. The walk only runs inline when no cached list exists yet.
 * The per-minute warmer keeps the cache fresh between visits. */
/* Healthy live list: at or above the configured healthy minimum,
 * every item with end_date after now minus the live grace, and at
 * least one item with a numeric outcome token id. */
function markets_item_has_token($m) {
    if (empty($m['outcomes']) || !is_array($m['outcomes'])) return false;
    foreach ($m['outcomes'] as $o) {
        $tid = isset($o['token_id']) ? (string) $o['token_id'] : '';
        if (preg_match('/^(ge_)?\d/', $tid)) return true;
    }
    return false;
}
function markets_is_healthy_list($items, $now) {
    global $MARKETS_HEALTHY_MIN, $MARKETS_LIVE_GRACE_SECS;
    if (!is_array($items) || count($items) < $MARKETS_HEALTHY_MIN) return false;
    $hasToken = false;
    foreach ($items as $m) {
        if (!is_array($m)) return false;
        if (!isset($m['end_date']) || (int) $m['end_date'] <= $now - $MARKETS_LIVE_GRACE_SECS) return false;
        if (markets_item_has_token($m)) $hasToken = true;
    }
    return $hasToken;
}
function markets_degraded_response($lastUpdated = null) {
    $msg = 'Markets are temporarily unavailable. Please try again shortly.';
    $out = array('items' => array(), 'next_cursor' => null, 'degraded' => true, 'message' => $msg);
    if ($lastUpdated !== null) {
        $out['last_updated'] = (int) $lastUpdated;
        $out['message'] = 'Markets are temporarily unavailable. Last updated ' . gmdate('Y-m-d H:i', (int) $lastUpdated) . ' UTC. Please try again shortly.';
    }
    return json_encode($out);
}

function markets_filter_live($json, $now) {
    $data = json_decode($json, true);
    if (!is_array($data) || !isset($data['items']) || !is_array($data['items'])) return markets_degraded_response();
    $keep = array();
    foreach ($data['items'] as $m) {
        if (!is_array($m)) continue;
        $end = isset($m['end_date']) ? (int) $m['end_date'] : 0;
        if ($end <= $now - 120) continue;
        if (!empty($m['closed'])) continue;
        if (isset($m['status']) && $m['status'] !== '' && $m['status'] !== 'active') continue;
        $keep[] = $m;
    }
    return json_encode(array('items' => $keep, 'next_cursor' => null));
}

function markets_walk_and_store() {
    global $BASE, $CACHE_DIR, $MARKETS_HEALTHY_MIN;
    $cacheFile = $CACHE_DIR . '/markets-live.json';
    /* One refresh at a time. A second caller leaves the walk to
     * the holder and returns at once. */
    $lockFh = null;
    if (is_dir($CACHE_DIR) && is_writable($CACHE_DIR)) {
        $lockFh = @fopen($CACHE_DIR . '/markets-live.lock', 'c');
        if ($lockFh !== false && !flock($lockFh, LOCK_EX | LOCK_NB)) {
            if (is_file($cacheFile)) {
                fclose($lockFh);
                return null;
            }
            /* No cached list yet and a refresh is already running:
             * wait for it, then serve what it stored. */
            flock($lockFh, LOCK_EX);
        }
        if (is_file($cacheFile) && (time() - filemtime($cacheFile)) < 25) {
            $hit = file_get_contents($cacheFile);
            if ($lockFh) fclose($lockFh);
            return ($hit !== false && $hit !== '') ? $hit : null;
        }
    }
    $now = time();
    $found = array();
    $cursor = null;
    $dryPages = 0;
    $fetchFailed = false;
    for ($page = 0; $page < 60; $page++) {
        $url = $BASE . '/api/v4/prediction/markets?limit=100';
        if ($cursor !== null && $cursor !== '') $url .= '&cursor=' . rawurlencode($cursor);
        /* Fresh reads only: a cached page carries an old cursor
         * chain whose live band has already ended, which would
         * shrink the listing to nothing. */
        $body = null;
        for ($try = 0; $try < 3 && $body === null; $try++) {
            list($body, $werr) = upstream_get($url);
            if ($body === null) usleep(700000);
        }
        if ($body === null) { $fetchFailed = true; break; }
        $data = json_decode($body, true);
        if (!is_array($data) || empty($data['items']) || !is_array($data['items'])) break;
        $pageMaxEnd = null;
        $pageFound = 0;
        foreach ($data['items'] as $m) {
            if (!is_array($m)) continue;
            $end = isset($m['end_date']) ? (int) $m['end_date'] : 0;
            if ($end <= 0) continue;
            if ($pageMaxEnd === null || $end > $pageMaxEnd) $pageMaxEnd = $end;
            if (!empty($m['closed'])) continue;
            if (isset($m['status']) && $m['status'] !== '' && $m['status'] !== 'active') continue;
            if ($end <= $now - 120 || $end > $now + 3540) continue;
            $tradable = false;
            if (!empty($m['outcomes']) && is_array($m['outcomes'])) {
                foreach ($m['outcomes'] as $o) {
                    $tid = isset($o['token_id']) ? (string) $o['token_id'] : '';
                    if (preg_match('/^(ge_)?\d/', $tid)) { $tradable = true; break; }
                }
            }
            if (!$tradable) continue;
            $found[] = $m;
            $pageFound++;
        }
        /* Stop when a whole page has ended, or when several
         * pages in a row added nothing after the live band
         * started: upstream pages mix windows, so one ended
         * item does not mean the band is behind us. */
        if (count($found) >= $MARKETS_HEALTHY_MIN && $pageMaxEnd !== null && $pageMaxEnd < $now) break;
        if (count($found) >= 100) break;
        if (count($found) >= $MARKETS_HEALTHY_MIN) {
            if ($pageFound === 0) { $dryPages++; if ($dryPages >= 5) break; }
            else $dryPages = 0;
        }
        $cursor = isset($data['next_cursor']) ? $data['next_cursor'] : null;
        if ($cursor === null || $cursor === '') break;
    }
    if (empty($found)) {
        if ($fetchFailed) error_log('prognos markets walk: upstream fetch failed, keeping last healthy cache');
        else error_log('prognos markets walk: upstream empty, keeping last healthy cache');
        if ($lockFh) fclose($lockFh);
        return null;
    }
    /* Never replace a fuller cached list with a thin walk: a
     * partial upstream read must not shrink the listing. */
    if (is_file($cacheFile)) {
        $old = json_decode((string) file_get_contents($cacheFile), true);
        if (is_array($old) && !empty($old['items']) && is_array($old['items'])) {
            $oldLive = 0;
            foreach ($old['items'] as $om) {
                if (is_array($om) && isset($om['end_date']) && (int) $om['end_date'] > $now - 120) $oldLive++;
            }
            if ($oldLive > count($found)) {
                error_log('prognos markets walk thin: found ' . count($found) . ', cached live ' . $oldLive . ', keeping cache');
                if ($lockFh) fclose($lockFh);
                return null;
            }
        }
    }
    usort($found, function ($a, $b) {
        return ((int) $a['end_date']) - ((int) $b['end_date']);
    });
    $found = array_slice($found, 0, 100);
    $out = json_encode(array('items' => $found, 'next_cursor' => null));
    if (is_dir($CACHE_DIR) && is_writable($CACHE_DIR)) {
        /* Atomic store: write to a temp file, fsync, rename.
         * A reader never sees a partial cache file. */
        $tmp = $cacheFile . '.tmp' . getmypid();
        $wfp = @fopen($tmp, 'wb');
        if ($wfp !== false) {
            fwrite($wfp, $out);
            fflush($wfp);
            if (function_exists('fsync')) @fsync($wfp);
            fclose($wfp);
            @rename($tmp, $cacheFile);
        }
    }
    if ($lockFh) fclose($lockFh);
    return $out;
}

function markets_live_listing() {
    global $CACHE_DIR, $MARKETS_MAX_CACHE_AGE;
    $cacheFile = $CACHE_DIR . '/markets-live.json';
    $now = time();
    if (is_file($cacheFile)) {
        $hit = file_get_contents($cacheFile);
        $mtime = (int) filemtime($cacheFile);
        if ($hit !== false && $hit !== '') {
            $data = json_decode($hit, true);
            if (!is_array($data) || !isset($data['items']) || !is_array($data['items'])) {
                /* Malformed cache: discard, log, fall through to
                 * a fresh walk, never serve raw corrupt JSON. */
                error_log('prognos markets cache malformed, discarding');
            } elseif (($now - $mtime) > $MARKETS_MAX_CACHE_AGE) {
                /* Beyond max age: degraded state with a clear
                 * last-updated message, never old odds as current. */
                error_log('prognos markets cache stale age=' . ($now - $mtime) . 's, serving degraded state');
                if (($now - $mtime) >= 180) {
                    /* Cron warmer is primary. Web refresh only if
                     * cron has not stored for 180s, so a long walk
                     * cannot starve PHP-FPM workers. */
                    register_shutdown_function(function () {
                        if (function_exists('fastcgi_finish_request')) fastcgi_finish_request();
                        markets_walk_and_store();
                    });
                }
                return markets_degraded_response($mtime);
            } else {
                if (($now - $mtime) >= 180) {
                    /* Cron warmer is primary. Refresh after the
                     * response only if cron has not stored for
                     * 180s, so a long walk cannot starve workers. */
                    register_shutdown_function(function () {
                        if (function_exists('fastcgi_finish_request')) fastcgi_finish_request();
                        markets_walk_and_store();
                    });
                }
                $filtered = markets_filter_live($hit, $now);
                $fdata = json_decode($filtered, true);
                $fitems = (is_array($fdata) && isset($fdata['items']) && is_array($fdata['items'])) ? $fdata['items'] : array();
                if (empty($fitems)) return markets_degraded_response($mtime);
                if (!markets_is_healthy_list($fitems, $now)) {
                    $fdata['degraded'] = true;
                    $fdata['last_updated'] = $mtime;
                    $fdata['message'] = 'Markets may be out of date. Last updated ' . gmdate('Y-m-d H:i', $mtime) . ' UTC.';
                    return json_encode($fdata);
                }
                return $filtered;
            }
        }
    }
    $out = markets_walk_and_store();
    if ($out !== null) return markets_filter_live($out, time());
    return markets_degraded_response();
}


/* early registration: email and wallet both required, closes
 * 2026-12-24 00:00 Africa/Lagos. Stored outside the docroot. */
function action_early_register() {
    if ($_SERVER['REQUEST_METHOD'] !== 'POST') fail('Method not allowed.', 405);
    if (time() >= strtotime('2026-12-24T00:00:00+01:00')) fail('Registration closed.', 403);
    if (rate_limit_hit(rate_limit_ip_key('early_register'), 10, 3600)) fail('Too many requests. Please try again later.', 429);
    $in = broker_json_input();
    $email = isset($in['email']) && is_string($in['email']) ? strtolower(trim($in['email'])) : '';
    $wallet = isset($in['wallet']) && is_string($in['wallet']) ? trim($in['wallet']) : '';
    if ($email === '' || strlen($email) > 254 || !filter_var($email, FILTER_VALIDATE_EMAIL)) fail('Enter a valid email.', 400);
    if ($wallet === '' || !preg_match('/^0x[0-9a-fA-F]{40}$/', $wallet)) fail('Enter a valid wallet.', 400);
    $file = dirname(__DIR__) . '/prognos-private/early-registrations.jsonl';
    $fp = fopen($file, 'c+');
    if ($fp === false) fail('Could not register. Try again.', 500);
    if (!flock($fp, LOCK_EX)) { fclose($fp); fail('Could not register. Try again.', 500); }
    $already = false;
    rewind($fp);
    while (($line = fgets($fp)) !== false) {
        $row = json_decode(trim($line), true);
        if (is_array($row) && isset($row['email']) && $row['email'] === $email) { $already = true; break; }
    }
    if (!$already) {
        fseek($fp, 0, SEEK_END);
        $row = json_encode(array('email' => $email, 'wallet' => $wallet, 'at' => gmdate('c')));
        if ($row === false || fwrite($fp, $row . "\n") === false) { flock($fp, LOCK_UN); fclose($fp); fail('Could not register. Try again.', 500); }
        fflush($fp);
    }
    flock($fp, LOCK_UN);
    fclose($fp);
    echo json_encode(array('ok' => true, 'already' => $already));
}

/* points and daily leaderboard: loaded here so every shared
 * helper above (sessions, rate limits, trading calls) already
 * exists when the library runs. */
require_once __DIR__ . '/points_lib.php';

/* trading fees: loaded after points so the fee library can
 * reuse the points config, database and market metadata. */
require_once __DIR__ . '/fee_lib.php';

/* CLI include guard: markets_walk_cli.php sets PROGNOS_CLI_INCLUDE
 * and $_SERVER['REQUEST_METHOD'] before including this file, so it
 * can call markets_walk_and_store() without running the router. */
if (defined('PROGNOS_CLI_INCLUDE') && PROGNOS_CLI_INCLUDE) return;

/* routing */

$action = isset($_GET['action']) ? $_GET['action'] : 'markets';

if ($action === 'markets') {
    if (!isset($_GET['cursor']) || $_GET['cursor'] === '') {
        $body = markets_live_listing();
        record_snapshot($body);
        echo $body;
        exit;
    }
    $limit = clean_int(isset($_GET['limit']) ? $_GET['limit'] : null, 100, 1, 100);
    $url = $BASE . '/api/v4/prediction/markets?limit=' . $limit;
    if (isset($_GET['cursor']) && $_GET['cursor'] !== '') {
        /* The cursor is a JWT-style token (base64url segments
           joined by dots, 266 characters on the live listing)
           and may also carry base64 padding = or +. It is
           URL-encoded into the upstream query, so none of those
           characters can break out of the parameter. */
        $cursor = clean_id($_GET['cursor'], 500, '=+.');
        if ($cursor !== null) $url .= '&cursor=' . rawurlencode($cursor);
    }
    if (isset($_GET['settlement_status']) && $_GET['settlement_status'] !== '') {
        $ss = clean_id($_GET['settlement_status'], 40);
        if ($ss !== null) $url .= '&settlement_status=' . rawurlencode($ss);
    }
    $body = fetch_body($url);
    if ($body === null) fail('Could not reach the market data service.');
    record_snapshot($body);
    echo $body;
} elseif ($action === 'market') {
    $id = clean_id(isset($_GET['id']) ? $_GET['id'] : null, 120);
    if ($id === null) fail('A valid market id is required.', 400);
    serve($BASE . '/api/v4/prediction/markets/' . rawurlencode($id));
} elseif ($action === 'prices') {
    $raw = isset($_GET['token_ids']) ? $_GET['token_ids'] : '';
    if (!is_string($raw) || $raw === '') fail('token_ids is required.', 400);
    $ids = array();
    foreach (explode(',', $raw) as $t) {
        $t = trim($t);
        $c = clean_id($t, 200);
        if ($c !== null) $ids[] = $c;
    }
    if (empty($ids)) fail('No valid token ids were given.', 400);
    $ids = array_slice(array_unique($ids), 0, 50);
    serve($BASE . '/api/v4/prediction/tokens/prices?token_ids=' . rawurlencode(implode(',', $ids)));
} elseif ($action === 'book') {
    $tid = clean_id(isset($_GET['token_id']) ? $_GET['token_id'] : null, 200);
    if ($tid === null) fail('A valid token_id is required.', 400);
    $depth = clean_int(isset($_GET['depth']) ? $_GET['depth'] : null, 20, 1, 100);
    serve($BASE . '/api/v4/prediction/tokens/' . rawurlencode($tid) . '/order_book?depth=' . $depth);
} elseif ($action === 'sports_events') {
    $tag = isset($_GET['tag']) ? $_GET['tag'] : 'sports';
    $allowedTags = array('sports' => 1, 'esports' => 1, 'soccer' => 1, 'basketball' => 1, 'tennis' => 1);
    if (!isset($allowedTags[$tag])) fail('Unknown sports tag.', 400);
    $limit = clean_int(isset($_GET['limit']) ? $_GET['limit'] : null, 20, 1, 100);
    /* Esports and soccer time out upstream at limit 100 and answer at limit 20. Cache name keeps the asked limit. */
    $upstreamLimit = ($tag === 'esports' || $tag === 'soccer') ? min($limit, 20) : $limit;
    $url = $BASE . '/api/v4/prediction/events?tag_slug=' . rawurlencode($tag) . '&limit=' . $upstreamLimit;
    $cursorSuffix = '';
    if (isset($_GET['cursor']) && $_GET['cursor'] !== '') {
        $cursor = clean_id($_GET['cursor'], 500, '=+.');
        if ($cursor !== null) {
            $url .= '&cursor=' . rawurlencode($cursor);
            $cursorSuffix = '-' . md5($cursor);
        }
    }
    $cacheName = 'sports-events' . ($tag === 'sports' ? '' : '-' . $tag) . '-l' . $limit . $cursorSuffix . '.json';
    list($body, $stale) = sports_fetch($url, $cacheName);
    if ($body === null) fail('Could not reach the sports data service.');
    echo $body;
} elseif ($action === 'sports_event') {
    $id = isset($_GET['id']) ? $_GET['id'] : null;
    if (!sports_event_id_ok($id)) fail('A valid numeric event id is required, for example ge_1542318.', 400);
    $cacheName = 'sports-event-' . $id . '.json';
    list($body, $stale) = sports_fetch($BASE . '/api/v4/prediction/events/' . rawurlencode($id), $cacheName);
    if ($body === null) fail('Could not reach the sports data service.');
    echo $body;
} elseif ($action === 'sports_markets') {
    $eventId = isset($_GET['event_id']) ? $_GET['event_id'] : null;
    if (!sports_event_id_ok($eventId)) fail('A valid numeric event id is required, for example ge_1542318.', 400);
    $cacheName = 'sports-markets-' . $eventId . '.json';
    list($body, $stale) = sports_fetch($BASE . '/api/v4/prediction/markets?event_id=' . rawurlencode($eventId) . '&limit=100', $cacheName);
    if ($body === null) fail('Could not reach the sports data service.');
    echo $body;
} elseif ($action === 'watchdog') {
    action_watchdog();
} elseif ($action === 'history') {
    action_history();
} elseif ($action === 'news') {
    action_news();
} elseif ($action === 'record_forecasts') {
    action_record_forecasts();
} elseif ($action === 'learning') {
    action_learning();
} elseif ($action === 'chart') {
    action_chart();
} elseif ($action === 'ticker') {
    action_ticker();
} elseif ($action === 'deposit_fee') {
    action_deposit_fee();
} elseif ($action === 'deposit_sign') {
    action_deposit_sign();
} elseif ($action === 'deposit_status') {
    action_deposit_status();
} elseif ($action === 'deposit_history') {
    action_deposit_history();
} elseif ($action === 'transfer_to_trading') {
    action_transfer_to_trading();
} elseif ($action === 'withdraw_fees') {
    action_withdraw_fees();
} elseif ($action === 'withdraw_sign') {
    action_withdraw_sign();
} elseif ($action === 'withdraw_submit') {
    action_withdraw_submit();
} elseif ($action === 'withdraw_status') {
    action_withdraw_status();
} elseif ($action === 'withdraw_history') {
    action_withdraw_history();
} elseif ($action === 'withdraw_local') {
    action_withdraw_local();
} elseif ($action === 'balance') {
    action_balance();
} elseif ($action === 'fee_quote') {
    action_fee_quote();
} elseif ($action === 'place_order') {
    action_place_order();
} elseif ($action === 'link_wallet') {
    action_link_wallet();
} elseif ($action === 'link_nonce') {
    action_link_nonce();
} elseif ($action === 'link_status') {
    action_link_status();
} elseif ($action === 'register_message') {
    action_register_message();
} elseif ($action === 'register_submit') {
    action_register_submit();
} elseif ($action === 'register_status') {
    action_register_status();
} elseif ($action === 'session_status') {
    action_session_status();
} elseif ($action === 'orders') {
    action_orders();
} elseif ($action === 'positions') {
    action_positions();
} elseif ($action === 'leaderboard') {
    action_leaderboard();
} elseif ($action === 'points') {
    action_points();
} elseif ($action === 'early_register') {
    action_early_register();
} elseif ($action === 'profile_link') {
    action_profile_link();
} else {
    fail('Unknown action.', 400);
}
