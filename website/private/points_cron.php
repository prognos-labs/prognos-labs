<?php
/*
 * Points day price snapshot job.
 *
 * Run from cron at 23:01 UTC daily, which is 00:01 in Lagos,
 * so the stored prices open the Lagos day that just started.
 * Command line only: a web request gets a plain refusal and
 * nothing runs.
 *
 * The coordinator installs this file under prognos-private
 * with a crontab line like:
 *   01 23 * * * /usr/bin/php /path/to/points_cron.php
 * The points library is found through PROGNOS_POINTS_LIB when
 * set, then beside this file, then in the site docroot.
 */

if (php_sapi_name() !== 'cli') {
    http_response_code(403);
    header('Content-Type: application/json');
    echo json_encode(array('error' => 'Method not allowed.'));
    exit;
}

$libCandidates = array();
$envLib = getenv('PROGNOS_POINTS_LIB');
if (is_string($envLib) && $envLib !== '') $libCandidates[] = $envLib;
$libCandidates[] = __DIR__ . '/points_lib.php';
$libCandidates[] = dirname(__DIR__) . '/prognoslabs.xyz/points_lib.php';
$libCandidates[] = '/var/www/prognoslabs.xyz/points_lib.php';

$libPath = null;
foreach ($libCandidates as $p) {
    if (is_file($p)) { $libPath = $p; break; }
}
if ($libPath === null) {
    fwrite(STDERR, "points cron: points_lib.php not found\n");
    exit(1);
}

require_once $libPath;

try {
    $res = points_snapshot_day_prices();
    $day = points_lagos_day(points_now());
    if (is_array($res)) {
        /* Empty book (open lots 0) and fetch failure (open lots
         * above 0, fetched 0, failed above 0) now read differently. */
        echo 'points snapshot: stored ' . (int) $res['stored'] . ' day prices for ' . $day . ' (open lots ' . (int) $res['open_lots'] . ', fetched ' . (int) $res['fetched'] . ', failed ' . (int) $res['failed'] . ')' . "\n";
    } else {
        echo 'points snapshot: stored ' . (int) $res . ' day prices for ' . $day . "\n";
    }
    exit(0);
} catch (Throwable $e) {
    fwrite(STDERR, "points cron: snapshot failed\n");
    exit(1);
}
