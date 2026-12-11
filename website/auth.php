<?php
/*
 * Prognos Labs auth API.
 *
 * One file, JSON in and JSON out. All calls use ?action=<name>.
 * POST with a JSON body for every action except "me", which is GET
 * with an Authorization: Bearer <token> header.
 *
 * Endpoints:
 *   signup        {name, email, password}
 *   send_otp      {email, purpose}            purpose: verify | login | reset
 *   verify_otp    {email, code, purpose}
 *   login         {email, password}
 *   refresh       {token}
 *   logout        {token}
 *   reset_request {email}
 *   reset_confirm {email, reset_token, new_password}
 *   me            GET, Authorization: Bearer <token>
 *
 * Security notes:
 * - All SQL uses PDO prepared statements. No value is ever put into
 *   a query string.
 * - Passwords are hashed with Argon2id where available, else bcrypt.
 * - OTP codes and session tokens are stored only as SHA-256 hashes.
 * - Replies never say whether an email exists, and never include a
 *   stack trace, SQL text, or a plain password or code.
 * - Code emails go out through SMTP (config SMTP_HOST/USER/PASS),
 *   never PHP mail(), so Gmail sees a real mailbox behind the
 *   sender. MAIL_CAPTURE_PATH still captures them for tests.
 * - Config lives in config.php in this same folder. Copy
 *   config.php.example to config.php and fill in the real values.
 */

ini_set('display_errors', '0');
ini_set('display_startup_errors', '0');
error_reporting(E_ALL);

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');

define('AUTH_OTP_TTL', 600);          // 10 minutes
define('AUTH_OTP_MAX_ATTEMPTS', 5);   // wrong codes per code, then locked
define('AUTH_OTP_LOCK_SECS', 3600);   // 60 minute lock after 5 wrong codes
define('AUTH_SESSION_TTL', 86400);    // 24 hours
define('AUTH_SESSION_MAX_AGE', 2592000); // 30 days absolute cap across refreshes
define('AUTH_RESET_TTL', 900);        // 15 minutes
define('AUTH_MAX_BODY', 65536);       // 64KB

/* ---------- config ---------- */

$configFile = __DIR__ . '/config.php';
if (!is_file($configFile)) {
    http_response_code(500);
    echo json_encode(array('error' => 'Something went wrong. Please try again later.'));
    exit;
}
$config = require $configFile;
if (!is_array($config)) {
    http_response_code(500);
    echo json_encode(array('error' => 'Something went wrong. Please try again later.'));
    exit;
}

function cfg($key, $default = '') {
    global $config;
    return isset($config[$key]) ? $config[$key] : $default;
}

/* ---------- small helpers ---------- */

function respond($data, $code = 200) {
    http_response_code($code);
    echo json_encode($data);
    exit;
}

function fail($message, $code = 400) {
    respond(array('error' => $message), $code);
}

function server_error() {
    error_log('auth: internal error');
    fail('Something went wrong. Please try again later.', 500);
}

/* Short random sleep on auth failures, to blunt timing guesses. */
function jitter_sleep() {
    usleep(random_int(50000, 150000));
}

function now_str($offset = 0) {
    return gmdate('Y-m-d H:i:s', time() + $offset);
}

function client_ip() {
    $ip = isset($_SERVER['REMOTE_ADDR']) ? (string) $_SERVER['REMOTE_ADDR'] : '0.0.0.0';
    if (!filter_var($ip, FILTER_VALIDATE_IP)) $ip = '0.0.0.0';
    return substr($ip, 0, 45);
}

function read_body() {
    $raw = file_get_contents('php://input');
    if ($raw === false || $raw === '') return array();
    if (strlen($raw) > AUTH_MAX_BODY) {
        fail('That request was too large. Please try again.', 400);
    }
    $data = json_decode($raw, true);
    if (!is_array($data)) {
        fail('Please check what you entered and try again.', 400);
    }
    return $data;
}

function body_str($data, $key, $max = 500) {
    if (!isset($data[$key]) || !is_string($data[$key])) return '';
    $v = trim($data[$key]);
    if (strlen($v) > $max) $v = substr($v, 0, $max);
    return $v;
}

/* ---------- database ---------- */

function db() {
    static $pdo = null;
    if ($pdo !== null) return $pdo;
    $dsn = cfg('DB_DSN', '');
    try {
        if ($dsn !== '') {
            $pdo = new PDO($dsn, cfg('DB_USER', ''), cfg('DB_PASS', ''));
        } else {
            $pdo = new PDO(
                'mysql:host=' . cfg('DB_HOST', 'localhost') . ';dbname=' . cfg('DB_NAME', '') . ';charset=utf8mb4',
                cfg('DB_USER', ''),
                cfg('DB_PASS', '')
            );
        }
        $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
        $pdo->setAttribute(PDO::ATTR_DEFAULT_FETCH_MODE, PDO::FETCH_ASSOC);
        $pdo->setAttribute(PDO::ATTR_EMULATE_PREPARES, false);
    } catch (PDOException $e) {
        error_log('auth: database connection failed');
        server_error();
    }
    return $pdo;
}

/* ---------- validation ---------- */

function clean_email($raw) {
    $email = strtolower(trim((string) $raw));
    if ($email === '' || strlen($email) > 190) return null;
    if (!filter_var($email, FILTER_VALIDATE_EMAIL)) return null;
    return $email;
}

function clean_name($raw) {
    $name = trim(strip_tags((string) $raw));
    $name = preg_replace('/[\x00-\x1F\x7F]+/', ' ', $name);
    $name = trim(preg_replace('/\s+/', ' ', $name));
    if ($name === '') return null;
    if (function_exists('mb_substr')) $name = mb_substr($name, 0, 100, 'UTF-8');
    else $name = substr($name, 0, 100);
    return $name;
}

function password_problem($password, $email = '') {
    if (strlen($password) < 8) {
        return 'Your password must be at least 8 characters long and include a letter and a number.';
    }
    if (strlen($password) > 200) {
        return 'Your password must be at least 8 characters long and include a letter and a number.';
    }
    if (!preg_match('/[A-Za-z]/', $password) || !preg_match('/[0-9]/', $password)) {
        return 'Your password must be at least 8 characters long and include a letter and a number.';
    }
    $lower = strtolower($password);
    $common = array(
        '12345678', '123456789', '1234567890', 'password', 'password1',
        'password12', 'password123', 'qwerty', 'qwerty123', 'qwerty1234',
        'qwertyuiop', '11111111', '00000000', 'aaaaaaaa', 'aaaaaaaa1',
        'abc12345', 'abcd1234', 'letmein1', 'welcome1', 'welcome123',
        'admin123', 'admin1234', '1q2w3e4r', 'football1', 'monkey123',
        'dragon123', 'sunshine1', 'princess1', 'superman1', 'michael1',
        'shadow123', 'master123', 'computer1', 'internet1', 'iloveyou1',
    );
    if (in_array($lower, $common, true)) {
        return 'Please choose a less common password.';
    }
    /* One character repeated 4 or more times in a row (aaaaaaa1,
     * 11111111, password with a long run) is guessable whatever else
     * the password holds. */
    if (preg_match('/(.)\1{3,}/', $password)) {
        return 'Please choose a less common password.';
    }
    if ($email !== '' && $lower === $email) {
        return 'Please choose a less common password.';
    }
    if ($email !== '') {
        $local = strstr($email, '@', true);
        if ($local !== false && $local !== '' && $lower === $local) {
            return 'Please choose a less common password.';
        }
    }
    return null;
}

function hash_password($password) {
    if (defined('PASSWORD_ARGON2ID')) {
        return password_hash($password, PASSWORD_ARGON2ID);
    }
    return password_hash($password, PASSWORD_BCRYPT, array('cost' => 12));
}

function valid_purpose($purpose) {
    return in_array($purpose, array('verify', 'login', 'reset'), true);
}

/* ---------- users ---------- */

function find_user_by_email($email) {
    try {
        $st = db()->prepare('SELECT id, name, email, password_hash, email_verified FROM users WHERE email = ? LIMIT 1');
        $st->execute(array($email));
        $row = $st->fetch();
        return $row === false ? null : $row;
    } catch (PDOException $e) {
        error_log('auth: user lookup failed');
        server_error();
    }
}

function public_user($row) {
    return array(
        'id' => (int) $row['id'],
        'name' => $row['name'],
        'email' => $row['email'],
        'email_verified' => ((int) $row['email_verified'] === 1),
    );
}

/* ---------- one time codes ---------- */

function otp_locked($email, $purpose) {
    try {
        $st = db()->prepare(
            'SELECT used_at FROM otps WHERE email = ? AND purpose = ? AND attempts >= ? AND used_at IS NOT NULL AND used_at >= ? ORDER BY used_at DESC LIMIT 1'
        );
        $st->execute(array($email, $purpose, AUTH_OTP_MAX_ATTEMPTS, now_str(-AUTH_OTP_LOCK_SECS)));
        return $st->fetch() !== false;
    } catch (PDOException $e) {
        error_log('auth: otp lock check failed');
        server_error();
    }
}

function otp_send_allowed($email, $ip) {
    try {
        $pdo = db();
        $st = $pdo->prepare('SELECT COUNT(*) AS n FROM otp_sends WHERE email = ? AND created_at >= ?');
        $st->execute(array($email, now_str(-3600)));
        $row = $st->fetch();
        if ($row && (int) $row['n'] >= 5) return false;
        $st = $pdo->prepare('SELECT COUNT(*) AS n FROM otp_sends WHERE ip = ? AND created_at >= ?');
        $st->execute(array($ip, now_str(-3600)));
        $row = $st->fetch();
        if ($row && (int) $row['n'] >= 10) return false;
        return true;
    } catch (PDOException $e) {
        error_log('auth: otp rate check failed');
        server_error();
    }
}

/*
 * Send one message through the configured SMTP server. The live
 * server is Namecheap Private Email: implicit TLS on port 465.
 * SMTP_SECURE '' means plain TCP, used only by the test harness
 * against a local mock server; 'tls' means STARTTLS on port 587.
 * The password is never logged. Returns true when the server
 * accepted the message for delivery.
 */
function smtp_send($to, $subject, $body, $from) {
    $host = (string) cfg('SMTP_HOST', '');
    $port = (int) cfg('SMTP_PORT', 465);
    $user = (string) cfg('SMTP_USER', '');
    $pass = (string) cfg('SMTP_PASS', '');
    $secure = strtolower(trim((string) cfg('SMTP_SECURE', 'ssl')));
    if ($host === '' || $user === '' || $pass === '' || $port <= 0 || $port > 65535) {
        error_log('auth: smtp is not configured');
        return false;
    }
    /* Addresses come from validated input and config, but never let
     * a line break reach the headers or the SMTP envelope. */
    foreach (array($to, $from) as $addr) {
        if (strpos($addr, "\r") !== false || strpos($addr, "\n") !== false) return false;
    }
    $domain = strstr($from, '@');
    $domain = ($domain === false) ? 'prognoslabs.xyz' : substr($domain, 1);
    if ($domain === '') $domain = 'prognoslabs.xyz';

    $target = ($secure === 'ssl' ? 'ssl://' : '') . $host . ':' . $port;
    $ctx = stream_context_create(array('ssl' => array(
        'verify_peer' => true,
        'verify_peer_name' => true,
        'allow_self_signed' => false,
    )));
    $fp = @stream_socket_client($target, $errno, $errstr, 15, STREAM_CLIENT_CONNECT, $ctx);
    if ($fp === false) {
        error_log('auth: smtp connect failed');
        return false;
    }
    stream_set_timeout($fp, 15);

    /* Read one reply, following multi-line replies (250-... then
     * 250 ...) until the final line. Returns the numeric code. */
    $reply = function () use ($fp) {
        $code = 0;
        while (($line = fgets($fp, 512)) !== false) {
            $code = (int) substr($line, 0, 3);
            if (strlen($line) < 4 || $line[3] !== '-') break;
        }
        return $code;
    };
    $send = function ($text, $want) use ($fp, $reply) {
        if ($text !== '') {
            if (fwrite($fp, $text . "\r\n") === false) return false;
        }
        return $reply() === $want;
    };
    $fail = function () use ($fp) {
        @fwrite($fp, "QUIT\r\n");
        @fclose($fp);
        return false;
    };

    if ($reply() !== 220) return $fail();
    if (!$send('EHLO ' . $domain, 250)) return $fail();
    if ($secure === 'tls') {
        if (!$send('STARTTLS', 220)) return $fail();
        if (@stream_socket_enable_crypto($fp, true, STREAM_CRYPTO_METHOD_TLS_CLIENT) !== true) {
            error_log('auth: smtp starttls failed');
            return $fail();
        }
        if (!$send('EHLO ' . $domain, 250)) return $fail();
    }
    if (!$send('AUTH LOGIN', 334)) return $fail();
    if (!$send(base64_encode($user), 334)) return $fail();
    if (!$send(base64_encode($pass), 235)) {
        error_log('auth: smtp login rejected');
        return $fail();
    }
    if (!$send('MAIL FROM:<' . $from . '>', 250)) return $fail();
    if (!$send('RCPT TO:<' . $to . '>', 250)) return $fail();
    if (!$send('DATA', 354)) return $fail();
    $message = 'From: Prognos Labs <' . $from . ">\r\n"
        . 'To: <' . $to . ">\r\n"
        . 'Subject: ' . $subject . "\r\n"
        . 'Date: ' . gmdate('D, d M Y H:i:s') . " GMT\r\n"
        . 'Message-ID: <' . bin2hex(random_bytes(16)) . '@' . $domain . ">\r\n"
        . "MIME-Version: 1.0\r\n"
        . "Content-Type: text/plain; charset=UTF-8\r\n"
        . "\r\n"
        . str_replace("\n", "\r\n", $body);
    /* Dot-stuff lines that start with a dot, so the message body
     * cannot end the DATA section early. */
    $message = preg_replace('/(?m)^\./', '..', $message);
    if (fwrite($fp, $message . "\r\n.\r\n") === false) return $fail();
    if ($reply() !== 250) {
        error_log('auth: smtp message rejected');
        return $fail();
    }
    @fwrite($fp, "QUIT\r\n");
    @fclose($fp);
    return true;
}

function send_code_email($email, $code, $purpose) {
    $first = array(
        'verify' => 'Use this code to verify your email address.',
        'login' => 'Use this code to finish signing in.',
        'reset' => 'Use this code to reset your password.',
    );
    $line = isset($first[$purpose]) ? $first[$purpose] : 'Use this code to continue.';
    $body = "Hello,\n\n" . $line . "\n\nYour Prognos Labs code is: " . $code . "\n\n"
        . "This code expires in 10 minutes. If you did not ask for it, ignore this email.\n\n"
        . "Prognos Labs\n";
    $capture = cfg('MAIL_CAPTURE_PATH', '');
    if ($capture !== '') {
        $text = 'To: ' . $email . "\nSubject: Your Prognos Labs code\n\n" . $body . "---\n";
        @file_put_contents($capture, $text, FILE_APPEND | LOCK_EX);
        return true;
    }
    $from = cfg('MAIL_FROM', 'noreply@prognoslabs.xyz');
    return smtp_send($email, 'Your Prognos Labs code', $body, $from);
}

/*
 * Issue a fresh code for an email and purpose. The email is sent
 * FIRST and the code is only stored once the send worked: a send
 * that fails must not burn one of the 5 hourly sends, and it must
 * not invalidate the code the user already holds. Returns 'ok',
 * 'locked', 'limited' or 'failed'. Callers that must stay generic
 * ignore the return value; callers that already know who the user
 * is (login, after the password checked out) report it.
 */
/* OTP codes are stored as a salted hash: a random salt per
 * code, kept in the code_salt column, so a database leak
 * cannot brute force live 6 digit codes offline. Rows issued
 * before the salt column existed carry no salt and verify
 * against the legacy plain hash until they expire (10
 * minutes). The column check runs once per request, so the
 * code works before and after the migration lands. */
function otp_has_salt_column() {
    static $has = null;
    if ($has !== null) return $has;
    try {
        $st = db()->prepare(
            'SELECT COUNT(*) AS n FROM INFORMATION_SCHEMA.COLUMNS '
            . 'WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?'
        );
        $st->execute(array('otps', 'code_salt'));
        $row = $st->fetch();
        $has = $row !== false && (int) $row['n'] > 0;
    } catch (PDOException $e) {
        $has = false;
    }
    return $has;
}

function otp_hash_code($code, $salt) {
    if (is_string($salt) && $salt !== '') return hash_hmac('sha256', $code, $salt);
    return hash('sha256', $code);
}

function issue_otp($email, $purpose) {
    if (!valid_purpose($purpose)) return 'failed';
    if (otp_locked($email, $purpose)) return 'locked';
    $ip = client_ip();
    if (!otp_send_allowed($email, $ip)) return 'limited';
    $code = (string) random_int(100000, 999999);
    if (!send_code_email($email, $code, $purpose)) {
        error_log('auth: otp email failed for purpose ' . $purpose);
        return 'failed';
    }
    $salt = bin2hex(random_bytes(16));
    try {
        $pdo = db();
        $pdo->beginTransaction();
        $st = $pdo->prepare('UPDATE otps SET used_at = ? WHERE email = ? AND purpose = ? AND used_at IS NULL');
        $st->execute(array(now_str(), $email, $purpose));
        if (otp_has_salt_column()) {
            $st = $pdo->prepare(
                'INSERT INTO otps (email, purpose, code_hash, code_salt, expires_at, attempts, used_at, created_at) VALUES (?, ?, ?, ?, ?, 0, NULL, ?)'
            );
            $st->execute(array($email, $purpose, otp_hash_code($code, $salt), $salt, now_str(AUTH_OTP_TTL), now_str()));
        } else {
            $st = $pdo->prepare(
                'INSERT INTO otps (email, purpose, code_hash, expires_at, attempts, used_at, created_at) VALUES (?, ?, ?, ?, 0, NULL, ?)'
            );
            $st->execute(array($email, $purpose, hash('sha256', $code), now_str(AUTH_OTP_TTL), now_str()));
        }
        $st = $pdo->prepare('INSERT INTO otp_sends (email, ip, purpose, created_at) VALUES (?, ?, ?, ?)');
        $st->execute(array($email, $ip, $purpose, now_str()));
        $pdo->commit();
    } catch (PDOException $e) {
        if ($pdo->inTransaction()) $pdo->rollBack();
        error_log('auth: otp issue failed');
        server_error();
    }
    return 'ok';
}

/* Plain-language reason a login code could not be sent. */
function login_otp_error($reason) {
    if ($reason === 'locked') return 'Too many wrong codes. Please try again in an hour.';
    if ($reason === 'limited') return 'Too many codes sent in the last hour. Please wait a while and try again.';
    return 'We could not send the code. Please try again.';
}

/* ---------- sessions ---------- */

/* $originCreatedAt carries the first session creation time
 * across refreshes, so the 30 day absolute cap measures the
 * whole refresh chain, not the latest token. */
function create_session($userId, $originCreatedAt = null) {
    $token = bin2hex(random_bytes(32));
    $createdAt = is_string($originCreatedAt) && $originCreatedAt !== '' ? $originCreatedAt : now_str();
    try {
        $st = db()->prepare(
            'INSERT INTO sessions (user_id, token_hash, expires_at, created_at, last_used_at) VALUES (?, ?, ?, ?, ?)'
        );
        $st->execute(array($userId, hash('sha256', $token), now_str(AUTH_SESSION_TTL), $createdAt, now_str()));
    } catch (PDOException $e) {
        error_log('auth: session create failed');
        server_error();
    }
    return $token;
}

function session_user($token) {
    if (!is_string($token) || !preg_match('/^[0-9a-f]{64}$/', $token)) return null;
    try {
        $st = db()->prepare(
            'SELECT s.id AS session_id, s.user_id, s.created_at AS session_created_at, u.id, u.name, u.email, u.email_verified '
            . 'FROM sessions s JOIN users u ON u.id = s.user_id '
            . 'WHERE s.token_hash = ? AND s.expires_at > ? LIMIT 1'
        );
        $st->execute(array(hash('sha256', $token), now_str()));
        $row = $st->fetch();
        if ($row === false) return null;
        $upd = db()->prepare('UPDATE sessions SET last_used_at = ? WHERE id = ?');
        $upd->execute(array(now_str(), $row['session_id']));
        return $row;
    } catch (PDOException $e) {
        error_log('auth: session lookup failed');
        server_error();
    }
}

function delete_session_by_token($token) {
    if (!is_string($token) || !preg_match('/^[0-9a-f]{64}$/', $token)) return;
    try {
        $st = db()->prepare('DELETE FROM sessions WHERE token_hash = ?');
        $st->execute(array(hash('sha256', $token)));
    } catch (PDOException $e) {
        error_log('auth: session delete failed');
        server_error();
    }
}

/* ---------- sign in throttling ---------- */

function record_failed_login($email, $ip) {
    try {
        $st = db()->prepare('INSERT INTO login_attempts (email, ip, created_at) VALUES (?, ?, ?)');
        $st->execute(array($email, $ip, now_str()));
    } catch (PDOException $e) {
        error_log('auth: login attempt record failed');
        server_error();
    }
}

function login_blocked($email, $ip) {
    try {
        $st = db()->prepare(
            'SELECT created_at FROM login_attempts WHERE email = ? AND ip = ? AND created_at >= ? ORDER BY created_at DESC LIMIT 10'
        );
        $st->execute(array($email, $ip, now_str(-3600)));
        $rows = $st->fetchAll();
        if (count($rows) >= 10) {
            $tenth = strtotime($rows[9]['created_at']);
            if ($tenth !== false && (time() - $tenth) < 900) return true;
        }
        /* Per-email cap across all IPs: the (email, ip) check above
         * alone lets a distributed guesser rotate IPs and try a
         * password against one account forever. 20 failures in an
         * hour from anywhere locks that email for 15 minutes. The
         * cap is deliberately high so one person's typos never trip
         * it, and the lock is short; a targeted lockout of someone
         * else's login is the accepted trade-off for stopping
         * distributed guessing. */
        $st = db()->prepare(
            'SELECT created_at FROM login_attempts WHERE email = ? AND created_at >= ? ORDER BY created_at DESC LIMIT 20'
        );
        $st->execute(array($email, now_str(-3600)));
        $rows = $st->fetchAll();
        if (count($rows) < 20) return false;
        $twentieth = strtotime($rows[19]['created_at']);
        if ($twentieth === false) return false;
        return (time() - $twentieth) < 900;
    } catch (PDOException $e) {
        error_log('auth: login block check failed');
        server_error();
    }
}

/* ---------- endpoints ---------- */

function action_signup($data) {
    $name = clean_name(isset($data['name']) ? $data['name'] : '');
    if ($name === null) fail('Please enter your name.', 400);
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $password = isset($data['password']) && is_string($data['password']) ? $data['password'] : '';
    $problem = password_problem($password, $email);
    if ($problem !== null) fail($problem, 400);

    $existing = find_user_by_email($email);
    if ($existing !== null) {
        /* Same shape as a fresh signup, and a short random sleep so
         * the reply takes about as long as one that really sent a
         * code. Never say whether the email already exists. */
        jitter_sleep();
        if ((int) $existing['email_verified'] !== 1) {
            issue_otp($email, 'verify');
        }
        respond(array(
            'ok' => true,
            'user_id' => (int) $existing['id'],
            'message' => 'We sent a 6 digit code to your email.',
        ));
    }

    try {
        $st = db()->prepare(
            'INSERT INTO users (name, email, password_hash, email_verified, created_at, updated_at) VALUES (?, ?, ?, 0, ?, ?)'
        );
        $st->execute(array($name, $email, hash_password($password), now_str(), now_str()));
        $userId = (int) db()->lastInsertId();
    } catch (PDOException $e) {
        /* A race with another signup for the same email lands here.
           Answer exactly as if it had worked. */
        if ($e->getCode() === '23000') {
            $row = find_user_by_email($email);
            if ($row !== null) {
                jitter_sleep();
                respond(array(
                    'ok' => true,
                    'user_id' => (int) $row['id'],
                    'message' => 'We sent a 6 digit code to your email.',
                ));
            }
        }
        error_log('auth: signup insert failed');
        server_error();
    }
    /* Fresh account just created, so reporting a failed send here
     * leaks nothing: the caller already knows the account exists. */
    $sent = issue_otp($email, 'verify');
    if ($sent !== 'ok') {
        fail(login_otp_error($sent), $sent === 'failed' ? 500 : 429);
    }
    respond(array(
        'ok' => true,
        'user_id' => $userId,
        'message' => 'We sent a 6 digit code to your email.',
    ));
}

function action_send_otp($data) {
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $purpose = isset($data['purpose']) && is_string($data['purpose']) ? trim($data['purpose']) : '';
    if (!valid_purpose($purpose)) fail('That request was not understood. Please try again.', 400);
    $user = find_user_by_email($email);
    if ($user === null) {
        /* Generic reply, with the same random sleep a real send
         * takes, so the timing does not say the email is unknown. */
        jitter_sleep();
        respond(array('ok' => true));
    }
    if ($purpose === 'verify') {
        if ((int) $user['email_verified'] !== 1) issue_otp($email, 'verify');
    } elseif ($purpose === 'login') {
        if ((int) $user['email_verified'] === 1) issue_otp($email, 'login');
        else issue_otp($email, 'verify');
    } else {
        issue_otp($email, 'reset');
    }
    respond(array('ok' => true));
}

function action_verify_otp($data) {
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $purpose = isset($data['purpose']) && is_string($data['purpose']) ? trim($data['purpose']) : '';
    if (!valid_purpose($purpose)) fail('That request was not understood. Please try again.', 400);
    $code = isset($data['code']) ? (string) $data['code'] : '';
    $code = trim($code);
    if (!preg_match('/^\d{6}$/', $code)) {
        fail('Please enter the 6 digit code we sent you.', 400);
    }

    if (otp_locked($email, $purpose)) {
        jitter_sleep();
        fail('Too many wrong codes. Please try again in an hour.', 429);
    }

    $saltCol = otp_has_salt_column() ? ', code_salt' : '';
    try {
        $st = db()->prepare(
            'SELECT id, code_hash, expires_at, attempts' . $saltCol . ' FROM otps WHERE email = ? AND purpose = ? AND used_at IS NULL ORDER BY created_at DESC LIMIT 1'
        );
        $st->execute(array($email, $purpose));
        $otp = $st->fetch();
    } catch (PDOException $e) {
        error_log('auth: otp lookup failed');
        server_error();
    }
    if ($otp === false) {
        jitter_sleep();
        fail('That code is not correct. Please ask for a new code.', 400);
    }
    if (strtotime($otp['expires_at']) <= time()) {
        try {
            $st = db()->prepare('UPDATE otps SET used_at = ? WHERE id = ?');
            $st->execute(array(now_str(), $otp['id']));
        } catch (PDOException $e) {
            error_log('auth: otp expiry mark failed');
            server_error();
        }
        jitter_sleep();
        fail('This code has expired. Please ask for a new code.', 400);
    }
    $otpSalt = isset($otp['code_salt']) ? $otp['code_salt'] : null;
    if (!hash_equals((string) $otp['code_hash'], otp_hash_code($code, $otpSalt))) {
        /* One atomic increment: parallel wrong guesses each add
         * exactly one attempt, and the row locks in the same
         * statement once the cap is reached. */
        try {
            /* used_at is assigned first: MySQL evaluates
             * UPDATE assignments left to right, so the CASE
             * reads the pre-increment attempts value and the
             * lock lands exactly on the fifth wrong guess. */
            $st = db()->prepare(
                'UPDATE otps SET used_at = CASE WHEN attempts + 1 >= ? THEN ? ELSE used_at END, '
                . 'attempts = attempts + 1 '
                . 'WHERE id = ? AND used_at IS NULL'
            );
            $st->execute(array(AUTH_OTP_MAX_ATTEMPTS, now_str(), $otp['id']));
            $st = db()->prepare('SELECT attempts FROM otps WHERE id = ?');
            $st->execute(array($otp['id']));
            $after = $st->fetch();
            $attempts = $after === false ? AUTH_OTP_MAX_ATTEMPTS : (int) $after['attempts'];
        } catch (PDOException $e) {
            error_log('auth: otp attempt update failed');
            server_error();
        }
        jitter_sleep();
        if ($attempts >= AUTH_OTP_MAX_ATTEMPTS) {
            fail('Too many wrong codes. Please try again in an hour.', 429);
        }
        fail('That code is not correct. Please try again.', 400);
    }

    /* Code is right. Consume it atomically: the UPDATE only lands
     * when the row is still unused, so two requests racing with the
     * same code cannot both succeed under a multi-process server.
     * A lost race is answered exactly like a wrong code. */
    try {
        $st = db()->prepare('UPDATE otps SET used_at = ? WHERE id = ? AND used_at IS NULL');
        $st->execute(array(now_str(), $otp['id']));
        if ($st->rowCount() !== 1) {
            jitter_sleep();
            fail('That code is not correct. Please ask for a new code.', 400);
        }
    } catch (PDOException $e) {
        error_log('auth: otp consume failed');
        server_error();
    }

    $user = find_user_by_email($email);
    if ($user === null) {
        jitter_sleep();
        fail('That code is not correct. Please ask for a new code.', 400);
    }

    if ($purpose === 'verify') {
        try {
            $st = db()->prepare('UPDATE users SET email_verified = 1, updated_at = ? WHERE id = ?');
            $st->execute(array(now_str(), $user['id']));
        } catch (PDOException $e) {
            error_log('auth: verify update failed');
            server_error();
        }
        respond(array('ok' => true, 'verified' => true));
    }

    if ($purpose === 'login') {
        if ((int) $user['email_verified'] !== 1) {
            fail('Please verify your email first.', 400);
        }
        $token = create_session((int) $user['id']);
        respond(array(
            'ok' => true,
            'token' => $token,
            'user' => array(
                'id' => (int) $user['id'],
                'name' => $user['name'],
                'email' => $user['email'],
            ),
        ));
    }

    /* purpose reset: hand out a short lived, single use reset token. */
    $resetToken = bin2hex(random_bytes(32));
    try {
        $pdo = db();
        $st = $pdo->prepare('UPDATE reset_tokens SET used_at = ? WHERE email = ? AND used_at IS NULL');
        $st->execute(array(now_str(), $email));
        $st = $pdo->prepare(
            'INSERT INTO reset_tokens (email, token_hash, expires_at, used_at, created_at) VALUES (?, ?, ?, NULL, ?)'
        );
        $st->execute(array($email, hash('sha256', $resetToken), now_str(AUTH_RESET_TTL), now_str()));
    } catch (PDOException $e) {
        error_log('auth: reset token create failed');
        server_error();
    }
    respond(array('ok' => true, 'reset_token' => $resetToken));
}

function action_login($data) {
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $password = isset($data['password']) && is_string($data['password']) ? $data['password'] : '';
    if ($password === '') {
        jitter_sleep();
        fail('Email or password is not correct.', 401);
    }
    $ip = client_ip();
    if (login_blocked($email, $ip)) {
        jitter_sleep();
        fail('Too many sign in tries. Please wait 15 minutes and try again.', 429);
    }
    $user = find_user_by_email($email);
    if ($user === null || !password_verify($password, (string) $user['password_hash'])) {
        record_failed_login($email, $ip);
        jitter_sleep();
        fail('Email or password is not correct.', 401);
    }
    if ((int) $user['email_verified'] !== 1) {
        $sent = issue_otp($email, 'verify');
        if ($sent !== 'ok') {
            fail(login_otp_error($sent), $sent === 'failed' ? 500 : 429);
        }
        respond(array('ok' => true, 'need_otp' => true, 'verify_email' => true));
    }
    $sent = issue_otp($email, 'login');
    if ($sent !== 'ok') {
        fail(login_otp_error($sent), $sent === 'failed' ? 500 : 429);
    }
    respond(array('ok' => true, 'need_otp' => true));
}

function action_refresh($data) {
    $token = body_str($data, 'token', 128);
    $row = session_user($token);
    if ($row === null) {
        jitter_sleep();
        fail('Please sign in again.', 401);
    }
    /* Absolute cap: a session chain older than 30 days from
     * its first creation cannot refresh again. The user
     * signs in fresh instead. */
    $origin = isset($row['session_created_at']) ? (string) $row['session_created_at'] : '';
    $originTs = null;
    if ($origin !== '') {
        $dt = DateTime::createFromFormat('Y-m-d H:i:s', $origin, new DateTimeZone('UTC'));
        if ($dt !== false) $originTs = $dt->getTimestamp();
    }
    if ($originTs === null || time() - $originTs > AUTH_SESSION_MAX_AGE) {
        delete_session_by_token($token);
        jitter_sleep();
        fail('Please sign in again.', 401);
    }
    delete_session_by_token($token);
    $newToken = create_session((int) $row['user_id'], $origin !== '' ? $origin : null);
    respond(array('ok' => true, 'token' => $newToken));
}

function action_logout($data) {
    $token = body_str($data, 'token', 128);
    if ($token !== '') delete_session_by_token($token);
    respond(array('ok' => true));
}

function action_reset_request($data) {
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $user = find_user_by_email($email);
    if ($user !== null) {
        issue_otp($email, 'reset');
    } else {
        /* Generic reply, with the same random sleep a real send
         * takes, so the timing does not say the email is unknown. */
        jitter_sleep();
    }
    respond(array('ok' => true));
}

function action_reset_confirm($data) {
    $email = clean_email(isset($data['email']) ? $data['email'] : '');
    if ($email === null) fail('Please enter a valid email address.', 400);
    $resetToken = body_str($data, 'reset_token', 128);
    if ($resetToken === '' || !preg_match('/^[0-9a-f]{64}$/', $resetToken)) {
        jitter_sleep();
        fail('That code is not valid or has expired. Please ask for a new code.', 400);
    }
    $newPassword = isset($data['new_password']) && is_string($data['new_password']) ? $data['new_password'] : '';
    $problem = password_problem($newPassword, $email);
    if ($problem !== null) fail($problem, 400);

    try {
        $st = db()->prepare(
            'SELECT id, token_hash, expires_at FROM reset_tokens WHERE email = ? AND used_at IS NULL ORDER BY created_at DESC LIMIT 1'
        );
        $st->execute(array($email));
        $row = $st->fetch();
    } catch (PDOException $e) {
        error_log('auth: reset token lookup failed');
        server_error();
    }
    if ($row === false || strtotime($row['expires_at']) <= time()
        || !hash_equals((string) $row['token_hash'], hash('sha256', $resetToken))) {
        jitter_sleep();
        fail('That code is not valid or has expired. Please ask for a new code.', 400);
    }
    $user = find_user_by_email($email);
    if ($user === null) {
        jitter_sleep();
        fail('That code is not valid or has expired. Please ask for a new code.', 400);
    }
    try {
        $pdo = db();
        $pdo->beginTransaction();
        /* Consume the token atomically: the UPDATE only lands while
         * it is still unused, so a racing second confirm loses. */
        $st = $pdo->prepare('UPDATE reset_tokens SET used_at = ? WHERE id = ? AND used_at IS NULL');
        $st->execute(array(now_str(), $row['id']));
        if ($st->rowCount() !== 1) {
            $pdo->rollBack();
            jitter_sleep();
            fail('That code is not valid or has expired. Please ask for a new code.', 400);
        }
        $st = $pdo->prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?');
        $st->execute(array(hash_password($newPassword), now_str(), $user['id']));
        $st = $pdo->prepare('DELETE FROM sessions WHERE user_id = ?');
        $st->execute(array($user['id']));
        $pdo->commit();
    } catch (PDOException $e) {
        if ($pdo->inTransaction()) $pdo->rollBack();
        error_log('auth: reset confirm failed');
        server_error();
    }
    respond(array('ok' => true));
}

function action_me() {
    $auth = isset($_SERVER['HTTP_AUTHORIZATION']) ? (string) $_SERVER['HTTP_AUTHORIZATION'] : '';
    if (stripos($auth, 'Bearer ') !== 0) {
        fail('Please sign in again.', 401);
    }
    $token = trim(substr($auth, 7));
    $row = session_user($token);
    if ($row === null) {
        fail('Please sign in again.', 401);
    }
    respond(array('ok' => true, 'user' => public_user($row)));
}

/* ---------- dispatch ---------- */

$action = isset($_GET['action']) ? (string) $_GET['action'] : '';
$method = isset($_SERVER['REQUEST_METHOD']) ? strtoupper((string) $_SERVER['REQUEST_METHOD']) : 'GET';

$routes = array(
    'signup' => 'action_signup',
    'send_otp' => 'action_send_otp',
    'verify_otp' => 'action_verify_otp',
    'login' => 'action_login',
    'refresh' => 'action_refresh',
    'logout' => 'action_logout',
    'reset_request' => 'action_reset_request',
    'reset_confirm' => 'action_reset_confirm',
);

if ($action === 'me') {
    if ($method !== 'GET') fail('That request was not understood. Please try again.', 405);
    action_me();
}

if (!isset($routes[$action])) {
    fail('That request was not understood. Please try again.', 404);
}
if ($method !== 'POST') {
    fail('That request was not understood. Please try again.', 405);
}
$data = read_body();
call_user_func($routes[$action], $data);
