<?php
// Prognos Labs cloud ASR proxy. v10.
// v10 change: voice speed pass, 2026-12-08. Gemini runs with
// thinking off and a tight output cap, because transcription
// needs no reasoning and thinking tokens only add decode time.
// The Gemini path takes the audio string directly, with no
// temp file round trip. Provider calls share one curl handle
// with HTTP/2, DNS caching and keepalive, and each call gets
// a 4 second deadline inside a 7 second total budget. A
// failed, timed out or empty first call fails over to the
// other provider once. The lost detection retry runs only
// while elapsed time is under 2.5 seconds, so a slow first
// call never doubles its own wait. The reply carries timing
// fields and mechanical clean and retry flags. The app parser
// stays the only intent authority; the server word list is
// unchanged. Ogg Opus audio is accepted beside WAV for the
// smaller app upload, with its own size and duration checks.
// Speculative calls from the app, marked with the
// X-Prognos-Speculative header, use a separate rate bucket
// and skip the lost detection retry, because the app sends
// a normal call when a speculative transcript is unclear.
// Guards, response shape and privacy rules are unchanged:
// no audio, transcript or key is stored or logged.
//
// v9 change: audit fixes 2026-12-05. Rate limit prunes every IP
// list each request, so the global cap can never lock voice
// permanently. Provider calls time out at 10 seconds, the retry
// runs only while the server budget allows, and the worst case
// stays under 22 seconds. Oversized and overlong audio is
// rejected before any provider spend. Prompts add price and
// chart examples plus Yoruba and Hausa number words. The
// trading word check matches whole words. Gemini replies with
// no candidates or a safety block fail as plain retryable
// errors, provider replies are size capped, and provider error
// bodies never reach the client.
//
// v8 change: Gemini provider. config.php ASR_PROVIDER picks the
// v8 change: Gemini provider. config.php ASR_PROVIDER picks the
// provider: 'gemini' calls Gemini with the audio inline and asks for
// a transcript plus language code; 'groq' keeps the v7.1 Whisper
// path unchanged as the fallback. GEMINI_API_KEY lives in
// config.php next to GROQ_API_KEY. Guards, rate limits, the retry
// logic and the response shape are unchanged.
//
// v7 change: second phone test, 2026-12-02. A Yoruba wallet
// question ("Elo lo wa ninu wallet mi") came back as phonetic
// fragments, and a Yoruba trade phrase ("...lori Bitcoin") was
// detected as Portuguese. The prompt now carries Yoruba and Hausa
// example commands beside the English ones. The retry also changed:
// when auto-detect lands on Yoruba, Hausa or Filipino with no
// trading word, the retry forces that same language instead of
// English, because forcing English on Yoruba speech only produces
// English-shaped gibberish. The trading-word list gained the Yoruba
// and Hausa wallet and trade words, including common mishearings.
//
// v6 change: two fixes from a real phone test on 2026-12-02. The
// short word-list prompt let accented English come back as phonetic
// gibberish in the wrong language ("dan ini sepertinya" for a Bitcoin
// trade command, an Arabic reply to a wallet question). The prompt
// now carries full example commands, which Whisper follows far more
// strongly than a word list. Second, when auto-detect lands on a
// language outside the allowlist, or the transcript holds no trading
// word at all, the request retries once with English forced and the
// retry wins when it finds a trading word. Genuine commands in other
// languages keep their first result, because coin names and trade
// verbs survive in them.
// Standalone: this file sits at the site root next to config.php and
// voice-feedback.php, and does not touch api.php or auth.php.
//
// The app sends 16 kHz mono WAV audio here. This file forwards it to Groq
// Whisper Large V3 Turbo and returns the transcript text. The Groq
// API key lives only in config.php on the server, as GROQ_API_KEY. It is
// never in the app, never in the repo, never logged, never returned.
//
// v5 change: Hebrew is out of the app and Filipino (Tagalog) takes
// its place. The allowlist and the name map below swap 'he' for 'tl'
// and 'hebrew' for 'tagalog' and 'filipino', so the app can send a
// 'tl' hint and Groq can report Tagalog back. Nothing else changes.
//
// v4 change: Groq returns the detected language as a NAME ("French"),
// not a code ("fr"). v3 passed the name straight into an allowlist of
// codes, so the check never matched and the language was silently
// dropped: the app never learned what was spoken and parsed every turn
// in the language set in Settings, which broke French greetings. v4
// maps the name to the code first, so the app gets "fr" and answers in
// French. The response format stays verbose_json: Groq only returns a
// language with verbose_json, never with plain json.
//
// v3 change: the app no longer forces the language set in Settings.
// It sends a language only for Yoruba, Hausa and Filipino, the three
// languages Groq cannot detect on its own. For every other language
// it sends no language at all, and Groq detects what was actually
// spoken, so the app hears any language, not just the one set in
// Settings. An empty or missing language header means auto-detect;
// "auto" means the same. A language outside the allowlist, including
// Igbo, is still refused: Whisper has no Igbo, so sending it would
// only waste quota and Groq itself rejects it.
//
// v2 change: the response also carries the language Groq detected, as
// "language" (for example "fr"), so the app can answer in the language
// the user spoke. When Groq does not report one, the field is omitted
// and the app uses the language set in Settings.
//
// What is stored: audio is written to a temp file only so curl
// can forward it, and is deleted in all paths. No transcript, no
// audio and no key is written to any file or log. For rate
// limiting only, caller IP addresses with request timestamps are
// kept in cache/asr-rate.json for up to one hour, then pruned.
// The cache folder is denied from the web. Limits: 30 requests
// an hour per IP and 300 requests an hour across all callers.
//
// Limits enforced here: POST only, audio/wav only, 5 MB max,
// 30 seconds of audio max, language from a fixed allowlist.
// Igbo is refused: Whisper has no Igbo, so sending it would only
// waste quota.
header('Content-Type: application/json; charset=utf-8');
header('X-Content-Type-Options: nosniff');

// v10: server time budget in milliseconds. One provider call
// gets 4 seconds. Failover and the single retry run only
// inside a 7 second total budget, and the retry only while
// elapsed time is under 2.5 seconds. The app read timeout
// covers the whole budget with room to spare.
$asr_start = microtime(true);
$asr_upstream_ms = 0;
$asr_provider_used = '';
$asr_failover = false;

define('ASR_MAX_BYTES', 5000000);
define('ASR_MAX_SECONDS', 30);
define('ASR_OGG_MAX_BYTES', 600000);
define('ASR_RATE_FILE', __DIR__ . '/cache/asr-rate.json');
define('ASR_RATE_PER_HOUR', 30);
define('ASR_RATE_GLOBAL_PER_HOUR', 300);
define('ASR_RATE_SPEC_PER_HOUR', 60);
define('ASR_RATE_SPEC_GLOBAL_PER_HOUR', 600);
define('ASR_PROVIDER_TIMEOUT_MS', 4000);
define('ASR_RETRY_DEADLINE_MS', 2500);
define('ASR_TOTAL_BUDGET_MS', 7000);
define('ASR_RESPONSE_CAP', 524288);
define('ASR_GROQ_URL', 'https://api.groq.com/openai/v1/audio/transcriptions');

function asr_elapsed_ms() {
    global $asr_start;
    return (int) round((microtime(true) - $asr_start) * 1000);
}

// v10: remaining budget for one more provider call, in
// milliseconds. Returns 0 when no useful time is left.
function asr_call_budget_ms($cap_ms) {
    $remaining = ASR_TOTAL_BUDGET_MS - asr_elapsed_ms();
    if ($remaining < 1500) {
        return 0;
    }
    return min($cap_ms, $remaining);
}

$ALLOWED_LANGUAGES = array('en', 'es', 'fr', 'pt', 'de', 'tr', 'ar', 'yo', 'ha', 'tl', 'zh');

function asr_fail($code, $error, $retryable = false) {
    http_response_code($code);
    echo json_encode(array('ok' => false, 'error' => $error, 'retryable' => $retryable), JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

// v9: parse the WAV header and return the audio duration in
// seconds, or false when the payload is not a well formed WAV
// the app could have sent. Reads the fmt and data chunks only.
// Requires PCM or float audio, 1 or 2 channels, and a sample
// rate from 8000 to 48000. The data chunk must fit inside the
// payload. This runs before any provider spend.
function asr_wav_duration($audio) {
    $len = strlen($audio);
    if ($len < 44 || substr($audio, 0, 4) !== 'RIFF' || substr($audio, 8, 4) !== 'WAVE') {
        return false;
    }
    $fmt = null;
    $data_size = null;
    $pos = 12;
    while ($pos + 8 <= $len) {
        $chunk_id = substr($audio, $pos, 4);
        $chunk_size = unpack('V', substr($audio, $pos + 4, 4));
        $chunk_size = $chunk_size[1];
        $chunk_start = $pos + 8;
        if ($chunk_size < 0 || $chunk_start + $chunk_size > $len) {
            return false;
        }
        if ($chunk_id === 'fmt ' && $chunk_size >= 16) {
            $fmt = unpack('vformat/vchannels/Vrate/Vbyte_rate/vblock/vbits', substr($audio, $chunk_start, 16));
        } elseif ($chunk_id === 'data') {
            $data_size = $chunk_size;
        }
        // Chunks are padded to an even byte count.
        $pos = $chunk_start + $chunk_size + ($chunk_size % 2);
        if ($fmt !== null && $data_size !== null) {
            break;
        }
    }
    if ($fmt === null || $data_size === null) {
        return false;
    }
    if ($fmt['format'] !== 1 && $fmt['format'] !== 3) {
        return false;
    }
    if ($fmt['channels'] < 1 || $fmt['channels'] > 2) {
        return false;
    }
    if ($fmt['rate'] < 8000 || $fmt['rate'] > 48000) {
        return false;
    }
    // Cross-check the header math. Duration comes from the
    // sample rate and frame size, never from byte_rate alone,
    // so a crafted header cannot shrink the measured duration
    // and slip long audio past the limit.
    if (!in_array($fmt['bits'], array(8, 16, 24, 32), true)) {
        return false;
    }
    $frame_bytes = $fmt['channels'] * intdiv($fmt['bits'], 8);
    if ($fmt['block'] !== $frame_bytes || $fmt['byte_rate'] !== $fmt['rate'] * $frame_bytes) {
        return false;
    }
    return $data_size / ($fmt['rate'] * $frame_bytes);
}

// v9: run a prepared curl handle with a hard cap on the reply
// size. Returns the HTTP code and the body, or false as the
// body when the transfer failed. A reply past the cap returns
// the internal code 599, which never reaches the client, so
// the caller can answer without inviting a pointless retry.
// Provider bodies are parsed here and never echoed.
function asr_curl_exec_capped($ch) {
    $buf = '';
    $cap = ASR_RESPONSE_CAP;
    // With a write callback set, reply bytes go to the callback
    // only. Nothing reaches stdout. The callback stops the
    // transfer as soon as the cap would be passed, so memory
    // stays bounded by the cap plus one byte.
    curl_setopt($ch, CURLOPT_RETURNTRANSFER, false);
    curl_setopt($ch, CURLOPT_WRITEFUNCTION, function ($ch2, $chunk) use (&$buf, $cap) {
        if (strlen($buf) + strlen($chunk) > $cap) {
            $buf .= substr($chunk, 0, $cap + 1 - strlen($buf));
            return 0;
        }
        $buf .= $chunk;
        return strlen($chunk);
    });
    $ok = curl_exec($ch);
    $http_code = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
    // v10: reset, never close. The shared handle keeps its
    // connection pool, so a failover or retry to the same
    // provider reuses the warm connection.
    curl_reset($ch);
    if (strlen($buf) > $cap) {
        return array(599, false);
    }
    if ($ok === false) {
        return array($http_code, false);
    }
    return array($http_code, $buf);
}

// v10: one shared curl handle per request. Connection reuse
// only helps inside one request in PHP, which is exactly
// where failover and the retry run.
function asr_curl_handle() {
    static $ch = null;
    if ($ch === null) {
        $ch = curl_init();
    }
    return $ch;
}

// v10: common upstream options. HTTP/2 where the build
// supports it, DNS cached for 300 seconds, TCP keepalive,
// TLS verification always on. $timeout_ms is the whole call
// deadline, connect included.
function asr_curl_common($ch, $url, $timeout_ms) {
    curl_setopt($ch, CURLOPT_URL, $url);
    curl_setopt($ch, CURLOPT_POST, true);
    curl_setopt($ch, CURLOPT_TIMEOUT_MS, $timeout_ms);
    curl_setopt($ch, CURLOPT_CONNECTTIMEOUT_MS, 2000);
    curl_setopt($ch, CURLOPT_SSL_VERIFYPEER, true);
    curl_setopt($ch, CURLOPT_SSL_VERIFYHOST, 2);
    curl_setopt($ch, CURLOPT_DNS_CACHE_TIMEOUT, 300);
    curl_setopt($ch, CURLOPT_TCP_KEEPALIVE, 1);
    if (defined('CURL_HTTP_VERSION_2TLS')) {
        curl_setopt($ch, CURLOPT_HTTP_VERSION, CURL_HTTP_VERSION_2TLS);
    }
}

// v10: one Opus packet duration in 48 kHz samples, from its
// TOC byte and frame count. Returns 0 when the packet header
// is not readable. Frame durations by TOC config: SILK and
// hybrid configs carry 10, 20, 40 or 60 ms frames; CELT
// configs carry 2.5, 5, 10 or 20 ms frames.
function asr_opus_packet_samples($packet) {
    $plen = strlen($packet);
    if ($plen < 1) {
        return 0;
    }
    $toc = ord($packet[0]);
    $config = $toc >> 3;
    $code = $toc & 3;
    if ($config < 12) {
        $frame_ms = array(10, 20, 40, 60)[$config % 4];
    } elseif ($config < 16) {
        $frame_ms = ($config % 2 === 0) ? 10 : 20;
    } elseif ($config < 20) {
        $frame_ms = ($config % 2 === 0) ? 10 : 20;
    } else {
        $frame_ms = array(2.5, 5, 10, 20)[$config % 4];
    }
    if ($code === 0) {
        $frames = 1;
    } elseif ($code === 1 || $code === 2) {
        $frames = 2;
    } else {
        if ($plen < 2) {
            return 0;
        }
        $frames = ord($packet[1]) & 63;
        if ($frames === 0) {
            return 0;
        }
    }
    $samples = (int) round($frames * $frame_ms * 48);
    // One Opus packet holds at most 120 ms of audio.
    return ($samples > 5760) ? 0 : $samples;
}

// v10: Ogg Opus duration from a sequential page walk. Opus
// granule positions count 48 kHz samples. Returns the
// duration in seconds, or false when the payload is not a
// complete Ogg Opus stream the app could have sent: pages
// must tile the payload exactly with no truncation or
// trailing bytes, the first page payload must be a valid
// OpusHead, an end of stream page must close the file, and
// the final granule must be positive. The returned duration
// is the larger of the granule duration and the summed
// packet durations, so a crafted granule cannot shrink
// long audio past the limit. This runs before any provider
// spend.
function asr_ogg_duration($audio) {
    $len = strlen($audio);
    if ($len < 27 || substr($audio, 0, 4) !== 'OggS') {
        return false;
    }
    $pos = 0;
    $page_index = 0;
    $preskip = 0;
    $last_granule = -1;
    $saw_eos = false;
    $packet = '';
    $packet_index = 0;
    $packet_samples = 0;
    while ($pos < $len) {
        if ($pos + 27 > $len || substr($audio, $pos, 4) !== 'OggS') {
            return false;
        }
        if (ord($audio[$pos + 4]) !== 0) {
            return false;
        }
        $header_type = ord($audio[$pos + 5]);
        $granule = unpack('Vlo/Vhi', substr($audio, $pos + 6, 8));
        $nseg = ord($audio[$pos + 26]);
        $seg_start = $pos + 27;
        if ($seg_start + $nseg > $len) {
            return false;
        }
        $payload_len = 0;
        for ($i = 0; $i < $nseg; $i++) {
            $payload_len += ord($audio[$seg_start + $i]);
        }
        $payload_start = $seg_start + $nseg;
        $page_end = $payload_start + $payload_len;
        if ($page_end > $len) {
            return false;
        }
        if ($page_index === 0) {
            // The first packet must be OpusHead: magic, a
            // version 1 byte, 1 or 2 channels, and the
            // pre-skip sample count.
            if ($payload_len < 19 || substr($audio, $payload_start, 8) !== 'OpusHead') {
                return false;
            }
            if (ord($audio[$payload_start + 8]) !== 1) {
                return false;
            }
            $channels = ord($audio[$payload_start + 9]);
            if ($channels < 1 || $channels > 2) {
                return false;
            }
            $preskip = unpack('v', substr($audio, $payload_start + 10, 2));
            $preskip = $preskip[1];
        }
        // Reassemble packets from the segment table. A
        // segment of 255 bytes continues the packet. The
        // first two packets are OpusHead and OpusTags and
        // carry no audio duration.
        $seg_pos = $payload_start;
        for ($i = 0; $i < $nseg; $i++) {
            $seg_len = ord($audio[$seg_start + $i]);
            $packet .= substr($audio, $seg_pos, $seg_len);
            $seg_pos += $seg_len;
            if ($seg_len < 255) {
                if ($packet_index >= 2) {
                    $packet_samples += asr_opus_packet_samples($packet);
                }
                $packet_index++;
                $packet = '';
            }
        }
        // A granule of all ones marks a page with no finished
        // packet. Other granules must not go backwards.
        if (!($granule['lo'] === 4294967295 && $granule['hi'] === 4294967295)) {
            $value = $granule['hi'] * 4294967296 + $granule['lo'];
            if ($value < $last_granule) {
                return false;
            }
            $last_granule = $value;
        }
        if (($header_type & 4) !== 0) {
            $saw_eos = true;
            if ($page_end !== $len) {
                return false;
            }
        }
        $pos = $page_end;
        $page_index++;
    }
    if (!$saw_eos || $page_index < 2 || $last_granule <= 0 || $packet !== '') {
        return false;
    }
    $granule_samples = $last_granule - $preskip;
    if ($granule_samples < 0) {
        $granule_samples = 0;
    }
    return max($granule_samples, $packet_samples) / 48000.0;
}

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    asr_fail(405, 'method');
}

$config = @include __DIR__ . '/config.php';
$groq_key = (is_array($config) && isset($config['GROQ_API_KEY'])) ? trim((string) $config['GROQ_API_KEY']) : '';
$gemini_key = (is_array($config) && isset($config['GEMINI_API_KEY'])) ? trim((string) $config['GEMINI_API_KEY']) : '';
$asr_provider = (is_array($config) && isset($config['ASR_PROVIDER'])) ? strtolower(trim((string) $config['ASR_PROVIDER'])) : 'groq';
if ($asr_provider !== 'gemini') {
    $asr_provider = 'groq';
}
// v10: the Gemini model can be pinned in config.php for a
// measured A/B test, for example gemini-2.5-flash-lite. The
// default stays gemini-2.5-flash. Only a plain model name is
// accepted, so the value can never reshape the URL.
$gemini_model = (is_array($config) && isset($config['ASR_GEMINI_MODEL'])) ? trim((string) $config['ASR_GEMINI_MODEL']) : '';
if ($gemini_model === '' || preg_match('/^[a-z0-9]+(?:[.\-][a-z0-9]+)*$/', $gemini_model) !== 1) {
    $gemini_model = 'gemini-2.5-flash';
}
// v10: speculative calls start ASR while the app still
// listens for more speech. They use their own rate bucket
// and skip the lost detection retry.
$speculative = isset($_SERVER['HTTP_X_PROGNOS_SPECULATIVE']) && trim((string) $_SERVER['HTTP_X_PROGNOS_SPECULATIVE']) === '1';
if ($asr_provider === 'gemini' && $gemini_key === '') {
    asr_fail(503, 'not_configured');
}
if ($asr_provider === 'groq' && $groq_key === '') {
    asr_fail(503, 'not_configured');
}

$language = isset($_SERVER['HTTP_X_PROGNOS_LANGUAGE']) ? strtolower(trim((string) $_SERVER['HTTP_X_PROGNOS_LANGUAGE'])) : '';
// v3: an empty header, or "auto", means auto-detect: no language is
// sent to Groq and Groq reports what it heard. Anything else must be
// in the allowlist, or it is refused before any quota is spent.
$auto_detect = ($language === '' || $language === 'auto');
if (!$auto_detect && !in_array($language, $ALLOWED_LANGUAGES, true)) {
    asr_fail(400, 'unsupported_language');
}

$content_type = isset($_SERVER['CONTENT_TYPE']) ? strtolower((string) $_SERVER['CONTENT_TYPE']) : '';
// v10: WAV stays the default. Ogg Opus is the small upload
// the app sends when its encoder is available. The magic
// bytes decide the real format below; the header only picks
// which checks run.
$audio_format = '';
if (strpos($content_type, 'audio/wav') !== false || strpos($content_type, 'audio/x-wav') !== false) {
    $audio_format = 'wav';
} elseif (strpos($content_type, 'audio/ogg') !== false || strpos($content_type, 'audio/opus') !== false) {
    $audio_format = 'ogg';
} else {
    asr_fail(400, 'bad_audio');
}
$audio_byte_cap = ($audio_format === 'ogg') ? ASR_OGG_MAX_BYTES : ASR_MAX_BYTES;

// v9: fail fast on a declared oversized body, before the body
// is read and before any provider spend. The byte cap is
// checked again after the read, so a missing or wrong
// Content-Length cannot slip past.
$content_length = isset($_SERVER['CONTENT_LENGTH']) ? (int) $_SERVER['CONTENT_LENGTH'] : 0;
if ($content_length > $audio_byte_cap) {
    asr_fail(400, 'bad_audio');
}

// Rate limits, checked before the body is read: 30 requests an
// hour per IP and 300 an hour across all callers. Stored in
// cache/, which the existing cache/.htaccess denies from the
// web. v9: every stored list is pruned to the last hour on
// every request and empty lists are dropped, so old entries
// can never build up and lock voice permanently.
$ip = isset($_SERVER['REMOTE_ADDR']) ? (string) $_SERVER['REMOTE_ADDR'] : 'unknown';
$dir = dirname(ASR_RATE_FILE);
if (!is_dir($dir)) {
    mkdir($dir, 0755, true);
}
$now = time();
$rates = array();
$fp = fopen(ASR_RATE_FILE, 'c+');
// Fail closed: without the rate file the limits cannot be
// enforced, so the request stops here instead of spending
// provider quota unmetered.
if ($fp === false) {
    asr_fail(503, 'store', true);
}
if ($fp !== false) {
    flock($fp, LOCK_EX);
    $raw_rates = stream_get_contents($fp);
    if ($raw_rates !== false && $raw_rates !== '') {
        $decoded = json_decode($raw_rates, true);
        if (is_array($decoded)) {
            $rates = $decoded;
        }
    }
    $kept = array();
    $global_count = 0;
    $spec_global_count = 0;
    foreach ($rates as $k => $list) {
        if (!is_array($list)) {
            continue;
        }
        $fresh = array();
        foreach ($list as $ts) {
            if ($now - (int) $ts < 3600) {
                $fresh[] = (int) $ts;
            }
        }
        if (!empty($fresh)) {
            $kept[$k] = $fresh;
            // v10: speculative buckets carry a #spec suffix
            // and count against their own global cap, so a
            // speculative burst can never starve normal calls.
            if (substr((string) $k, -5) === '#spec') {
                $spec_global_count += count($fresh);
            } else {
                $global_count += count($fresh);
            }
        }
    }
    $rates = $kept;
    // Decide under the lock, write the pruned lists back once,
    // release the lock, and only then answer. No exit path runs
    // while the lock is held.
    $rate_key = $speculative ? $ip . '#spec' : $ip;
    $rate_per_hour = $speculative ? ASR_RATE_SPEC_PER_HOUR : ASR_RATE_PER_HOUR;
    $rate_global = $speculative ? ASR_RATE_SPEC_GLOBAL_PER_HOUR : ASR_RATE_GLOBAL_PER_HOUR;
    $rate_global_count = $speculative ? $spec_global_count : $global_count;
    $window = isset($rates[$rate_key]) ? $rates[$rate_key] : array();
    $rate_reject_after = 0;
    if ($rate_global_count >= $rate_global) {
        $rate_reject_after = 60;
    } elseif (count($window) >= $rate_per_hour) {
        $rate_reject_after = max(1, 3600 - ($now - (int) $window[0]));
    } else {
        $window[] = $now;
        $rates[$rate_key] = $window;
    }
    ftruncate($fp, 0);
    rewind($fp);
    fwrite($fp, json_encode($rates));
    flock($fp, LOCK_UN);
    fclose($fp);
    if ($rate_reject_after > 0) {
        header('Retry-After: ' . $rate_reject_after);
        asr_fail(429, 'rate_limited', true);
    }
}

// v9: read at most one byte past the cap, so a chunked or
// misdeclared body cannot grow memory without bound.
$audio = file_get_contents('php://input', false, null, 0, $audio_byte_cap + 1);
if ($audio === false || strlen($audio) < 27 || strlen($audio) > $audio_byte_cap) {
    asr_fail(400, 'bad_audio');
}
// v10: the magic bytes must match the declared format. A
// WAV header on Ogg bytes, or the reverse, is refused.
$duration = ($audio_format === 'ogg') ? asr_ogg_duration($audio) : asr_wav_duration($audio);
if ($duration === false) {
    asr_fail(400, 'bad_audio');
}
if ($duration > ASR_MAX_SECONDS) {
    asr_fail(400, 'audio_too_long');
}
$audio_mime = ($audio_format === 'ogg') ? 'audio/ogg' : 'audio/wav';

// v10: the temp file exists only for the Groq path, which
// uploads a file. The Gemini path takes the audio string
// directly. The file is written on first Groq use and
// deleted in all paths below.
$tmp = null;
function asr_tmp_file() {
    global $tmp, $audio;
    if ($tmp !== null) {
        return $tmp;
    }
    $path = tempnam(sys_get_temp_dir(), 'prognos-asr-');
    if ($path === false) {
        return false;
    }
    if (file_put_contents($path, $audio) === false) {
        @unlink($path);
        return false;
    }
    $tmp = $path;
    return $tmp;
}
function asr_tmp_cleanup() {
    global $tmp;
    if (is_string($tmp)) {
        @unlink($tmp);
    }
    $tmp = null;
}

// One Groq transcription call. $force_language is null for
// auto-detect, or a language code to force. Returns the HTTP code
// and the decoded reply.
function asr_groq($groq_key, $force_language, $timeout_ms)
{
    global $audio_format, $audio_mime;
    $tmp = asr_tmp_file();
    if ($tmp === false) {
        return array(500, null, false);
    }
    $ch = asr_curl_handle();
    asr_curl_common($ch, ASR_GROQ_URL, $timeout_ms);
    curl_setopt($ch, CURLOPT_HTTPHEADER, array('Authorization: Bearer ' . $groq_key));
    $fields = array(
        'file' => new CURLFile($tmp, $audio_mime, $audio_format === 'ogg' ? 'voice.ogg' : 'voice.wav'),
        'model' => 'whisper-large-v3-turbo',
        // v4: verbose_json, not json. Groq only returns the detected
        // language with verbose_json. With plain json the reply carries no
        // language, so the app never learned what was spoken and parsed
        // every turn in the Settings language. That broke French greetings.
        'response_format' => 'verbose_json',
        'temperature' => '0',
        // v6: full example commands, not a word list. Whisper follows
        // phrase shapes, so accented speech lands on real commands
        // instead of phonetic gibberish. v9 adds price questions,
        // chart requests, and Yoruba and Hausa number words for
        // common amounts.
        'prompt' => 'Prognos Labs voice trading. Buy twenty five dollars of Bitcoin up. '
            . 'Sell ten dollars of Ethereum down. Buy a coin on Ethereum. Trade on Bitcoin. '
            . 'How much is in my wallet? What is my balance? Show my positions. '
            . 'How much is Bitcoin? What is the price of Ethereum? Show me the Bitcoin chart. '
            . 'Elo lo wa ninu wallet mi? Elo ni Bitcoin? Elo lo nibe Bitcoin? Ba mi wo chart lori Bitcoin. '
            . 'Ra coin kan fun mi lori Ethereum. Ra Bitcoin ti dola marundinlogbon. '
            . 'marun, mewa, ogun, marundinlogbon, aadota, ogorun. '
            . 'Nawa ne a cikin wallet dina? Nawa ne Bitcoin? Nawa ne farashin Ethereum? '
            . 'Nuna min jadawalin Bitcoin. Sayi Bitcoin na dala ashirin da biyar. '
            . 'biyar, goma, ashirin, ashirin da biyar, hamsin, dari. '
            . 'Bitcoin, Ethereum, Solana, Dogecoin, BNB, USDT, dollars, buy, sell, up, down, '
            . 'yes, no, confirm, cancel, price, chart, market, wallet, balance.',
    );
    // v3: only send a language when the app gave one. Without it Groq
    // detects the spoken language itself and reports it back.
    if ($force_language !== null) {
        $fields['language'] = $force_language;
    }
    curl_setopt($ch, CURLOPT_POSTFIELDS, $fields);
    list($http_code, $response) = asr_curl_exec_capped($ch);
    $decoded = ($response !== false) ? json_decode($response, true) : null;
    return array($http_code, $decoded, $response);
}

// v8: one Gemini transcription call. The audio goes inline as
// base64 WAV. The prompt asks for a strict JSON reply carrying the
// transcript and the spoken language code, so the rest of this file
// (language mapping, retry logic, response shape) works unchanged.
// $force_language is null for auto-detect, or a language code the
// transcript must be read in. Returns the HTTP code, a decoded
// reply shaped like the Groq one (text, language) and the raw body.
function asr_gemini($gemini_key, $force_language, $timeout_ms)
{
    global $audio, $audio_mime, $gemini_model;
    $audio_b64 = base64_encode((string) $audio);
    $lang_line = ($force_language === null)
        ? 'Detect the spoken language yourself.'
        : 'The speaker is speaking the language with code "' . $force_language . '". Transcribe in that language.';
    // v9: price and chart examples plus Yoruba and Hausa number
    // words, kept short so unclear audio is not pushed toward a
    // command the speaker never said.
    $prompt = 'Transcribe this voice trading command exactly as spoken. '
        . 'Keep numbers and coin names as words the speaker used. '
        . 'Likely commands: Buy twenty five dollars of Bitcoin up. Sell ten dollars of Ethereum down. '
        . 'How much is in my wallet? How much is Bitcoin? What is the price of Ethereum? '
        . 'Show me the Bitcoin chart. Show my positions. '
        . 'Elo lo wa ninu wallet mi? Elo ni Bitcoin? Elo lo nibe Bitcoin? Ba mi wo chart lori Bitcoin. '
        . 'Ra coin kan fun mi lori Ethereum. Ra Bitcoin ti dola marundinlogbon. '
        . 'Yoruba numbers: marun 5, mewa 10, ogun 20, marundinlogbon 25, aadota 50, ogorun 100. '
        . 'Nawa ne a cikin wallet dina? Nawa ne Bitcoin? Nawa ne farashin Ethereum? '
        . 'Nuna min jadawalin Bitcoin. Sayi Bitcoin na dala ashirin da biyar. '
        . 'Hausa numbers: biyar 5, goma 10, ashirin 20, ashirin da biyar 25, hamsin 50, dari 100. '
        . 'Coin names: Bitcoin, Ethereum, Solana, Dogecoin, BNB, USDT. '
        . $lang_line . ' '
        . 'Reply with JSON only: {"text": "<transcript>", "language": "<code>"} '
        . 'where code is one of en, es, fr, pt, de, tr, ar, yo, ha, tl, zh. '
        . 'If the audio holds no speech, reply {"text": "", "language": ""}.';
    // v10: thinking off and a tight output cap. A
    // transcript plus a language code fits well inside 160
    // tokens, and reasoning tokens would only add decode
    // time before the answer. The thinking field goes only
    // to 2.5 family models: older models reject it, and a
    // guaranteed 400 would waste the primary call on every
    // request.
    $generation_config = array(
        'temperature' => 0,
        'responseMimeType' => 'application/json',
        'maxOutputTokens' => 160,
    );
    if (strpos($gemini_model, 'gemini-2.5') === 0) {
        $generation_config['thinkingConfig'] = array('thinkingBudget' => 0);
    }
    $body = json_encode(array(
        'contents' => array(array(
            'parts' => array(
                array('text' => $prompt),
                array('inline_data' => array('mime_type' => $audio_mime, 'data' => $audio_b64)),
            ),
        )),
        'generationConfig' => $generation_config,
    ));
    $ch = asr_curl_handle();
    asr_curl_common($ch, 'https://generativelanguage.googleapis.com/v1beta/models/' . $gemini_model . ':generateContent', $timeout_ms);
    curl_setopt($ch, CURLOPT_HTTPHEADER, array(
        'Content-Type: application/json',
        'x-goog-api-key: ' . $gemini_key,
    ));
    curl_setopt($ch, CURLOPT_POSTFIELDS, $body);
    list($http_code, $response) = asr_curl_exec_capped($ch);
    if ($response === false) {
        return array($http_code, null, false);
    }
    // v9: a reply with no candidates, a safety block, or no
    // readable JSON leaves $decoded null. The caller turns that
    // into a plain retryable failure. Provider text never
    // reaches the client.
    $decoded = null;
    $outer = json_decode($response, true);
    if (is_array($outer)) {
        $blocked = isset($outer['promptFeedback']['blockReason']);
        $inner_text = '';
        if (!$blocked && isset($outer['candidates'][0]['content']['parts']) && is_array($outer['candidates'][0]['content']['parts'])) {
            $finish = isset($outer['candidates'][0]['finishReason']) ? (string) $outer['candidates'][0]['finishReason'] : '';
            if ($finish !== 'SAFETY' && $finish !== 'PROHIBITED_CONTENT') {
                foreach ($outer['candidates'][0]['content']['parts'] as $part) {
                    if (isset($part['text'])) {
                        $inner_text .= (string) $part['text'];
                    }
                }
            }
        }
        $inner_text = trim($inner_text);
        // Strip a code fence if the model added one despite the
        // JSON mime type.
        if (strpos($inner_text, '```') === 0) {
            $inner_text = preg_replace('/^```[a-zA-Z]*\s*/', '', $inner_text);
            $inner_text = preg_replace('/\s*```$/', '', (string) $inner_text);
            $inner_text = trim((string) $inner_text);
        }
        $inner = ($inner_text !== '') ? json_decode($inner_text, true) : null;
        if (is_array($inner) && isset($inner['text'])) {
            $allowed_langs = array('en', 'es', 'fr', 'pt', 'de', 'tr', 'ar', 'yo', 'ha', 'tl', 'zh');
            $lang = isset($inner['language']) ? strtolower(trim((string) $inner['language'])) : '';
            // Normalize en-US style codes and full language
            // names such as filipino, then apply the same
            // allowlist as before. A name outside the map
            // stays unlisted and is dropped.
            $lang = str_replace('_', '-', $lang);
            if (strpos($lang, '-') !== false) {
                $lang = substr($lang, 0, strpos($lang, '-'));
            }
            $lang_names = array(
                'english' => 'en', 'spanish' => 'es', 'french' => 'fr',
                'portuguese' => 'pt', 'german' => 'de', 'turkish' => 'tr',
                'arabic' => 'ar', 'yoruba' => 'yo', 'hausa' => 'ha',
                'tagalog' => 'tl', 'filipino' => 'tl', 'chinese' => 'zh', 'mandarin' => 'zh',
            );
            if (isset($lang_names[$lang])) {
                $lang = $lang_names[$lang];
            }
            $decoded = array(
                'text' => (string) $inner['text'],
                'language' => in_array($lang, $allowed_langs, true) ? $lang : '',
            );
        }
    }
    return array($http_code, $decoded, $response);
}

// v10: one provider call with timing. Records upstream
// time and the provider that answered. Same return shape
// for both providers.
function asr_call_provider($provider, $force_language, $timeout_ms)
{
    global $groq_key, $gemini_key, $asr_upstream_ms, $asr_provider_used;
    $call_start = microtime(true);
    if ($provider === 'gemini') {
        $result = asr_gemini($gemini_key, $force_language, $timeout_ms);
    } else {
        $result = asr_groq($groq_key, $force_language, $timeout_ms);
    }
    $asr_upstream_ms += (int) round((microtime(true) - $call_start) * 1000);
    $asr_provider_used = $provider;
    return $result;
}

// v10: a call succeeded when it returned HTTP 200 with a
// readable transcript. Empty text counts as success only
// for the failover decision below, where clip length
// decides whether silence is plausible.
function asr_call_ok($result) {
    return $result[0] === 200 && is_array($result[1]) && isset($result[1]['text']);
}

// v10: provider dispatcher with one failover. The primary
// provider runs first inside its 4 second deadline. On a
// timeout, a provider error, a 429, or an empty transcript
// on a clip long enough to hold speech, the other provider
// runs once inside the remaining budget. Speculative calls
// fail over only on hard failures, never on empty text,
// because the app sends a normal call when a speculative
// transcript is unclear. The oversized reply code 599
// never fails over: the same clip would meet the same cap.
function asr_transcribe($force_language)
{
    global $asr_provider, $groq_key, $gemini_key, $duration, $speculative, $asr_failover, $asr_provider_used;
    // v10: the primary deadline depends on whether failover
    // can rescue a slow call. With the other provider keyed,
    // the primary gets 4 seconds and the failover call takes
    // the rest of the budget. Without a failover key, the
    // primary gets 6 seconds, because a slow success beats
    // a fast failure that drops the app to on-device hearing.
    // Staging on 2026-12-08 saw 2 of 6 Gemini calls pass
    // 4 seconds while the Groq key was empty.
    $other_key = ($asr_provider === 'gemini') ? $groq_key : $gemini_key;
    $primary_cap = ($other_key !== '') ? ASR_PROVIDER_TIMEOUT_MS : 6000;
    $budget = asr_call_budget_ms($primary_cap);
    if ($budget === 0) {
        return array(502, null, false);
    }
    $result = asr_call_provider($asr_provider, $force_language, $budget);
    if (asr_call_ok($result)) {
        $text = trim((string) $result[1]['text']);
        if ($text !== '') {
            return $result;
        }
        if ($speculative || $duration < 1.0) {
            return $result;
        }
    } elseif ($result[0] === 599) {
        return $result;
    }
    $other = ($asr_provider === 'gemini') ? 'groq' : 'gemini';
    $other_key = ($other === 'gemini') ? $gemini_key : $groq_key;
    if ($other_key === '') {
        return $result;
    }
    $budget = asr_call_budget_ms(ASR_PROVIDER_TIMEOUT_MS);
    if ($budget === 0) {
        return $result;
    }
    $asr_failover = true;
    $second = asr_call_provider($other, $force_language, $budget);
    if (asr_call_ok($second)) {
        return $second;
    }
    // Keep the first result when it at least carried a
    // readable empty transcript, so the caller can answer
    // empty instead of upstream. The timing provider names
    // the provider whose result is returned.
    if (asr_call_ok($result)) {
        $asr_provider_used = $asr_provider;
        return $result;
    }
    return $second;
}

// v6: does this transcript hold any trading word? Coin names and
// verbs survive in every supported language, so a transcript with
// none of them is almost certainly a mishearing.
function asr_has_trade_word($text, $verbs_only = false)
{
    // v7.1: $verbs_only checks English trade verbs alone, for the
    // disguised-English detection below.
    // v9: whole word matching with Unicode boundaries. The old
    // substring search matched up inside support and no inside
    // know, which weakened lost detection. Yoruba and Hausa
    // tokens stay whole words, so ra and ta match as spoken
    // words and not inside longer tokens.
    $words = $verbs_only
        ? array('buy', 'sell', 'trade', 'up', 'down', 'yes', 'no', 'confirm', 'cancel')
        : array('bitcoin', 'ethereum', 'solana', 'dogecoin', 'bnb', 'usdt',
            'buy', 'sell', 'trade', 'wallet', 'balance', 'position', 'market',
            'price', 'chart', 'show', 'dollar', 'dollars', 'up', 'down', 'yes', 'no', 'confirm', 'cancel',
            // v7: Yoruba and Hausa trade words and their common
            // mishearings, so a Yoruba command is not treated as lost.
            // v9 adds chart and price words: wo, farashi, nuna.
            'elo', 'nawa', 'lori', 'wale', 'walet', 'owo', 'kudi', 'sayi', 'ra', 'ta',
            'wo', 'farashi', 'nuna', 'jadawali', 'ninu', 'cikin');
    $quoted = array_map(function ($w) {
        return preg_quote($w, '/');
    }, $words);
    $pattern = '/(?<![\p{L}\p{N}])(?:' . implode('|', $quoted) . ')(?![\p{L}\p{N}])/iu';
    $matched = preg_match($pattern, $text);
    if ($matched === 1) {
        return true;
    }
    if ($matched === false) {
        // Bad UTF-8 can fail the Unicode match. Fall back to a
        // plain word scan so detection still runs.
        $lower = ' ' . strtolower($text) . ' ';
        foreach ($words as $w) {
            if (strpos($lower, ' ' . $w . ' ') !== false) {
                return true;
            }
        }
    }
    return false;
}

list($http_code, $decoded, $response) = asr_transcribe($auto_detect ? null : $language);

if ($response === false) {
    asr_tmp_cleanup();
    // 599 marks an oversized provider reply. Retrying the same
    // clip would meet the same reply, so it is not retryable.
    asr_fail(502, 'upstream', $http_code !== 599);
}
if ($http_code === 429) {
    asr_tmp_cleanup();
    header('Retry-After: 60');
    asr_fail(429, 'rate_limited', true);
}
if ($http_code !== 200) {
    asr_tmp_cleanup();
    asr_fail(502, 'upstream', true);
}
// v9: a 200 reply with no readable transcript, including a
// Gemini safety block or empty candidate list, is a plain
// retryable upstream failure. A readable reply with empty
// text means no speech was heard.
if (!is_array($decoded) || !isset($decoded['text'])) {
    asr_tmp_cleanup();
    asr_fail(502, 'upstream', true);
}
$text = trim((string) $decoded['text']);
if ($text === '') {
    asr_tmp_cleanup();
    asr_fail(502, 'empty', true);
}
// v9: cut on a character boundary, never inside a UTF-8
// sequence.
if (function_exists('mb_strlen') && mb_strlen($text, 'UTF-8') > 2000) {
    $text = mb_substr($text, 0, 2000, 'UTF-8');
} elseif (strlen($text) > 2000) {
    $text = substr($text, 0, 2000);
}

// v4: Groq returns the detected language as a NAME ("French"), not
// a code ("fr"). Map the name to the code before the allowlist check,
// or the check never matches and the language is silently dropped.
// A code that is already in the allowlist passes through unchanged;
// anything else is left out, and the app falls back to the language
// set in Settings.
$LANGUAGE_NAMES = array(
    'english' => 'en', 'spanish' => 'es', 'french' => 'fr',
    'portuguese' => 'pt', 'german' => 'de', 'turkish' => 'tr',
    'arabic' => 'ar', 'yoruba' => 'yo', 'hausa' => 'ha',
    'tagalog' => 'tl', 'filipino' => 'tl', 'chinese' => 'zh', 'mandarin' => 'zh',
);
$detected = (is_array($decoded) && isset($decoded['language'])) ? strtolower(trim((string) $decoded['language'])) : '';
// v9: accept en-US style codes before the allowlist check.
$detected = str_replace('_', '-', $detected);
if (strpos($detected, '-') !== false) {
    $detected = substr($detected, 0, strpos($detected, '-'));
}
if ($detected !== '' && isset($LANGUAGE_NAMES[$detected])) {
    $detected = $LANGUAGE_NAMES[$detected];
}

// v6: one retry when auto-detect looks lost: a language outside
// the allowlist, or a transcript with no trading word in it. The
// retry wins only when it finds a trading word, or when the first
// language was outside the allowlist and the retry produced text
// at all. A real command in another language keeps its first
// result untouched. v7: Yoruba, Hausa and Filipino retry in their
// own language, not English; every other lost case retries in
// English.
// v7.1: a detection in Portuguese, German, Turkish, Arabic,
// Chinese, Spanish or French whose text holds a coin name but no
// English trade verb is usually accented English in disguise (the
// "...lori Bitcoin" test came back as Portuguese). It retries in
// English too, and the retry wins on the same terms as below.
$lost_detection = !in_array($detected, $ALLOWED_LANGUAGES, true)
    || !asr_has_trade_word($text)
    || (in_array($detected, array('pt', 'de', 'tr', 'ar', 'zh', 'es', 'fr'), true)
        && !asr_has_trade_word($text, true));
// v10: one retry maximum, and only while the time budget
// allows. Past 2.5 seconds elapsed the first result stands,
// so a slow first call never doubles its own wait. The
// retry timeout is capped so the whole request stays under
// the 7 second server budget. Speculative calls skip the
// retry: the app sends a normal call when a speculative
// transcript is unclear. The retried flag in the reply
// means a second provider call ran, win or lose, so the
// app can skip its own retry and save quota.
$retried = false;
if (!$speculative && $auto_detect && $detected !== 'en' && $lost_detection && asr_elapsed_ms() < ASR_RETRY_DEADLINE_MS) {
    $retry_language = in_array($detected, array('yo', 'ha', 'tl'), true) ? $detected : 'en';
    $retry_timeout = asr_call_budget_ms(ASR_PROVIDER_TIMEOUT_MS);
    // The retry runs on the primary provider only. When a
    // failover already spent the second call, no retry runs.
    if ($retry_timeout >= 1500 && !$asr_failover) {
        $retried = true;
        list($retry_code, $retry_decoded, $retry_response) = asr_call_provider($asr_provider, $retry_language, $retry_timeout);
        if ($retry_code === 200 && is_array($retry_decoded) && isset($retry_decoded['text'])) {
            $retry_text = trim((string) $retry_decoded['text']);
            // The win test reads first call state on purpose:
            // the retry wins when it found an English trade
            // verb, or when the first call held no trade word,
            // or when the first language was outside the
            // allowlist.
            if ($retry_text !== ''
                && (asr_has_trade_word($retry_text, true)
                    || !asr_has_trade_word($text)
                    || !in_array($detected, $ALLOWED_LANGUAGES, true))) {
                $text = $retry_text;
                if (function_exists('mb_strlen') && mb_strlen($text, 'UTF-8') > 2000) {
                    $text = mb_substr($text, 0, 2000, 'UTF-8');
                } elseif (strlen($text) > 2000) {
                    $text = substr($text, 0, 2000);
                }
                // Prefer the language the retry actually
                // reported when it passes the allowlist. Fall
                // back to the forced retry language.
                $retry_detected = isset($retry_decoded['language']) ? strtolower(trim((string) $retry_decoded['language'])) : '';
                $retry_detected = str_replace('_', '-', $retry_detected);
                if (strpos($retry_detected, '-') !== false) {
                    $retry_detected = substr($retry_detected, 0, strpos($retry_detected, '-'));
                }
                if (isset($LANGUAGE_NAMES[$retry_detected])) {
                    $retry_detected = $LANGUAGE_NAMES[$retry_detected];
                }
                $detected = in_array($retry_detected, $ALLOWED_LANGUAGES, true) ? $retry_detected : $retry_language;
            }
        }
    }
}
asr_tmp_cleanup();

// v10: mechanical flags and timing. clean means the
// transcript is non-empty, the language passed the
// allowlist, and no retry ran. It never claims the intent
// is clear; the app parser decides that. Timing values are
// milliseconds and carry no audio or transcript content.
$clean = ($text !== '' && in_array($detected, $ALLOWED_LANGUAGES, true) && !$retried);
$total_ms = asr_elapsed_ms();
header('Server-Timing: asr;dur=' . $total_ms . ', upstream;dur=' . $asr_upstream_ms);
$out = array('ok' => true, 'text' => $text);
if ($detected !== '' && in_array($detected, $ALLOWED_LANGUAGES, true)) {
    $out['language'] = $detected;
}
if ($retried) {
    $out['retried'] = true;
}
$out['clean'] = $clean;
$out['retry'] = $retried;
$out['timing'] = array(
    'total_ms' => $total_ms,
    'upstream_ms' => $asr_upstream_ms,
    'provider' => $asr_provider_used,
    'failover' => $asr_failover,
);
if ($speculative) {
    $out['speculative'] = true;
}
echo json_encode($out, JSON_INVALID_UTF8_SUBSTITUTE);
