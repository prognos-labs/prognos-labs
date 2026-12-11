<?php
/*
 * Prognos trading fees, server side.
 *
 * This is a display and verification engine only. The fee a
 * user actually pays is set on the trading service broker
 * account, outside this code; no rate in this file changes
 * what is charged. Today that charge is a flat 3.5 percent
 * of the filled amount. This engine prices what the page
 * shows before a trade and records what each fill should
 * have cost, so a shown fee can be checked against the
 * charged fee.
 *
 * Two pricing models sit behind a double guard. The flat
 * model is 3.5 percent of the filled amount for every fill.
 * The formula model is rate times price times one minus
 * price times shares, for the side that takes liquidity
 * only; a maker fill is free under the formula model. The
 * formula fee may be displayed only when FEE_DISPLAY_MODEL
 * asks for it AND FEE_GATE_CONFIRMED records that the
 * trading service has confirmed the formula charge in
 * writing. With any other combination every quote returns
 * the true flat charge, so the page can never show a
 * formula fee while the flat fee is what lands.
 *
 * All maths runs in integer micro units (1 USDT is 1000000
 * micro, 1 share is 1000000 micro shares, a price of 0.54 is
 * 540000). Fees round half up to the nearest micro. A real
 * fee that rounds below 100 micro (0.0001 USDT) is charged
 * as 100 micro, so a charged fee is never lost to rounding.
 * Display text rounds half up to cents, except below one
 * cent where four places are shown so a real fee never
 * displays as 0.00.
 *
 * Every fill growth step writes one fees_ledger row holding
 * the expected fee under the active display model, both
 * model fees for audit, and the fee the trading service
 * reported for the fill when its reply carries one. A
 * reported fee that differs from the expected fee by more
 * than one cent is flagged on the row and logged. Rows are
 * keyed by the cumulative filled size and amount, so
 * reporting the same fill twice never records twice.
 * Recording is best effort: it runs after the order reply
 * is settled and must never change it.
 *
 * This file is included by api.php after points_lib.php. It
 * also runs on its own from the command line (tests), so
 * config loading and micro conversion have guarded fallbacks
 * below. All SQL uses prepared statements. No user facing
 * text in this file names the trading service, and no fee
 * maths is shown to users beyond the fee amount itself.
 */

/* ---------- config ---------- */

/* Load the shared config.php the same way points_config()
 * does, kept in a local static so no global is clobbered.
 * Used only when points_lib.php is not loaded. Returns an
 * array, possibly empty when no config file is present. */
function fee_standalone_config() {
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

/* One config value. Tests may pin $GLOBALS['FEE_CFG_OVERRIDE']
 * so a single process can run both models; production never
 * sets it and request input cannot reach it. When
 * points_lib.php is loaded its points_cfg() is reused, so
 * both libraries always read the same config file. */
function fee_cfg($key, $default = '') {
    if (isset($GLOBALS['FEE_CFG_OVERRIDE']) && is_array($GLOBALS['FEE_CFG_OVERRIDE'])
        && array_key_exists($key, $GLOBALS['FEE_CFG_OVERRIDE'])) {
        return $GLOBALS['FEE_CFG_OVERRIDE'][$key];
    }
    if (function_exists('points_cfg')) return points_cfg($key, $default);
    $cfg = fee_standalone_config();
    return isset($cfg[$key]) ? $cfg[$key] : $default;
}

/* True only when the config records that the trading
 * service has confirmed the formula charge. Accepts 1,
 * '1', true and 'true'; every other value, including a
 * missing key, reads as not confirmed. */
function fee_gate_confirmed() {
    $v = fee_cfg('FEE_GATE_CONFIRMED', 0);
    if ($v === true || $v === 1) return true;
    if (is_string($v)) {
        $s = strtolower(trim($v));
        return $s === '1' || $s === 'true';
    }
    return false;
}

/* The pricing model the page may display, after the double
 * guard. 'formula' needs both halves: FEE_DISPLAY_MODEL
 * asking for the formula (the older FEE_MODEL key reads as
 * the same request) and FEE_GATE_CONFIRMED recording the
 * trading service confirmation. Any other combination
 * displays 'flat', the charge that actually lands today,
 * so a formula fee can never be shown against a flat
 * charge. */
function fee_display_model() {
    $m = fee_cfg('FEE_DISPLAY_MODEL', null);
    if ($m === null) $m = fee_cfg('FEE_MODEL', 'flat');
    $wantsFormula = is_string($m) && strtolower(trim($m)) === 'formula';
    if ($wantsFormula && fee_gate_confirmed()) return 'formula';
    return 'flat';
}

/* The active display model, for callers that price a quote
 * or an expected fee. Same guarded value as
 * fee_display_model(). */
function fee_model() {
    return fee_display_model();
}

/* A basis point rate from config, clamped to a sane range.
 * A missing or unreadable value falls back to the default. */
function fee_rate_bp($key, $defaultBp) {
    $v = fee_cfg($key, $defaultBp);
    if (is_bool($v) || !is_numeric($v)) return (int) $defaultBp;
    $bp = (int) round((float) $v);
    if ($bp < 0) $bp = 0;
    if ($bp > 10000) $bp = 10000;
    return $bp;
}

function fee_flat_rate_bp() {
    return fee_rate_bp('FEE_FLAT_RATE_BP', 350);
}

/* Formula rate for a market category. Both categories price
 * at 500 basis points today; the split exists so short
 * windows can move on their own by config alone. */
function fee_formula_rate_bp($category) {
    if ($category === 'crypto_short') return fee_rate_bp('FEE_FORMULA_RATE_BP_SHORT', 500);
    return fee_rate_bp('FEE_FORMULA_RATE_BP_DEFAULT', 500);
}

/* Rate that applies under the active model for a category. */
function fee_active_rate_bp($category) {
    if (fee_model() === 'formula') return fee_formula_rate_bp($category);
    return fee_flat_rate_bp();
}

/* ---------- market category ---------- */

/* 'crypto_short' when the market title carries a short
 * window token (5M, 15M, 1H, 4H, 1D in either case, the
 * 5 minute and 15 minute forms, hourly, or daily up and
 * down phrasing), else 'default'. Matching uses word
 * boundaries so a token inside a longer word never counts.
 * Live window titles also name the window by its clock
 * range or its calendar day ("Up or Down - December 9,
 * 2:25AM-2:30AM ET"), so an up or down title carrying a
 * clock range, or a month and day, counts as a short
 * window too. Both categories price the same today; the
 * split only matters once the config rates move apart. */
function fee_category($marketTitle) {
    if (!is_string($marketTitle) || trim($marketTitle) === '') return 'default';
    $t = $marketTitle;
    if (preg_match('/\b(?:5|15)\s*M\b/i', $t)) return 'crypto_short';
    if (preg_match('/\b(?:1|4)\s*H\b/i', $t)) return 'crypto_short';
    if (preg_match('/\b1\s*D\b/i', $t)) return 'crypto_short';
    if (preg_match('/\b(?:5|15)[\s\-]*min(?:ute)?s?\b/i', $t)) return 'crypto_short';
    if (preg_match('/\b(?:1|4)[\s\-]*hours?\b/i', $t)) return 'crypto_short';
    if (preg_match('/\bhourly\b/i', $t)) return 'crypto_short';
    if (preg_match('/\bdaily\b/i', $t) && preg_match('/\bup\b|\bdown\b/i', $t)) return 'crypto_short';
    if (preg_match('/\bup or down\b/i', $t)) {
        if (preg_match('/\d{1,2}:\d{2}\s*(?:AM|PM)?\s*-\s*\d{1,2}:\d{2}/i', $t)) return 'crypto_short';
        if (preg_match('/\b(?:january|february|march|april|may|june|july|august|september|october|november|december)\s+\d{1,2}\b/i', $t)) return 'crypto_short';
    }
    return 'default';
}

/* ---------- micro helpers ---------- */

/* Decimal value to integer micro units. Reuses the points
 * converter when it is loaded so both libraries round the
 * same way; the fallback mirrors it for standalone use.
 * Returns null for bad input and negative amounts. */
function fee_to_micro($v) {
    if (function_exists('points_to_micro')) return points_to_micro($v);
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
function fee_micro_to_decimal($micro) {
    $micro = (int) $micro;
    $sign = '';
    if ($micro < 0) { $sign = '-'; $micro = -$micro; }
    return $sign . intdiv($micro, 1000000) . '.' . str_pad((string) ($micro % 1000000), 6, '0', STR_PAD_LEFT);
}

/* Micro units to a short decimal string: 6 places trimmed
 * of trailing zeros, keeping at least $minDecimals places.
 * Used for quote replies, never for storage. */
function fee_micro_to_short($micro, $minDecimals = 0) {
    $s = fee_micro_to_decimal($micro);
    $neg = false;
    if ($s !== '' && $s[0] === '-') { $neg = true; $s = substr($s, 1); }
    $parts = explode('.', $s);
    $frac = isset($parts[1]) ? rtrim($parts[1], '0') : '';
    while (strlen($frac) < $minDecimals) $frac .= '0';
    $out = $parts[0] . ($frac !== '' ? '.' . $frac : '');
    return $neg ? '-' . $out : $out;
}

/* A book price (string, int or float) to price micro units,
 * or 0 when unreadable. Book prices carry at most 6 places,
 * so float rounding at this scale is exact. */
function fee_price_micro($v) {
    if (is_int($v)) $n = (float) $v;
    elseif (is_float($v)) $n = $v;
    elseif (is_string($v) && is_numeric(trim($v))) $n = (float) trim($v);
    else return 0;
    if (!is_finite($n) || $n <= 0) return 0;
    $micro = (int) round($n * 1000000);
    if ($micro < 0) return 0;
    if ($micro > 1000000) return 1000000;
    return $micro;
}

/* Incremental price in micro units from an amount delta and
 * a size delta: round(amount * 1000000 / size) half up, in
 * integer steps so large fills stay exact. Returns 0 when
 * either delta is not positive. */
function fee_price_from_deltas($amountMicro, $sizeMicro) {
    $amountMicro = (int) $amountMicro;
    $sizeMicro = (int) $sizeMicro;
    if ($amountMicro <= 0 || $sizeMicro <= 0) return 0;
    if ($sizeMicro > 9000000000000) {
        /* Past this size the remainder product below could
         * overflow a 64 bit int. A float price at 6 places
         * is still exact enough to price the fee. */
        return (int) round(((float) $amountMicro / (float) $sizeMicro) * 1000000);
    }
    $q = intdiv($amountMicro, $sizeMicro);
    /* A price of 10 or more cannot come from a real fill on
     * these markets. Cap it: the formula model already pays
     * nothing at or above 1, and the flat model charges on
     * the amount delta itself. */
    if ($q >= 10) return 10000000;
    $r = $amountMicro - $q * $sizeMicro;
    $scaled = $r * 1000000;
    $add = intdiv($scaled, $sizeMicro);
    $rem = $scaled - $add * $sizeMicro;
    if ($rem * 2 >= $sizeMicro) $add++;
    return $q * 1000000 + $add;
}

/* floor(amount * 1000000 / price) in micro shares, integer
 * steps only. Returns 0 for a non positive price. */
function fee_shares_for_amount($amountMicro, $priceMicro) {
    $amountMicro = (int) $amountMicro;
    $priceMicro = (int) $priceMicro;
    if ($amountMicro <= 0 || $priceMicro <= 0) return 0;
    $q = intdiv($amountMicro, $priceMicro);
    $r = $amountMicro - $q * $priceMicro;
    return $q * 1000000 + intdiv($r * 1000000, $priceMicro);
}

/* round(price * shares / 1000000) in micro USDT, half up.
 * Splitting the share count keeps every product inside a
 * 64 bit int for any price at or below 1. */
function fee_amount_for_shares($priceMicro, $sharesMicro) {
    $priceMicro = (int) $priceMicro;
    $sharesMicro = (int) $sharesMicro;
    if ($priceMicro <= 0 || $sharesMicro <= 0) return 0;
    if ($priceMicro > 1000000) {
        return (int) round(((float) $priceMicro * (float) $sharesMicro) / 1000000);
    }
    $hi = intdiv($sharesMicro, 1000000);
    $lo = $sharesMicro - $hi * 1000000;
    $whole = $priceMicro * $hi;
    $fracNum = $priceMicro * $lo;
    $frac = intdiv($fracNum, 1000000);
    $rem = $fracNum - $frac * 1000000;
    if ($rem * 2 >= 1000000) $frac++;
    return $whole + $frac;
}

/* ---------- exact fee maths ---------- */

/* Big integer helpers on base 1000000 limbs, little endian.
 * The fee numerator (rate times price times one minus price
 * times shares) passes 64 bits on large fills, and neither
 * bcmath nor gmp can be assumed on the host, so the product
 * and the division run limb by limb. Every intermediate
 * stays far inside a 64 bit int. */
function fee_big_from_int($n) {
    $n = (int) $n;
    if ($n <= 0) return array(0);
    $limbs = array();
    while ($n > 0) {
        $limbs[] = $n % 1000000;
        $n = intdiv($n, 1000000);
    }
    return $limbs;
}

function fee_big_mul($a, $b) {
    if ((count($a) === 1 && $a[0] === 0) || (count($b) === 1 && $b[0] === 0)) return array(0);
    $out = array_fill(0, count($a) + count($b), 0);
    foreach ($a as $i => $av) {
        if ($av === 0) continue;
        $carry = 0;
        foreach ($b as $j => $bv) {
            $cur = $out[$i + $j] + $av * $bv + $carry;
            $out[$i + $j] = $cur % 1000000;
            $carry = intdiv($cur, 1000000);
        }
        $k = $i + count($b);
        while ($carry > 0) {
            $cur = $out[$k] + $carry;
            $out[$k] = $cur % 1000000;
            $carry = intdiv($cur, 1000000);
            $k++;
        }
    }
    while (count($out) > 1 && $out[count($out) - 1] === 0) array_pop($out);
    return $out;
}

function fee_big_add_int($a, $n) {
    $n = (int) $n;
    $i = 0;
    while ($n > 0) {
        if (!isset($a[$i])) $a[$i] = 0;
        $cur = $a[$i] + ($n % 1000000);
        $a[$i] = $cur % 1000000;
        $n = intdiv($n, 1000000) + intdiv($cur, 1000000);
        $i++;
    }
    return $a;
}

/* Divide by a small int (at most 100000000) limb by limb.
 * The running value stays below 10^14, well inside 64 bits.
 * Returns the quotient limbs; the remainder is discarded
 * because callers add half the divisor first. */
function fee_big_div_small($a, $d) {
    $d = (int) $d;
    if ($d <= 0) return array(0);
    $out = array_fill(0, count($a), 0);
    $rem = 0;
    for ($i = count($a) - 1; $i >= 0; $i--) {
        $cur = $rem * 1000000 + $a[$i];
        $out[$i] = intdiv($cur, $d);
        $rem = $cur - $out[$i] * $d;
    }
    while (count($out) > 1 && $out[count($out) - 1] === 0) array_pop($out);
    return $out;
}

function fee_big_to_int($a) {
    $n = 0;
    for ($i = count($a) - 1; $i >= 0; $i--) {
        $n = $n * 1000000 + $a[$i];
    }
    return $n;
}

/* round(a * b / 10^16) half up for non negative ints a and
 * b. The divisor splits into two 10^8 steps after half the
 * divisor is added, which is exactly half up rounding. */
function fee_mul_div_1e16($a, $b) {
    $a = (int) $a;
    $b = (int) $b;
    if ($a <= 0 || $b <= 0) return 0;
    $n = fee_big_mul(fee_big_from_int($a), fee_big_from_int($b));
    $n = fee_big_add_int($n, 5000000000000000);
    $n = fee_big_div_small($n, 100000000);
    $n = fee_big_div_small($n, 100000000);
    return fee_big_to_int($n);
}

/* round(a * b / 10^10) half up, same method with two 10^5
 * steps. */
function fee_mul_div_1e10($a, $b) {
    $a = (int) $a;
    $b = (int) $b;
    if ($a <= 0 || $b <= 0) return 0;
    $n = fee_big_mul(fee_big_from_int($a), fee_big_from_int($b));
    $n = fee_big_add_int($n, 5000000000);
    $n = fee_big_div_small($n, 100000);
    $n = fee_big_div_small($n, 100000);
    return fee_big_to_int($n);
}

/* Fee in micro USDT for one fill slice.
 *
 * Formula model: a maker pays nothing. A taker pays
 * rate * p * (1 - p) * shares, rounded half up to the
 * nearest micro. A price at or outside 0 and 1 pays
 * nothing, since no real fill can print there.
 *
 * Flat model: rate * p * shares for taker and maker alike,
 * which is the flat rate on the filled amount. The price
 * range check does not apply here; the amount itself is
 * what is charged on.
 *
 * A computed fee above zero that rounds below 100 micro is
 * charged as 100 micro. A zero size or zero price pays
 * nothing under either model. */
function fee_compute($model, $rateBp, $priceMicro, $sharesMicro, $isTaker) {
    $rateBp = (int) $rateBp;
    $priceMicro = (int) $priceMicro;
    $sharesMicro = (int) $sharesMicro;
    if ($rateBp <= 0 || $priceMicro <= 0 || $sharesMicro <= 0) return 0;
    if ($model === 'formula') {
        if (!$isTaker) return 0;
        if ($priceMicro >= 1000000) return 0;
        /* rate * p * (1 - p) * shares in micro units is
         * rateBp * price * (1000000 - price) * shares over
         * 10^16. The first three factors fit one int. */
        $a = $rateBp * $priceMicro * (1000000 - $priceMicro);
        $fee = fee_mul_div_1e16($a, $sharesMicro);
    } else {
        /* rate * p * shares in micro units is
         * rateBp * price * shares over 10^10. The product
         * runs limb by limb so an out of range price still
         * charges on its amount instead of overflowing. */
        $n = fee_big_mul(fee_big_from_int($rateBp), fee_big_from_int($priceMicro));
        $n = fee_big_mul($n, fee_big_from_int($sharesMicro));
        $n = fee_big_add_int($n, 5000000000);
        $n = fee_big_div_small($n, 100000);
        $n = fee_big_div_small($n, 100000);
        $fee = fee_big_to_int($n);
    }
    if ($fee < 100) return 100;
    return $fee;
}

/* Flat fee in micro USDT on a filled amount in micro USDT,
 * rounded half up. Split division keeps it exact at any
 * amount the order caps allow. */
function fee_flat_for_amount($amountMicro) {
    $amountMicro = (int) $amountMicro;
    if ($amountMicro <= 0) return 0;
    $rateBp = fee_flat_rate_bp();
    if ($rateBp <= 0) return 0;
    $q = intdiv($amountMicro, 10000);
    $r = $amountMicro - $q * 10000;
    $fee = $q * $rateBp + intdiv($r * $rateBp + 5000, 10000);
    if ($fee < 100) return 100;
    return $fee;
}

/* Plain display text for a fee in micro USDT, without a
 * currency sign: "0.18" at a cent or more (half up to
 * cents), four places trimmed below one cent so a real fee
 * never shows as 0.00, and "0.00" for no fee. Below one
 * cent the four place value rounds half up but stays below
 * one cent, so 9999 micro shows 0.0099 and the cent form
 * starts at exactly 10000 micro. A fee below one cent
 * therefore never displays as a full cent. */
function fee_display($feeMicro) {
    $feeMicro = (int) $feeMicro;
    if ($feeMicro <= 0) return '0.00';
    if ($feeMicro >= 10000) {
        $cents = intdiv($feeMicro + 5000, 10000);
        return intdiv($cents, 100) . '.' . str_pad((string) ($cents % 100), 2, '0', STR_PAD_LEFT);
    }
    $units = intdiv($feeMicro + 50, 100);
    if ($units > 99) $units = 99;
    if ($units <= 0) $units = 1;
    $frac = str_pad((string) ($units % 10000), 4, '0', STR_PAD_LEFT);
    $frac = rtrim($frac, '0');
    while (strlen($frac) < 2) $frac .= '0';
    return intdiv($units, 10000) . '.' . $frac;
}

/* ---------- quote ---------- */

/* Pure fee quote for one intended order. Prices and sizes
 * arrive in micro units; $bestAskMicro and $bestBidMicro
 * are 0 when the book side is empty. Returns price_micro,
 * shares_micro, is_taker, fee_micro, fee_display,
 * display_model, rate_bp and category. The fee follows
 * the guarded display model: without the trading service
 * confirmation on record it is always the flat charge.
 *
 * A market buy prices at the best ask plus one tick, capped
 * at 0.99, and floors the share count from the amount. A
 * market sell prices at the best bid minus one tick, floored
 * at 0.01. Both take liquidity. A limit buy takes only when
 * its price reaches the best ask; a limit sell takes only
 * when its price reaches the best bid. This mirrors the
 * conversion the order path applies to market orders. */
function fee_quote_compute($side, $mode, $priceMicro, $sharesMicro, $amountMicro, $bestAskMicro, $bestBidMicro, $category) {
    $side = strtoupper(trim((string) $side));
    if ($side !== 'SELL') $side = 'BUY';
    $mode = strtolower(trim((string) $mode));
    if ($mode !== 'limit') $mode = 'market';
    $priceMicro = max(0, (int) $priceMicro);
    $sharesMicro = max(0, (int) $sharesMicro);
    $amountMicro = max(0, (int) $amountMicro);
    $bestAskMicro = max(0, (int) $bestAskMicro);
    $bestBidMicro = max(0, (int) $bestBidMicro);
    if ($category !== 'crypto_short') $category = 'default';
    $model = fee_model();
    $rateBp = fee_active_rate_bp($category);
    $isTaker = false;
    $price = 0;
    $shares = 0;
    if ($mode === 'market' && $side === 'BUY') {
        $isTaker = true;
        if ($bestAskMicro > 0) {
            $price = min(990000, $bestAskMicro + 10000);
            if ($amountMicro > 0) $shares = fee_shares_for_amount($amountMicro, $price);
            else $shares = $sharesMicro;
        }
    } elseif ($mode === 'market' && $side === 'SELL') {
        $isTaker = true;
        if ($bestBidMicro > 0) {
            $price = max(10000, $bestBidMicro - 10000);
            if ($sharesMicro > 0) $shares = $sharesMicro;
            elseif ($amountMicro > 0) $shares = fee_shares_for_amount($amountMicro, $price);
        }
    } elseif ($side === 'BUY') {
        $price = $priceMicro;
        $isTaker = $bestAskMicro > 0 && $price >= $bestAskMicro;
        if ($sharesMicro > 0) $shares = $sharesMicro;
        elseif ($amountMicro > 0 && $price > 0) $shares = fee_shares_for_amount($amountMicro, $price);
    } else {
        $price = $priceMicro;
        $isTaker = $bestBidMicro > 0 && $price > 0 && $price <= $bestBidMicro;
        if ($sharesMicro > 0) $shares = $sharesMicro;
        elseif ($amountMicro > 0 && $price > 0) $shares = fee_shares_for_amount($amountMicro, $price);
    }
    $fee = ($price > 0 && $shares > 0) ? fee_compute($model, $rateBp, $price, $shares, $isTaker) : 0;
    return array(
        'price_micro' => $price,
        'shares_micro' => $shares,
        'is_taker' => $isTaker,
        'fee_micro' => $fee,
        'fee_display' => fee_display($fee),
        'display_model' => $model,
        'rate_bp' => $rateBp,
        'category' => $category,
    );
}

/* ---------- classification ---------- */

/* One classification source value from the fixed set the
 * ledger records: broker_flag, reconcile_type, order_path,
 * assumed_taker or assumed_maker. Older callers pass
 * order, order_type or book for an order path decision;
 * those read as order_path. Any other value also reads as
 * order_path, so a stored source always names one of the
 * five signals that can decide a classification. */
function fee_normalize_classification_source($source) {
    $s = is_string($source) ? strtolower(trim($source)) : '';
    if ($s === 'broker_flag') return 'broker_flag';
    if ($s === 'reconcile_type') return 'reconcile_type';
    if ($s === 'assumed_taker') return 'assumed_taker';
    if ($s === 'assumed_maker') return 'assumed_maker';
    return 'order_path';
}

/* Precedence rank of a classification source. An explicit
 * broker signal (broker_flag) ranks highest because it
 * reports the liquidity the fill actually took. Book based
 * order path calls (order_path, assumed_taker and
 * assumed_maker) rank next because they were derived with
 * the book or its absence known at order time. A
 * reconcile guess from order type alone (reconcile_type)
 * ranks lowest because it never saw the book or a broker
 * signal. Higher rank wins when fee_on_fill picks the
 * effective classification for a growth row. */
function fee_classification_precedence($source) {
    $s = fee_normalize_classification_source($source);
    if ($s === 'broker_flag') return 3;
    if ($s === 'reconcile_type') return 1;
    return 2;
}

/* Maker or taker for a resting limit order, from the book
 * read at order time. Returns array(is_taker, source). A
 * readable book decides by price: a buy at or above the
 * best ask takes, a sell at or below the best bid takes,
 * and the source is order_path. An unreadable book fails
 * safe by display model. Under the formula model it counts
 * as taker (assumed_taker), so the ledger can never record
 * a zero maker fee against a real taker charge. Under the
 * flat model it counts as maker (assumed_maker), which is
 * harmless there because the flat maker fee equals the
 * flat taker fee. The fee quote path is stricter and fails
 * closed on an unreadable book; this helper only serves
 * the order path, where the order itself still proceeds. */
function fee_limit_classification($side, $priceMicro, $bestAskMicro, $bestBidMicro, $bookOk) {
    if (!$bookOk) {
        if (fee_display_model() === 'formula') {
            return array('is_taker' => true, 'source' => 'assumed_taker');
        }
        return array('is_taker' => false, 'source' => 'assumed_maker');
    }
    $side = strtoupper(trim((string) $side));
    $priceMicro = max(0, (int) $priceMicro);
    $bestAskMicro = max(0, (int) $bestAskMicro);
    $bestBidMicro = max(0, (int) $bestBidMicro);
    if ($side === 'SELL') {
        $isTaker = $bestBidMicro > 0 && $priceMicro > 0 && $priceMicro <= $bestBidMicro;
    } else {
        $isTaker = $bestAskMicro > 0 && $priceMicro >= $bestAskMicro;
    }
    return array('is_taker' => $isTaker, 'source' => 'order_path');
}

/* Explicit maker or taker signal in a trading service
 * order reply, as true for taker, false for maker, or null
 * when the reply carries no readable signal. The probed
 * keys are is_maker, maker, is_taker, taker, liquidity and
 * maker_flag, read at any nesting level in that order; the
 * first readable signal wins. Boolean, 1 and 0, true and
 * false, yes and no, and maker and taker word values all
 * read, with the key setting the polarity for the boolean
 * forms. A key carrying an unreadable value is skipped, so
 * a later key can still decide. */
function fee_broker_signal_is_taker($dec) {
    if (!is_array($dec) || empty($dec)) return null;
    $flat = fee_flatten_keys($dec);
    $keys = array(
        'is_maker' => 'maker',
        'maker' => 'maker',
        'is_taker' => 'taker',
        'taker' => 'taker',
        'liquidity' => 'liquidity',
        'maker_flag' => 'maker',
    );
    foreach ($keys as $k => $polarity) {
        if (!array_key_exists($k, $flat)) continue;
        $v = $flat[$k];
        if (is_bool($v)) {
            if ($polarity === 'maker') return !$v;
            if ($polarity === 'taker') return $v;
            continue;
        }
        if (is_int($v) || is_float($v)) {
            if ((float) $v === 1.0) {
                if ($polarity === 'maker') return false;
                if ($polarity === 'taker') return true;
            } elseif ((float) $v === 0.0) {
                if ($polarity === 'maker') return true;
                if ($polarity === 'taker') return false;
            }
            continue;
        }
        if (!is_string($v)) continue;
        $s = strtolower(trim($v));
        if ($s === 'maker' || $s === 'm') return false;
        if ($s === 'taker' || $s === 't') return true;
        if ($polarity === 'liquidity') {
            if (strpos($s, 'maker') !== false) return false;
            if (strpos($s, 'taker') !== false) return true;
            continue;
        }
        if ($s === 'true' || $s === '1' || $s === 'yes' || $s === 'y') {
            return $polarity === 'taker';
        }
        if ($s === 'false' || $s === '0' || $s === 'no' || $s === 'n') {
            return $polarity === 'maker';
        }
    }
    return null;
}

/* ---------- database ---------- */

/* Create the fees_ledger table when missing. MySQL in
 * production, SQLite in tests, same logical schema either
 * way. The unique key on fill plus cumulative size and
 * cumulative amount is the replay guard: a replay reports
 * the same cumulative pair and writes nothing, while a
 * growth step in size, in amount, or in both writes one
 * row. An amount only correction at the same size still
 * records, which a size only marker would block. */
function fee_ensure_tables($pdo) {
    $driver = $pdo->getAttribute(PDO::ATTR_DRIVER_NAME);
    if ($driver === 'sqlite') {
        $ddl = array(
            'CREATE TABLE IF NOT EXISTS fees_ledger ('
            . 'id INTEGER PRIMARY KEY AUTOINCREMENT, '
            . 'wallet TEXT NOT NULL, fill_id INTEGER NOT NULL, client_order_id TEXT NOT NULL, '
            . 'display_model TEXT NOT NULL, category TEXT NOT NULL, rate_bp INTEGER NOT NULL, '
            . 'is_taker INTEGER NOT NULL DEFAULT 0, classification_source TEXT, '
            . 'price DECIMAL(12,6) NOT NULL DEFAULT 0, '
            . 'size_delta DECIMAL(24,6) NOT NULL DEFAULT 0, amount_delta DECIMAL(24,6) NOT NULL DEFAULT 0, '
            . 'cum_size_micro INTEGER NOT NULL DEFAULT 0, cum_amount_micro INTEGER NOT NULL DEFAULT 0, '
            . 'expected_fee_micro INTEGER NOT NULL DEFAULT 0, formula_fee_micro INTEGER NOT NULL DEFAULT 0, '
            . 'flat_fee_micro INTEGER NOT NULL DEFAULT 0, '
            . 'broker_fee_micro INTEGER, broker_fee_cum_micro INTEGER, fee_match INTEGER, '
            . 'created_at INTEGER NOT NULL, '
            . 'UNIQUE (fill_id, cum_size_micro, cum_amount_micro))',
            'CREATE INDEX IF NOT EXISTS idx_fees_wallet ON fees_ledger (wallet, created_at)',
            'CREATE INDEX IF NOT EXISTS idx_fees_fill ON fees_ledger (fill_id)',
        );
    } else {
        $ddl = array(
            'CREATE TABLE IF NOT EXISTS fees_ledger ('
            . 'id BIGINT PRIMARY KEY AUTO_INCREMENT, '
            . 'wallet VARCHAR(64) NOT NULL, fill_id BIGINT NOT NULL, client_order_id VARCHAR(64) NOT NULL, '
            . 'display_model VARCHAR(16) NOT NULL, category VARCHAR(32) NOT NULL, rate_bp INT NOT NULL, '
            . 'is_taker TINYINT NOT NULL DEFAULT 0, classification_source VARCHAR(32) NULL, '
            . 'price DECIMAL(12,6) NOT NULL DEFAULT 0, '
            . 'size_delta DECIMAL(24,6) NOT NULL DEFAULT 0, amount_delta DECIMAL(24,6) NOT NULL DEFAULT 0, '
            . 'cum_size_micro BIGINT NOT NULL DEFAULT 0, cum_amount_micro BIGINT NOT NULL DEFAULT 0, '
            . 'expected_fee_micro BIGINT NOT NULL DEFAULT 0, formula_fee_micro BIGINT NOT NULL DEFAULT 0, '
            . 'flat_fee_micro BIGINT NOT NULL DEFAULT 0, '
            . 'broker_fee_micro BIGINT NULL, broker_fee_cum_micro BIGINT NULL, fee_match TINYINT NULL, '
            . 'created_at BIGINT NOT NULL, '
            . 'UNIQUE KEY uq_fee_step (fill_id, cum_size_micro, cum_amount_micro), KEY idx_wallet (wallet, created_at), KEY idx_fill (fill_id)'
            . ') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4',
        );
    }
    foreach ($ddl as $sql) $pdo->exec($sql);
}

/* Shared PDO connection. Reuses points_db() when points_lib
 * is loaded so fee rows land beside the fills they price.
 * Standalone, the DSN override through PROGNOS_FEE_DSN or
 * PROGNOS_POINTS_DSN lets tests run on SQLite, and
 * production reads config.php exactly like points_db(). */
function fee_db() {
    if (function_exists('points_db')) {
        $pdo = points_db();
        fee_ensure_tables($pdo);
        return $pdo;
    }
    if (isset($GLOBALS['FEE_PDO']) && $GLOBALS['FEE_PDO'] instanceof PDO) {
        return $GLOBALS['FEE_PDO'];
    }
    $dsn = getenv('PROGNOS_FEE_DSN');
    if (!is_string($dsn) || $dsn === '') $dsn = getenv('PROGNOS_POINTS_DSN');
    $user = '';
    $pass = '';
    if (is_string($dsn) && $dsn !== '') {
        $eu = getenv('PROGNOS_POINTS_USER');
        $ep = getenv('PROGNOS_POINTS_PASS');
        $user = is_string($eu) ? $eu : (string) fee_cfg('DB_USER', '');
        $pass = is_string($ep) ? $ep : (string) fee_cfg('DB_PASS', '');
    } else {
        $dsn = (string) fee_cfg('DB_DSN', '');
        $user = (string) fee_cfg('DB_USER', '');
        $pass = (string) fee_cfg('DB_PASS', '');
        if ($dsn === '') {
            $dsn = 'mysql:host=' . fee_cfg('DB_HOST', 'localhost')
                . ';dbname=' . fee_cfg('DB_NAME', '') . ';charset=utf8mb4';
        }
    }
    try {
        $pdo = new PDO($dsn, $user, $pass);
        $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
        $pdo->setAttribute(PDO::ATTR_DEFAULT_FETCH_MODE, PDO::FETCH_ASSOC);
        if ($pdo->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql') {
            $pdo->setAttribute(PDO::ATTR_EMULATE_PREPARES, false);
        }
        if (function_exists('points_ensure_tables')) points_ensure_tables($pdo);
        fee_ensure_tables($pdo);
    } catch (Throwable $e) {
        error_log('fee: database unavailable');
        throw new RuntimeException('fee database unavailable');
    }
    $GLOBALS['FEE_PDO'] = $pdo;
    return $pdo;
}

function fee_now() {
    if (function_exists('points_now')) return points_now();
    if (isset($GLOBALS['POINTS_NOW']) && is_numeric($GLOBALS['POINTS_NOW'])) {
        return (int) $GLOBALS['POINTS_NOW'];
    }
    return time();
}

function fee_wallet_norm($wallet) {
    if (function_exists('points_wallet_norm')) return points_wallet_norm($wallet);
    return strtolower(trim((string) $wallet));
}

function fee_clean_cid($v) {
    if (function_exists('points_clean_cid')) return points_clean_cid(is_string($v) ? $v : null);
    if (!is_string($v) || $v === '' || strlen($v) > 64) return null;
    if (!preg_match('/^[A-Za-z0-9_\-]+$/', $v)) return null;
    return $v;
}

/* ---------- trading service fee parsing ---------- */

/* Breadth first walk collecting the first scalar seen for
 * each lowercased key, so shallow order fields win over
 * nested copies. Mirrors the points fill parser; kept here
 * so the fee library still parses on its own. */
function fee_flatten_keys($node, $maxDepth = 5) {
    if (function_exists('points_flatten_keys')) return points_flatten_keys($node, $maxDepth);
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

/* The fee the trading service reported for an order, in
 * micro USDT, or null when the reply carries no fee field.
 * The reply shape is not fully documented, so fee fields
 * are probed by exact name at any nesting level. Only
 * specific compound fee names match: a bare fee or
 * commission field is too ambiguous to trust, since it can
 * name a rate, a rebate or an unrelated charge, and a rate
 * field never matches. Values read as USDT decimals, the
 * same unit order amounts use. The reported fee is the
 * cumulative fee for the order, matching how filled size
 * and amount report cumulatively. fee_on_fill applies
 * plausibility bounds to the parsed value before trusting
 * it. */
function fee_parse_broker_fee_micro($dec) {
    if (!is_array($dec) || empty($dec)) return null;
    $flat = fee_flatten_keys($dec);
    foreach (array('trading_fee', 'trade_fee', 'fee_amount', 'total_fee', 'broker_fee', 'fee_usdt', 'fee_usd', 'order_fee', 'fill_fee') as $k) {
        if (!isset($flat[$k])) continue;
        $v = $flat[$k];
        if (is_bool($v) || is_array($v)) continue;
        if (is_int($v) || is_float($v)) {
            if (!is_finite((float) $v) || $v < 0) continue;
            return (int) round((float) $v * 1000000);
        }
        if (is_string($v)) {
            $micro = fee_to_micro(trim($v));
            if ($micro !== null) return $micro;
        }
    }
    return null;
}

/* ---------- fill recording ---------- */

/* Record the expected fee for the newest growth of one
 * fill and verify it against the fee the trading service
 * reported. Reads the fills row, compares its cumulative
 * size and amount with the last fees_ledger row for that
 * fill, and writes one row for the growth at the
 * incremental price (amount delta over size delta). The
 * expected fee follows the guarded display model; both
 * model fees are stored for audit.
 *
 * $brokerFeeCumMicro is the cumulative fee the trading
 * service reported for the order, parsed by
 * fee_parse_broker_fee_micro(), or null when its reply
 * carries no fee field. fee_match is 1 when a reported
 * fee is present and its cumulative total equals the
 * cumulative expected fee within one cent, 0 when present
 * and different, and null when absent. A mismatch logs a
 * 'prognos fee mismatch' line for follow up. Verification
 * never blocks or alters the order reply: the charge is
 * set outside this code, and this ledger only proves
 * whether the shown fee matched it.
 *
 * The effective classification for a growth row is the
 * highest precedence classification among the stored rows
 * for the fill and the incoming call: broker_flag outranks
 * the book based order path sources, which outrank
 * reconcile_type. An incoming call that outranks every
 * stored row prices the new row with its own maker or
 * taker call and source, so an early reconcile guess for
 * a resting limit never outranks a later authoritative
 * signal. Earlier rows keep their recorded values as the
 * audit trail, and the cumulative expected fee behind
 * fee_match sums the rows exactly as recorded. A reported
 * cumulative fee is trusted only inside plausibility
 * bounds, from zero up to the cumulative filled amount;
 * when the fill carries size without an amount, the bound
 * is the cumulative effective amount across every row of
 * the fill plus the current step. A value outside that
 * range reads as absent and logs a probe rejection.
 *
 * Best effort only: every failure is logged and swallowed,
 * so this can run inside the order lock without ever
 * changing the order reply. Idempotent: the same cumulative
 * state writes nothing, and the unique key backs that up.
 * Returns true when a row was written. */
function fee_on_fill($wallet, $cid, $isTaker, $marketTitle, $classificationSource = 'order_path', $brokerFeeCumMicro = null) {
    try {
        $wallet = fee_wallet_norm($wallet);
        $cid = fee_clean_cid($cid);
        if ($wallet === '' || $cid === null) return false;
        $isTaker = $isTaker ? 1 : 0;
        $source = fee_normalize_classification_source($classificationSource);
        $pdo = fee_db();
        $ownTx = !$pdo->inTransaction();
        if ($ownTx) $pdo->beginTransaction();
        try {
            $forUpdate = $pdo->getAttribute(PDO::ATTR_DRIVER_NAME) === 'mysql' ? ' FOR UPDATE' : '';
            $st = $pdo->prepare(
                'SELECT id, market_title, price, filled_size, filled_amount FROM fills '
                . 'WHERE wallet = ? AND client_order_id = ?' . $forUpdate
            );
            $st->execute(array($wallet, $cid));
            $fill = $st->fetch();
            if ($fill === false) {
                if ($ownTx) $pdo->rollBack();
                return false;
            }
            $fillId = (int) $fill['id'];
            $cumSizeMicro = fee_to_micro(isset($fill['filled_size']) ? $fill['filled_size'] : null);
            $cumAmountMicro = fee_to_micro(isset($fill['filled_amount']) ? $fill['filled_amount'] : null);
            if ($cumSizeMicro === null) $cumSizeMicro = 0;
            if ($cumAmountMicro === null) $cumAmountMicro = 0;
            if ($cumSizeMicro <= 0 && $cumAmountMicro <= 0) {
                if ($ownTx) $pdo->rollBack();
                return false;
            }
            $st = $pdo->prepare(
                'SELECT cum_size_micro, cum_amount_micro, broker_fee_cum_micro FROM fees_ledger WHERE fill_id = ? '
                . 'ORDER BY cum_size_micro DESC, cum_amount_micro DESC, id DESC LIMIT 1' . $forUpdate
            );
            $st->execute(array($fillId));
            $prev = $st->fetch();
            $prevSizeMicro = $prev === false ? 0 : (int) $prev['cum_size_micro'];
            $prevAmountMicro = $prev === false ? 0 : (int) $prev['cum_amount_micro'];
            $prevBrokerCumMicro = ($prev === false || $prev['broker_fee_cum_micro'] === null)
                ? null : (int) $prev['broker_fee_cum_micro'];
            /* Classification precedence. The stored rows are
             * scanned in recording order and the highest
             * precedence classification among them is the
             * stored winner; on a tie the earliest row at
             * that rank keeps the call, so equal rank signals
             * never flip a fill. The incoming call replaces
             * the stored winner only when it strictly
             * outranks it, which lets a later broker_flag or
             * order path signal correct an early
             * reconcile_type guess while a later reconcile
             * guess can never displace either. Earlier rows
             * are never rewritten. The same scan sums the
             * effective amount of every prior row for the
             * plausibility bound below: a row with a
             * positive amount delta contributes that amount,
             * and a size only row contributes its size delta
             * valued at its recorded price. */
            $st = $pdo->prepare(
                'SELECT is_taker, classification_source, size_delta, amount_delta, price '
                . 'FROM fees_ledger WHERE fill_id = ? ORDER BY id ASC' . $forUpdate
            );
            $st->execute(array($fillId));
            $priorRows = $st->fetchAll();
            $priorEffectiveAmountMicro = 0;
            $storedIsTaker = null;
            $storedSource = null;
            $storedPrecedence = 0;
            foreach ($priorRows as $priorRow) {
                $rowAmountDeltaMicro = fee_to_micro(isset($priorRow['amount_delta']) ? $priorRow['amount_delta'] : null);
                if ($rowAmountDeltaMicro !== null && $rowAmountDeltaMicro > 0) {
                    $priorEffectiveAmountMicro += $rowAmountDeltaMicro;
                } else {
                    $rowSizeDeltaMicro = fee_to_micro(isset($priorRow['size_delta']) ? $priorRow['size_delta'] : null);
                    $rowPriceMicro = fee_to_micro(isset($priorRow['price']) ? $priorRow['price'] : null);
                    if ($rowSizeDeltaMicro !== null && $rowSizeDeltaMicro > 0
                        && $rowPriceMicro !== null && $rowPriceMicro > 0) {
                        $priorEffectiveAmountMicro += fee_amount_for_shares($rowPriceMicro, $rowSizeDeltaMicro);
                    }
                }
                $rowSource = fee_normalize_classification_source(
                    isset($priorRow['classification_source']) ? $priorRow['classification_source'] : null
                );
                $rowPrecedence = fee_classification_precedence($rowSource);
                if ($rowPrecedence > $storedPrecedence) {
                    $storedPrecedence = $rowPrecedence;
                    $storedIsTaker = (int) $priorRow['is_taker'] === 1 ? 1 : 0;
                    $storedSource = $rowSource;
                }
            }
            if ($storedSource !== null && fee_classification_precedence($source) <= $storedPrecedence) {
                $isTaker = $storedIsTaker;
                $source = $storedSource;
            }
            $st = $pdo->prepare('SELECT COALESCE(SUM(expected_fee_micro), 0) AS s FROM fees_ledger WHERE fill_id = ?');
            $st->execute(array($fillId));
            $sumRow = $st->fetch();
            $prevExpectedSumMicro = $sumRow === false ? 0 : (int) $sumRow['s'];
            $sizeDeltaMicro = $cumSizeMicro - $prevSizeMicro;
            $amountDeltaMicro = $cumAmountMicro - $prevAmountMicro;
            if ($sizeDeltaMicro <= 0 && $amountDeltaMicro <= 0) {
                if ($ownTx) $pdo->rollBack();
                return false;
            }
            if ($sizeDeltaMicro < 0) $sizeDeltaMicro = 0;
            if ($amountDeltaMicro < 0) $amountDeltaMicro = 0;
            /* Incremental price for this growth step. When one
             * side of the delta is missing, the fill price on
             * the row values the other side, so a size only or
             * amount only growth still prices a fee. */
            $fillPriceMicro = fee_price_micro(isset($fill['price']) ? $fill['price'] : null);
            $priceMicro = 0;
            $effSizeMicro = $sizeDeltaMicro;
            $effAmountMicro = $amountDeltaMicro;
            if ($sizeDeltaMicro > 0 && $amountDeltaMicro > 0) {
                $priceMicro = fee_price_from_deltas($amountDeltaMicro, $sizeDeltaMicro);
            } elseif ($sizeDeltaMicro > 0) {
                $priceMicro = $fillPriceMicro;
                $effAmountMicro = fee_amount_for_shares($priceMicro, $sizeDeltaMicro);
            } elseif ($amountDeltaMicro > 0) {
                $priceMicro = $fillPriceMicro;
                $effSizeMicro = $priceMicro > 0 ? fee_shares_for_amount($amountDeltaMicro, $priceMicro) : 0;
            }
            $title = is_string($marketTitle) && trim($marketTitle) !== '' ? $marketTitle
                : (isset($fill['market_title']) ? $fill['market_title'] : null);
            $category = fee_category(is_string($title) ? $title : null);
            $model = fee_display_model();
            $formulaFeeMicro = fee_compute('formula', fee_formula_rate_bp($category), $priceMicro, $effSizeMicro, $isTaker === 1);
            $flatFeeMicro = $effAmountMicro > 0
                ? fee_flat_for_amount($effAmountMicro)
                : fee_compute('flat', fee_flat_rate_bp(), $priceMicro, $effSizeMicro, $isTaker === 1);
            $expectedFeeMicro = $model === 'formula' ? $formulaFeeMicro : $flatFeeMicro;
            $rateBp = fee_active_rate_bp($category);
            /* Verification against the reported charge. The
             * reported fee is cumulative for the order, so
             * the match compares cumulative totals: the
             * reported total against every expected fee for
             * this fill including this step. The step fee
             * reported for this growth is the rise in the
             * reported total when the previous total is on
             * record; on a first sighting mid fill the step
             * share cannot be split out and stays null. */
            $brokerCumMicro = null;
            if ($brokerFeeCumMicro !== null) {
                /* Plausibility bounds. A cumulative fee can
                 * never be negative and never exceed the
                 * cumulative filled amount it was charged
                 * on. A parsed value outside that range is
                 * a probe misread, not a charge: it reads
                 * as absent and the rejection is logged.
                 * When the fill row carries a real cumulative
                 * amount, that amount is the bound. When it
                 * carries size without an amount, the bound
                 * is the cumulative effective amount across
                 * every prior row of the fill plus the
                 * effective amount of this step, so a later
                 * growth step is bounded by the whole fill
                 * and not by its own slice alone. */
                $boundAmountMicro = $cumAmountMicro > 0
                    ? $cumAmountMicro : $priorEffectiveAmountMicro + $effAmountMicro;
                if (is_numeric($brokerFeeCumMicro) && (float) $brokerFeeCumMicro >= 0
                    && (int) $brokerFeeCumMicro <= $boundAmountMicro) {
                    $brokerCumMicro = (int) $brokerFeeCumMicro;
                } else {
                    error_log('prognos fee probe rejected wallet=' . $wallet . ' cid=' . $cid
                        . ' broker_cum_micro=' . (is_scalar($brokerFeeCumMicro) ? (string) $brokerFeeCumMicro : 'unreadable')
                        . ' cum_amount_micro=' . $boundAmountMicro);
                }
            }
            $brokerFeeMicro = null;
            $feeMatch = null;
            if ($brokerCumMicro !== null) {
                if ($prev === false) $brokerFeeMicro = $brokerCumMicro;
                elseif ($prevBrokerCumMicro !== null) {
                    $rise = $brokerCumMicro - $prevBrokerCumMicro;
                    $brokerFeeMicro = $rise >= 0 ? $rise : null;
                }
                $cumExpectedMicro = $prevExpectedSumMicro + $expectedFeeMicro;
                $feeMatch = abs($brokerCumMicro - $cumExpectedMicro) <= 10000 ? 1 : 0;
            }
            $st = $pdo->prepare(
                'INSERT INTO fees_ledger (wallet, fill_id, client_order_id, display_model, category, rate_bp, '
                . 'is_taker, classification_source, price, size_delta, amount_delta, cum_size_micro, '
                . 'cum_amount_micro, expected_fee_micro, formula_fee_micro, flat_fee_micro, '
                . 'broker_fee_micro, broker_fee_cum_micro, fee_match, created_at) '
                . 'VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)'
            );
            /* Bind value by value so the verification fields
             * store a real null when no fee was reported;
             * an execute array would send an empty string. */
            $bind = array(
                $wallet, $fillId, $cid, $model, $category, $rateBp,
                $isTaker, $source,
                fee_micro_to_decimal($priceMicro),
                fee_micro_to_decimal($sizeDeltaMicro),
                fee_micro_to_decimal($amountDeltaMicro),
                $cumSizeMicro, $cumAmountMicro,
                $expectedFeeMicro, $formulaFeeMicro, $flatFeeMicro,
                $brokerFeeMicro, $brokerCumMicro, $feeMatch,
                fee_now(),
            );
            foreach ($bind as $bi => $bv) {
                $st->bindValue($bi + 1, $bv, $bv === null ? PDO::PARAM_NULL : (is_int($bv) ? PDO::PARAM_INT : PDO::PARAM_STR));
            }
            $st->execute();
            if ($ownTx) $pdo->commit();
            if ($feeMatch === 0) {
                error_log('prognos fee mismatch wallet=' . $wallet . ' cid=' . $cid
                    . ' expected_cum_micro=' . ($prevExpectedSumMicro + $expectedFeeMicro)
                    . ' broker_cum_micro=' . $brokerCumMicro);
            }
            return true;
        } catch (Throwable $e) {
            if ($ownTx && $pdo->inTransaction()) $pdo->rollBack();
            /* A duplicate cumulative marker means this growth
             * step was already recorded by a parallel path.
             * That is the replay guard working, not an error
             * worth surfacing. */
            $msg = $e->getMessage();
            if (strpos($msg, 'UNIQUE') !== false || strpos($msg, 'Duplicate') !== false
                || strpos($msg, 'duplicate') !== false) {
                return false;
            }
            throw $e;
        }
    } catch (Throwable $e) {
        error_log('fee: fill recording failed');
        return false;
    }
}
