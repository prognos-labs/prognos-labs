<?php
/* CLI only export of early registrations as CSV. */
if (php_sapi_name() !== 'cli') { http_response_code(403); exit; }
$file = __DIR__ . '/early-registrations.jsonl';
$out = fopen('php://stdout', 'w');
fputcsv($out, array('email', 'wallet', 'at'));
if (is_file($file)) {
    $fp = fopen($file, 'r');
    if ($fp !== false) {
        flock($fp, LOCK_SH);
        while (($line = fgets($fp)) !== false) {
            $row = json_decode(trim($line), true);
            if (is_array($row) && isset($row['email'])) {
                fputcsv($out, array($row['email'], isset($row['wallet']) ? $row['wallet'] : '', isset($row['at']) ? $row['at'] : ''));
            }
        }
        flock($fp, LOCK_UN);
        fclose($fp);
    }
}
fclose($out);
