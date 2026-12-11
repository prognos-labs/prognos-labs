<?php
/*
 * Markets warmer, CLI cron only.
 *
 * Run every minute from cron with a timeout wrapper:
 *   * * * * * /usr/bin/timeout 170 /usr/bin/php /var/www/prognos-private/markets_walk_cli.php >> /var/log/markets-walk.log 2>&1
 * Calls the existing markets_walk_and_store() from api.php and
 * stores the cache atomically (tmp file, fsync, rename in the
 * walk itself). Never serves a partial file. No web request,
 * no Caddy redirect, no PHP-FPM worker involved.
 * Lock: flock LOCK_EX|LOCK_NB on a lock file; a second run
 * exits at once with a log line. flock self-releases on
 * process death; no mtime stale-lock release is used.
 * Heartbeat: every run logs one line to /var/log/markets-walk.log.
 */
if (php_sapi_name() !== 'cli') {
    http_response_code(403);
    header('Content-Type: application/json');
    echo json_encode(array('error' => 'Method not allowed.'));
    exit;
}
$_SERVER['REQUEST_METHOD'] = 'GET';
define('PROGNOS_CLI_INCLUDE', true);
$logFile = '/var/log/markets-walk.log';
function walk_cli_log($msg) {
    global $logFile;
    $line = gmdate('Y-m-d H:i:s') . ' UTC markets walk cli: ' . $msg . "\n";
    @file_put_contents($logFile, $line, FILE_APPEND);
    fwrite(STDOUT, $line);
}
$lockPath = '/var/www/prognoslabs.xyz/cache/markets-walk-cli.lock';
$lockFp = @fopen($lockPath, 'c');
if ($lockFp === false) {
    walk_cli_log('lock file open failed, exiting');
    exit(1);
}
if (!flock($lockFp, LOCK_EX | LOCK_NB)) {
    walk_cli_log('already running, exiting');
    fclose($lockFp);
    exit(0);
}
require_once '/var/www/prognoslabs.xyz/api.php';
$before = is_file('/var/www/prognoslabs.xyz/cache/markets-live.json') ? (int) filemtime('/var/www/prognoslabs.xyz/cache/markets-live.json') : null;
$out = markets_walk_and_store();
$after = is_file('/var/www/prognoslabs.xyz/cache/markets-live.json') ? (int) filemtime('/var/www/prognoslabs.xyz/cache/markets-live.json') : null;
if ($out === null) {
    walk_cli_log('no update (cache fresh, thin walk kept, or upstream empty/failed); cache mtime ' . ($after === null ? 'none' : gmdate('Y-m-d H:i:s', $after) . ' UTC'));
} else {
    $d = json_decode($out, true);
    $n = (is_array($d) && isset($d['items']) && is_array($d['items'])) ? count($d['items']) : 0;
    walk_cli_log('stored ' . $n . ' items; cache mtime ' . ($after === null ? 'none' : gmdate('Y-m-d H:i:s', $after) . ' UTC') . ($before !== null && $after === $before ? ' (unchanged)' : ''));
}
flock($lockFp, LOCK_UN);
fclose($lockFp);
exit(0);
