<?php
/*
 * Prognos Points and daily PnL leaderboard, server side.
 *
 * Points: 1 point for every 10 USDT of filled trade volume, buys
 * and sells both count, part amounts carry forward. Volume is
 * credited from filled orders only, recorded in the fills table
 * and audited in points_ledger. A fill row holds the cumulative
 * filled size and amount for one client_order_id, so a partial
 * fill that grows later credits only the new volume and a repeat
 * report of the same fill credits nothing twice.
 *
 * Leaderboard: daily profit and loss per wallet from FIFO lots.
 * A lot held at the Lagos day start is marked from the day start
 * price, a lot opened today from its buy price, a lot sold today
 * at its sell price, and a lot on a market that ended today at
 * the settled outcome when the token price shows settlement.
 * Percent is pnl over day start equity, where equity is the
 * trading balance plus open lots at current prices.
 *
 * This file is included by api.php after the shared helpers
 * exist. It also runs on its own from the command line (cron
 * snapshot and tests), so every shared helper it uses has a
 * guarded fallback below. All SQL uses prepared statements.
 * No user facing text in this file names the trading service.
 */

/* ---------- guarded fallbacks for standalone use ---------- */

if (!function_exists('fail')) {
    function fail($msg, $code = 502) {
        if (php_sapi_name() !== 'cli') http_response_code($code);
        echo json_encode(array('error' => $msg));
        exit;
    }
}

if (!function_exists('prognos_state_dir')) {
    function prognos_state_dir() {
        $env = getenv('PROGNOS_STATE_DIR');
        if (is_string($env) && $env !== '') return rtrim($env, '/');
        return __DIR__ . '/cache';
    }
}

if (!function_exists('clean_wallet')) {
    function clean_wallet($v) {
        if (!is_string($v) || $v === '') return null;
        $v = trim($v);
        if (preg_match('/^0x[0-9a-fA-F]{40}$/', $v)) return $v;
        if (preg_match('/^[1-9A-HJ-NP-Za-km-z]{32,44}$/', $v)) return $v;
        return null;
    }
}

if (!function_exists('session_token_from_request')) {
    function session_token_from_request($in) {
        if (is_array($in) && isset($in['session']) && is_string($in['session']) && $in['session'] !== '') {
            return trim($in['session']);
        }
        if (isset($_SERVER['HTTP_X_PROGNOS_SESSION']) && trim((string) $_SERVER['HTTP_X_PROGNOS_SESSION']) !== '') {
            return trim((string) $_SERVER['HTTP_X_PROGNOS_SESSION']);
        }
        return null;
    }
}

if (!function_exists('session_valid')) {
    function session_valid($address, $token) {
        return false;
    }
}

if (!function_exists('require_wallet_session')) {
    function require_wallet_session($wallet, $in) {
        $tok = session_token_from_request($in);
        if ($tok === null || !session_valid($wallet, $tok)) {
            http_response_code(403);
            echo json_encode(array('error' => 'Please link your wallet to Prognos Labs first.', 'action' => 'link'));
            exit;
        }
    }
}

if (!function_exists('rate_limit_hit')) {
    function rate_limit_hit($key, $max, $windowSecs) {
        return false;
    }
}

if (!function_exists('rate_limit_ip_key')) {
    function rate_limit_ip_key($action) {
        $ip = isset($_SERVER['REMOTE_ADDR']) ? (string) $_SERVER['REMOTE_ADDR'] : 'unknown';
        return $action . ':' . $ip;
    }
}

if (!function_exists('money_rate_limit')) {
    function money_rate_limit($wallet, $action) {
        if (rate_limit_hit(rate_limit_ip_key('mip:' . $action), 120, 60)) {
            fail('Too many requests. Please wait a moment and try again.', 429);
        }
    }
}

if (!function_exists('broker_json_input')) {
    function broker_json_input() {
        $raw = file_get_contents('php://input');
        if (is_string($raw) && strlen($raw) > 65536) fail('That request was too large. Please try again.', 400);
        $data = json_decode($raw, true);
        if (!is_array($data)) fail('A JSON body is required.', 400);
        return $data;
    }
}

/* ---------- small helpers ---------- */

/* Current epoch second. Tests pin $GLOBALS['POINTS_NOW'] so day
 * maths is deterministic; production never sets it. */
function points_now() {
    if (isset($GLOBALS['POINTS_NOW']) && is_numeric($GLOBALS['POINTS_NOW'])) {
        return (int) $GLOBALS['POINTS_NOW'];
    }
    return time();
}

function points_tz() {
    return new DateTimeZone('Africa/Lagos');
}

/* Lagos day string (Y-m-d) for an epoch second. */
function points_lagos_day($ts) {
    $dt = new DateTime('@' . (int) $ts);
    $dt->setTimezone(points_tz());
    return $dt->format('Y-m-d');
}

/* Lagos day window [start, end) as epoch seconds, or null. */
function points_lagos_bounds($dayStr) {
    if (!is_string($dayStr) || !preg_match('/^\d{4}-\d{2}-\d{2}$/', $dayStr)) return null;
    $dt = DateTime::createFromFormat('Y-m-d', $dayStr, points_tz());
    if ($dt === false) return null;
    $dt->setTime(0, 0, 0);
    $start = $dt->getTimestamp();
    $end = (clone $dt)->modify('+1 day')->getTimestamp();
    return array($start, $end);
}

/* Epoch of Monday 00:00 Lagos for the week holding $ts. */
function points_lagos_week_start($ts) {
    $dt = new DateTime('@' . (int) $ts);
    $dt->setTimezone(points_tz());
    $dt->setTime(0, 0, 0);
    $dow = (int) $dt->format('N'); /* 1 Monday to 7 Sunday */
    if ($dow > 1) $dt->modify('-' . ($dow - 1) . ' days');
    return $dt->getTimestamp();
}

/* Numeric value or null. Accepts ints, floats and numeric
 * strings, rejects booleans, arrays and non finite floats. */
function points_num($v) {
    if (is_int($v)) return (float) $v;
    if (is_float($v)) return is_finite($v) ? $v : null;
    if (is_string($v)) {
        $s = trim($v);
        if ($s === '' || !is_numeric($s)) return null;
        $n = (float) $s;
        return is_finite($n) ? $n : null;
    }
    return null;
}

/* Convert a decimal amount to integer micro units (6 places).
 * All points maths runs in micro units so float rounding can
 * never move a point boundary. Returns null for bad input and
 * for negative amounts. */
function points_to_micro($v) {
    if (is_int($v)) {
        if ($v < 0) return null;
        return $v * 1000000;
    }
    if (is_float($v)) {
        if (!is_finite($v) || $v < 0) return null;
        return (int) round($v * 1000000);
    }
    if (!is_string($v)) return null;
    $s = trim($v);
    if (!preg_match('/^(\d+)(?:\.(\d+))?$/', $s, $m)) return null;
    $whole = ltrim($m[1], '0');
    if ($whole === '') $whole = '0';
    if (strlen($whole) > 12) return null;
    $frac = isset($m[2]) ? $m[2] : '';
    $roundUp = false;
    if (strlen($frac) > 6) {
        $roundUp = ((int) $frac[6] >= 5);
        $frac = substr($frac, 0, 6);
    }
    $frac = str_pad($frac, 6, '0');
    $micro = (int) $whole * 1000000 + (int) $frac;
    if ($roundUp) $micro++;
    return $micro;
}

/* Micro units back to a 6 place decimal string for storage. */
function points_micro_to_decimal($micro) {
    $micro = (int) $micro;
    $sign = '';
    if ($micro < 0) { $sign = '-'; $micro = -$micro; }
    return $sign . intdiv($micro, 1000000) . '.' . str_pad((string) ($micro % 1000000), 6, '0', STR_PAD_LEFT);
}

/* Micro units to a 2 place display string, rounded half up. */
function points_micro_to_2dp($micro) {
    $micro = (int) $micro;
    $sign = '';
    if ($micro < 0) { $sign = '-'; $micro = -$micro; }
    $cents = intdiv($micro + 5000, 10000);
    return $sign . intdiv($cents, 100) . '.' . str_pad((string) ($cents % 100), 2, '0', STR_PAD_LEFT);
}

/* Points earned at a cumulative volume: 1 per full 10 USDT. */
function points_points_for_cum($cumMicro) {
    if ($cumMicro <= 0) return 0;
    return intdiv((int) $cumMicro, 10000000);
}

/* Points gained moving cumulative volume from old to new. */
function points_delta_for($oldCumMicro, $newCumMicro) {
    return points_points_for_cum($newCumMicro) - points_points_for_cum($oldCumMicro);
}

function points_clean_cid($v) {
    if (!is_string($v) || $v === '' || strlen($v) > 64) return null;
    if (!preg_match('/^[A-Za-z0-9_\-]+$/', $v)) return null;
    return $v;
}

function points_clean_token($v) {
    if (!is_string($v) || $v === '' || strlen($v) > 200) return null;
    if (!preg_match('/^[A-Za-z0-9_\-]+$/', $v)) return null;
    return $v;
}

function points_wallet_norm($wallet) {
    return strtolower(trim((string) $wallet));
}

/* Display name fallback when a wallet has no linked account
 * name: Trader plus 4 hex chars of the wallet hash. */
function points_fallback_name($wallet) {
    return 'Trader ' . strtoupper(substr(hash('sha256', points_wallet_norm($wallet)), 0, 4));
}

/* Trim a display name to 40 characters and strip control
 * characters and tags. Returns null when nothing usable is
 * left. */
function points_clean_display_name($raw) {
    if (!is_string($raw)) return null;
    $name = strip_tags($raw);
    $name = preg_replace('/[\x00-\x1F\x7F]+/u', ' ', $name);
    if ($name === null) $name = preg_replace('/[\x00-\x1F\x7F]+/', ' ', strip_tags($raw));
    $name = trim(preg_replace('/\s+/', ' ', (string) $name));
    if ($name === '') return null;
    if (function_exists('mb_substr')) $name = mb_substr($name, 0, 40, 'UTF-8');
    else $name = substr($name, 0, 40);
    $name = trim($name);
    return $name === '' ? null : $name;
}

function points_state_file($name) {
    $dir = prognos_state_dir();
    if (!is_dir($dir)) @mkdir($dir, 0755, true);
    return $dir . '/' . $name;
}

/* ---------- database ---------- */

/* Load the shared config.php the same way auth.php does, kept
 * in a local static so no global is clobbered. Returns an
 * array, possibly empty when no config file is present. */
function points_config() {
    static $cfg = null;
    if ($cfg !== null) return $cfg;
    $cfg = array();
    $candidates = array();
    $env = getenv('PROGNOS_CONFIG_PATH');
    if (is_string($env) && $env !== '') $candidates[] = $env;
    $candidates[] = __DIR__ . '/config.php';
    $candidates[] = '/var/www/prognoslabs.xyz/config.php';
    foreach ($candidates as $p) {
        if (is_file($p)) {
            $c = @include $p;
            if (is_array($c)) { $cfg = $c; break; }
        }
    }
    return $cfg;
}

function points_cfg($key, $default = '') {
    $cfg = points_config();
    return isset($cfg[$key]) ? $cfg[$key] : $default;
}

/* Create the points tables when missing. MySQL in production,
 * SQLite in tests, same logical schema either way. */
function points_ensure_tables($pdo) {
    $driver = $pdo->getAttribute(PDO::ATTR_DRIVER_NAME);
    if ($driver === 'sqlite') {
        $ddl = array(
            'CREATE TABLE IF NOT EXISTS fills ('
            . 'id INTEGER PRIMARY KEY AUTOINCREMENT, '
            . 'wallet TEXT NOT NULL, client_order_id TEXT NOT NULL, broker_order_id TEXT, '
            . 'token_id TEXT NOT NULL, market_title TEXT, market_end INTEGER, '
            . 'side TEXT NOT NULL, price DECIMAL(12,6) NOT NULL DEFAULT 0, '
            . 'filled_size DECIMAL(24,6) NOT NULL DEFAULT 0, filled_amount DECIMAL(24,6) NOT NULL DEFAULT 0, '
            . 'filled_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, '
            . 'UNIQUE (wallet, client_order_id))',
            'CREATE INDEX IF NOT EXISTS idx_fills_wallet ON fills (wallet)',
            'CREATE INDEX IF NOT EXISTS idx_fills_token ON fills (token_id)',
            'CREATE TABLE IF NOT EXISTS points_ledger ('
            . 'id INTEGER PRIMARY KEY AUTOINCREMENT, '
            . 'wallet TEXT NOT NULL, fill_id INTEGER NOT NULL, '
            . 'volume_delta DECIMAL(24,6) NOT NULL, points_delta INTEGER NOT NULL, '
            . 'cum_volume DECIMAL(24,6) NOT NULL, created_at INTEGER NOT NULL)',
            'CREATE INDEX IF NOT EXISTS idx_ledger_wallet ON points_ledger (wallet, created_at)',
            'CREATE TABLE IF NOT EXISTS wallet_users ('
            . 'wallet TEXT PRIMARY KEY, user_id INTEGER NOT NULL, '
            . 'display_name TEXT NOT NULL, updated_at INTEGER NOT NULL)',
            'CREATE TABLE IF NOT EXISTS day_prices ('
            . 'day TEXT NOT NULL, token_id TEXT NOT NULL, '
            . 'price DECIMAL(12,6) NOT NULL, proxy INTEGER NOT NULL DEFAULT 0, '
            . 'PRIMARY KEY (day, token_id))',
        );
    } else {
        $ddl = array(
            'CREATE TABLE IF NOT EXISTS fills ('
            . 'id BIGINT PRIMARY KEY AUTO_INCREMENT, '
            . 'wallet VARCHAR(64) NOT NULL, client_order_id VARCHAR(64) NOT NULL, broker_order_id VARCHAR(128) NULL, '
            . 'token_id VARCHAR(200) NOT NULL, market_title VARCHAR(255) NULL, market_end BIGINT NULL, '
            . 'side VARCHAR(4) NOT NULL, price DECIMAL(12,6) NOT NULL DEFAULT 0, '
            . 'filled_size DECIMAL(24,6) NOT NULL DEFAULT 0, filled_amount DECIMAL(24,6) NOT NULL DEFAULT 0, '
            . 'filled_at BIGINT NOT NULL, updated_at BIGINT NOT NULL, '
            . 'UNIQUE KEY uq_fill (wallet, client_order_id), KEY idx_wallet (wallet), KEY idx_token (token_id)'
            . ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4',
            'CREATE TABLE IF NOT EXISTS points_ledger ('
            . 'id BIGINT PRIMARY KEY AUTO_INCREMENT, '
            . 'wallet VARCHAR(64) NOT NULL, fill_id BIGINT NOT NULL, '
            . 'volume_delta DECIMAL(24,6) NOT NULL, points_delta INT NOT NULL, '
            . 'cum_volume DECIMAL(24,6) NOT NULL, created_at BIGINT NOT NULL, '
            . 'KEY idx_wallet (wallet, created_at)'
            . ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4',
            'CREATE TABLE IF NOT EXISTS wallet_users ('
            . 'wallet VARCHAR(64) PRIMARY KEY, user_id BIGINT NOT NULL, '
            . 'display_name VARCHAR(80) NOT NULL, updated_at BIGINT NOT NULL'
            . ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4',
            'CREATE TABLE IF NOT EXISTS day_prices ('
            . 'day CHAR(10) NOT NULL, token_id VARCHAR(200) NOT NULL, '
            . 'price DECIMAL(12,6) NOT NULL, proxy TINYINT NOT NULL DEFAULT 0, '
            . 'PRIMARY KEY (day, token_id)'
            . ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4',
        );
    }
    foreach ($ddl as $sql) $pdo->exec($sql);
}

/* Shared PDO connection. DSN override through the
 * PROGNOS_POINTS_DSN environment variable lets tests run on
 * SQLite; production reads config.php exactly like auth.php.
 * Throws RuntimeException when the database is unavailable,
 * callers decide how to answer. */
function points_db() {
    if (isset($GLOBALS['POINTS_PDO']) && $GLOBALS['POINTS_PDO'] instanceof PDO) {
        return $GLOBALS['POINTS_PDO'];
    }
    $dsnOverride = getenv('PROGNOS_POINTS_DSN');
    $user = '';
    $pass = '';
    if (is_string($dsnOverride) && $dsnOverride !== '') {
        $dsn = $dsnOverride;
        $eu = getenv('PROGNOS_POINTS_USER');
        $ep = getenv('PROGNOS_POINTS_PASS');
        $user = is_string($eu) ? $eu : (string) points_cfg('DB_USER', '');
        $pass = is_string($ep) ? $ep : (string) points_cfg('DB_PASS', '');
    } else {
        $dsn = (string) points_cfg('DB_DSN', '');
        $user = (string) points_cfg('DB_USER', '');
        $pass = (string) points_cfg('DB_PASS', '');
        if ($dsn === '') {
            $dsn = 'mysql:host=' . points_cfg('DB_HOST', 'localhost')
                . ';dbname=' . points_cfg('DB_NAME', '') . ';charset=utf8mb4';
        }
    }
    try {
        $pdo = new PDO($dsn, $user, $pass);
        $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
        $pdo->setAttribute(PDO::ATTR_DEFAULT_FETCH_MODE, PDO::FETCH_ASSOC);
        if ($pdo->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql') {
            $pdo->setAttribute(PDO::ATTR_EMULATE_PREPARES, false);
        }
        points_ensure_tables($pdo);
    } catch (Throwable $e) {
        error_log('points: database unavailable');
        throw new RuntimeException('points database unavailable');
    }
    $GLOBALS['POINTS_PDO'] = $pdo;
    return $pdo;
}

/* Drop the cached connection. Tests use this between database
 * files; production never calls it. */
function points_db_reset() {
    $GLOBALS['POINTS_PDO'] = null;
}

/* Cumulative filled volume for a wallet in micro units, summed
 * in PHP so decimal storage stays exact on every driver. The
 * credit path passes $forUpdate inside its transaction, so two
 * credits for one wallet serialise on the wallet rows and the
 * ledger point deltas stay exact. */
function points_wallet_cum_micro($pdo, $wallet, $forUpdate = false) {
    $lock = $forUpdate && $pdo->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql' ? ' FOR UPDATE' : '';
    $st = $pdo->prepare('SELECT filled_amount FROM fills WHERE wallet = ?' . $lock);
    $st->execute(array($wallet));
    $sum = 0;
    while (($row = $st->fetch()) !== false) {
        $m = points_to_micro(isset($row['filled_amount']) ? $row['filled_amount'] : null);
        if ($m !== null) $sum += $m;
    }
    return $sum;
}

/* ---------- market metadata ---------- */

/* Map of token_id to array(title, end) from the live markets
 * cache, parsed once per request. The cache holds items with
 * question (string or {en}), end_date and outcomes carrying
 * token_id, the same shape the markets listing serves. */
function points_market_meta_map() {
    static $map = null;
    if ($map !== null) return $map;
    $map = array();
    $dir = isset($GLOBALS['CACHE_DIR']) && is_string($GLOBALS['CACHE_DIR']) && $GLOBALS['CACHE_DIR'] !== ''
        ? $GLOBALS['CACHE_DIR'] : __DIR__ . '/cache';
    $file = $dir . '/markets-live.json';
    if (!is_file($file)) return $map;
    $raw = @file_get_contents($file);
    if ($raw === false || $raw === '') return $map;
    $data = json_decode($raw, true);
    if (!is_array($data) || !isset($data['items']) || !is_array($data['items'])) return $map;
    foreach ($data['items'] as $m) {
        if (!is_array($m)) continue;
        $title = null;
        if (isset($m['question'])) {
            if (is_array($m['question']) && isset($m['question']['en'])) $title = (string) $m['question']['en'];
            elseif (is_string($m['question'])) $title = $m['question'];
        }
        if ($title !== null) {
            $title = trim($title);
            if (function_exists('mb_substr')) $title = mb_substr($title, 0, 255, 'UTF-8');
            else $title = substr($title, 0, 255);
            if ($title === '') $title = null;
        }
        $end = isset($m['end_date']) && is_numeric($m['end_date']) && (int) $m['end_date'] > 0
            ? (int) $m['end_date'] : null;
        $outs = isset($m['outcomes']) && is_array($m['outcomes']) ? $m['outcomes'] : array();
        foreach ($outs as $o) {
            if (!is_array($o)) continue;
            $tid = null;
            if (isset($o['token_id'])) $tid = (string) $o['token_id'];
            elseif (isset($o['tokenId'])) $tid = (string) $o['tokenId'];
            if ($tid === null || $tid === '') continue;
            $map[$tid] = array('title' => $title, 'end' => $end);
        }
    }
    return $map;
}

function points_market_meta($token) {
    $map = points_market_meta_map();
    if (isset($map[(string) $token])) return $map[(string) $token];
    return array('title' => null, 'end' => null);
}

/* ---------- fill parsing ---------- */

/* Breadth first walk collecting the first scalar seen for each
 * lowercased key, so shallow order fields win over nested
 * copies. Depth is capped so a hostile payload stays cheap. */
function points_flatten_keys($node, $maxDepth = 5) {
    $found = array();
    if (!is_array($node)) return $found;
    $queue = array(array($node, 0));
    while (!empty($queue)) {
        list($cur, $depth) = array_shift($queue);
        if (!is_array($cur)) continue;
        foreach ($cur as $k => $v) {
            if (is_array($v)) {
                if ($depth < $maxDepth) $queue[] = array($v, $depth + 1);
                continue;
            }
            if (!is_string($k)) continue;
            $lk = strtolower($k);
            if (!isset($found[$lk])) $found[$lk] = $v;
        }
    }
    return $found;
}

function points_probe_num($flat, $keys) {
    foreach ($keys as $k) {
        if (isset($flat[$k])) {
            $n = points_num($flat[$k]);
            if ($n !== null) return $n;
        }
    }
    return null;
}

function points_probe_str($flat, $keys) {
    foreach ($keys as $k) {
        if (isset($flat[$k]) && (is_string($flat[$k]) || is_int($flat[$k]))) {
            $s = trim((string) $flat[$k]);
            if ($s !== '') return $s;
        }
    }
    return null;
}

/* True when a status string says the order fully filled.
 * Partial fills never count as full, so the requested total
 * fallback below cannot overstate a partial fill. */
function points_status_is_filled($status) {
    if (!is_string($status) || $status === '') return false;
    $s = strtolower($status);
    if (strpos($s, 'partial') !== false) return false;
    return preg_match('/filled|finished|completed|closed/', $s) === 1;
}

/* Parse the cumulative fill out of a trading service order
 * reply. The reply shape is not fully documented, so fields
 * are probed defensively by name at any nesting level.
 * Returns array(size, amount, price, status, broker_order_id)
 * with size and amount as floats, or null when the reply
 * shows no fill at all. */
function points_parse_fill($dec, $reqPrice, $reqSize, $reqTotal) {
    if (!is_array($dec) || empty($dec)) return null;
    $flat = points_flatten_keys($dec);
    $size = points_probe_num($flat, array('filled_size', 'executed_size', 'deal_size', 'filled_qty', 'executed_qty'));
    $amount = points_probe_num($flat, array('filled_amount', 'executed_amount', 'deal_amount', 'filled_value'));
    $price = points_probe_num($flat, array('avg_price', 'average_price', 'filled_price', 'avg_fill_price', 'execution_price'));
    $status = points_probe_str($flat, array('status', 'state', 'order_status'));
    $brokerId = points_probe_str($flat, array('order_id', 'orderid'));
    if ($brokerId === null) {
        if (isset($dec['id']) && (is_string($dec['id']) || is_int($dec['id']))) $brokerId = (string) $dec['id'];
        elseif (isset($dec['data']['id']) && (is_string($dec['data']['id']) || is_int($dec['data']['id']))) $brokerId = (string) $dec['data']['id'];
    }
    $rPrice = points_num($reqPrice);
    $rSize = points_num($reqSize);
    $rTotal = points_num($reqTotal);

    if ($size !== null && $size > 0 && $price !== null && $price > 0) {
        $amount = $size * $price;
    } elseif ($amount !== null && $amount > 0) {
        if (($size === null || $size <= 0) && $price !== null && $price > 0) $size = $amount / $price;
        elseif (($price === null || $price <= 0) && $size !== null && $size > 0) $price = $amount / $size;
    } elseif (points_status_is_filled($status)) {
        if ($rTotal !== null && $rTotal > 0) $amount = $rTotal;
        elseif ($rSize !== null && $rSize > 0 && $rPrice !== null && $rPrice > 0) $amount = $rSize * $rPrice;
        if ($amount !== null && $amount > 0) {
            if ($size === null || $size <= 0) $size = ($rSize !== null && $rSize > 0) ? $rSize : null;
            if (($price === null || $price <= 0) && $size !== null && $size > 0) $price = $amount / $size;
            elseif ($price === null || $price <= 0) $price = $rPrice;
            if (($size === null || $size <= 0) && $price !== null && $price > 0) $size = $amount / $price;
        }
    } elseif ($size !== null && $size > 0) {
        /* Size filled but no price or amount reported: value it
         * at the requested price so volume still records. */
        if ($price === null || $price <= 0) $price = $rPrice;
        if ($price !== null && $price > 0) $amount = $size * $price;
    }

    $sizeOk = $size !== null && $size > 0;
    $amountOk = $amount !== null && $amount > 0;
    if (!$sizeOk && !$amountOk) return null;
    if (!$sizeOk) $size = 0.0;
    if (!$amountOk) $amount = 0.0;
    if ($price === null || $price <= 0) {
        $price = ($size > 0 && $amount > 0) ? $amount / $size : 0.0;
    }
    return array(
        'size' => (float) $size,
        'amount' => (float) $amount,
        'price' => (float) $price,
        'status' => $status,
        'broker_order_id' => $brokerId,
    );
}

/* ---------- fill credit ---------- */

/* Record one cumulative fill and credit points on the volume
 * growth. The fill row only grows, so reporting the same fill
 * twice credits nothing the second time. Runs in one
 * transaction. Returns true when the fill is recorded. */
function points_apply_fill($wallet, $cid, $brokerOrderId, $token, $side, $price, $size, $amount, $filledAt, $marketTitle, $marketEnd) {
    $wallet = points_wallet_norm($wallet);
    $cid = points_clean_cid(is_string($cid) ? $cid : null);
    $token = points_clean_token(is_string($token) ? $token : null);
    $side = strtoupper(trim((string) $side));
    if ($wallet === '' || $cid === null || $token === null) return false;
    if ($side !== 'BUY' && $side !== 'SELL') return false;
    $sizeMicro = points_to_micro($size);
    $amountMicro = points_to_micro($amount);
    if ($sizeMicro === null) $sizeMicro = 0;
    if ($amountMicro === null) $amountMicro = 0;
    if ($sizeMicro <= 0 && $amountMicro <= 0) return false;
    $priceNum = points_num($price);
    if ($priceNum === null || $priceNum < 0) $priceNum = 0.0;
    if ($sizeMicro > 0 && $amountMicro > 0) $priceNum = ($amountMicro / 1000000) / ($sizeMicro / 1000000);
    if ($priceNum > 999999.999999) $priceNum = 999999.999999;
    $now = points_now();
    $filledAt = is_numeric($filledAt) && (int) $filledAt > 0 ? (int) $filledAt : $now;
    if ($filledAt > $now + 86400) $filledAt = $now;
    $brokerOrderId = is_string($brokerOrderId) && $brokerOrderId !== '' ? substr($brokerOrderId, 0, 128) : null;
    $marketTitle = is_string($marketTitle) && trim($marketTitle) !== '' ? substr(trim($marketTitle), 0, 255) : null;
    $marketEnd = is_numeric($marketEnd) && (int) $marketEnd > 0 ? (int) $marketEnd : null;

    $pdo = points_db();
    $pdo->beginTransaction();
    try {
        $forUpdate = $pdo->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql' ? ' FOR UPDATE' : '';
        $st = $pdo->prepare('SELECT id, broker_order_id, market_title, market_end, price, filled_size, filled_amount, filled_at FROM fills WHERE wallet = ? AND client_order_id = ?' . $forUpdate);
        $st->execute(array($wallet, $cid));
        $existing = $st->fetch();
        $oldCumMicro = points_wallet_cum_micro($pdo, $wallet, true);
        if ($existing === false) {
            $st = $pdo->prepare(
                'INSERT INTO fills (wallet, client_order_id, broker_order_id, token_id, market_title, market_end, side, price, filled_size, filled_amount, filled_at, updated_at) '
                . 'VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)'
            );
            $st->execute(array(
                $wallet, $cid, $brokerOrderId, $token, $marketTitle, $marketEnd, $side,
                number_format($priceNum, 6, '.', ''),
                points_micro_to_decimal($sizeMicro),
                points_micro_to_decimal($amountMicro),
                $filledAt, $now,
            ));
            $fillId = (int) $pdo->lastInsertId();
            $volumeDeltaMicro = $amountMicro;
        } else {
            $fillId = (int) $existing['id'];
            $oldSizeMicro = points_to_micro($existing['filled_size']);
            $oldAmountMicro = points_to_micro($existing['filled_amount']);
            if ($oldSizeMicro === null) $oldSizeMicro = 0;
            if ($oldAmountMicro === null) $oldAmountMicro = 0;
            $newSizeMicro = max($oldSizeMicro, $sizeMicro);
            $newAmountMicro = max($oldAmountMicro, $amountMicro);
            $volumeDeltaMicro = $newAmountMicro - $oldAmountMicro;
            $newPrice = $priceNum;
            if ($newSizeMicro > 0 && $newAmountMicro > 0) {
                $newPrice = ($newAmountMicro / 1000000) / ($newSizeMicro / 1000000);
            } elseif ($newPrice <= 0) {
                $oldPrice = points_num($existing['price']);
                $newPrice = $oldPrice === null ? 0.0 : $oldPrice;
            }
            $st = $pdo->prepare(
                'UPDATE fills SET broker_order_id = ?, market_title = ?, market_end = ?, price = ?, filled_size = ?, filled_amount = ?, updated_at = ? WHERE id = ?'
            );
            $st->execute(array(
                $brokerOrderId !== null ? $brokerOrderId : $existing['broker_order_id'],
                $marketTitle !== null ? $marketTitle : $existing['market_title'],
                $marketEnd !== null ? $marketEnd : $existing['market_end'],
                number_format($newPrice, 6, '.', ''),
                points_micro_to_decimal($newSizeMicro),
                points_micro_to_decimal($newAmountMicro),
                $now, $fillId,
            ));
        }
        if ($volumeDeltaMicro > 0) {
            $newCumMicro = $oldCumMicro + $volumeDeltaMicro;
            $pointsDelta = points_delta_for($oldCumMicro, $newCumMicro);
            $st = $pdo->prepare(
                'INSERT INTO points_ledger (wallet, fill_id, volume_delta, points_delta, cum_volume, created_at) VALUES (?, ?, ?, ?, ?, ?)'
            );
            $st->execute(array(
                $wallet, $fillId,
                points_micro_to_decimal($volumeDeltaMicro),
                $pointsDelta,
                points_micro_to_decimal($newCumMicro),
                $now,
            ));
        }
        $pdo->commit();
        return true;
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) $pdo->rollBack();
        throw $e;
    }
}

/* Credit points from a place order reply. Best effort only:
 * this runs inside the order lock after the order record is
 * written and must never change the order reply, so every
 * failure is logged and swallowed. Returns true when a fill
 * was recorded. */
function points_on_order_result($wallet, $cid, $dec, $token, $side, $reqPrice, $reqSize, $reqTotal) {
    try {
        $fill = points_parse_fill($dec, $reqPrice, $reqSize, $reqTotal);
        if ($fill === null) return false;
        $meta = points_market_meta($token);
        return points_apply_fill(
            $wallet, $cid, $fill['broker_order_id'], $token, $side,
            $fill['price'], $fill['size'], $fill['amount'], points_now(),
            $meta['title'], $meta['end']
        );
    } catch (Throwable $e) {
        error_log('points: order credit failed');
        return false;
    }
}

/* Order records this server stored for a wallet, keyed by
 * client_order_id. Reconcile uses them to fill gaps in the
 * order history reply. */
function points_local_orders($wallet) {
    $out = array();
    $path = prognos_state_dir() . '/orders.jsonl';
    if (!is_file($path)) return $out;
    $want = points_wallet_norm($wallet);
    $lines = @file($path, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
    if (!is_array($lines)) return $out;
    foreach ($lines as $ln) {
        $d = json_decode($ln, true);
        if (!is_array($d) || !isset($d['address'], $d['client_order_id'])) continue;
        if (points_wallet_norm((string) $d['address']) !== $want) continue;
        $out[(string) $d['client_order_id']] = $d;
    }
    return $out;
}

/* Pull the order history for a wallet and record any fills
 * the place order path missed, for example a limit order
 * that filled after its reply came back unfilled. Throttled
 * to one run a minute per wallet. Best effort, never throws. */
function points_reconcile_wallet($wallet) {
    try {
        $wallet = points_wallet_norm($wallet);
        if ($wallet === '') return false;
        if (!function_exists('broker_call')) return false;
        /* broker_call fails closed by exiting when its config is
         * missing, so check availability first and skip quietly. */
        if (function_exists('broker_available') && !broker_available()) return false;
        $marker = points_state_file('points-reconcile-' . substr(hash('sha256', $wallet), 0, 24) . '.txt');
        $now = points_now();
        if (is_file($marker)) {
            $last = (int) @file_get_contents($marker);
            if ($now - $last < 60) return false;
        }
        @file_put_contents($marker, (string) $now, LOCK_EX);
        list($code, $dec, $raw, $err) = broker_call('GET', '/api/v4/broker/prediction/orders', 'limit=50', null, $wallet, null);
        if ($err !== null || $dec === null || $code < 200 || $code >= 300) return false;
        $orders = null;
        if (isset($dec['items']) && is_array($dec['items'])) $orders = $dec['items'];
        elseif (isset($dec['data']['items']) && is_array($dec['data']['items'])) $orders = $dec['data']['items'];
        elseif (isset($dec['data']) && is_array($dec['data']) && isset($dec['data'][0])) $orders = $dec['data'];
        elseif (isset($dec[0])) $orders = $dec;
        if ($orders === null) return false;
        $local = points_local_orders($wallet);
        /* Credit under the same per wallet lock the order path
         * holds, so a reconcile and a fresh order for one wallet
         * never credit at the same moment. */
        $lock = function_exists('wallet_lock_acquire') ? wallet_lock_acquire('orders', $wallet) : null;
        $recorded = 0;
        try {
        foreach ($orders as $order) {
            if (!is_array($order)) continue;
            $flat = points_flatten_keys($order);
            $cid = points_probe_str($flat, array('client_order_id', 'clientorderid'));
            $cid = points_clean_cid($cid);
            if ($cid === null) continue;
            $token = points_probe_str($flat, array('token_id', 'tokenid'));
            $side = points_probe_str($flat, array('side'));
            if (($token === null || $side === null) && isset($local[$cid])) {
                if ($token === null && isset($local[$cid]['token_id'])) $token = (string) $local[$cid]['token_id'];
                if ($side === null && isset($local[$cid]['side'])) $side = (string) $local[$cid]['side'];
            }
            $token = points_clean_token($token);
            $side = $side === null ? '' : strtoupper(trim($side));
            if ($token === null || ($side !== 'BUY' && $side !== 'SELL')) continue;
            $reqPrice = points_probe_num($flat, array('price'));
            $reqSize = points_probe_num($flat, array('size', 'quantity', 'order_size'));
            $reqTotal = points_probe_num($flat, array('total_cost', 'total', 'amount'));
            $fill = points_parse_fill($order, $reqPrice, $reqSize, $reqTotal);
            if ($fill === null) continue;
            $filledAt = null;
            foreach (array('fill_time', 'filled_at', 'update_time', 'updated_at', 'create_time', 'created_at') as $tk) {
                if (!isset($flat[$tk])) continue;
                $tv = $flat[$tk];
                if (is_numeric($tv) && (int) $tv > 0) { $filledAt = (int) $tv; break; }
                if (is_string($tv) && $tv !== '') {
                    $ts = strtotime($tv);
                    if ($ts !== false && $ts > 0) { $filledAt = $ts; break; }
                }
            }
            /* Millisecond epochs are common in order replies. */
            if ($filledAt !== null && $filledAt > 4102444800) $filledAt = intdiv($filledAt, 1000);
            $meta = points_market_meta($token);
            $applied = points_apply_fill(
                $wallet, $cid, $fill['broker_order_id'], $token, $side,
                $fill['price'], $fill['size'], $fill['amount'],
                $filledAt === null ? $now : $filledAt,
                $meta['title'], $meta['end']
            );
            if ($applied) {
                $recorded++;
                /* Fee recording for growth this reconcile
                 * found, for example a resting order that
                 * filled after its first reply. An explicit
                 * maker or taker signal in the trading
                 * service reply classifies the fill first:
                 * the probed fields are is_maker, maker,
                 * is_taker, taker, liquidity and maker_flag,
                 * and a readable signal wins over every
                 * fallback, recorded with source broker_flag.
                 * Without a signal, a post only order rested
                 * as a maker, then the order type decides: a
                 * fill-and-kill or fill-or-kill type, or a
                 * market mode when no type is reported, took
                 * liquidity, and anything else rested as a
                 * maker, recorded with source reconcile_type.
                 * Best effort only, guarded so this library
                 * still runs without the fee library loaded.
                 * Fee recording is idempotent and the first
                 * classification recorded for a fill wins, so
                 * growth the order path already classified
                 * keeps the order path call. */
                if (function_exists('fee_on_fill')) {
                    try {
                        $orderType = points_probe_str($flat, array('order_type', 'ordertype', 'type', 'time_in_force', 'tif'));
                        $feeTaker = false;
                        $feeSource = 'reconcile_type';
                        $brokerSignal = function_exists('fee_broker_signal_is_taker')
                            ? fee_broker_signal_is_taker($order) : null;
                        $postOnly = isset($flat['post_only']) ? $flat['post_only'] : null;
                        if ($brokerSignal !== null) {
                            $feeTaker = $brokerSignal;
                            $feeSource = 'broker_flag';
                        } elseif ($postOnly === true || $postOnly === 1 || $postOnly === '1' || $postOnly === 'true') {
                            $feeTaker = false;
                        } elseif ($orderType !== null) {
                            $feeTaker = in_array(strtoupper(trim($orderType)), array('FAK', 'FOK'), true);
                        } else {
                            $orderMode = points_probe_str($flat, array('order_mode', 'ordermode', 'mode'));
                            $feeTaker = $orderMode !== null && strtoupper(trim($orderMode)) === 'MARKET';
                        }
                        $feeBrokerCum = function_exists('fee_parse_broker_fee_micro')
                            ? fee_parse_broker_fee_micro($order) : null;
                        fee_on_fill($wallet, $cid, $feeTaker, $meta['title'], $feeSource, $feeBrokerCum);
                    } catch (Throwable $feeErr) {
                        error_log('fee: reconcile recording failed');
                    }
                }
            }
        }
        } finally {
            if (function_exists('wallet_lock_release')) wallet_lock_release($lock);
        }
        return $recorded > 0;
    } catch (Throwable $e) {
        error_log('points: reconcile failed');
        return false;
    }
}

/* ---------- profile ---------- */

/* Points summary for one wallet. Reconcile runs first so a
 * fill that landed after its order reply still counts. */
function points_profile_data($wallet) {
    $wallet = points_wallet_norm($wallet);
    points_reconcile_wallet($wallet);
    $pdo = points_db();
    $cumMicro = points_wallet_cum_micro($pdo, $wallet);
    $pointsTotal = points_points_for_cum($cumMicro);
    $carryMicro = $cumMicro % 10000000;
    /* Carry floors to cents and to go takes the rest, so the
     * pair always sums to 10.00 on screen. */
    $carryCents = intdiv($carryMicro, 10000);
    $toGoCents = 1000 - $carryCents;
    $carryStr = intdiv($carryCents, 100) . '.' . str_pad((string) ($carryCents % 100), 2, '0', STR_PAD_LEFT);
    $toGoStr = intdiv($toGoCents, 100) . '.' . str_pad((string) ($toGoCents % 100), 2, '0', STR_PAD_LEFT);

    $st = $pdo->prepare('SELECT COUNT(*) AS n FROM fills WHERE wallet = ? AND filled_amount > 0');
    $st->execute(array($wallet));
    $row = $st->fetch();
    $filledTrades = $row === false ? 0 : (int) $row['n'];

    $weekStart = points_lagos_week_start(points_now());
    $st = $pdo->prepare('SELECT COALESCE(SUM(points_delta), 0) AS s FROM points_ledger WHERE wallet = ? AND created_at >= ?');
    $st->execute(array($wallet, $weekStart));
    $row = $st->fetch();
    $pointsThisWeek = $row === false ? 0 : (int) $row['s'];

    $st = $pdo->prepare(
        'SELECT f.market_title AS market_title, f.side AS side, l.volume_delta AS volume_delta, '
        . 'l.points_delta AS points_delta, l.created_at AS created_at '
        . 'FROM points_ledger l JOIN fills f ON f.id = l.fill_id '
        . 'WHERE l.wallet = ? AND l.points_delta > 0 '
        . 'ORDER BY l.created_at DESC, l.id DESC LIMIT 10'
    );
    $st->execute(array($wallet));
    $recent = array();
    while (($r = $st->fetch()) !== false) {
        $amtMicro = points_to_micro($r['volume_delta']);
        $recent[] = array(
            'market_title' => isset($r['market_title']) && $r['market_title'] !== null && $r['market_title'] !== ''
                ? (string) $r['market_title'] : 'Market trade',
            'side' => (string) $r['side'],
            'amount' => $amtMicro === null ? '0.00' : points_micro_to_2dp($amtMicro),
            'points_delta' => (int) $r['points_delta'],
            'at' => (int) $r['created_at'],
        );
    }

    return array(
        'points_total' => $pointsTotal,
        'carry_usdt' => $carryStr,
        'to_go_usdt' => $toGoStr,
        'traded_total' => points_micro_to_2dp($cumMicro),
        'filled_trades' => $filledTrades,
        'points_this_week' => $pointsThisWeek,
        'recent' => $recent,
    );
}

/* Link a wallet to the signed in account behind an auth
 * token, so the leaderboard can show the account name. The
 * token is checked against the auth sessions table by its
 * SHA-256 hash, the same store auth.php writes. Returns the
 * stored display name, or null when the token is not a live
 * session. */
function points_link_profile_wallet($wallet, $authToken) {
    $wallet = points_wallet_norm($wallet);
    if ($wallet === '' || !is_string($authToken)) return null;
    $token = strtolower(trim($authToken));
    if (!preg_match('/^[0-9a-f]{64}$/', $token)) return null;
    $pdo = points_db();
    $st = $pdo->prepare(
        'SELECT u.id AS user_id, u.name AS name FROM sessions s JOIN users u ON u.id = s.user_id '
        . 'WHERE s.token_hash = ? AND s.expires_at > ? LIMIT 1'
    );
    $st->execute(array(hash('sha256', $token), gmdate('Y-m-d H:i:s', points_now())));
    $row = $st->fetch();
    if ($row === false) return null;
    $name = points_clean_display_name(isset($row['name']) ? (string) $row['name'] : '');
    if ($name === null) return null;
    $now = points_now();
    $st = $pdo->prepare('SELECT wallet FROM wallet_users WHERE wallet = ?');
    $st->execute(array($wallet));
    if ($st->fetch() === false) {
        $st = $pdo->prepare('INSERT INTO wallet_users (wallet, user_id, display_name, updated_at) VALUES (?, ?, ?, ?)');
        $st->execute(array($wallet, (int) $row['user_id'], $name, $now));
    } else {
        $st = $pdo->prepare('UPDATE wallet_users SET user_id = ?, display_name = ?, updated_at = ? WHERE wallet = ?');
        $st->execute(array((int) $row['user_id'], $name, $now, $wallet));
    }
    return $name;
}

/* Display names for a set of wallets, linked name first,
 * Trader fallback otherwise. */
function points_display_names($pdo, $wallets) {
    $names = array();
    foreach ($wallets as $w) $names[$w] = points_fallback_name($w);
    if (empty($wallets)) return $names;
    $marks = implode(',', array_fill(0, count($wallets), '?'));
    $st = $pdo->prepare('SELECT wallet, display_name FROM wallet_users WHERE wallet IN (' . $marks . ')');
    $st->execute(array_values($wallets));
    while (($r = $st->fetch()) !== false) {
        $n = points_clean_display_name((string) $r['display_name']);
        if ($n !== null) $names[points_wallet_norm((string) $r['wallet'])] = $n;
    }
    return $names;
}

/* ---------- price and balance providers ---------- */

/* Read token prices out of a prices reply of unknown exact
 * shape. Handles a list of rows carrying token_id plus a
 * price field, and a map keyed by token id. Prices are
 * probabilities, so anything outside 0 to 1 is clamped. */
function points_parse_prices($dec, $wanted) {
    $out = array();
    if (!is_array($dec)) return $out;
    $want = array();
    foreach ($wanted as $t) $want[(string) $t] = true;
    $priceKeys = array('price', 'last_price', 'last_trade_price', 'mid_price', 'mid', 'value');
    $walk = function ($node) use (&$walk, &$out, $want, $priceKeys) {
        if (!is_array($node)) return;
        /* Row form: token_id beside a price field. */
        $tid = null;
        if (isset($node['token_id'])) $tid = (string) $node['token_id'];
        elseif (isset($node['tokenId'])) $tid = (string) $node['tokenId'];
        if ($tid !== null && isset($want[$tid]) && !isset($out[$tid])) {
            foreach ($priceKeys as $pk) {
                if (isset($node[$pk])) {
                    $p = points_num($node[$pk]);
                    if ($p !== null) { $out[$tid] = max(0.0, min(1.0, $p)); break; }
                }
            }
            if (!isset($out[$tid])) {
                $bid = isset($node['best_bid']) ? points_num($node['best_bid']) : null;
                $ask = isset($node['best_ask']) ? points_num($node['best_ask']) : null;
                if ($bid !== null && $ask !== null) $out[$tid] = max(0.0, min(1.0, ($bid + $ask) / 2));
                elseif ($bid !== null) $out[$tid] = max(0.0, min(1.0, $bid));
                elseif ($ask !== null) $out[$tid] = max(0.0, min(1.0, $ask));
            }
        }
        foreach ($node as $k => $v) {
            /* Map form: token id as key, price or price row as value. */
            if (is_string($k) && isset($want[$k]) && !isset($out[$k])) {
                if (is_array($v)) {
                    foreach ($priceKeys as $pk) {
                        if (isset($v[$pk])) {
                            $p = points_num($v[$pk]);
                            if ($p !== null) { $out[$k] = max(0.0, min(1.0, $p)); break; }
                        }
                    }
                } else {
                    $p = points_num($v);
                    if ($p !== null) $out[$k] = max(0.0, min(1.0, $p));
                }
            }
            if (is_array($v)) $walk($v);
        }
    };
    $walk($dec);
    return $out;
}

/* Plain HTTP GET for the standalone cron context, where the
 * shared fetch helper from api.php does not exist. Returns
 * the body or null. */
function points_http_get($url) {
    if (function_exists('curl_init')) {
        $ch = curl_init($url);
        curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
        curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
        curl_setopt($ch, CURLOPT_MAXREDIRS, 3);
        curl_setopt($ch, CURLOPT_TIMEOUT, 15);
        curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 8);
        curl_setopt($ch, CURLOPT_HTTPHEADER, array('Accept: application/json'));
        $body = curl_exec($ch);
        $code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);
        if ($body === false || $body === '' || $code < 200 || $code >= 300) return null;
        return $body;
    }
    $ctx = stream_context_create(array('http' => array('timeout' => 15, 'header' => "Accept: application/json\r\n")));
    $body = @file_get_contents($url, false, $ctx);
    return ($body === false || $body === '') ? null : $body;
}

/* Current prices for token ids, token to float or null per
 * token. Tests inject $GLOBALS['POINTS_PRICE_PROVIDER'], a
 * callable taking the id list and returning a token to price
 * map. Production reads the public prices endpoint through
 * the shared 30 second fetch cache, with a small file cache
 * on top so one leaderboard compute fetches each token once.
 * The cron job runs without api.php, so it fetches directly. */
function points_fetch_prices($tokenIds) {
    $ids = array();
    foreach ((array) $tokenIds as $t) {
        $c = points_clean_token(is_string($t) ? $t : null);
        if ($c !== null) $ids[$c] = true;
    }
    $ids = array_keys($ids);
    $out = array();
    foreach ($ids as $id) $out[$id] = null;
    if (empty($ids)) return $out;
    if (isset($GLOBALS['POINTS_PRICE_PROVIDER']) && is_callable($GLOBALS['POINTS_PRICE_PROVIDER'])) {
        try {
            $got = call_user_func($GLOBALS['POINTS_PRICE_PROVIDER'], $ids);
            if (is_array($got)) {
                foreach ($ids as $id) {
                    if (isset($got[$id])) {
                        $p = points_num($got[$id]);
                        if ($p !== null) $out[$id] = max(0.0, min(1.0, $p));
                    }
                }
            }
        } catch (Throwable $e) {
            error_log('points: price provider failed');
        }
        return $out;
    }
    $cacheFile = points_state_file('points-prices.json');
    $now = points_now();
    $cached = array();
    if (is_file($cacheFile)) {
        $d = json_decode((string) @file_get_contents($cacheFile), true);
        if (is_array($d) && isset($d['fetched_at'], $d['prices']) && is_array($d['prices'])
            && ($now - (int) $d['fetched_at']) < 30) {
            $cached = $d['prices'];
        }
    }
    $missing = array();
    foreach ($ids as $id) {
        if (isset($cached[$id])) {
            $p = points_num($cached[$id]);
            if ($p !== null) { $out[$id] = max(0.0, min(1.0, $p)); continue; }
        }
        $missing[] = $id;
    }
    if (!empty($missing)) {
        $base = isset($GLOBALS['BASE']) && is_string($GLOBALS['BASE']) && $GLOBALS['BASE'] !== ''
            ? $GLOBALS['BASE'] : (getenv('PROGNOS_POINTS_BASE') ?: 'https://api.dexbuilder.com');
        foreach (array_chunk($missing, 50) as $chunk) {
            $url = $base . '/api/v4/prediction/tokens/prices?token_ids=' . rawurlencode(implode(',', $chunk));
            $body = function_exists('fetch_body') ? fetch_body($url) : points_http_get($url);
            if ($body === null) continue;
            $dec = json_decode($body, true);
            $parsed = points_parse_prices($dec, $chunk);
            foreach ($parsed as $tid => $p) $out[$tid] = $p;
        }
        $store = $cached;
        foreach ($out as $tid => $p) { if ($p !== null) $store[$tid] = $p; }
        $tmp = $cacheFile . '.tmp.' . getmypid();
        if (@file_put_contents($tmp, json_encode(array('fetched_at' => $now, 'prices' => $store)), LOCK_EX) !== false) {
            @rename($tmp, $cacheFile);
        }
    }
    return $out;
}

/* Trading balance (spot USDT) for a wallet, or null when it
 * cannot be read. Tests inject
 * $GLOBALS['POINTS_BALANCE_PROVIDER']. */
function points_fetch_spot_balance($wallet) {
    if (isset($GLOBALS['POINTS_BALANCE_PROVIDER']) && is_callable($GLOBALS['POINTS_BALANCE_PROVIDER'])) {
        try {
            return points_num(call_user_func($GLOBALS['POINTS_BALANCE_PROVIDER'], $wallet));
        } catch (Throwable $e) {
            error_log('points: balance provider failed');
            return null;
        }
    }
    if (!function_exists('broker_call')) return null;
    if (function_exists('broker_available') && !broker_available()) return null;
    try {
        list($code, $dec, $raw, $err) = broker_call('GET', '/api/v4/broker/prediction/assets', '', null, $wallet, null);
    } catch (Throwable $e) {
        return null;
    }
    if ($err !== null || $dec === null || $code < 200 || $code >= 300) return null;
    if (isset($dec['spot_usdt_balance'])) return points_num($dec['spot_usdt_balance']);
    if (isset($dec['data']['spot_usdt_balance'])) return points_num($dec['data']['spot_usdt_balance']);
    return null;
}

/* ---------- pnl engine ---------- */

/* Settled outcome from a token price: 1 at 0.99 or above, 0
 * at 0.01 or below, null while the price sits between. */
function pnl_settlement_outcome($price) {
    if ($price === null) return null;
    if ($price >= 0.99) return 1;
    if ($price <= 0.01) return 0;
    return null;
}

/* Replay one wallet and token fill history into lots and
 * score one Lagos day. Pure: every price and time arrives in
 * $ctx, so tests drive it directly.
 *
 * $events: list of array(side, size, price, at) in any order.
 * $ctx: start, end, now, day_start_price (float or null),
 * now_price (float or null), market_end (int or null),
 * outcome (0, 1 or null when not settled).
 *
 * Movement rules: a chunk sold today earns sell price minus
 * its day start reference (day start price when held at day
 * start, buy price when opened today). A lot still open earns
 * now price minus the same reference. A lot settled today
 * earns outcome minus the reference. A lot settled before
 * today is closed and earns nothing today. A missing price
 * falls back to the lot buy price, which scores zero movement
 * rather than inventing one. */
function pnl_token_day($events, $ctx) {
    $start = (int) $ctx['start'];
    $end = (int) $ctx['end'];
    $now = (int) $ctx['now'];
    $dayStartPrice = isset($ctx['day_start_price']) ? $ctx['day_start_price'] : null;
    $nowPrice = isset($ctx['now_price']) ? $ctx['now_price'] : null;
    $marketEnd = isset($ctx['market_end']) && $ctx['market_end'] !== null ? (int) $ctx['market_end'] : null;
    $outcome = isset($ctx['outcome']) ? $ctx['outcome'] : null;

    $sorted = array_values((array) $events);
    usort($sorted, function ($a, $b) {
        $d = (int) $a['at'] - (int) $b['at'];
        if ($d !== 0) return $d;
        /* A buy at the same second as a sell opens first. */
        if ($a['side'] !== $b['side']) return $a['side'] === 'BUY' ? -1 : 1;
        return 0;
    });

    $lots = array(); /* queue of array(size, price, opened_at) */
    $movement = 0.0;
    $reachedAt = null;
    $activity = false;
    $hasFill = false;
    foreach ($sorted as $ev) {
        $at = (int) $ev['at'];
        if ($at >= $end) continue; /* after the scored day */
        $size = (float) $ev['size'];
        if ($size <= 0) continue;
        $hasFill = true;
        $today = $at >= $start && $at < $end;
        if ($today) {
            $activity = true;
            if ($reachedAt === null || $at > $reachedAt) $reachedAt = $at;
        }
        if ($ev['side'] === 'BUY') {
            $lots[] = array('size' => $size, 'price' => (float) $ev['price'], 'opened_at' => $at);
            continue;
        }
        /* SELL: close oldest lots first. Selling more than the
         * recorded holdings closes what exists and ignores the
         * excess, since a short position cannot open here. */
        $left = $size;
        $sellPrice = (float) $ev['price'];
        while ($left > 1e-9 && !empty($lots)) {
            $lot = $lots[0];
            $chunk = min($left, (float) $lot['size']);
            if ($today) {
                $ref = ((int) $lot['opened_at'] < $start)
                    ? ($dayStartPrice === null ? (float) $lot['price'] : (float) $dayStartPrice)
                    : (float) $lot['price'];
                $movement += ($sellPrice - $ref) * $chunk;
            }
            $lot['size'] = (float) $lot['size'] - $chunk;
            $left -= $chunk;
            if ($lot['size'] <= 1e-9) array_shift($lots);
            else $lots[0] = $lot;
        }
    }

    $openSize = 0.0;
    $openValue = 0.0;
    $settledBefore = $marketEnd !== null && $outcome !== null && $marketEnd < $start;
    $settledToday = $marketEnd !== null && $outcome !== null && $marketEnd >= $start && $marketEnd < $end && $marketEnd < $now;
    if ($settledBefore) {
        /* Paid out on an earlier day: nothing open, no movement
         * today, proceeds already sit in the trading balance. */
        $lots = array();
    } elseif ($settledToday) {
        foreach ($lots as $lot) {
            $ref = ((int) $lot['opened_at'] < $start)
                ? ($dayStartPrice === null ? (float) $lot['price'] : (float) $dayStartPrice)
                : (float) $lot['price'];
            $movement += ((float) $outcome - $ref) * (float) $lot['size'];
        }
        $lots = array();
        $activity = true;
        if ($reachedAt === null || $marketEnd > $reachedAt) $reachedAt = $marketEnd;
    } else {
        foreach ($lots as $lot) {
            $mark = $nowPrice === null ? (float) $lot['price'] : (float) $nowPrice;
            $ref = ((int) $lot['opened_at'] < $start)
                ? ($dayStartPrice === null ? (float) $lot['price'] : (float) $dayStartPrice)
                : (float) $lot['price'];
            $movement += ($mark - $ref) * (float) $lot['size'];
            $openSize += (float) $lot['size'];
            $openValue += $mark * (float) $lot['size'];
        }
    }

    return array(
        'movement' => $movement,
        'open_size' => $openSize,
        'open_value' => $openValue,
        'reached_at' => $reachedAt,
        'activity' => $activity,
        'has_fill' => $hasFill,
        'open_lots' => $lots,
    );
}

/* Rank one side of the board. Winners sort pnl descending,
 * losers ascending, then earliest reached, then name. Ranks
 * are competition ranks on the rounded pnl, so equal pnl
 * shares a rank and the next rank skips. Pure, for tests. */
function pnl_rank_side($rows, $isWinner) {
    $rows = array_values((array) $rows);
    usort($rows, function ($a, $b) use ($isWinner) {
        if ($a['pnl'] != $b['pnl']) {
            return $isWinner ? ($a['pnl'] < $b['pnl'] ? 1 : -1) : ($a['pnl'] > $b['pnl'] ? 1 : -1);
        }
        if ((int) $a['reached_at'] !== (int) $b['reached_at']) {
            return (int) $a['reached_at'] - (int) $b['reached_at'];
        }
        return strcmp((string) $a['name'], (string) $b['name']);
    });
    $counts = array();
    foreach ($rows as $r) {
        $k = number_format((float) $r['pnl'], 2, '.', '');
        $counts[$k] = isset($counts[$k]) ? $counts[$k] + 1 : 1;
    }
    foreach ($rows as $i => $r) {
        $better = 0;
        foreach ($rows as $o) {
            if ($isWinner ? ($o['pnl'] > $r['pnl']) : ($o['pnl'] < $r['pnl'])) $better++;
        }
        $rows[$i]['rank'] = $better + 1;
        $rows[$i]['tied'] = $counts[number_format((float) $r['pnl'], 2, '.', '')] > 1;
    }
    return $rows;
}

/* Round a pnl to the displayed 2 places, normalising the
 * negative zero a tiny loss would otherwise show. */
function pnl_round($v) {
    $r = round((float) $v, 2);
    return $r == 0 ? 0.0 : $r;
}

/* Full daily board computation. Returns the day, the compute
 * time, every eligible row ranked overall, and the winners
 * and losers sides in rank order. The public action slices
 * the top 5 from these sides. */
function pnl_compute_day($dayStr) {
    $bounds = points_lagos_bounds($dayStr);
    if ($bounds === null) throw new InvalidArgumentException('bad day');
    list($start, $end) = $bounds;
    $now = points_now();
    $isToday = $dayStr === points_lagos_day($now);
    $pdo = points_db();

    $st = $pdo->prepare(
        'SELECT wallet, token_id, market_end, side, price, filled_size, filled_amount, filled_at, updated_at '
        . 'FROM fills ORDER BY filled_at ASC, id ASC'
    );
    $st->execute();
    $byWalletToken = array();
    $marketEnds = array();
    $wallets = array();
    $walletHasFill = array();
    while (($r = $st->fetch()) !== false) {
        $w = points_wallet_norm((string) $r['wallet']);
        $t = (string) $r['token_id'];
        $wallets[$w] = true;
        $size = points_num($r['filled_size']);
        $price = points_num($r['price']);
        $amount = points_num($r['filled_amount']);
        if ($size === null) $size = 0.0;
        if ($price === null) $price = 0.0;
        if ($amount === null) $amount = 0.0;
        if ($size <= 0 && $amount > 0 && $price > 0) $size = $amount / $price;
        /* A fill with volume but no usable size still proves
         * the wallet traded, even when lot maths cannot use
         * it. Eligibility reads this flag. */
        if ($size > 0 || $amount > 0) $walletHasFill[$w] = true;
        if ($r['market_end'] !== null && (int) $r['market_end'] > 0) {
            if (!isset($marketEnds[$t]) || (int) $r['market_end'] > $marketEnds[$t]) {
                $marketEnds[$t] = (int) $r['market_end'];
            }
        }
        if (!isset($byWalletToken[$w])) $byWalletToken[$w] = array();
        if (!isset($byWalletToken[$w][$t])) $byWalletToken[$w][$t] = array();
        $byWalletToken[$w][$t][] = array(
            'side' => strtoupper((string) $r['side']),
            'size' => (float) $size,
            'amount' => (float) $amount,
            'price' => (float) $price,
            'at' => (int) $r['filled_at'],
            'updated_at' => (int) $r['updated_at'],
        );
    }
    $empty = array(
        'day' => $dayStr, 'computed_at' => $now,
        'eligible' => 0, 'all' => array(), 'winners' => array(), 'losers' => array(),
    );
    if (empty($byWalletToken)) return $empty;

    /* Tokens with no stored market end get one more look at
     * the live markets cache, which may know the window now. */
    $allTokens = array();
    foreach ($byWalletToken as $tokens) {
        foreach ($tokens as $t => $evs) $allTokens[$t] = true;
    }
    foreach (array_keys($allTokens) as $t) {
        if (!isset($marketEnds[$t])) {
            $meta = points_market_meta($t);
            if ($meta['end'] !== null) $marketEnds[$t] = $meta['end'];
        }
    }

    /* Current prices once for every token that may still be
     * open. For a past day the next day start price stands in
     * as the close when the snapshot stored one. */
    $nowPrices = array();
    if ($isToday) {
        $nowPrices = points_fetch_prices(array_keys($allTokens));
    } else {
        $nextDay = points_lagos_day($end);
        $st = $pdo->prepare('SELECT token_id, price FROM day_prices WHERE day = ?');
        $st->execute(array($nextDay));
        while (($r = $st->fetch()) !== false) {
            $p = points_num($r['price']);
            if ($p !== null) $nowPrices[(string) $r['token_id']] = max(0.0, min(1.0, $p));
        }
        $missing = array();
        foreach (array_keys($allTokens) as $t) if (!isset($nowPrices[$t])) $missing[] = $t;
        if (!empty($missing)) {
            $live = points_fetch_prices($missing);
            foreach ($live as $t => $p) $nowPrices[$t] = $p;
        }
    }

    /* Day start prices: stored snapshot first. A missing row
     * on the live day falls back to the current price and is
     * stored as a proxy, so held lots score zero movement
     * until a real snapshot exists. A missing row on a past
     * day falls back to lot cost inside the lot maths. */
    $dayStartPrices = array();
    $st = $pdo->prepare('SELECT token_id, price FROM day_prices WHERE day = ?');
    $st->execute(array($dayStr));
    while (($r = $st->fetch()) !== false) {
        $p = points_num($r['price']);
        if ($p !== null) $dayStartPrices[(string) $r['token_id']] = max(0.0, min(1.0, $p));
    }
    if ($isToday) {
        foreach (array_keys($allTokens) as $t) {
            if (isset($dayStartPrices[$t])) continue;
            $cur = isset($nowPrices[$t]) ? $nowPrices[$t] : null;
            if ($cur === null) continue;
            $dayStartPrices[$t] = $cur;
            try {
                $st = $pdo->prepare('SELECT day FROM day_prices WHERE day = ? AND token_id = ?');
                $st->execute(array($dayStr, $t));
                if ($st->fetch() === false) {
                    $st = $pdo->prepare('INSERT INTO day_prices (day, token_id, price, proxy) VALUES (?, ?, ?, 1)');
                    $st->execute(array($dayStr, $t, number_format($cur, 6, '.', '')));
                }
            } catch (Throwable $e) {
                error_log('points: proxy day price store failed');
            }
        }
    }

    /* Ledger activity also counts as activity today: a partial
     * fill growing today moves updated_at, and the ledger row
     * proves volume landed today. */
    $ledgerToday = array();
    $st = $pdo->prepare('SELECT wallet, MAX(created_at) AS last_at FROM points_ledger WHERE created_at >= ? AND created_at < ? GROUP BY wallet');
    $st->execute(array($start, $end));
    while (($r = $st->fetch()) !== false) {
        $ledgerToday[points_wallet_norm((string) $r['wallet'])] = (int) $r['last_at'];
    }

    $names = points_display_names($pdo, array_keys($wallets));
    $rows = array();
    foreach ($byWalletToken as $wallet => $tokens) {
        $movement = 0.0;
        $openValue = 0.0;
        $reachedAt = null;
        $activity = false;
        $hasFill = false;
        foreach ($tokens as $token => $events) {
            $ctx = array(
                'start' => $start, 'end' => $end, 'now' => $now,
                'day_start_price' => isset($dayStartPrices[$token]) ? $dayStartPrices[$token] : null,
                'now_price' => isset($nowPrices[$token]) ? $nowPrices[$token] : null,
                'market_end' => isset($marketEnds[$token]) ? $marketEnds[$token] : null,
                'outcome' => pnl_settlement_outcome(isset($nowPrices[$token]) ? $nowPrices[$token] : null),
            );
            $res = pnl_token_day($events, $ctx);
            $movement += $res['movement'];
            $openValue += $res['open_value'];
            if ($res['has_fill']) $hasFill = true;
            if ($res['activity']) $activity = true;
            if ($res['reached_at'] !== null && ($reachedAt === null || $res['reached_at'] > $reachedAt)) {
                $reachedAt = $res['reached_at'];
            }
            foreach ($events as $ev) {
                if ($ev['updated_at'] >= $start && $ev['updated_at'] < $end && ($ev['size'] > 0 || $ev['amount'] > 0)) {
                    $activity = true;
                    if ($reachedAt === null || $ev['updated_at'] > $reachedAt) $reachedAt = $ev['updated_at'];
                }
            }
        }
        if (isset($ledgerToday[$wallet])) {
            $activity = true;
            if ($reachedAt === null || $ledgerToday[$wallet] > $reachedAt) $reachedAt = $ledgerToday[$wallet];
        }
        if (!$hasFill && !isset($walletHasFill[$wallet])) continue;
        $pnl = pnl_round($movement);
        if ($pnl == 0.0 && !$activity) continue;
        $rows[] = array(
            'wallet' => $wallet,
            'name' => $names[$wallet],
            'pnl' => $pnl,
            'pnl_pct' => null,
            'reached_at' => $reachedAt === null ? $start : $reachedAt,
            'open_value' => $openValue,
        );
    }

    /* Percent needs the trading balance, fetched only for
     * eligible wallets. A failed balance read leaves the
     * percent null rather than guessing. */
    foreach ($rows as $i => $r) {
        $spot = points_fetch_spot_balance($r['wallet']);
        if ($spot === null) continue;
        $equityNow = $spot + (float) $r['open_value'];
        $dayStartEquity = $equityNow - (float) $r['pnl'];
        if ($dayStartEquity > 0) {
            $rows[$i]['pnl_pct'] = round(((float) $r['pnl'] / $dayStartEquity) * 100, 1);
        }
    }

    $winners = array();
    $losers = array();
    foreach ($rows as $r) {
        if ($r['pnl'] > 0) $winners[] = $r;
        elseif ($r['pnl'] < 0) $losers[] = $r;
    }
    $winners = pnl_rank_side($winners, true);
    $losers = pnl_rank_side($losers, false);

    $all = $rows;
    usort($all, function ($a, $b) {
        if ($a['pnl'] != $b['pnl']) return $a['pnl'] < $b['pnl'] ? 1 : -1;
        if ((int) $a['reached_at'] !== (int) $b['reached_at']) return (int) $a['reached_at'] - (int) $b['reached_at'];
        return strcmp((string) $a['name'], (string) $b['name']);
    });
    foreach ($all as $i => $r) {
        $better = 0;
        foreach ($all as $o) if ($o['pnl'] > $r['pnl']) $better++;
        $all[$i]['overall_rank'] = $better + 1;
    }

    return array(
        'day' => $dayStr, 'computed_at' => $now,
        'eligible' => count($rows), 'all' => $all,
        'winners' => $winners, 'losers' => $losers,
    );
}

/* One wallet standing inside a computed board. Side rank
 * when the wallet sits on a side, overall rank when flat,
 * null rank when the wallet is not eligible today. */
function pnl_me_standing($board, $wallet) {
    $wallet = points_wallet_norm($wallet);
    $me = array('pnl' => 0.0, 'pnl_pct' => null, 'rank' => null, 'side' => null, 'in_top' => false);
    $topWallets = array();
    foreach (array_slice($board['winners'], 0, 5) as $r) $topWallets[$r['wallet']] = true;
    foreach (array_slice($board['losers'], 0, 5) as $r) $topWallets[$r['wallet']] = true;
    foreach ($board['winners'] as $r) {
        if ($r['wallet'] === $wallet) {
            return array(
                'pnl' => (float) $r['pnl'], 'pnl_pct' => $r['pnl_pct'],
                'rank' => (int) $r['rank'], 'side' => 'winners',
                'in_top' => isset($topWallets[$wallet]),
            );
        }
    }
    foreach ($board['losers'] as $r) {
        if ($r['wallet'] === $wallet) {
            return array(
                'pnl' => (float) $r['pnl'], 'pnl_pct' => $r['pnl_pct'],
                'rank' => (int) $r['rank'], 'side' => 'losers',
                'in_top' => isset($topWallets[$wallet]),
            );
        }
    }
    foreach ($board['all'] as $r) {
        if ($r['wallet'] === $wallet) {
            $me['pnl'] = (float) $r['pnl'];
            $me['pnl_pct'] = $r['pnl_pct'];
            $me['rank'] = (int) $r['overall_rank'];
            return $me;
        }
    }
    return $me;
}

/* ---------- day price snapshot ---------- */

/* Open lots across every wallet after replaying all fills,
 * as token to total open size, with settled tokens removed.
 * Used by the snapshot job. */
function points_open_lot_tokens() {
    $pdo = points_db();
    $st = $pdo->prepare('SELECT wallet, token_id, market_end, side, price, filled_size, filled_amount, filled_at FROM fills ORDER BY filled_at ASC, id ASC');
    $st->execute();
    $byKey = array();
    $marketEnds = array();
    while (($r = $st->fetch()) !== false) {
        $key = points_wallet_norm((string) $r['wallet']) . '|' . (string) $r['token_id'];
        $size = points_num($r['filled_size']);
        $price = points_num($r['price']);
        $amount = points_num($r['filled_amount']);
        if ($size === null) $size = 0.0;
        if ($price === null) $price = 0.0;
        if ($size <= 0 && $amount !== null && $amount > 0 && $price > 0) $size = $amount / $price;
        if ($r['market_end'] !== null && (int) $r['market_end'] > 0) {
            $t = (string) $r['token_id'];
            if (!isset($marketEnds[$t]) || (int) $r['market_end'] > $marketEnds[$t]) $marketEnds[$t] = (int) $r['market_end'];
        }
        if (!isset($byKey[$key])) $byKey[$key] = array();
        $byKey[$key][] = array(
            'side' => strtoupper((string) $r['side']), 'size' => (float) $size,
            'price' => (float) $price, 'at' => (int) $r['filled_at'],
        );
    }
    $open = array();
    foreach ($byKey as $key => $events) {
        $parts = explode('|', $key, 2);
        $token = $parts[1];
        $lots = array();
        usort($events, function ($a, $b) { return (int) $a['at'] - (int) $b['at']; });
        foreach ($events as $ev) {
            if ($ev['size'] <= 0) continue;
            if ($ev['side'] === 'BUY') { $lots[] = $ev['size']; continue; }
            $left = $ev['size'];
            while ($left > 1e-9 && !empty($lots)) {
                $chunk = min($left, $lots[0]);
                $lots[0] -= $chunk;
                $left -= $chunk;
                if ($lots[0] <= 1e-9) array_shift($lots);
            }
        }
        $total = 0.0;
        foreach ($lots as $s) $total += $s;
        if ($total > 1e-9) $open[$token] = (isset($open[$token]) ? $open[$token] : 0.0) + $total;
    }
    return array('open' => $open, 'market_ends' => $marketEnds);
}

/* Store today day start prices for tokens with open lots,
 * from current prices, marked as real snapshots. The cron
 * job runs just after Lagos midnight, so today here is the
 * day that just started. Returns the number stored. */
function points_snapshot_day_prices() {
    $info = points_open_lot_tokens();
    $tokens = array_keys($info['open']);
    if (empty($tokens)) return array('stored' => 0, 'open_lots' => 0, 'fetched' => 0, 'failed' => 0);
    $prices = points_fetch_prices($tokens);
    $fetched = 0;
    foreach ($tokens as $t) { if (isset($prices[$t]) && $prices[$t] !== null) $fetched++; }
    $failed = count($tokens) - $fetched;
    $day = points_lagos_day(points_now());
    $now = points_now();
    $pdo = points_db();
    $stored = 0;
    foreach ($tokens as $t) {
        $p = isset($prices[$t]) ? $prices[$t] : null;
        if ($p === null) continue;
        $end = isset($info['market_ends'][$t]) ? $info['market_ends'][$t] : null;
        if ($end !== null && $end < $now && pnl_settlement_outcome($p) !== null) continue;
        $st = $pdo->prepare('SELECT proxy FROM day_prices WHERE day = ? AND token_id = ?');
        $st->execute(array($day, $t));
        $existing = $st->fetch();
        if ($existing === false) {
            $st = $pdo->prepare('INSERT INTO day_prices (day, token_id, price, proxy) VALUES (?, ?, ?, 0)');
            $st->execute(array($day, $t, number_format($p, 6, '.', '')));
        } elseif ((int) $existing['proxy'] === 1) {
            /* A real snapshot replaces a proxy row. A real row
             * already stored stays, so a late rerun can never
             * overwrite the day open price with a later one. */
            $st = $pdo->prepare('UPDATE day_prices SET price = ?, proxy = 0 WHERE day = ? AND token_id = ?');
            $st->execute(array(number_format($p, 6, '.', ''), $day, $t));
        } else {
            continue;
        }
        $stored++;
    }
    return array('stored' => $stored, 'open_lots' => count($tokens), 'fetched' => $fetched, 'failed' => $failed);
}

/* ---------- actions ---------- */

/* Public board rows for one side, top 5 in rank order. When
 * a tie straddles the cut, only the first 5 rows in rank
 * order show, so the board never grows past 5 a side. */
function points_public_rows($sideRows, $meWallet) {
    $out = array();
    foreach (array_slice($sideRows, 0, 5) as $r) {
        $out[] = array(
            'rank' => (int) $r['rank'],
            'name' => (string) $r['name'],
            'pnl' => pnl_round($r['pnl']),
            'pnl_pct' => $r['pnl_pct'] === null ? null : round((float) $r['pnl_pct'], 1),
            'tied' => !empty($r['tied']),
            'you' => $meWallet !== null && $r['wallet'] === $meWallet,
        );
    }
    return $out;
}

function action_leaderboard() {
    if (rate_limit_hit(rate_limit_ip_key('leaderboard'), 120, 60)) {
        fail('Too many requests. Please try again later.', 429);
    }
    $day = points_lagos_day(points_now());
    $cacheFile = points_state_file('leaderboard.json');
    $board = null;
    if (is_file($cacheFile)) {
        $d = json_decode((string) @file_get_contents($cacheFile), true);
        if (is_array($d) && isset($d['computed_at'], $d['day'], $d['board']) && is_array($d['board'])
            && $d['day'] === $day && (points_now() - (int) $d['computed_at']) < 30) {
            $board = $d['board'];
        }
    }
    if ($board === null) {
        try {
            $board = pnl_compute_day($day);
        } catch (Throwable $e) {
            error_log('points: leaderboard compute failed');
            fail('The leaderboard is unavailable right now. Please try again later.', 502);
        }
        $tmp = $cacheFile . '.tmp.' . getmypid();
        if (@file_put_contents($tmp, json_encode(array('computed_at' => $board['computed_at'], 'day' => $day, 'board' => $board)), LOCK_EX) !== false) {
            @rename($tmp, $cacheFile);
        }
    }
    $meWallet = null;
    $me = null;
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet !== null) {
        $tok = session_token_from_request(null);
        if ($tok !== null && session_valid($wallet, $tok)) {
            $meWallet = points_wallet_norm($wallet);
            $me = pnl_me_standing($board, $meWallet);
        }
    }
    $winners = points_public_rows($board['winners'], $meWallet);
    $losers = points_public_rows($board['losers'], $meWallet);
    echo json_encode(array(
        'ok' => true,
        'day' => $day,
        'updated_at' => (int) $board['computed_at'],
        'empty' => empty($winners) && empty($losers),
        'winners' => $winners,
        'losers' => $losers,
        'me' => $me,
    ), JSON_PRESERVE_ZERO_FRACTION);
}

function action_points() {
    $wallet = clean_wallet(isset($_GET['address']) ? $_GET['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, null);
    money_rate_limit($wallet, 'points');
    try {
        $data = points_profile_data($wallet);
    } catch (Throwable $e) {
        error_log('points: profile read failed');
        fail('Your points are unavailable right now. Please try again later.', 502);
    }
    $out = array('ok' => true);
    foreach ($data as $k => $v) $out[$k] = $v;
    echo json_encode($out);
}

function action_profile_link() {
    $method = isset($_SERVER['REQUEST_METHOD']) ? strtoupper((string) $_SERVER['REQUEST_METHOD']) : 'GET';
    if ($method !== 'POST') fail('That request was not understood. Please try again.', 405);
    $in = broker_json_input();
    $wallet = clean_wallet(isset($in['address']) ? $in['address'] : null);
    if ($wallet === null) fail('A valid wallet address is required.', 400);
    require_wallet_session($wallet, $in);
    money_rate_limit($wallet, 'profile_link');
    $authToken = isset($in['auth_token']) && is_string($in['auth_token']) ? trim($in['auth_token']) : '';
    if (!preg_match('/^[0-9a-fA-F]{64}$/', $authToken)) {
        fail('Please sign in again.', 401);
    }
    try {
        $name = points_link_profile_wallet($wallet, $authToken);
    } catch (Throwable $e) {
        error_log('points: profile link failed');
        fail('Your profile could not be linked right now. Please try again later.', 502);
    }
    if ($name === null) fail('Please sign in again.', 401);
    echo json_encode(array('ok' => true, 'name' => $name));
}
