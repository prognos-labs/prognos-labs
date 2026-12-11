<?php
/*
 * Sports warmer, CLI cron only.
 *
 * Run every minute from cron:
 *   * * * * * /usr/bin/flock -n /var/www/prognoslabs.xyz/cache/.sports-warmer.lock /usr/bin/timeout 50 /usr/bin/php /var/www/prognos-private/sports_warm_cli.php >> /var/log/sports-warmer.log 2>&1
 * The flock is skip-if-running: a second run never starts while
 * one is running. Tags run one at a time inside
 * sports_warm_cli() in api.php, sports then esports, each fetch
 * capped at 8 seconds. The run is skipped when load is high,
 * and a tag is skipped when its cache is fresh or a refresh
 * failed recently. Live requests are never blocked by this.
 * No web request, no PHP-FPM worker involved.
 */
if (php_sapi_name() !== 'cli') {
    http_response_code(403);
    header('Content-Type: application/json');
    echo json_encode(array('error' => 'Method not allowed.'));
    exit;
}
$_SERVER['REQUEST_METHOD'] = 'GET';
define('PROGNOS_CLI_INCLUDE', true);
require_once '/var/www/prognoslabs.xyz/api.php';
$result = sports_warm_cli();
/* Cron redirects stdout to /var/log/sports-warmer.log. */
fwrite(STDOUT, gmdate('Y-m-d H:i:s') . ' UTC sports warmer: ' . $result . "\n");
exit(0);
