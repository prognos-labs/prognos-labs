
    "use strict";
    /* state */
    var S = {
      markets: [],
      current: null,
      detail: null,
      books: {},
      flags: {},
      watch: [],
      lastOk: 0,
      loadBusy: false,
      loadFailures: 0,
      learn: null,
      chart: null,
      chartFor: null,
      chartAnimate: false,
      chartSvgKey: null,
      featId: null,
      featChart: null,
      featChartFor: null,
      featChartAt: 0,
      featChartAnimate: false,
      featChartSvgKey: null,
      prevPrices: {},
      flashDone: {}, /* already flashed this cycle */
      tickerLoaded: false,
      ticker: null, /* live price feed assets, each with a 24h move; the forecast reads it */
      news: null, /* latest headlines with asset tags and the mood count; the forecast reads it */
      sector: null, /* null = biggest sector */
      query: "",
      shown: 6, /* cards shown on the home grid before Show more */
      homeAnimate: false,
      wallet: null, /* connected wallet address (0x…) or null */
      walletLinked: false, /* wallet linked to Prognos Labs by a free signature */
      session: null, /* trading session token issued on link, valid 24h; sent with every wallet-scoped trading call */
      walletBal: null, /* trading balance in USDT: what buys spend */
      vaultBal: null, /* Vault balance in USDT: where deposits land */
      balStale: false, /* true when the balances shown are the last good read */
      walletPos: null, /* positions list from Prognos Labs, or null */
      walletPosAt: 0,
      tradeSide: 0, /* 0 = buy outcome 0, 1 = buy outcome 1 */
      tradeBusy: false,
      tradeKey: null, /* client_order_id for the current trade intent */
      tradeKeyFor: null, /* market, side and amount the trade key belongs to */
      sellKeys: {}, /* client_order_id per sell-all intent, by token */
      depQuote: null, /* last deposit fee quote {native_fee, lz_fee, amount, chain, at} */
      depSending: false, /* a deposit send is in flight */
      wdReview: null, /* reviewed withdrawal {typed, timestamp, amount, chain, idem, reviewedAt} */
      wdSending: false, /* a withdrawal send is in flight */
      linkInFlight: null, /* promise of the running link attempt, or null */
      gridPainted: false, /* the home grid has painted once */
      pnl: null, /* last good daily PnL board payload, or null */
      pnlBusy: false, /* a board fetch is in flight */
      pnlAt: 0, /* when the board last loaded, for staleness checks */
      pnlIdentity: "", /* wallet and session key the board was loaded for */
      points: null, /* last good points payload for the linked wallet, or null */
      pointsBusy: false, /* a points fetch is in flight */
      pointsFor: "", /* wallet the points payload belongs to */
      profileLinkDone: {}, /* wallets already sent to profile_link this page session */
      profileName: null, /* display name returned by profile_link, or null */
      sportMode: "crypto", /* default. Sports is opt-in and persisted per device. */
      sportsEvents: [],
      sportsMarkets: [], /* markets of the featured sports event */
      sportsMarketsByEvent: {},
      sportsFilter: "all",
      sportsEventId: null,
      sportsCurrent: null, /* sports market open in the detail view, or null */
      sportsError: "",
      sportsLoading: false,
      sportsLoadQueued: false,
      sportsFeaturedLoading: false,
      sportsLoadFailures: 0,
      view: "home",
      sportsSlip: null /* {marketId, label, ask} for the disabled slip preview */
    };

    /* helpers */
    function $(id){ return document.getElementById(id); }
    function esc(s){ return String(s == null ? "" : s).replace(/[&<>"']/g, function(c){ return {"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]; }); }
    function escUrl(u){ u = String(u == null ? "" : u).trim(); return /^https?:\/\//i.test(u) ? esc(u) : "#"; }
    /* toast() takes fixed markup only, written in this file.
     * Any message carrying dynamic text goes through
     * toastText(), which sets textContent and can never
     * inject markup. */
    function toast(html){
      var t = $("toast"); t.innerHTML = html; t.classList.add("show");
      clearTimeout(t._h); t._h = setTimeout(function(){ t.classList.remove("show"); }, 3400);
    }
    function toastText(msg){
      var t = $("toast"); t.textContent = String(msg == null ? "" : msg); t.classList.add("show");
      clearTimeout(t._h); t._h = setTimeout(function(){ t.classList.remove("show"); }, 3400);
    }
    function num(v){
      if (v === null || v === undefined || v === "") return null;
      var n = parseFloat(v);
      return isFinite(n) ? n : null;
    }
    function fmtNum(v, dp){ var n = num(v); if (n === null) return "-"; return n.toLocaleString("en-US", {maximumFractionDigits: dp === undefined ? 2 : dp}); }
    function shortId(s){ s = String(s || ""); return s.length > 14 ? s.slice(0, 8) + "…" + s.slice(-4) : s; }
    function fmtPct(p){
      if (p === null || p === undefined) return "-";
      return (p * 100).toFixed(1).replace(/\.0$/, "") + "%";
    }
    function fmtPct1(p){
      if (p === null || p === undefined) return "-";
      return (p * 100).toFixed(1) + "%";
    }
    function fmtPrice(p){
      if (p === null || p === undefined) return "-";
      return p.toFixed(2);
    }
    function fmtLast(p){
      if (p === null || p === undefined || p <= 0) return "-";
      return p.toFixed(2);
    }
    function fmtVol(v){
      var n = num(v);
      if (n === null) return "-";
      if (n === 0) return "0";
      return n.toLocaleString("en-US", {maximumFractionDigits: n < 10 ? 2 : 0});
    }
    function fmtUsd(v){
      if (v === null || v === undefined) return "-";
      return "$" + Number(v).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2});
    }
    function fmtTickerPrice(v){
      if (v === null || v === undefined) return "-";
      if (v >= 1000) return "$" + Math.round(v).toLocaleString("en-US");
      return "$" + Number(v).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2});
    }
    function fmtClock(tsSec){
      if (!tsSec) return "-";
      var d = new Date(Number(tsSec) * 1000);
      if (isNaN(d.getTime())) return "-";
      return d.toLocaleTimeString("en-GB", {hour:"2-digit", minute:"2-digit"});
    }
    function fmtDate(tsSec){
      if (!tsSec) return "-";
      var d = new Date(Number(tsSec) * 1000);
      if (isNaN(d.getTime())) return "-";
      return d.toLocaleDateString("en-GB", {day:"numeric", month:"short"}) + " · " +
             d.toLocaleTimeString("en-GB", {hour:"2-digit", minute:"2-digit"});
    }
    function timeLeft(secs){
      if (secs <= 0) return "Closed";
      var d = Math.floor(secs / 86400), h = Math.floor(secs % 86400 / 3600), mi = Math.floor(secs % 3600 / 60);
      if (d >= 2) return d + " days";
      if (d === 1) return "1 day and " + h + (h === 1 ? " hour" : " hours");
      if (h >= 1) return h + (h === 1 ? " hour" : " hours") + " and " + mi + (mi === 1 ? " minute" : " minutes");
      if (mi >= 1) return mi + (mi === 1 ? " minute" : " minutes");
      return "under a minute";
    }
    function opensText(diff){
      if (diff <= 0) return "OPENING NOW";
      var h = Math.floor(diff / 3600), mi = Math.floor(diff % 3600 / 60), s = diff % 60;
      return "OPENS IN " + (h > 0 ? h + "h " : "") + mi + "m " + s + "s";
    }
    function countdownText(diff){
      if (diff <= 0) return "CLOSED · AWAITING RESOLUTION";
      var d = Math.floor(diff / 86400), h = Math.floor(diff % 86400 / 3600), mi = Math.floor(diff % 3600 / 60), s = diff % 60;
      return "CLOSES IN " + (d > 0 ? d + "d " : "") + (h > 0 ? h + "h " : "") + mi + "m " + s + "s";
    }
    /* flash green/red on change, once per load cycle. */
    function flashPrice(el, oldP, newP, key){
      if (!el || oldP === null || oldP === undefined || newP === null || newP === undefined || oldP === newP) return;
      if (key && S.flashDone[key]) return;
      el.classList.remove("tick-up", "tick-down");
      void el.offsetWidth;
      el.classList.add(newP > oldP ? "tick-up" : "tick-down");
      if (key) S.flashDone[key] = true;
    }
    function flashClass(oldP, newP, key){
      if (oldP === null || oldP === undefined || newP === null || newP === undefined || oldP === newP) return "";
      if (key && S.flashDone[key]) return "";
      if (key) S.flashDone[key] = true;
      return newP > oldP ? " tick-up" : " tick-down";
    }

    /* api */
    function apiErr(msg, action){
      var e = new Error(msg || "Bad response");
      if (action) e.action = action;
      return e;
    }
    /* Every request carries a timeout. Reads get 15 seconds.
     * Money calls get 30 seconds, and a money timeout tells
     * the user to check the balance, because aborting the
     * fetch does not cancel work the server already did.
     * Errors the server answered carry serverAnswered and the
     * HTTP status, so callers can tell a settled refusal from
     * an unknown outcome. The session travels by header only,
     * never in a URL or a request body. */
    var MONEY_ACTIONS = {place_order: 1, deposit_fee: 1, deposit_sign: 1, withdraw_sign: 1, withdraw_submit: 1, transfer_to_trading: 1, link_wallet: 1, register_submit: 1};
    function isMoneyPath(path){
      var m = /[?&]action=([a-z_]+)/.exec(path || "");
      return !!(m && MONEY_ACTIONS[m[1]]);
    }
    function fetchWithTimeout(path, opts, ms){
      opts = opts || {};
      if (typeof AbortController === "undefined") return fetch(path, opts);
      var ctrl = new AbortController();
      opts.signal = ctrl.signal;
      var timer = setTimeout(function(){ ctrl.abort(); }, ms);
      return fetch(path, opts).then(function(r){ clearTimeout(timer); return r; }, function(e){ clearTimeout(timer); throw e; });
    }
    function timeoutError(money){
      var e = apiErr(money ? "That took too long. Check your balance before trying again." : "That took too long. Please try again.");
      e.timeout = true;
      return e;
    }
    function readJsonResponse(r){
      return r.json().then(function(j){
        if (!r.ok || !j || j.error){
          var e = apiErr((j && j.error) || ("HTTP " + r.status), j && j.action);
          e.serverAnswered = true;
          e.status = r.status;
          throw e;
        }
        return j;
      }, function(){
        var e = apiErr("HTTP " + r.status);
        e.serverAnswered = true;
        e.status = r.status;
        throw e;
      });
    }
    function api(path){
      var hdrs = {"Accept": "application/json"};
      if (S.session) hdrs["X-Prognos-Session"] = S.session;
      return fetchWithTimeout(path, {headers: hdrs}, 15000).then(readJsonResponse).catch(function(e){
        if (e && e.name === "AbortError") throw timeoutError(false);
        throw e;
      });
    }
    function apiPost(path, body){
      var money = isMoneyPath(path);
      var hdrs = {"Accept": "application/json", "Content-Type": "application/json"};
      if (S.session) hdrs["X-Prognos-Session"] = S.session;
      return fetchWithTimeout(path, {method: "POST", headers: hdrs, body: JSON.stringify(body)}, money ? 30000 : 15000).then(readJsonResponse).catch(function(e){
        if (e && e.name === "AbortError") throw timeoutError(money);
        throw e;
      });
    }

    /* wallet and trading */
    function shortAddr(a){
      if (!a) return "";
      return a.slice(0, 6) + "…" + a.slice(-4);
    }
    function isEvmAddr(a){
      return typeof a === "string" && /^0x[0-9a-fA-F]{40}$/.test(a);
    }
    function setWalletUI(){
      var pill = $("walletPill"), dep = $("depositBtn"), lk = $("linkBtn"), wd = $("withdrawBtn"), tfb = $("transferBtn");
      var cr = $("createBtn");
      var menuAccount = $("menuAccount"), menuAddr = $("menuWalletAddr"), menuBal = $("menuWalletBal");
      var mCreate = $("mCreateBtn"), mDisconnect = $("mDisconnectBtn"), mLink = $("mMenuLinkBtn");
      if (S.wallet){
        if (pill) { pill.style.display = ""; $("walletAddr").textContent = shortAddr(S.wallet); }
        if (dep) dep.style.display = "";
        if (wd) wd.style.display = "";
        if (tfb) tfb.style.display = "";
        if (lk) lk.style.display = S.walletLinked ? "none" : "";
        if (cr) cr.style.display = "none";
        var bal = (S.walletBal === null || S.walletBal === undefined) ? "" : " · $" + Number(S.walletBal).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2});
        var wb = $("walletBal"); if (wb) wb.textContent = bal;
        if (pill) pill.classList.toggle("no-bal", !bal);
        if (menuAccount) menuAccount.style.display = "";
        if (menuAddr) menuAddr.textContent = shortAddr(S.wallet);
        if (menuBal) menuBal.textContent = bal ? "Trading balance " + bal.replace(/^ · /, "") + (S.balStale ? " (last known)" : "") : "Trading balance loading";
        if (mCreate) mCreate.style.display = "none";
        if (mDisconnect) mDisconnect.style.display = "";
        if (mLink) mLink.style.display = S.walletLinked ? "none" : "";
        ["mMenuDepositBtn", "mMenuWithdrawBtn", "mMenuTransferBtn"].forEach(function(id){ var b = $(id); if (b) b.style.display = ""; });
      } else {
        if (pill) pill.style.display = "none";
        if (dep) dep.style.display = "none";
        if (wd) wd.style.display = "none";
        if (tfb) tfb.style.display = "none";
        if (lk) lk.style.display = "none";
        if (si) si.style.display = "";
        if (cr) cr.style.display = "";
        if (menuAccount) menuAccount.style.display = "none";
        if (mCreate) mCreate.style.display = "";
        if (mDisconnect) mDisconnect.style.display = "none";
        if (mLink) mLink.style.display = "none";
        ["mMenuDepositBtn", "mMenuWithdrawBtn", "mMenuTransferBtn"].forEach(function(id){ var b = $(id); if (b) b.style.display = "none"; });
      }
      /* The wallet or its session may have changed: the board,
       * the points strip and the profile link follow it. The
       * handler is guarded, so repeat calls cost nothing. */
      onWalletIdentityChanged();
    }
    function walletDisconnected(){
      try { return localStorage.getItem("prognos-wallet-disconnected-v1") === "1"; } catch (e) { return false; }
    }
    /* Clear every wallet-scoped figure and review, so a
     * previous wallet balance can never drive the trade or
     * withdraw guards after a disconnect or account change. */
    function clearWalletState(){
      S.walletBal = null;
      S.vaultBal = null;
      S.balStale = false;
      S.walletPos = null;
      S.walletPosAt = 0;
      S.depQuote = null;
      S.depSending = false;
      S.wdReview = null;
      S.wdSending = false;
      S.tradeKey = null;
      S.tradeKeyFor = null;
      S.sellKeys = {};
      S.points = null;
      S.pointsFor = "";
      tfInFlight = false;
      tfReset();
      var pb = $("posBalance");
      if (pb) pb.textContent = S.wallet ? "BALANCE NOT AVAILABLE YET" : "CONNECT YOUR WALLET TO SEE YOUR BALANCE AND POSITIONS";
    }
    function disconnectWallet(){
      S.wallet = null;
      S.walletLinked = false;
      S.session = null;
      clearWalletState();
      try { localStorage.removeItem("prognos-wallet-v1"); } catch (e) {}
      try { localStorage.removeItem("prognos-session-v1"); } catch (e) {}
      try { localStorage.setItem("prognos-wallet-disconnected-v1", "1"); } catch (e) {}
      closeDeposit();
      closeWithdraw();
      closeTransfer();
      var mm = $("mobileMenu"); if (mm) mm.classList.remove("open");
      setWalletUI();
      renderPositions();
      toast("<b>Wallet disconnected.</b>");
    }
    /* The link message the wallet signs. A free signature, no transaction,
     * no gas, no funds moved. The server recovers the signer and records
     * the wallet as linked. The message carries a single-use nonce from
     * the server, so a leaked or phished signature cannot be replayed. */
    function linkMessageText(nonce){ return "Link this wallet to Prognos Labs\nNonce: " + nonce; }
    /* Resolves true or false from the server answer, or null
     * when the check could not run. A failed check keeps the
     * last known link state instead of forcing a false link
     * prompt. */
    function checkLinkStatus(){
      if (!S.wallet) return Promise.resolve(false);
      return api("api.php?action=link_status&address=" + encodeURIComponent(S.wallet)).then(function(j){
        S.walletLinked = !!(j && j.linked);
        setWalletUI();
        return S.walletLinked;
      }).catch(function(){
        return null;
      });
    }
    /* The nonce the Prognos Labs app asked for, when this page was
     * opened from the app (?app_link_nonce=...). The app fetched it
     * from the server and passes it here so the signature it gets back
     * is the one the app is waiting for. Without it the app cannot
     * tell which link the signature belongs to. */
    function appLinkNonce(){
      try {
        var m = new URLSearchParams(window.location.search).get("app_link_nonce");
        return (m && /^[0-9a-fA-F]{32,128}$/.test(m)) ? m : null;
      } catch (e) { return null; }
    }
    /* Register this wallet with the trading service, so deposits can
     * start. The trading service needs its own signature: the server
     * fetches a signing message, the wallet signs it, the server
     * submits it. A wallet already registered skips the signature.
     * Returns true when registered, false when it did not finish.
     * A false here never unlinks the wallet; tapping Link wallet
     * again retries just the registration. */
    function registerWallet(){
      if (!S.wallet || !S.session) return Promise.resolve(false);
      var q = "address=" + encodeURIComponent(S.wallet);
      return api("api.php?action=register_status&" + q).then(function(rj){
        if (rj && rj.registered) return true;
        return api("api.php?action=register_message&" + q).then(function(mj){
          var msg = mj && mj.message;
          var ts = mj && mj.timestamp;
          if (!msg || !ts) return false;
          toast("Please sign the registration message in your wallet. No transaction, no gas.");
          var hex = "0x" + Array.prototype.map.call(new TextEncoder().encode(msg), function(b){
            return ("0" + b.toString(16)).slice(-2);
          }).join("");
          return window.ethereum.request({method: "personal_sign", params: [hex, S.wallet]}).then(function(sig){
            return apiPost("api.php?action=register_submit", {address: S.wallet, sign: sig, timestamp: ts}).then(function(sj){
              return !!(sj && sj.registered);
            });
          });
        });
      }).catch(function(){ return false; });
    }
    function linkWallet(){
      if (S.linkInFlight) return S.linkInFlight;
      S.linkInFlight = linkWalletInner().then(function(r){ S.linkInFlight = null; return r; }, function(e){ S.linkInFlight = null; throw e; });
      return S.linkInFlight;
    }
    function linkWalletInner(){
      if (!S.wallet) return connectWallet().then(function(){ if (S.wallet) return linkWalletInner(); return null; });
      if (!window.ethereum || !window.ethereum.request){
        toast("No wallet found. Open this page in MetaMask, or install MetaMask and try again.");
        return Promise.resolve(null);
      }
      /* Single-use nonce first, then sign the message that carries it.
       * Without the nonce a leaked signature could be replayed. When
       * the app opened this page it already fetched a nonce, so use
       * that one; otherwise fetch a fresh one from the server. */
      var appNonce = appLinkNonce();
      var noncePromise = appNonce
        ? Promise.resolve({nonce: appNonce})
        : api("api.php?action=link_nonce");
      return noncePromise.then(function(nj){
        var nonce = nj && nj.nonce;
        if (!nonce){
          toast("The link could not be started. Please try again.");
          return null;
        }
        var msg = linkMessageText(nonce);
        var hex = "0x" + Array.prototype.map.call(new TextEncoder().encode(msg), function(b){
          return ("0" + b.toString(16)).slice(-2);
        }).join("");
        toast("Please sign the message in your wallet to link it. No transaction, no gas.");
        return window.ethereum.request({method: "personal_sign", params: [hex, S.wallet]}).then(function(sig){
          return apiPost("api.php?action=link_wallet", {address: S.wallet, message: msg, signature: sig}).then(function(j){
            S.walletLinked = !!(j && j.linked);
            if (j && j.session) {
              S.session = j.session;
              try { localStorage.setItem("prognos-session-v1", JSON.stringify({address: S.wallet, session: j.session})); } catch (e) {}
            }
            setWalletUI();
            if (S.walletLinked) {
              /* Registration has to finish before the first deposit,
               * or the deposit fee call fails. Only hand the session
               * back to the app, or offer the deposit, once the wallet
               * is registered. A failed registration leaves the link
               * in place, so tapping Link wallet again retries it. */
              return registerWallet().then(function(registered){
                if (!registered) {
                  toast("Wallet linked, but registration did not finish. Tap Link wallet again to try again.");
                  return S.walletLinked;
                }
                /* The link was started from the app: hand the session
                 * back so the app can unlock trading for this wallet. */
                if (appNonce && j && j.session) {
                  window.location.href = "/linked#session=" + encodeURIComponent(j.session) + "&address=" + encodeURIComponent(S.wallet);
                  return true;
                }
                toast("<b>Wallet linked.</b> You can deposit USDT to start trading.");
                return S.walletLinked;
              });
            }
            return S.walletLinked;
          });
        });
      }).catch(function(err){
        var msg2 = (err && err.message) ? err.message : "The link request was not completed.";
        toastText(msg2);
        return null;
      });
    }
    function connectWallet(){
      if (!window.ethereum || !window.ethereum.request){
        toast("No wallet found. Open this page in MetaMask, or install MetaMask and try again.");
        return Promise.resolve(null);
      }
      return window.ethereum.request({method: "eth_requestAccounts"}).then(function(accs){
        if (!accs || !accs.length || !isEvmAddr(accs[0])){
          toast("Could not read a wallet address. Try again.");
          return null;
        }
        S.wallet = accs[0];
        S.walletLinked = false;
        S.session = null;
        try {
          var savedS2 = JSON.parse(localStorage.getItem("prognos-session-v1") || "null");
          if (savedS2 && savedS2.address && savedS2.address.toLowerCase() === S.wallet.toLowerCase() && savedS2.session) S.session = savedS2.session;
        } catch (e) {}
        try { localStorage.removeItem("prognos-wallet-disconnected-v1"); } catch (e) {}
        try { localStorage.setItem("prognos-wallet-v1", S.wallet); } catch (e) {}
        setWalletUI();
        toastText("Wallet connected. " + shortAddr(S.wallet));
        checkLinkStatus();
        loadBalance();
        loadPositions();
        return S.wallet;
      }).catch(function(err){
        var raw = String((err && err.message) || "");
        var msg = (err && err.code === 4001) || /reject|denied|cancel|authoris|authoriz/i.test(raw)
          ? "Wallet connection was not approved. Tap Connect wallet and approve in your wallet to continue."
          : "The wallet request was not completed. Try again.";
        toastText(msg);
        return null;
      });
    }
    function ensureWallet(){
      if (S.wallet) return Promise.resolve(S.wallet);
      return connectWallet();
    }
    function paintBalanceText(){
      paintModalBalances();
      var pb = $("posBalance");
      if (!pb) return;
      if (!S.wallet){ pb.textContent = "CONNECT YOUR WALLET TO SEE YOUR BALANCE AND POSITIONS"; return; }
      if (S.walletBal === null || S.walletBal === undefined){ pb.textContent = S.balFailed ? "BALANCE NOT AVAILABLE YET" : "BALANCE LOADING"; return; }
      var t = "TRADING BALANCE $" + Number(S.walletBal).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2});
      if (S.vaultBal !== null && S.vaultBal !== undefined && Number(S.vaultBal) !== Number(S.walletBal)) t += " · VAULT $" + Number(S.vaultBal).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2});
      if (S.balStale) t += " · LAST KNOWN";
      pb.textContent = t;
    }
    function paintModalBalances(){
      function fmt(v){ return (v === null || v === undefined) ? null : "$" + Number(v).toLocaleString("en-US", {minimumFractionDigits: 2, maximumFractionDigits: 2}); }
      var t = fmt(S.walletBal), v = fmt(S.vaultBal);
      var dep = $("depBalLine"), wd = $("wdBalLine"), tf = $("tfBalLine");
      if (!S.wallet){ if (dep) dep.textContent = ""; if (wd) wd.textContent = ""; if (tf) tf.textContent = ""; return; }
      if (!S.session){ var lt = "Link your wallet to see your balance."; if (dep) dep.textContent = lt; if (wd) wd.textContent = lt; if (tf) tf.textContent = lt; return; }
      if (dep) dep.textContent = "Trading balance " + (t || "loading") + " · Vault " + (v || "loading") + ". Deposits land in your Vault.";
      if (wd) wd.textContent = "Vault balance " + (v || "loading") + ". Withdrawals come from your Vault.";
      if (tf) tf.textContent = "Vault balance " + (v || "loading") + " · Trading balance " + (t || "loading") + ".";
    }
    function loadBalance(){
      if (!S.wallet) return Promise.resolve(null);
      var u = "api.php?action=balance&address=" + encodeURIComponent(S.wallet);
      return api(u).then(function(j){
        var d = (j && j.data) ? j.data : j;
        var trade = null, vault = null;
        if (d){
          if (d.trading_balance !== undefined && d.trading_balance !== null) trade = d.trading_balance;
          else if (d.spot_usdt_balance !== undefined && d.spot_usdt_balance !== null) trade = d.spot_usdt_balance;
          if (d.vault_balance !== undefined && d.vault_balance !== null) vault = d.vault_balance;
          else if (d.available !== undefined && d.available !== null) vault = d.available;
          else if (d.balance !== undefined && d.balance !== null) vault = d.balance;
        }
        /* The pill shows the trading balance: that is what buys
         * spend. The Vault balance is kept for the positions
         * header and the transfer guard. A missing figure
         * keeps the last good value and marks it stale. */
        var stale = false;
        if (trade !== null && trade !== undefined) S.walletBal = String(trade);
        else stale = true;
        if (vault !== null && vault !== undefined) S.vaultBal = String(vault);
        else stale = true;
        S.balStale = stale;
        S.balFailed = stale && (S.walletBal === null || S.walletBal === undefined);
        setWalletUI();
        paintBalanceText();
        return S.walletBal;
      }).catch(function(){
        /* Keep the last good balances. Wiping them would
         * disable the trade balance guard. */
        if (S.walletBal !== null && S.walletBal !== undefined) S.balStale = true;
        else S.balFailed = true;
        setWalletUI();
        paintBalanceText();
        return S.walletBal;
      });
    }
    function loadPositions(){
      if (!S.wallet) return Promise.resolve(null);
      var u = "api.php?action=positions&address=" + encodeURIComponent(S.wallet) + "&limit=50";
      
      return api(u).then(function(j){
        var items = (j && j.items) ? j.items : (j && j.data && j.data.items) ? j.data.items : [];
        S.walletPos = items;
        S.walletPosAt = Date.now();
        renderPositions();
        return items;
      }).catch(function(){
        S.walletPos = null;
        S.posFailed = true;
        renderPositions();
        return null;
      });
    }
    function renderPositions(){
      var box = $("posBox");
      if (!box) return;
      if (!S.wallet){
        box.innerHTML = '<div class="quiet">Your positions will show here after you connect and trade.<br/><button type="button" class="btn" id="posConnectBtn" style="margin-top:12px">Connect wallet</button></div>';
        var pcb = $("posConnectBtn"); if (pcb) pcb.addEventListener("click", connectWallet);
        return;
      }
      if (S.walletPos === null){
        box.innerHTML = S.posFailed
          ? '<div class="quiet">Your positions could not load. Check your connection and refresh.</div>'
          : '<div class="quiet">Loading your positions…</div>';
        return;
      }
      var items = S.walletPos || [];
      if (!items.length){
        box.innerHTML = '<div class="quiet">No open positions yet. Buy either side of a market and it will show here.</div>';
        return;
      }
      var html = "";
      items.forEach(function(p){
        var q = (p.quantity !== undefined && p.quantity !== null) ? p.quantity : (p.size || "");
        var tok = p.token_id || p.tokenId || "";
        var out = p.outcome || p.outcome_label || "";
        var avg = (p.average_price !== undefined && p.average_price !== null) ? p.average_price : (p.avg_price || "");
        var ev = p.event_id || p.condition_id || "";
        var mk = null;
        (S.markets || []).forEach(function(m){ if (!mk) (m.outcomes || []).forEach(function(o){ if (String(o.tokenId) === String(tok)) mk = m; }); });
        var title = mk ? mk.question : (out ? "Market position" : "Market position " + shortId(ev));
        var sideLine = (out || "Position") + " · " + fmtNum(q, 4) + " shares" + (avg !== "" ? " · AVG " + fmtPrice(num(avg)) : "");
        html += '<div class="pos-row"><div style="min-width:0"><div class="pos-q">' + esc(title) + '</div>' +
          '<div class="pos-m">' + esc(sideLine) + '</div></div>' +
          '<button type="button" class="btn btn-sell" data-sell-token="' + esc(String(tok)) + '">Sell all</button></div>';
      });
      box.innerHTML = html;
      box.querySelectorAll("[data-sell-token]").forEach(function(b){
        b.addEventListener("click", function(){
          sellPosition(b.getAttribute("data-sell-token"), b);
        });
      });
    }
    function positionSizeFor(tokenId, items){
      var list = items || S.walletPos || [];
      for (var i = 0; i < list.length; i++){
        var pp = list[i];
        var tok = pp.token_id || pp.tokenId || "";
        if (String(tok) !== String(tokenId)) continue;
        var q = (pp.available_size !== undefined && pp.available_size !== null) ? pp.available_size
          : (pp.quantity !== undefined && pp.quantity !== null) ? pp.quantity
          : (pp.size !== undefined && pp.size !== null) ? pp.size : null;
        var n = num(q);
        return n === null ? 0 : n;
      }
      return 0;
    }
    /* After an order, poll positions and balance for up to
     * about 8 seconds. A position change proves the fill and
     * the message says so. No change means the order was
     * accepted but has not filled yet, and the message says
     * that instead of claiming a fill. */
    function pollOrderFill(tokenId, baseline, isSell, label){
      var tries = 0;
      function step(){
        tries++;
        return loadPositions().then(function(){
          return loadBalance();
        }).then(function(){
          var nowSize = positionSizeFor(tokenId, S.walletPos);
          var filled = isSell ? (nowSize < baseline - 0.000001) : (nowSize > baseline + 0.000001);
          if (filled){
            if (isSell) return "Sold. Your position in " + label + " is now " + nowSize + " shares. Trading balance $" + Number(S.walletBal || 0).toFixed(2) + ".";
            return "Filled. You now hold " + nowSize + " shares of " + label + ". Trading balance $" + Number(S.walletBal || 0).toFixed(2) + ".";
          }
          if (tries >= 6) return "Order accepted. It has not filled yet. Check your positions in a moment.";
          return new Promise(function(res){ setTimeout(res, 1500); }).then(step);
        });
      }
      return step();
    }
    function sellPosition(tokenId, btn){
      if (!tokenId) return;
      ensureWallet().then(function(w){
        if (!w) return;
        if (btn) { btn.disabled = true; btn.textContent = "Selling…"; }
        if (!S.sellKeys[tokenId]) S.sellKeys[tokenId] = newIdempotencyKey();
        var baseline = positionSizeFor(tokenId, S.walletPos);
        return apiPost("api.php?action=place_order", {
          address: w, token_id: tokenId, side: "SELL", order_mode: "MARKET",
          order_type: "GTC", sell_all: true, total_cost: "0.01", client_order_id: S.sellKeys[tokenId]
        }).then(function(j){
          delete S.sellKeys[tokenId];
          var oid = (j && j.order_id) || (j && j.data && j.data.order_id) || "";
          toastText("Sell order placed." + (oid ? " Order " + oid + "." : "") + " Checking if it filled…");
          return pollOrderFill(tokenId, baseline, true, "this market").then(function(msg){
            toastText(msg);
          });
        }).catch(function(err){
          if (err && err.serverAnswered) delete S.sellKeys[tokenId];
          toastText(err.message || "The sell order could not be placed.");
          loadBalance(); loadPositions();
        }).then(function(){
          if (btn) { btn.disabled = false; btn.textContent = "Sell all"; }
        });
      });
    }
    function setTradeSide(i){
      S.tradeSide = i ? 1 : 0;
      var b0 = $("tradeSide0"), b1 = $("tradeSide1");
      if (b0) b0.classList.toggle("on", S.tradeSide === 0);
      if (b1) b1.classList.toggle("on", S.tradeSide === 1);
      var m = cur();
      if (m){
        var l0 = $("tradeSideL0"), l1 = $("tradeSideL1");
        if (l0) l0.textContent = m.outcomes[0].label;
        if (l1) l1.textContent = m.outcomes[1].label;
      }
      updateTradeConfirmLabel();
      scheduleTradeFee();
    }
    /* The confirm button names the side and the amount, for
     * example "Buy Down 5 USDT", so the final tap can never
     * be read as the wrong side. Both sides buy an outcome;
     * the button colour follows the side buttons. */
    function tradeConfirmLabel(){
      var m = cur();
      var label = (m && m.outcomes[S.tradeSide] && m.outcomes[S.tradeSide].label) || (S.tradeSide ? "Down" : "Up");
      var amtEl = $("tradeAmount");
      var amt = amtEl ? (amtEl.value || "").trim() : "";
      if (/^\d+(\.\d{1,6})?$/.test(amt) && Number(amt) > 0) return "Buy " + label + " " + amt + " USDT";
      return "Buy " + label;
    }
    function updateTradeConfirmLabel(){
      var cb = $("tradeBuyBtn");
      if (!cb || S.tradeBusy) return;
      cb.textContent = tradeConfirmLabel();
      if (S.tradeSide === 0){ cb.classList.remove("btn-sell"); cb.classList.add("btn-buy"); }
      else { cb.classList.remove("btn-buy"); cb.classList.add("btn-sell"); }
    }
    /* Fee line under the amount. The server prices the fee
     * from the live book; this page only shows the figure it
     * is given. A failed or stale quote hides the line, so
     * the page never shows a fee it cannot stand behind.
     * The web quote is buy-only by design: this panel only
     * buys outcomes, and web sells are one-tap sell-all with
     * no priced confirm, so no SELL quote is needed here.
     * The server prices SELL quotes too; the app voice close
     * flow uses them. */
    var tradeFeeTimer = null;
    var tradeFeeSeq = 0;
    function hideTradeFee(){
      var el = $("tradeFee");
      if (el){ el.style.display = "none"; el.textContent = ""; }
    }
    function scheduleTradeFee(){
      clearTimeout(tradeFeeTimer);
      tradeFeeTimer = setTimeout(refreshTradeFee, 300);
    }
    function refreshTradeFee(){
      var m = cur();
      var amtEl = $("tradeAmount");
      var amt = amtEl ? (amtEl.value || "").trim() : "";
      if (!m || statusOf(m).key !== "open"){ hideTradeFee(); return; }
      if (!/^\d+(\.\d{1,6})?$/.test(amt) || Number(amt) <= 0){ hideTradeFee(); return; }
      var tok = m.outcomes[S.tradeSide] && m.outcomes[S.tradeSide].tokenId;
      if (!tok){ hideTradeFee(); return; }
      var seq = ++tradeFeeSeq;
      var marketId = m.id;
      var sideAtStart = S.tradeSide;
      api("api.php?action=fee_quote&token_id=" + encodeURIComponent(tok) + "&side=BUY&mode=market&amount=" + encodeURIComponent(amt)).then(function(j){
        if (seq !== tradeFeeSeq) return;
        var nowAmt = amtEl ? (amtEl.value || "").trim() : "";
        if (S.current !== marketId || S.tradeSide !== sideAtStart || nowAmt !== amt) return;
        var fee = j && j.fee !== undefined && j.fee !== null ? String(j.fee) : "";
        if (!/^\d+(\.\d+)?$/.test(fee)){ hideTradeFee(); return; }
        var el = $("tradeFee");
        if (!el) return;
        el.textContent = "";
        var lab = document.createElement("span");
        lab.textContent = "Fee";
        var val = document.createElement("strong");
        val.textContent = "$" + fee;
        el.appendChild(lab);
        el.appendChild(val);
        el.setAttribute("aria-label", "Fee $" + fee);
        el.style.display = "";
      }).catch(function(){
        if (seq === tradeFeeSeq) hideTradeFee();
      });
    }
    /* One client_order_id per reviewed trade. The key is
     * minted for a market, side and amount, reused on retry
     * while the outcome is unknown, and dropped once the
     * server answers, so the next deliberate trade is a new
     * intent. */
    function tradeClientOrderId(m, tok, amtRaw){
      var keyFor = m.id + "|" + S.tradeSide + "|" + tok + "|" + amtRaw;
      if (S.tradeKeyFor !== keyFor || !S.tradeKey){
        S.tradeKey = newIdempotencyKey();
        S.tradeKeyFor = keyFor;
      }
      return S.tradeKey;
    }
    /* Balance guard for a buy. Returns true when the trade is
     * blocked and a plain message with the next step is on
     * screen. The transfer offer tests trading plus Vault
     * against the amount, so split balances still work. */
    function tradeBalanceGuard(amtRaw){
      if (S.walletBal === null || S.walletBal === undefined) return false;
      var amt = Number(amtRaw);
      if (Number(S.walletBal) + 0.005 >= amt) return false;
      var vaultKnown = S.vaultBal !== null && S.vaultBal !== undefined;
      if (vaultKnown && Number(S.walletBal) + Number(S.vaultBal) + 0.005 >= amt){
        var need = Math.max(0, amt - Number(S.walletBal));
        var needStr = (Math.ceil(need * 1000000) / 1000000).toFixed(6).replace(/\.?0+$/, "");
        tradeStatusAction("Your trading balance is $" + Number(S.walletBal).toFixed(2) + ". Your Vault holds $" + Number(S.vaultBal).toFixed(2) + ". Move $" + needStr + " to your trading balance to trade.", "transfer", needStr);
      } else {
        tradeStatusAction("Your trading balance is $" + Number(S.walletBal).toFixed(2) + ". Add USDT to trade $" + amt.toFixed(2) + ".", "deposit");
      }
      return true;
    }
    function tradeStatus(msg, ok){
      var el = $("tradeStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.className = "trade-status " + (ok ? "ok" : "err");
      el.textContent = msg;
    }
    /* Show a status message with an action button (Link wallet,
     * Deposit or Move to trading balance) when the server or
     * the balance guard says what to do next. */
    function tradeStatusAction(msg, action, tfPrefill){
      var el = $("tradeStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.textContent = "";
      var span = document.createElement("span");
      span.textContent = msg;
      el.appendChild(span);
      if (action === "link" || action === "deposit" || action === "transfer"){
        var b = document.createElement("button");
        b.type = "button";
        b.className = "btn " + (action === "link" ? "btn-lime" : "btn-black");
        b.style.cssText = "min-height:38px;padding:6px 14px;font-size:13px;margin-left:10px";
        b.textContent = action === "link" ? "Link wallet" : (action === "transfer" ? "Move to trading balance" : "Deposit");
        b.addEventListener("click", function(){
          if (action === "link") linkWallet();
          else if (action === "transfer") openTransfer(tfPrefill);
          else openDeposit();
        });
        el.appendChild(b);
      }
    }
    /* Amount fields keep digits and one decimal point only, at
     * most 6 decimal places, so a stray letter can never reach
     * the money parsers. */
    function sanitizeAmount(el){
      if (!el) return;
      var v = String(el.value || "").replace(/[^0-9.]/g, "");
      var dot = v.indexOf(".");
      if (dot >= 0) v = v.slice(0, dot + 1) + v.slice(dot + 1).replace(/\./g, "").slice(0, 6);
      if (v !== el.value) el.value = v;
    }
    function placeTrade(){
      /* Sports trading is paused. No sports flow ever reaches here:
         every sports buy button is disabled from the first paint. */
      if (S.sportMode === "sports" || S.sportsCurrent) return;
      if (S.tradeBusy) return;
      var m = cur();
      if (!m){ toastText("Open a market first."); return; }
      var amtRaw = ($("tradeAmount").value || "").trim();
      if (!/^\d+(\.\d{1,6})?$/.test(amtRaw) || Number(amtRaw) <= 0){
        tradeStatus("Enter an amount in USDT, greater than zero.");
        return;
      }
      if (Number(amtRaw) < 5){
        tradeStatus("Minimum trade is 5 USDT.");
        return;
      }
      var tok = m.outcomes[S.tradeSide] && m.outcomes[S.tradeSide].tokenId;
      if (!tok){ tradeStatus("This market has no tradeable token for that side yet."); return; }
      var stNow = statusOf(m);
      if (stNow.key !== "open"){ tradeStatus("This market is not open for trading. Pick a live market and try again."); return; }
      if (m.end && m.end - Math.floor(Date.now() / 1000) < 180){ tradeStatus("This window is closing. Pick the next window and try again."); return; }
      if (tradeBalanceGuard(amtRaw)) return;
      var sideAtStart = S.tradeSide;
      var label = m.outcomes[sideAtStart].label;
      ensureWallet().then(function(w){
        if (!w) return null;
        /* Recheck everything after the wallet step: link
         * status fresh from the server, the closing guard,
         * the market on screen, the wallet account and the
         * balance guard. A slow wallet prompt must not let a
         * stale review through. */
        return checkLinkStatus().then(function(linked){
          if (linked === false || (linked === null && !S.session)){
            tradeStatusAction("Please link your wallet to Prognos Labs first.", "link");
            return null;
          }
          if (!S.session){
            tradeStatusAction("Please link your wallet to Prognos Labs first.", "link");
            return null;
          }
          if (S.current !== m.id || S.tradeSide !== sideAtStart){
            tradeStatus("The market or side changed. Review the trade again.");
            return null;
          }
          var st2 = statusOf(m);
          if (st2.key !== "open"){ tradeStatus("This market is not open for trading. Pick a live market and try again."); return null; }
          if (m.end && m.end - Math.floor(Date.now() / 1000) < 180){ tradeStatus("This window is closing. Pick the next window and try again."); return null; }
          if (tradeBalanceGuard(amtRaw)) return null;
          var acctCheck = (window.ethereum && window.ethereum.request)
            ? window.ethereum.request({method: "eth_accounts"})
            : Promise.resolve([w]);
          return acctCheck.then(function(accs){
            if (!accs || !accs[0] || accs[0].toLowerCase() !== String(w).toLowerCase()){
              tradeStatus("Wallet account changed. Reconnect the wallet and try again.");
              return null;
            }
            return w;
          });
        });
      }).then(function(w){
        if (!w) return;
        S.tradeBusy = true;
        var btn = $("tradeBuyBtn");
        if (btn) { btn.disabled = true; btn.textContent = "Placing order…"; }
        tradeStatus("Placing your order…");
        var baseline = positionSizeFor(tok, S.walletPos);
        return apiPost("api.php?action=place_order", {
          address: w, token_id: tok, side: "BUY", order_mode: "MARKET",
          order_type: "GTC", total_cost: amtRaw, client_order_id: tradeClientOrderId(m, tok, amtRaw)
        }).then(function(j){
          S.tradeKey = null;
          S.tradeKeyFor = null;
          var oid = (j && j.order_id) || (j && j.data && j.data.order_id) || "";
          tradeStatus("Order placed" + (oid ? " (" + oid + ")" : "") + ". Checking if it filled…");
          return pollOrderFill(tok, baseline, false, label).then(function(msg){
            tradeStatus(msg);
            toastText(msg);
          });
        }).catch(function(err){
          /* A settled server answer ends this intent, so the
           * next tap is a new trade. A timeout or network
           * failure keeps the key, so a retry returns the
           * stored result instead of trading twice. */
          if (err && err.serverAnswered){ S.tradeKey = null; S.tradeKeyFor = null; }
          if (err && err.action) tradeStatusAction(err.message || "The order could not be placed.", err.action);
          else tradeStatus(err.message || "The order could not be placed.");
          loadBalance(); loadPositions();
        }).then(function(){
          S.tradeBusy = false;
          if (btn) btn.disabled = false;
          updateTradeConfirmLabel();
        });
      });
    }
    /* Modal focus: remember where focus was, return it on
     * close. Escape closes the open modal. */
    var modalReturnFocus = null;
    function rememberModalFocus(){
      try { modalReturnFocus = document.activeElement || null; } catch (e) { modalReturnFocus = null; }
    }
    function restoreModalFocus(){
      if (modalReturnFocus && modalReturnFocus.focus){
        try { modalReturnFocus.focus(); } catch (e) {}
      }
      modalReturnFocus = null;
    }
    function focusModal(id){
      var m = $(id); if (!m) return;
      var card = m.querySelector(".modal-card"); if (!card) return;
      var first = card.querySelector("input, select");
      if (!first) first = card.querySelector("button");
      if (first) setTimeout(function(){ try { first.focus(); } catch (e) {} }, 60);
    }
    function openModalCard(){
      var ids = ["depositModal", "withdrawModal", "transferModal"];
      for (var i = 0; i < ids.length; i++){
        var m = $(ids[i]);
        if (m && m.style.display !== "none" && m.style.display !== undefined && document.body.classList.contains("modal-open")) return m.querySelector(".modal-card");
      }
      return null;
    }
    document.addEventListener("keydown", function(e){
      if (e.key !== "Tab") return;
      var card = openModalCard();
      if (!card) return;
      var f = card.querySelectorAll("button, input, select, a[href], [tabindex]");
      var list = [];
      f.forEach(function(el){ if (!el.disabled && el.offsetParent !== null) list.push(el); });
      if (!list.length) return;
      var first = list[0], last = list[list.length - 1];
      if (e.shiftKey && document.activeElement === first){ e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && document.activeElement === last){ e.preventDefault(); first.focus(); }
    });
    document.addEventListener("focusin", function(e){
      var t = e.target;
      if (t && (t.tagName === "INPUT" || t.tagName === "SELECT") && t.closest && t.closest(".modal-card")){
        setTimeout(function(){ try { t.scrollIntoView({block: "center"}); } catch (err) {} }, 250);
      }
    });
    function modalIsOpen(id){
      var m = $(id);
      if (!m) return false;
      return m.style.display === "flex" || m.style.display === "";
    }
    /* deposit */
    function openDeposit(){
      rememberModalFocus();
      var md = $("depositModal");
      if (!md) return;
      /* Always open the deposit sheet, wallet or not. A toast
       * alone left the reader on whatever page they were on,
       * which read as Deposit landing on Docs. */
      md.style.display = "flex";
      document.body.classList.add("modal-open");
      paintModalBalances();
      var depConn = $("depConnectBtn"), depQuote = $("depQuoteBtn");
      if (!S.wallet){
        if (depConn) depConn.style.display = "";
        if (depQuote) depQuote.style.display = "none";
        depStatus(window.ethereum && window.ethereum.request
          ? "Connect your wallet to deposit USDT."
          : "No wallet found. Open this page in MetaMask, or install MetaMask and try again.");
      } else {
        if (depConn) depConn.style.display = "none";
        if (depQuote) depQuote.style.display = "";
        depStatus("");
        loadBalance();
      }
      focusModal("depositModal");
    }
    function closeDeposit(){
      var md = $("depositModal");
      if (md) md.style.display = "none";
      document.body.classList.remove("modal-open");
      var st = $("depStatus"); if (st) { st.style.display = "none"; st.textContent = ""; }
      var fee = $("depFee"); if (fee) { fee.style.display = "none"; fee.innerHTML = ""; }
      var send = $("depSendBtn"); if (send) send.style.display = "none";
      var quoteBtn = $("depQuoteBtn"); if (quoteBtn) quoteBtn.style.display = "";
      var connBtn = $("depConnectBtn"); if (connBtn) connBtn.style.display = "none";
      S.depQuote = null;
      restoreModalFocus();
    }
    function depStatus(msg){
      var el = $("depStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.className = "modal-status " + (/complete|ready|sent|confirmed|success|review/i.test(msg) ? "ok" : "err");
      el.textContent = msg;
    }
    /* Deposit status with a Link wallet button when the server says the
     * wallet needs linking first. */
    function depStatusAction(msg, action){
      var el = $("depStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.textContent = "";
      var span = document.createElement("span");
      span.textContent = msg;
      el.appendChild(span);
      if (action === "link"){
        var b = document.createElement("button");
        b.type = "button";
        b.className = "btn btn-lime";
        b.style.cssText = "min-height:38px;padding:6px 14px;font-size:13px;margin-left:10px";
        b.textContent = "Link wallet";
        b.addEventListener("click", function(){
          b.disabled = true;
          linkWallet().then(function(ok){
            if (ok && S.session) { depStatus(""); depositQuote(); }
            else b.disabled = false;
          }).catch(function(){ b.disabled = false; depStatusAction("Link failed. Please try again.", "link"); });
        });
        el.appendChild(b);
      }
    }
    /* Deposit networks the trading service serves. The list
     * matches the server exactly, so every option offered
     * here can finish on the server. */
    var DEPOSIT_CHAINS = {
      bsc: {label: "BNB Smart Chain (BSC)", chainId: "0x38", native: "BNB", usdt: "0x55d398326f99059fF775485246999027B3197955", decimals: 18},
      ethereum: {label: "Ethereum", chainId: "0x1", native: "ETH", usdt: "0xdAC17F958D2ee523a2206206994597C13D831ec7", decimals: 6},
      arbitrum: {label: "Arbitrum", chainId: "0xA4B1", native: "ETH", usdt: "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9", decimals: 6}
    };
    function depositChainInfo(chain){ return DEPOSIT_CHAINS[chain] || null; }
    function depositChainLabel(chain){
      var info = depositChainInfo(chain);
      return info ? info.label : String(chain || "").toUpperCase();
    }
    function decimalToUnits(value, decimals){
      var text = String(value === undefined || value === null ? "0" : value).trim();
      if (!/^\d+(\.\d+)?$/.test(text)) return null;
      var parts = text.split(".");
      var whole = parts[0].replace(/^0+(?=\d)/, "");
      if ((parts[1] || "").length > decimals) return null;
      var frac = (parts[1] || "").padEnd(decimals, "0");
      try { return BigInt(whole + frac); } catch (e) { return null; }
    }
    function unitsToDecimal(value, decimals){
      var text = value.toString().padStart(decimals + 1, "0");
      var whole = text.slice(0, text.length - decimals) || "0";
      var frac = text.slice(text.length - decimals).replace(/0+$/, "");
      return frac ? whole + "." + frac : whole;
    }
    function hexToBigInt(hex){
      try { return BigInt(hex || "0x0"); } catch (e) { return 0n; }
    }
    function shortWalletReason(err){
      var m = String((err && err.message) || err || "").replace(/^execution reverted:?\s*/i, "").replace(/\s+/g, " ").trim();
      var hexAt = m.indexOf("0x08c379a0");
      if (hexAt >= 0){
        try {
          var payload = m.slice(hexAt + 10).replace(/[^0-9a-fA-F].*$/, "");
          var len = parseInt(payload.slice(64, 128), 16);
          var bytes = payload.slice(128, 128 + len * 2);
          var text = "";
          for (var i = 0; i + 1 < bytes.length; i += 2) text += String.fromCharCode(parseInt(bytes.slice(i, i + 2), 16));
          if (text) m = m.slice(0, hexAt).trim() + " " + text;
        } catch (e) {}
      }
      m = m.replace(/0x[0-9a-fA-F]{16,}/g, "").replace(/\s+/g, " ").trim();
      if (!m) return "Check the wallet and try again.";
      return m.length > 90 ? m.slice(0, 90) + "..." : m;
    }
    /* The deposit contract pulls USDT from the wallet, so the wallet
     * must approve it first. Check the allowance, approve the exact
     * deposit total when it is short, and wait for that approval to
     * confirm before the deposit itself is simulated or sent. */
    function erc20Allowance(token, owner, spender){
      var data = "0xdd62ed3e" + String(owner).toLowerCase().replace(/^0x/, "").padStart(64, "0") + String(spender).toLowerCase().replace(/^0x/, "").padStart(64, "0");
      return window.ethereum.request({method: "eth_call", params: [{to: token, data: data}, "latest"]}).then(hexToBigInt);
    }
    function waitForReceipt(txHash){
      var started = Date.now();
      function poll(){
        return window.ethereum.request({method: "eth_getTransactionReceipt", params: [txHash]}).then(function(r){
          if (r && r.blockNumber) {
            if (r.status && String(r.status).toLowerCase() === "0x0") throw new Error("The approval transaction failed on chain. Try again.");
            return r;
          }
          if (Date.now() - started > 150000) throw new Error("The approval is taking long to confirm. Wait a minute, then tap Confirm deposit again.");
          return new Promise(function(res){ setTimeout(res, 2000); }).then(poll);
        });
      }
      return poll();
    }
    function ensureDepositAllowance(q, contract){
      var info = depositChainInfo(q.chain);
      if (!info) return Promise.reject(new Error("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."));
      var amount = decimalToUnits(q.amount, info.decimals);
      var bridge = decimalToUnits(q.lz_fee || "0", info.decimals);
      if (amount === null || bridge === null) return Promise.reject(new Error("Deposit amount is not valid for this network."));
      var needed = amount + bridge;
      return erc20Allowance(info.usdt, S.wallet, contract).then(function(allowance){
        if (allowance >= needed) return true;
        return window.ethereum.request({method: "eth_getBalance", params: [S.wallet, "latest"]}).then(function(balHex){
          if (hexToBigInt(balHex) <= 0n) throw new Error("Insufficient " + info.native + " for gas. Add " + info.native + " on " + info.label + ", then try again.");
          depStatus("Approve " + unitsToDecimal(needed, info.decimals) + " USDT in your wallet. This lets the deposit contract move your deposit on " + info.label + ".");
          var data = "0x095ea7b3" + String(contract).toLowerCase().replace(/^0x/, "").padStart(64, "0") + needed.toString(16).padStart(64, "0");
          return window.ethereum.request({
            method: "eth_sendTransaction",
            params: [{from: S.wallet, to: info.usdt, data: data, value: "0x0"}]
          }).catch(function(err){
            if (err && err.code === 4001) throw new Error("Approval was not confirmed in the wallet. Tap Confirm deposit and approve to continue.");
            throw new Error("Approval failed. " + shortWalletReason(err));
          }).then(function(txHash){
            depStatus("Approval sent. Waiting for it to confirm…");
            return waitForReceipt(txHash);
          }).then(function(){ depStatus("Approval confirmed. Checking deposit…"); return true; });
        });
      });
    }
    function parseNativeFeeUnits(q){
      var raw = q && q.native_fee;
      if (raw === null || raw === undefined || raw === "") return 0n;
      var text = String(raw).trim();
      if (/^\d+$/.test(text)) return BigInt(text);
      var units = decimalToUnits(text, 18);
      if (units === null) throw new Error("Deposit fee data is invalid. Review the deposit again.");
      return units;
    }
    function ensureDepositChain(chain){
      var info = depositChainInfo(chain);
      if (!info) return Promise.reject(new Error("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."));
      if (!window.ethereum || !window.ethereum.request) return Promise.reject(new Error("No wallet found. Open this page in MetaMask and try again."));
      return window.ethereum.request({method: "eth_chainId"}).then(function(current){
        if (String(current).toLowerCase() === info.chainId) return true;
        return window.ethereum.request({
          method: "wallet_switchEthereumChain",
          params: [{chainId: info.chainId}]
        }).then(function(){ return true; });
      }).catch(function(err){
        if (err && err.code === 4001) throw new Error("Chain switch was not approved. Approve the switch to " + info.label + ", then try again.");
        throw new Error("Switch your wallet to " + info.label + ", then try the deposit again.");
      });
    }
    function erc20Balance(token, owner){
      var data = "0x70a08231" + String(owner).toLowerCase().replace(/^0x/, "").padStart(64, "0");
      return window.ethereum.request({
        method: "eth_call",
        params: [{to: token, data: data}, "latest"]
      }).then(hexToBigInt);
    }
    function checkDepositBalances(q){
      var info = depositChainInfo(q.chain);
      if (!info) return Promise.reject(new Error("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."));
      return ensureDepositChain(q.chain).then(function(){
        return erc20Balance(info.usdt, S.wallet);
      }).then(function(balance){
        var amount = decimalToUnits(q.amount, info.decimals);
        var bridge = decimalToUnits(q.lz_fee || "0", info.decimals);
        if (amount === null || bridge === null) throw new Error("Deposit amount is not valid for this network.");
        var needed = amount + bridge;
        if (balance < needed){
          throw new Error("Insufficient USDT. This wallet has " + unitsToDecimal(balance, info.decimals) + " USDT on " + info.label + ". Add " + unitsToDecimal(needed, info.decimals) + " USDT to continue.");
        }
        return true;
      });
    }
    function checkDepositGas(q, contract, data, valueHex){
      var info = depositChainInfo(q.chain);
      if (!info) return Promise.reject(new Error("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."));
      var tx = {from: S.wallet, to: contract, data: data, value: valueHex};
      return window.ethereum.request({method: "eth_call", params: [tx, "latest"]}).catch(function(err){
        throw new Error("Deposit simulation failed. " + shortWalletReason(err));
      }).then(function(){
        return window.ethereum.request({method: "eth_estimateGas", params: [tx]}).catch(function(err){
          throw new Error("Gas estimate failed. " + shortWalletReason(err));
        });
      }).then(function(gasHex){
        return Promise.all([
          window.ethereum.request({method: "eth_gasPrice"}),
          window.ethereum.request({method: "eth_getBalance", params: [S.wallet, "latest"]})
        ]).then(function(values){
          var gas = hexToBigInt(gasHex);
          var gasPrice = hexToBigInt(values[0]);
          var balance = hexToBigInt(values[1]);
          var value = hexToBigInt(valueHex);
          var needed = value + (gas * gasPrice);
          if (balance < needed){
            throw new Error("Insufficient " + info.native + " for gas. Needs about " + unitsToDecimal(needed, 18) + " " + info.native + ". This wallet has " + unitsToDecimal(balance, 18) + " " + info.native + ".");
          }
          return true;
        });
      }).catch(function(err){
        var m = String((err && err.message) || "");
        if (m.indexOf("Insufficient ") === 0 || m.indexOf("Deposit simulation failed.") === 0 || m.indexOf("Gas estimate failed.") === 0) throw err;
        throw new Error("Deposit check failed. Confirm USDT and " + info.native + " balances, then try again.");
      });
    }
    function resetDepositQuote(){
      var hadQuote = !!S.depQuote;
      S.depQuote = null;
      var fee = $("depFee"); if (fee) { fee.style.display = "none"; fee.innerHTML = ""; }
      var send = $("depSendBtn"); if (send) send.style.display = "none";
      var qb = $("depQuoteBtn"); if (qb) { qb.style.display = ""; qb.disabled = false; qb.textContent = "Review deposit"; }
      depStatus(hadQuote ? "Amount changed. Review the deposit again." : "");
    }
    function depositQuote(){
      if (!S.wallet){ connectWallet(); return; }
      if (!S.session){
        depStatus("Linking wallet…");
        linkWallet().then(function(ok){
          if (ok && S.session) depositQuote();
          else depStatusAction("Please link your wallet to Prognos Labs first.", "link");
        }).catch(function(){ depStatusAction("Link failed. Please try again.", "link"); });
        return;
      }
      var amtRaw = ($("depAmount").value || "").trim();
      if (!/^\d+(\.\d{1,6})?$/.test(amtRaw) || Number(amtRaw) <= 0){
        depStatus("Enter an amount in USDT, greater than zero.");
        return;
      }
      var chain = $("depChain").value;
      if (!depositChainInfo(chain)){ depStatus("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."); return; }
      var qb = $("depQuoteBtn");
      if (qb) { qb.disabled = true; qb.textContent = "Reviewing…"; }
      depStatus("Reviewing deposit…");
      apiPost("api.php?action=deposit_fee", {
        address: S.wallet, chain: chain, token_amount: amtRaw
      }).then(function(j){
        var d = (j && j.data) ? j.data : j;
        /* The fee quote returns the network deposit fee as deposit_fee, in wei.
         * native_fee stays 0 in the same reply. The deposit contract
         * reverts with ZeroDepositFee when the fee sent is zero, so
         * deposit_fee is the value that must travel to sign_data and
         * to the transaction value. */
        var nf = (d && d.deposit_fee !== undefined && d.deposit_fee !== null && String(d.deposit_fee) !== "") ? d.deposit_fee : ((d && d.native_fee !== undefined) ? d.native_fee : null);
        var lz = (d && d.lz_fee !== undefined) ? d.lz_fee : null;
        var nfCheck = 0n;
        try { nfCheck = parseNativeFeeUnits({native_fee: nf}); } catch (e) { nfCheck = 0n; }
        if (nfCheck <= 0n){
          depStatus("Deposit fee unavailable. Tap Review deposit again.");
          return;
        }
        S.depQuote = {native_fee: nf, lz_fee: lz, amount: amtRaw, chain: chain, at: Date.now()};
        var fee = $("depFee");
        if (fee){
          fee.style.display = "";
          var info = depositChainInfo(chain);
          var nativeName = info ? info.native : "native coin";
          var feeUsdt = (lz === null || lz === undefined || String(lz) === "") ? "0" : String(lz);
          var feeText = feeUsdt + " USDT";
          try {
            var nfUnits = parseNativeFeeUnits({native_fee: nf});
            if (nfUnits > 0n) {
              var nativeText = Number(unitsToDecimal(nfUnits, 18)).toFixed(6).replace(/\.?0+$/, "") + " " + nativeName;
              feeText = (feeUsdt === "0") ? nativeText : nativeText + " + " + feeUsdt + " USDT";
            }
          } catch (e) { feeText = "Review again"; }
          var totalUsdt = amtRaw;
          try {
            var dec = info ? info.decimals : 6;
            var totalUnits = decimalToUnits(amtRaw, dec) + decimalToUnits(feeUsdt, dec);
            totalUsdt = unitsToDecimal(totalUnits, dec);
          } catch (e) {}
          var rows = "";
          rows += "<div class=\"fee-row\"><span>Deposit</span><strong>" + esc(amtRaw) + " USDT</strong></div>";
          rows += "<div class=\"fee-row\"><span>Network</span><strong>" + esc(depositChainLabel(chain)) + "</strong></div>";
          rows += "<div class=\"fee-row\"><span>Deposit fee</span><strong>" + esc(feeText) + "</strong></div>";
          rows += "<div class=\"fee-row\"><span>Wallet gas</span><strong>Paid in " + esc(nativeName) + "</strong></div>";
          rows += "<div class=\"fee-row total\"><span>You confirm</span><strong>" + esc(totalUsdt) + " USDT + gas</strong></div>";
          fee.innerHTML = rows;
        }
        var send = $("depSendBtn");
        if (send) send.style.display = "";
        if (qb) qb.style.display = "none";
        depStatus("Ready. Confirm " + amtRaw + " USDT in your wallet.");
      }).catch(function(err){
        if (err && err.action === "link"){
          S.session = null;
          try { localStorage.removeItem("prognos-session-v1"); } catch (e) {}
        }
        if (err && err.action) depStatusAction(err.message || "Could not review the deposit. Try again.", err.action);
        else depStatus(err.message || "Could not review the deposit. Try again.");
      }).then(function(){
        if (qb) { qb.disabled = false; qb.textContent = "Review deposit"; }
      });
    }
    function depositSend(){
      if (S.depSending) return;
      if (!S.wallet || !S.depQuote){
        depStatus("Review the deposit first.");
        return;
      }
      if (!window.ethereum || !window.ethereum.request){
        depStatus("No wallet found. Open this page in MetaMask and try again.");
        return;
      }
      var q = S.depQuote;
      /* A quote older than two minutes is stale: the fees can
       * have moved. Make the user review fresh figures. */
      if (!q.at || Date.now() - q.at > 120000){
        resetDepositQuote();
        depStatus("Deposit details expired. Review the deposit again.");
        return;
      }
      S.depSending = true;
      var sb = $("depSendBtn");
      if (sb) { sb.disabled = true; sb.textContent = "Checking…"; }
      depStatus("Checking wallet…");
      checkDepositBalances(q).then(function(){
        return window.ethereum.request({method: "eth_accounts"});
      }).then(function(accs){
        if (!accs || !accs[0] || accs[0].toLowerCase() !== S.wallet.toLowerCase()){
          resetDepositQuote();
          throw new Error("Wallet account changed. Reconnect the wallet and review the deposit again.");
        }
        if (sb) sb.textContent = "Preparing…";
        depStatus("Preparing deposit…");
        return apiPost("api.php?action=deposit_sign", {
          address: S.wallet, chain: q.chain, token_amount: q.amount,
          native_fee: q.native_fee, lz_fee: q.lz_fee
        });
      }).then(function(j){
        var d = (j && j.data) ? j.data : j;
        var contract = d && (d.contract_address || d.contractAddress);
        var data = d && (d.data || d.calldata);
        if (!contract || !data){
          depStatus("Deposit details incomplete. Try again.");
          return null;
        }
        /* When the signing data names a token, it must be the
         * known USDT contract for this network. */
        var info = depositChainInfo(q.chain);
        var respToken = d && (d.token_address || d.tokenAddress || d.token);
        if (respToken && info && String(respToken).toLowerCase() !== info.usdt.toLowerCase()){
          throw new Error("Deposit details did not match this network. Review the deposit again.");
        }
        var valueHex = "0x" + parseNativeFeeUnits(q).toString(16);
        if (sb) sb.textContent = "Checking…";
        depStatus("Checking deposit…");
        return ensureDepositAllowance(q, contract).then(function(){
          return checkDepositGas(q, contract, data, valueHex);
        }).then(function(){
          depStatus("Confirm in your wallet. It may show 0 " + (depositChainInfo(q.chain) ? depositChainInfo(q.chain).native : "native coin") + ". The USDT moves by contract.");
          return window.ethereum.request({
            method: "eth_sendTransaction",
            params: [{from: S.wallet, to: contract, data: data, value: valueHex}]
          });
        });
      }).then(function(txHash){
        if (!txHash) return;
        /* The reviewed quote is spent. Reset it before showing
         * the sent state, so the same quote can never be
         * confirmed a second time. */
        resetDepositQuote();
        depStatus("Deposit sent. Transaction " + txHash + ". Wait for it to confirm, then your balance updates.");
        toast("<b>Deposit sent.</b> Wait for confirmation, then your balance updates.");
        setTimeout(function(){ loadBalance(); }, 15000);
        setTimeout(function(){ loadBalance(); }, 40000);
      }).catch(function(err){
        if (err && err.action) depStatusAction((err && err.message) ? err.message : "The deposit could not be sent.", err.action);
        else depStatus((err && err.message) ? err.message : "The deposit could not be sent.");
      }).then(function(){
        S.depSending = false;
        if (sb) { sb.disabled = false; sb.textContent = "Confirm deposit"; }
      });
    }

    /* withdrawal. The server holds the signing and submit routes; the
     * page collects the amount, shows a receipt, asks the wallet for
     * one typed-data signature, submits it, then polls the status. */
    /* Fallback withdrawal table, used only if the server cannot be
     * reached. The live values come from the server (see below). */
    var WITHDRAW_CHAINS = {
      bsc: {label: "BNB Smart Chain (BSC)", chainId: "0x38", chainNum: 56, decimals: 18, min: "2.2", fee: "0.2", usdt: "0x55d398326f99059fF775485246999027B3197955"},
      ethereum: {label: "Ethereum", chainId: "0x1", chainNum: 1, decimals: 6, min: "4", fee: "2", usdt: "0xdAC17F958D2ee523a2206206994597C13D831ec7"},
      arbitrum: {label: "Arbitrum", chainId: "0xA4B1", chainNum: 42161, decimals: 6, min: "2.5", fee: "0.5", usdt: "0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9"}
    };
    /* Withdrawal minimums and fees come from the server, so a fee
     * change shows here without a site.js deploy. */
    function loadWithdrawFees(){
      return api("api.php?action=withdraw_fees").then(function(j){
        var chains = j && j.data && j.data.chains;
        if (!chains) return;
        Object.keys(chains).forEach(function(k){
          if (WITHDRAW_CHAINS[k] && chains[k]) {
            WITHDRAW_CHAINS[k].min = chains[k].min;
            WITHDRAW_CHAINS[k].fee = chains[k].fee;
            if (chains[k].label) WITHDRAW_CHAINS[k].label = chains[k].label;
          }
        });
        var sel = $("wdChain"); var mn = $("wdMinNote");
        if (sel && mn) { var info = WITHDRAW_CHAINS[sel.value]; if (info) mn.textContent = "Minimum " + info.min + " USDT on " + info.label + ". Network fee up to " + info.fee + " USDT."; }
      }).catch(function(){ /* keep the fallback table */ });
    }
    function ensureWithdrawChain(chain){
      var info = WITHDRAW_CHAINS[chain];
      if (!info) return Promise.reject(new Error("Choose BNB Smart Chain (BSC), Ethereum or Arbitrum."));
      if (!window.ethereum || !window.ethereum.request) return Promise.reject(new Error("No wallet found. Open this page in MetaMask and try again."));
      return window.ethereum.request({method: "eth_chainId"}).then(function(current){
        if (String(current).toLowerCase() === info.chainId.toLowerCase()) return true;
        return window.ethereum.request({
          method: "wallet_switchEthereumChain",
          params: [{chainId: info.chainId}]
        }).then(function(){ return true; });
      }).catch(function(err){
        if (err && err.code === 4001) throw new Error("Chain switch was not approved. Approve the switch to " + info.label + ", then try again.");
        throw new Error("Switch your wallet to " + info.label + ", then try the withdrawal again.");
      });
    }

    var tfInFlight = false;
    var tfReviewed = null; /* {amount: normalized string, idem: key} */
    function tfStatus(msg){
      var el = $("tfStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.className = "modal-status " + (/complete|ready|sent|confirmed|success|review/i.test(msg) ? "ok" : "err");
      el.textContent = msg;
    }
    function tfReset(){
      tfReviewed = null;
      var fee = $("tfFee"); if (fee){ fee.style.display = "none"; fee.textContent = ""; }
      var send = $("tfSendBtn"); if (send) send.style.display = "none";
      var rev = $("tfReviewBtn"); if (rev) rev.style.display = "";
    }
    /* Canonical amount form: 5.00 becomes 5, 05.50 becomes
     * 5.5. The receipt prints this exact string and the same
     * string is sent, so what was reviewed is what moves. */
    function normalizeAmount(raw){
      var m = /^(\d+)(?:\.(\d+))?$/.exec(String(raw || "").trim());
      if (!m) return null;
      var whole = m[1].replace(/^0+(?=\d)/, "");
      var frac = (m[2] || "").replace(/0+$/, "");
      return frac ? whole + "." + frac : whole;
    }
    function openTransfer(prefill){
      rememberModalFocus();
      if (!S.wallet){
        connectWallet().then(function(){ if (S.wallet) openTransfer(prefill); });
        return;
      }
      var m = $("transferModal");
      if (!m) return;
      m.style.display = "";
      document.body.classList.add("modal-open");
      paintModalBalances();
      focusModal("transferModal");
      tfReset();
      tfStatus("");
      var amt = $("tfAmount");
      loadBalance().then(function(){
        /* Prefill only an empty field, so digits typed while
         * the balance call was in flight are never replaced. */
        if (!amt || amt.value.trim() !== "") return;
        var pre = normalizeAmount(prefill || "");
        if (pre && Number(pre) >= 0.01){ amt.value = pre; return; }
        if (S.vaultBal !== null && S.vaultBal !== undefined && Number(S.vaultBal) > 0){
          var micro = Math.floor(Number(S.vaultBal) * 1000000) / 1000000;
          var txt = normalizeAmount(micro.toFixed(6));
          if (txt && Number(txt) >= 0.01) amt.value = txt;
        }
      });
    }
    function closeTransfer(){
      var m = $("transferModal");
      if (m) m.style.display = "none";
      document.body.classList.remove("modal-open");
      restoreModalFocus();
    }
    function transferReview(){
      var amtRaw = ($("tfAmount") ? $("tfAmount").value : "").trim();
      if (!/^\d+(\.\d{1,6})?$/.test(amtRaw)){
        tfStatus("Enter an amount in USDT, for example 5 or 5.25.");
        return;
      }
      var amtStr = normalizeAmount(amtRaw);
      var amt = Number(amtStr);
      if (!amtStr || !isFinite(amt) || amt < 0.01){
        tfStatus("Enter an amount of at least 0.01 USDT.");
        return;
      }
      if (S.vaultBal !== null && S.vaultBal !== undefined && Number(S.vaultBal) + 0.005 < amt){
        tfStatus("Your Vault balance is $" + Number(S.vaultBal).toFixed(2) + ". Move up to that amount.");
        return;
      }
      var amtEl = $("tfAmount");
      if (amtEl) amtEl.value = amtStr;
      var fee = $("tfFee");
      if (fee){
        fee.style.display = "";
        fee.innerHTML =
          "<div class=\"fee-row\"><span>Move</span><strong>" + esc(amtStr) + " USDT</strong></div>" +
          "<div class=\"fee-row\"><span>From</span><strong>Your Vault</strong></div>" +
          "<div class=\"fee-row\"><span>To</span><strong>Your trading balance</strong></div>" +
          "<div class=\"fee-row total\"><span>Fee</span><strong>None. No signature.</strong></div>";
      }
      /* The idempotency key is minted at review and stored
       * with the review, so every retry of this move carries
       * the same key. */
      tfReviewed = {amount: amtStr, idem: newIdempotencyKey()};
      var send = $("tfSendBtn"); if (send) send.style.display = "";
      var rev = $("tfReviewBtn"); if (rev) rev.style.display = "none";
      tfStatus("");
    }
    function transferSend(retried){
      if (tfInFlight){ tfStatus("Your move is already in progress. Wait a moment."); return; }
      if (!tfReviewed){ tfStatus("Review the move first."); return; }
      var amtNow = normalizeAmount(($("tfAmount") ? $("tfAmount").value : "").trim());
      if (amtNow !== tfReviewed.amount){ tfReset(); tfStatus("The amount changed. Review the move again."); return; }
      tfInFlight = true;
      tfStatus("Moving USDT to your trading balance...");
      apiPost("api.php?action=transfer_to_trading", {address: S.wallet, amount: tfReviewed.amount, idempotency_key: tfReviewed.idem}).then(function(j){
        tfInFlight = false;
        if (j && j.data && j.data.trading_balance !== undefined){
          tfStatus("Moved. Your trading balance is $" + Number(j.data.trading_balance).toFixed(2) + ".");
          tfReset();
          loadBalance();
        } else {
          tfStatus("Your transfer is processing. Check your balance in a moment.");
          loadBalance();
        }
      }).catch(function(err){
        tfInFlight = false;
        if (err && err.action === "link"){
          /* Retry once, and only when the link actually
           * finished. A rejected signature ends here with a
           * plain message instead of a prompt loop. */
          if (retried){ tfStatus("Please link your wallet to Prognos Labs first."); return; }
          linkWallet().then(function(ok){
            if (ok && S.session) transferSend(true);
            else tfStatus("Please link your wallet to Prognos Labs first.");
          }).catch(function(){ tfStatus("Link failed. Please try again."); });
          return;
        }
        /* A settled refusal ends this review. Processing,
         * timeout and restore answers keep the review and its
         * key, so a retry reconciles instead of moving twice. */
        if (err && err.status === 400) tfReset();
        tfStatus(err && err.message ? err.message : "The move could not be completed. Please try again.");
      });
    }
    function openWithdraw(){
      rememberModalFocus();
      var md = $("withdrawModal");
      if (!md) return;
      if (!S.wallet){
        connectWallet().then(function(w){
          if (w) { md.style.display = "flex"; document.body.classList.add("modal-open"); paintModalBalances(); loadBalance(); loadWithdrawHistory(); focusModal("withdrawModal"); }
          else { md.style.display = "flex"; document.body.classList.add("modal-open"); wdStatus("Connect your wallet to withdraw."); focusModal("withdrawModal"); }
        }).catch(function(){ md.style.display = "flex"; document.body.classList.add("modal-open"); wdStatus("Wallet connection failed. Try again."); focusModal("withdrawModal"); });
        return;
      }
      md.style.display = "flex";
      document.body.classList.add("modal-open");
      paintModalBalances(); loadBalance();
      loadWithdrawHistory();
      focusModal("withdrawModal");
    }
    function closeWithdraw(){
      stopWdCountdown();
      var md = $("withdrawModal");
      if (md) md.style.display = "none";
      document.body.classList.remove("modal-open");
      wdStatus("");
      var fee = $("wdFee"); if (fee) { fee.style.display = "none"; fee.innerHTML = ""; }
      var send = $("wdSendBtn"); if (send) send.style.display = "none";
      var rb = $("wdReviewBtn"); if (rb) rb.style.display = "";
      S.wdReview = null;
      restoreModalFocus();
    }
    function wdStatus(msg){
      var el = $("wdStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.className = "modal-status " + (/complete|ready|sent|confirmed|success|review/i.test(msg) ? "ok" : "err");
      el.textContent = msg;
    }
    function wdStatusAction(msg, action){
      var el = $("wdStatus");
      if (!el) return;
      if (!msg){ el.style.display = "none"; el.textContent = ""; return; }
      el.style.display = "";
      el.textContent = "";
      var span = document.createElement("span");
      span.textContent = msg;
      el.appendChild(span);
      if (action === "link"){
        resetWithdrawReview();
        var b = document.createElement("button");
        b.type = "button";
        b.className = "btn btn-lime";
        b.style.cssText = "min-height:38px;padding:6px 14px;font-size:13px;margin-left:10px";
        b.textContent = "Link wallet";
        b.addEventListener("click", function(){
          b.disabled = true;
          linkWallet().then(function(ok){
            if (ok && S.session) { wdStatus(""); withdrawReview(); }
            else b.disabled = false;
          }).catch(function(){ b.disabled = false; wdStatusAction("Link failed. Please try again.", "link"); });
        });
        el.appendChild(b);
      }
    }
    var wdCountdownTimer = null;
    function stopWdCountdown(){
      if (wdCountdownTimer){ clearInterval(wdCountdownTimer); wdCountdownTimer = null; }
    }
    function startWdCountdown(){
      stopWdCountdown();
      var left = 120;
      wdCountdownTimer = setInterval(function(){
        left -= 1;
        var el = $("wdValid");
        if (left <= 0){
          stopWdCountdown();
          resetWithdrawReview();
          wdStatus("The review expired. Review the withdrawal again.");
          return;
        }
        if (el) el.textContent = Math.floor(left / 60) + ":" + String(left % 60).padStart(2, "0");
      }, 1000);
    }
    function resetWithdrawReview(){
      stopWdCountdown();
      S.wdReview = null;
      var fee = $("wdFee"); if (fee) { fee.style.display = "none"; fee.innerHTML = ""; }
      var send = $("wdSendBtn"); if (send) send.style.display = "none";
      var rb = $("wdReviewBtn"); if (rb) rb.style.display = "";
    }
    function newIdempotencyKey(){
      try { if (window.crypto && crypto.randomUUID) return crypto.randomUUID(); } catch (e) {}
      return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, function(c){
        var r = Math.random() * 16 | 0, v = c === "x" ? r : (r & 0x3 | 0x8);
        return v.toString(16);
      });
    }
    function decodeTypedData(raw){
      if (!raw) return null;
      if (typeof raw === "object") return raw;
      var s = String(raw).trim();
      try { return JSON.parse(s); } catch (e) {}
      if (/^0x[0-9a-fA-F]+$/.test(s)){
        try {
          var hex = s.slice(2), txt = "";
          for (var i = 0; i + 1 < hex.length; i += 2) txt += String.fromCharCode(parseInt(hex.substr(i, 2), 16));
          return JSON.parse(txt);
        } catch (e) { return null; }
      }
      return null;
    }
    function withdrawReview(){
      if (!S.wallet){ connectWallet(); return; }
      if (!S.session){
        wdStatus("Linking wallet…");
        linkWallet().then(function(ok){
          if (ok && S.session) withdrawReview();
          else wdStatusAction("Please link your wallet to Prognos Labs first.", "link");
        }).catch(function(){ wdStatusAction("Link failed. Please try again.", "link"); });
        return;
      }
      var amtRaw = ($("wdAmount").value || "").trim();
      var chain = $("wdChain").value;
      var info = WITHDRAW_CHAINS[chain];
      if (!info){ wdStatus("Pick a network."); return; }
      if (!/^\d+(\.\d{1,6})?$/.test(amtRaw) || Number(amtRaw) <= 0){
        wdStatus("Enter an amount in USDT, greater than zero.");
        return;
      }
      if (Number(amtRaw) < Number(info.min)){
        wdStatus("Minimum withdrawal on " + info.label + " is " + info.min + " USDT.");
        return;
      }
      if (S.vaultBal !== null && S.vaultBal !== undefined && Number(S.vaultBal) + 0.005 < Number(amtRaw)){
        wdStatus("Your Vault balance is $" + Number(S.vaultBal).toFixed(2) + ". Withdraw up to that amount.");
        return;
      }
      var rb = $("wdReviewBtn");
      if (rb) { rb.disabled = true; rb.textContent = "Reviewing…"; }
      wdStatus("Reviewing withdrawal…");
      apiPost("api.php?action=withdraw_sign", {
        address: S.wallet, chain: chain, token_amount: amtRaw, token_address: info.usdt
      }).then(function(j){
        var d = (j && j.data) ? j.data : j;
        var typed = decodeTypedData(d && (d.data || d.typed_data || d.typedData));
        var ts = d && d.timestamp;
        if (!typed || !typed.message || !ts){
          wdStatus("Withdrawal details incomplete. Try again.");
          return;
        }
        var msg = typed.message;
        var wantUnits = decimalToUnits(amtRaw, info.decimals).toString();
        if (!typed.domain || Number(typed.domain.chainId) !== info.chainNum ||
            String(msg.receiver || "").toLowerCase() !== S.wallet.toLowerCase() ||
            String(msg.amount) !== wantUnits){
          wdStatus("The amount, network or destination returned does not match this page. Review again.");
          return;
        }
        S.wdReview = {typed: typed, timestamp: ts, amount: amtRaw, chain: chain, idem: newIdempotencyKey(), reviewedAt: Date.now()};
        var fee = $("wdFee");
        if (fee){
          fee.style.display = "";
          var rows = "";
          rows += "<div class=\"fee-row\"><span>Withdrawal</span><strong>" + esc(amtRaw) + " USDT</strong></div>";
          rows += "<div class=\"fee-row\"><span>Network</span><strong>" + esc(info.label) + "</strong></div>";
          rows += "<div class=\"fee-row\"><span>To</span><strong title=\"" + esc(S.wallet) + "\">Your wallet " + esc(shortAddr(S.wallet)) + "</strong></div>";
          var feeNum = Number(info.fee || 0);
          var recvNum = Math.round((Number(amtRaw) - feeNum) * 1000000) / 1000000;
          var recvTxt = recvNum > 0 ? String(recvNum) : "0";
          rows += "<div class=\"fee-row\"><span>Network fee</span><strong>Up to " + esc(info.fee) + " USDT</strong></div>";
          rows += "<div class=\"fee-row\"><span>You receive</span><strong>At least " + esc(recvTxt) + " USDT</strong></div>";
          rows += "<div class=\"fee-row\"><span>Review valid for</span><strong id=\"wdValid\">2:00</strong></div>";
          rows += "<div class=\"fee-row total\"><span>You sign</span><strong>One signature. No gas.</strong></div>";
          fee.innerHTML = rows;
        }
        var send = $("wdSendBtn");
        if (send) send.style.display = "";
        if (rb) rb.style.display = "none";
        startWdCountdown();
        wdStatus("Ready. Confirm the withdrawal in your wallet.");
      }).catch(function(err){
        if (err && err.action === "link"){
          S.session = null;
          try { localStorage.removeItem("prognos-session-v1"); } catch (e) {}
        }
        if (err && err.action) wdStatusAction(err.message || "Could not review the withdrawal. Try again.", err.action);
        else wdStatus(err.message || "Could not review the withdrawal. Try again.");
      }).then(function(){
        if (rb) { rb.disabled = false; rb.textContent = "Review withdrawal"; }
      });
    }
    function withdrawSend(){
      if (!S.wallet || !S.wdReview){
        wdStatus("Review the withdrawal first.");
        return;
      }
      if (!window.ethereum || !window.ethereum.request){
        wdStatus("No wallet found. Open this page in MetaMask and try again.");
        return;
      }
      if (S.wdSending) return;
      var r = S.wdReview;
      var info = WITHDRAW_CHAINS[r.chain];
      /* A review older than two minutes is stale: the signing window
       * may have moved on. Make the user review fresh details. */
      if (!r.reviewedAt || Date.now() - r.reviewedAt > 120000 || Date.now() - Number(r.timestamp) > 120000){
        resetWithdrawReview();
        wdStatus("Withdrawal details expired. Review again.");
        return;
      }
      S.wdSending = true;
      var sb = $("wdSendBtn");
      if (sb) { sb.disabled = true; sb.textContent = "Checking…"; }
      wdStatus("Checking wallet…");
      ensureWithdrawChain(r.chain).then(function(){
        return window.ethereum.request({method: "eth_accounts"});
      }).then(function(accs){
        if (!accs || !accs[0] || accs[0].toLowerCase() !== S.wallet.toLowerCase()){
          resetWithdrawReview();
          throw new Error("Wallet account changed. Reconnect the wallet and review the withdrawal again.");
        }
        /* Re-assert the payload against the exact account about to
         * sign, not only the account seen at review time. */
        var msg = r.typed && r.typed.message;
        var wantUnits = decimalToUnits(r.amount, info.decimals).toString();
        if (!msg || !r.typed.domain || Number(r.typed.domain.chainId) !== info.chainNum ||
            String(msg.receiver || "").toLowerCase() !== accs[0].toLowerCase() ||
            String(msg.amount) !== wantUnits){
          resetWithdrawReview();
          throw new Error("The amount, network or destination returned does not match this page. Review again.");
        }
        if (sb) sb.textContent = "Sign in wallet…";
        wdStatus("Sign the withdrawal in your wallet.");
        return window.ethereum.request({
          method: "eth_signTypedData_v4",
          params: [S.wallet, JSON.stringify(r.typed)]
        });
      }).then(function(sig){
        var clean = String(sig || "").replace(/^0x/, "");
        if (!/^[0-9a-fA-F]{130}$/.test(clean)) throw new Error("Your wallet returned an incomplete signature. Try signing again.");
        var v = parseInt(clean.substr(128, 2), 16);
        if (v < 27) v += 27;
        if (sb) sb.textContent = "Submitting…";
        wdStatus("Submitting withdrawal…");
        return apiPost("api.php?action=withdraw_submit", {
          address: S.wallet, chain: r.chain, token_amount: r.amount,
          token_address: info.usdt, r: "0x" + clean.substr(0, 64), s: "0x" + clean.substr(64, 64), v: v,
          timestamp: r.timestamp, idempotency_key: r.idem
        });
      }).then(function(j){
        var d = (j && j.data) ? j.data : j;
        var eventId = d && d.event_id;
        S.wdReview = null;
        if (sb) sb.style.display = "none";
        var rb = $("wdReviewBtn"); if (rb) rb.style.display = "";
        loadBalance();
        loadWithdrawHistory();
        if (eventId) pollWithdrawStatus(eventId);
        else wdStatus("Withdrawal submitted. It can take a few minutes to arrive in your wallet.");
      }).catch(function(err){
        if (err && (err.code === 4001 || /reject|denied|cancel/i.test(String(err.message || "")))){
          wdStatus("Signature cancelled. Nothing was withdrawn.");
        } else if (err && err.action){
          wdStatusAction(err.message || "The withdrawal could not be sent.", err.action);
        } else {
          wdStatus((err && err.message) ? err.message : "The withdrawal could not be sent.");
        }
      }).then(function(){
        S.wdSending = false;
        if (sb) { sb.disabled = false; sb.textContent = "Confirm withdrawal"; }
      });
    }
    function pollWithdrawStatus(eventId){
      var tries = 0;
      wdStatus("Withdrawal submitted. Processing…");
      function step(){
        tries++;
        api("api.php?action=withdraw_status&address=" + encodeURIComponent(S.wallet) + "&event_id=" + encodeURIComponent(eventId)).then(function(j){
          var d = (j && j.data) ? j.data : j;
          var st = d && (d.status !== undefined ? Number(d.status) : null);
          if (st === 20){
            wdStatus("Withdrawal complete. USDT has arrived in your wallet.");
            toast("<b>Withdrawal complete.</b> USDT has arrived in your wallet.");
            loadBalance();
            loadWithdrawHistory();
            return;
          }
          if (st === 30){
            wdStatus("Withdrawal failed. Your balance was not charged. Review and try again.");
            loadBalance();
            loadWithdrawHistory();
            return;
          }
          if (tries >= 24){
            wdStatus("Withdrawal submitted. It can take a few minutes to arrive. Check your wallet.");
            loadBalance();
            loadWithdrawHistory();
            return;
          }
          wdStatus(st === 11 ? "Withdrawal confirming…" : (st === 0 ? "Withdrawal submitted. Waiting for confirmation…" : "Withdrawal submitted. Processing…"));
          setTimeout(step, 5000);
        }).catch(function(){
          if (tries >= 24){ wdStatus("Withdrawal submitted. It can take a few minutes to arrive. Check your wallet."); return; }
          setTimeout(step, 5000);
        });
      }
      setTimeout(step, 3000);
    }
    function loadWithdrawHistory(){
      var box = $("wdHistory");
      if (!box || !S.wallet || !S.session) return;
      api("api.php?action=withdraw_local&address=" + encodeURIComponent(S.wallet)).then(function(j){
        var items = (j && j.items) || [];
        if (!items.length){ box.innerHTML = ""; return; }
        var rows = "<div class=\"modal-label\" style=\"margin-top:14px\">RECENT WITHDRAWALS</div>";
        items.slice(0, 5).forEach(function(it){
          var info = WITHDRAW_CHAINS[it.chain];
          var when = it.submitted_at ? new Date(it.submitted_at * 1000).toLocaleString() : "";
          rows += "<div class=\"fee-row\"><span>" + esc(it.token_amount) + " USDT · " + esc(info ? info.label : it.chain) + "</span><strong>" + esc(when) + "</strong></div>";
        });
        box.innerHTML = rows;
      }).catch(function(){ box.innerHTML = "<p class=\"modal-note\">Withdrawal history unavailable.</p>"; });
    }

    /* market model */
    var GENERIC_TAGS = {recurring:1, "up-or-down":1, "hide-from-new":1, "5m":1, "15m":1, "1h":1, "4h":1, "1d":1, crypto:1, "crypto-prices":1};
    function groupOf(m){
      var tags = m.tags || [];
      for (var i = 0; i < tags.length; i++){
        var slug = (tags[i].slug || "").toLowerCase();
        if (!slug || GENERIC_TAGS[slug]) continue;
        var label = tags[i].label && tags[i].label.en ? tags[i].label.en : tags[i].slug;
        return label.charAt(0).toUpperCase() + label.slice(1);
      }
      return "More markets";
    }
    function windowOf(m){
      var tags = m.tags || [];
      for (var i = 0; i < tags.length; i++){
        var slug = (tags[i].slug || "").toUpperCase();
        if (/^\d+[MHD]$/.test(slug) || slug === "5M" || slug === "15M" || slug === "1H" || slug === "4H" || slug === "1D") return slug;
      }
      return "-";
    }
    var ASSET_SLUGS = {bitcoin:"BTC", btc:"BTC", ethereum:"ETH", eth:"ETH", ether:"ETH", xrp:"XRP", ripple:"XRP", solana:"SOL", sol:"SOL", dogecoin:"DOGE", doge:"DOGE", bnb:"BNB", binance:"BNB", hyperliquid:"HYPE", hype:"HYPE", zcash:"ZEC", zec:"ZEC"};
    var ASSET_LABELS = {BTC:"Bitcoin", ETH:"Ethereum", XRP:"XRP", SOL:"Solana", DOGE:"Dogecoin", BNB:"BNB", HYPE:"Hyperliquid", ZEC:"ZCash"};
    /* v1.1.4: official asset logos, bundled in asset-icons/ (no hotlinks). */
    var ASSET_ICONS = {BTC:"asset-icons/btc.png", ETH:"asset-icons/eth.png", XRP:"asset-icons/xrp.png", SOL:"asset-icons/sol.png", DOGE:"asset-icons/doge.png", BNB:"asset-icons/bnb.png", HYPE:"asset-icons/hype.png", ZEC:"asset-icons/zec.png"};
    function assetIcon(code){ return (code && ASSET_ICONS[code]) || null; }
    function assetLogoHTML(code, cls){
      var src = assetIcon(code);
      if (!src) return "";
      return '<img class="asset-logo ' + cls + '" src="' + src + '" alt="' + esc((ASSET_LABELS[code] || code) + " logo") + '" width="24" height="24" loading="lazy" onerror="this.remove()" />';
    }
    /* muted accent per asset: sector tab dot and card dot. */
    var SECTOR_COLORS = {BTC:"#B08A00", ETH:"#5E548E", XRP:"#2F6690", SOL:"#3D7A5E", DOGE:"#A9713F", BNB:"#7A7D2B", HYPE:"#9C5B7A", ZEC:"#5F7A8A"};
    function sectorColor(key){ return SECTOR_COLORS[key] || "#6E6A61"; }
    function assetOf(m){
      var tags = m.tags || [];
      for (var i = 0; i < tags.length; i++){
        var s = (tags[i].slug || "").toLowerCase();
        if (ASSET_SLUGS[s]) return ASSET_SLUGS[s];
      }
      var q = (m.question || "").toLowerCase();
      var names = [["bitcoin","BTC"],["ethereum","ETH"],["ether","ETH"],["xrp","XRP"],["ripple","XRP"],["solana","SOL"],["dogecoin","DOGE"],["doge","DOGE"],["bnb","BNB"],["hyperliquid","HYPE"],["zcash","ZEC"]];
      for (var j = 0; j < names.length; j++){
        if (q.indexOf(names[j][0]) !== -1) return names[j][1];
      }
      return null;
    }
    /* sectors come from the live data, nothing hardcoded, so a new asset gets its own sector. */
    function sectorOf(m){
      var a = assetOf(m);
      if (a) return {key: a, label: ASSET_LABELS[a] || a};
      var g = groupOf(m);
      return {key: "g:" + g, label: g};
    }
    function sectorCounts(){
      var c = {};
      S.markets.forEach(function(m){
        var k = statusOf(m).key;
        if (k !== "open" && k !== "upcoming") return;
        var s = sectorOf(m);
        if (!c[s.key]) c[s.key] = {key: s.key, label: s.label, n: 0};
        c[s.key].n++;
      });
      var list = Object.keys(c).map(function(k){ return c[k]; });
      list.sort(function(a, b){ return b.n - a.n || (a.label < b.label ? -1 : 1); });
      return list;
    }
    /* sector filter, then search. search spans all sectors; the sector menu only filters when nothing is being searched. */
    function visibleMarkets(){
      var list = S.markets;
      if (!S.query && S.sector === "ended"){
        list = list.filter(function(m){ var k = statusOf(m).key; return k === "closed" || k === "resolved"; });
      } else if (!S.query){
        list = list.filter(function(m){ var k = statusOf(m).key; return k === "open" || k === "upcoming"; });
        if (S.sector && S.sector !== "all"){
          list = list.filter(function(m){ return sectorOf(m).key === S.sector; });
        }
      }
      if (S.query){
        var q = S.query;
        list = list.filter(function(m){
          var a = assetOf(m);
          var hay = ((a ? (ASSET_LABELS[a] || a) + " " + a + " " : "") + (m.question || "")).toLowerCase();
          return hay.indexOf(q) !== -1;
        });
      }
      return list;
    }
    function windowSecs(m){
      var w = windowOf(m);
      if (w === "5M") return 300;
      if (w === "15M") return 900;
      if (w === "1H") return 3600;
      if (w === "4H") return 14400;
      if (w === "1D") return 86400;
      return 300;
    }
    function normMarket(raw){
      var q = raw.question && raw.question.en ? raw.question.en : (raw.question || "");
      var outs = (raw.outcomes || []).map(function(o){
        return {label: (o.outcome && o.outcome.en) ? o.outcome.en : "Outcome", tokenId: o.token_id || ""};
      });
      while (outs.length < 2) outs.push({label: outs.length === 0 ? "Yes" : "No", tokenId: ""});
      var bid = num(raw.best_bid), ask = num(raw.best_ask), last = num(raw.last_trade_price);
      var p0 = null;
      if (bid !== null && ask !== null) p0 = (bid + ask) / 2;
      else if (bid !== null) p0 = bid;
      else if (ask !== null) p0 = ask;
      else if (last !== null && last > 0) p0 = last;
      return {
        id: raw.market_id || "",
        question: String(q).slice(0, 300),
        status: raw.status || "",
        closed: !!raw.closed,
        start: Number(raw.start_date) || 0,
        end: Number(raw.end_date) || 0,
        volume: raw.volume,
        vol24: raw.volume_24hr,
        last: last,
        bid: bid, ask: ask,
        p0: p0,
        p1: p0 === null ? null : 1 - p0,
        outcomes: outs.slice(0, 2),
        tags: raw.tags || [],
        desc: raw.description && raw.description.en ? raw.description.en : "",
        source: raw.resolution_source || "",
        winOutcome: raw.winning_outcome || "",
        resolvedAt: raw.resolved_at || null
      };
    }
    /* ---- Sports ---- */
    /* Multiplier = 1 / ask, where ask is the price paid to buy.
       Shown to 2 decimals, trailing .00 stripped (25x, not 25.00x).
       Cents are the ask rounded to whole cents. */
    /* A price at either edge is not a usable quote: 0.001 would
       print 1000x beside 0c, and 0.999 would print 1x beside 100c.
       No multiplier and no cents are shown for such a price. */
    function sportsPriceSane(ask){
      var a = num(ask);
      return a !== null && a > 0.01 && a < 0.99;
    }
    function fmtMult(ask){
      if (!sportsPriceSane(ask)) return "No price yet";
      var m = 1 / num(ask);
      var s = m.toFixed(2);
      if (s.slice(-3) === ".00") s = s.slice(0, -3);
      return s + "x";
    }
    function fmtCents(ask){
      if (!sportsPriceSane(ask)) return "No price yet";
      return Math.round(num(ask) * 100) + "c";
    }
    function sportsChance(ask){
      return sportsPriceSane(ask) ? fmtCents(ask) + " chance" : "No price yet";
    }
    /* Featured logo: the image stays hidden until it has loaded, so
       a slow or broken team logo never paints a broken image glyph.
       The initials badge is the fallback. */
    function setFeatLogo(src, initials){
      var img = $("featLogo"), init = $("featLogoInit");
      var text = String(initials || "").trim().slice(0, 3).toUpperCase();
      if (init){ init.textContent = text; init.style.display = text ? "" : "none"; }
      if (!img) return;
      img.onload = null; img.onerror = null;
      img.style.display = "none";
      img.alt = "";
      if (!src){ img.removeAttribute("src"); return; }
      img.onload = function(){
        img.style.display = "";
        if (init) init.style.display = "none";
      };
      img.onerror = function(){
        img.style.display = "none";
        img.removeAttribute("src");
        if (init && text) init.style.display = "";
      };
      img.src = src;
      if (img.complete && img.naturalWidth > 0) img.onload();
    }
    /* Payout for a stake at an ask price, before any fee. A $5 stake
       at 96c pays $5.21 if correct (5 / 0.96 = 5.2083). */
    function sportsPayout(stake, ask){
      if (!sportsPriceSane(ask)) return null;
      return stake / num(ask);
    }
    function sportsText(v){
      if (v === null || v === undefined) return "";
      if (typeof v === "string") return v;
      if (v.en) return v.en;
      return "";
    }
    function sportsTime(v){
      var n = num(v);
      if (n !== null && n > 1000000000) return n;
      if (typeof v === "string" && v){
        var t = Date.parse(v);
        if (!isNaN(t)) return Math.floor(t / 1000);
      }
      return 0;
    }
    function normSportsEvent(raw){
      var teams = (raw.teams || []).map(function(t){
        return {
          name: sportsText(t.name) || sportsText(t.alias) || "",
          abbr: sportsText(t.abbreviation) || "",
          logo: (typeof t.logo === "string") ? t.logo : ""
        };
      });
      var tags = (raw.tags || []).map(function(t){ return t.slug || ""; });
      return {
        id: raw.event_id || "",
        title: sportsText(raw.title) || "",
        teams: teams,
        start: sportsTime(raw.game_start_time || raw.start_time),
        end: sportsTime(raw.end_date),
        live: !!raw.live,
        ended: !!raw.ended,
        closed: !!raw.closed,
        active: raw.active !== false,
        matchStatus: raw.match_status || "",
        volume: raw.volume,
        tags: tags,
        desc: sportsText(raw.description) || "",
        source: raw.resolution_source || ""
      };
    }
    /* Keep every outcome: 1X2 legs are three separate markets and a
       totals market has Over and Under. Do not slice to two.
       accepting_orders is read per market. false means unbuyable.
       A missing field means unbuyable until confirmed, so it is kept
       as null, never defaulted to true. */
    function normSportsMarket(raw){
      var outs = (raw.outcomes || []).map(function(o){
        return {label: sportsText(o.outcome) || "Outcome", tokenId: o.token_id || ""};
      });
      var bid = num(raw.best_bid), ask = num(raw.best_ask);
      return {
        id: raw.market_id || "",
        eventId: raw.event_id || "",
        question: sportsText(raw.question) || "",
        group: sportsText(raw.group_item_title) || "",
        type: raw.sports_market_type || "",
        status: raw.status || "",
        closed: !!raw.closed,
        end: Number(raw.end_date) || 0,
        volume: raw.volume,
        vol24: raw.volume_24hr,
        last: num(raw.last_trade_price),
        bid: bid, ask: ask,
        outcomes: outs,
        accepting: (raw && Object.prototype.hasOwnProperty.call(raw, "accepting_orders")) ? !!raw.accepting_orders : null
      };
    }
    /* A sports market is buyable only when DexBuilder says it is
       accepting orders. Trading is disabled in this build in any
       case, so this only decides the status label, never enables a
       buy button. */
    function sportsBuyable(m){
      return !!(m && m.accepting === true);
    }
    function sportsStatusLabel(m, ev){
      if (!m) return "NO MARKETS";
      if (m.closed || (ev && ev.closed)) return "CLOSED";
      if (ev && (ev.ended || ev.matchStatus === "finished")) return "FINISHED";
      /* Only an explicit false means not accepting. The live
         payload omits accepting_orders, and unknown must not be
         printed as a refusal. */
      if (m.accepting === false) return "NOT ACCEPTING ORDERS";
      if (ev && ev.live) return "LIVE";
      if (ev && ev.start && ev.start <= Math.floor(Date.now() / 1000)) return "STARTED";
      return "NOT STARTED";
    }
    /* A featured market must be open, must not be known to refuse
       orders, and must carry a usable price on every shown side.
       A Yes or No leg is judged on its Yes ask alone. */
    function sportsMarketQualifies(m){
      if (!m || m.closed || m.accepting === false) return false;
      var asks = sportsDetailAsks(m);
      if (m.outcomes.length && m.outcomes[0].label === "Yes") return sportsPriceSane(asks[0]);
      return sportsPriceSane(asks[0]) && sportsPriceSane(asks[1]);
    }
    /* Per-outcome asks for one market. DexBuilder returns one
       market-level bid/ask pair. The verified presentation in the
       data report shows a two-outcome market with the first outcome
       at the bid and the second at the ask: Game 1 Winner Falcons
       4c (bid 0.04) and Gen.G 96c (ask 0.96). The two asks sum to
       100c when bid + ask = 1.00; when they do not, the sum is shown
       as it is and never forced to 100c. A Yes/No leg shows the Yes
       ask as the market ask and the No ask as 1 minus the bid. */
    function sportsDetailAsks(m){
      if (!m) return [null, null];
      if (m.outcomes.length && m.outcomes[0].label === "Yes"){
        return [m.ask, (m.bid === null ? null : 1 - m.bid)];
      }
      return [m.bid, m.ask];
    }
    function sportsAllowedType(t){
      return t === "moneyline" || t === "child_moneyline" || t === "totals" || t === "map_handicap";
    }
    function sportsEventLeague(ev){
      if (!ev) return "Sports";
      var t = (ev.title || "").toLowerCase();
      if (t.indexOf("rocket league") !== -1) return "Rocket League";
      if (ev.tags.indexOf("soccer") !== -1) return "Football";
      if (ev.tags.indexOf("esports") !== -1) return "Esports";
      if (ev.tags.indexOf("tennis") !== -1) return "Tennis";
      if (ev.tags.indexOf("basketball") !== -1) return "Basketball";
      if (ev.tags.indexOf("nhl") !== -1 || t.indexOf("nhl") !== -1) return "Hockey";
      return "Sports";
    }
    function sportsEventFormat(ev){
      if (!ev) return "";
      var mm = (ev.title || "").match(/\(BO(\d+)\)/i);
      return mm ? ("BO" + mm[1]) : "";
    }
    /* 1X2 combiner. A 1X2 group is three separate Yes/No moneyline
       markets for one event, one per leg, grouped by event id.
       An incomplete group is logged and skipped as a combined row:
       no leg price is ever fabricated. The present legs still render
       as their own Yes/No cards, so nothing is hidden. */
    function combine1x2(markets, ev){
      var legs = (markets || []).filter(function(m){
        return m.type === "moneyline" && m.outcomes.length >= 1 &&
          m.outcomes[0].label === "Yes";
      });
      if (legs.length < 3){
        if (legs.length > 0 && ev){
          try { console.warn("Prognos Labs sports: incomplete 1X2 group skipped for event " + ev.id + ", " + legs.length + " of 3 legs present: " + legs.map(function(l){ return l.group; }).join(", ")); } catch (e) {}
        }
        return null;
      }
      var home = null, draw = null, away = null;
      legs.forEach(function(l){
        if (ev && ev.teams[0] && l.group === ev.teams[0].name) home = l;
        else if (l.group === "Draw") draw = l;
        else if (ev && ev.teams[1] && l.group === ev.teams[1].name) away = l;
      });
      if (!home || !draw || !away){
        try { console.warn("Prognos Labs sports: 1X2 legs could not be matched to Home, Draw and Away for event " + (ev ? ev.id : "?")); } catch (e) {}
        return null;
      }
      /* 1X2 asks sum above 100c by spread. Live example: Home 37c,
         Draw 32c, Away 37c, sum 106c. Never normalise the legs to
         100c and never claim a 100c sum. The sum shown is computed
         from the live legs. */
      var sum = (num(home.ask) || 0) + (num(draw.ask) || 0) + (num(away.ask) || 0);
      return {eventId: ev ? ev.id : "", home: home, draw: draw, away: away, askSum: sum};
    }
    function statusOf(m){
      var now = Math.floor(Date.now() / 1000);
      if (m.winOutcome) return {key:"resolved", label:"RESOLVED · " + m.winOutcome.toUpperCase()};
      if (m.closed || (m.end && now >= m.end)) return {key:"closed", label:"CLOSED · AWAITING RESOLUTION"};
      /* A window that has not started yet is upcoming, even
       * when it ends within the hour. The window start is the
       * end minus the window length; the listed start date is
       * when the market was created, a day early. */
      var winStart = m.end ? m.end - windowSecs(m) : 0;
      if (winStart && now < winStart) return {key:"upcoming", label:"OPENS SOON"};
      /* Only windows ending within the next hour accept orders.
       * Later windows are listed upstream a day early and reject
       * orders as unsupported markets. */
      if (m.end && m.end - now > 3540) return {key:"upcoming", label:"OPENS SOON"};
      return {key:"open", label:"OPEN"};
    }
    function statusRank(m){
      var k = statusOf(m).key;
      return k === "open" ? 0 : k === "upcoming" ? 1 : k === "closed" ? 2 : 3;
    }
    function featuredMarket(){
      var open = S.markets.filter(function(m){ return statusOf(m).key === "open"; });
      var upcoming = S.markets.filter(function(m){ return statusOf(m).key === "upcoming"; });
      if (S.sector && S.sector !== "all"){
        var openIn = open.filter(function(m){ return sectorOf(m).key === S.sector; });
        if (openIn.length) open = openIn;
        var upIn = upcoming.filter(function(m){ return sectorOf(m).key === S.sector; });
        if (upIn.length) upcoming = upIn;
      }
      /* Open first, then upcoming. A closed market never
       * takes the featured slot. */
      var pool = open.length ? open : upcoming;
      if (!pool.length) return null;
      /* featured needs a price, or it would show blanks. */
      var priced = pool.filter(function(m){ return m.p0 !== null; });
      var pick = priced.length ? priced : pool;
      pick.sort(function(a, b){ return (a.end || 0) - (b.end || 0); });
      return pick[0];
    }

    /* forecast */
    /* price is the middle of best bid and ask, plus spread, time left and 24h volume. no price, no forecast. challenger weights apply once promoted. */
    function calibratedP(m){
      if (!S.learn || S.learn.champion !== "learned" || !S.learn.weights) return null;
      var w = S.learn.weights;
      if (!w.b || !w.mu || !w.sd) return null;
      var p = m.p0;
      if (p === null || p === undefined) return null;
      p = Math.min(0.99, Math.max(0.01, p));
      var lp = Math.log(p / (1 - p));
      var now = Math.floor(Date.now() / 1000);
      var mins = m.end ? Math.max(0, Math.round((m.end - now) / 60)) : 0;
      var vol = num(m.vol24) || 0;
      var spread = (m.bid !== null && m.ask !== null) ? m.ask - m.bid : 0;
      function z(v, mu, sd){ return sd > 0 ? (v - mu) / sd : 0; }
      var x = w.b[0] + w.b[1] * lp +
        w.b[2] * z(Math.log(mins + 1), w.mu.logmins, w.sd.logmins) +
        w.b[3] * z(Math.log(vol + 1), w.mu.logvol, w.sd.logvol) +
        w.b[4] * z(spread, w.mu.spread, w.sd.spread);
      var q = 1 / (1 + Math.exp(-x));
      return Math.min(0.99, Math.max(0.01, q));
    }
    /* forecast */
    /* The forecast is a short analyst note, not a pick. It reads the live
       price move, the headlines, the mood, the order book and the time
       left, and says what the market looks like and what comes next. It
       never says which side to pick. A liquidity wall is only named when
       it is big enough to matter (at least $1,000 at one price level);
       a thin book is skipped, never dressed up as a wall. The probability
       p is still recorded for scoring; only the words changed. */
    var WALL_MIN_USD = 1000;
    var WALL_NEAR = 0.05;
    function assetLabel(code){
      var labels = {BTC: "Bitcoin", ETH: "Ethereum", XRP: "XRP", SOL: "Solana", DOGE: "Dogecoin", BNB: "BNB", HYPE: "Hyperliquid", ZEC: "ZCash"};
      return labels[code] || code;
    }
    function fmtWallUsd(v){
      if (v >= 10000) return "$" + Math.round(v / 1000) + "k";
      return "$" + Math.round(v).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ",");
    }
    function fmtMovePct(v){
      return (Math.abs(v) * 100).toFixed(1).replace(/\.0$/, "") + "%";
    }
    /* topic of one headline, from its title. Only clear keywords count;
       anything else returns null so the forecast never invents a story. */
    function newsTopic(title){
      if (!title) return null;
      var t = title.toLowerCase();
      if (t.indexOf("hack") !== -1) return "a hack";
      if (t.indexOf("outflow") !== -1) return t.indexOf("record") !== -1 ? "record outflows" : "outflows";
      if (t.indexOf("loses") !== -1 && t.indexOf("record") !== -1 && (t.indexOf("etf") !== -1 || t.indexOf("ibit") !== -1 || t.indexOf("fund") !== -1)) return "record outflows";
      if (t.indexOf("etf") !== -1) return "ETF flows";
      if (t.indexOf("sec") !== -1 || t.indexOf("fraud") !== -1 || t.indexOf("charges") !== -1) return "regulatory action";
      if (t.indexOf("ipo") !== -1) return "a big listing";
      if (t.indexOf("death cross") !== -1 || t.indexOf("retest") !== -1 || t.indexOf("chart pattern") !== -1) return "chart watchers flagging a pattern";
      if (t.indexOf("rally") !== -1 || t.indexOf("surge") !== -1 || t.indexOf("soars") !== -1) return "a sharp rally";
      if (t.indexOf("crash") !== -1 || t.indexOf("plunge") !== -1 || t.indexOf("tumble") !== -1) return "a sharp drop";
      if (t.indexOf("halving") !== -1) return "the halving";
      if (t.indexOf("upgrade") !== -1) return "an upgrade";
      if (t.indexOf("fork") !== -1) return "a fork";
      return null;
    }
    /* latest news topics for one asset, at most two, no repeats. A headline
       counts when it is tagged with the asset, or when its title names the
       asset (the feed tags by keyword, so a story about a Bitcoin fund
       that only says IBIT still counts for Bitcoin). */
    var ASSET_TITLE_WORDS = {
      BTC: ["bitcoin", "btc", "ibit"],
      ETH: ["ethereum", "ether", "eth"],
      XRP: ["xrp", "ripple"],
      SOL: ["solana", "sol"],
      DOGE: ["dogecoin", "doge"],
      BNB: ["bnb", "binance"],
      HYPE: ["hyperliquid"],
      ZEC: ["zcash", "zec"]
    };
    function headlineForAsset(it, asset){
      var tags = it.tags || [];
      for (var j = 0; j < tags.length; j++){ if (tags[j] === asset) return true; }
      var words = ASSET_TITLE_WORDS[asset];
      if (!words || !it.title) return false;
      var t = it.title;
      for (var k = 0; k < words.length; k++){
        if (new RegExp("\\b" + words[k] + "\\b", "i").test(t)) return true;
      }
      return false;
    }
    function newsTopicsFor(asset){
      if (!asset || !S.news || !S.news.items) return [];
      var out = [];
      for (var i = 0; i < S.news.items.length && out.length < 2; i++){
        var it = S.news.items[i];
        if (!headlineForAsset(it, asset)) continue;
        var topic = newsTopic(it.title);
        if (topic && out.indexOf(topic) === -1) out.push(topic);
      }
      return out;
    }
    /* mood from the news payload: heavy when more stories read negative
       than positive, upbeat when the reverse. Null when unknown. */
    function newsMood(){
      if (!S.news || !S.news.mood) return null;
      var pos = S.news.mood.positive, neg = S.news.mood.negative;
      if (pos === null || pos === undefined || neg === null || neg === undefined) return null;
      if (neg > pos) return "heavy";
      if (pos > neg) return "upbeat";
      return null;
    }
    /* 24h move for one asset from the ticker, as a fraction. Null when
       the ticker has not loaded or does not carry the asset. */
    function chg24For(asset){
      if (!asset || !S.ticker) return null;
      for (var i = 0; i < S.ticker.length; i++){
        if (S.ticker[i].asset === asset){
          var c = num(S.ticker[i].chg24);
          return (c === null || c === undefined) ? null : c;
        }
      }
      return null;
    }
    /* price move over the chart window, as a fraction. Detail view only;
       used only when the ticker has no 24h move for the asset. */
    function chartMoveFor(m){
      var c = S.chart;
      if (!c || !c.available || c.market_id !== m.id || !c.points || c.points.length < 2) return null;
      var first = c.points[0][1], last = c.points[c.points.length - 1][1];
      if (!first || first <= 0) return null;
      return (last - first) / first;
    }
    /* largest near-price level on each side of one token book, in dollars.
       Near-price means within 0.05 of the market mid price. Far-out levels
       (0.01, 0.99) are not walls, they are just quotes sitting far away. */
    function bookWalls(book, p){
      if (!book || p === null || p === undefined) return null;
      function best(list){
        var b = 0, bp = null;
        (list || []).forEach(function(e){
          var pr = num(e.price), sz = num(e.size);
          if (pr === null || sz === null) return;
          if (Math.abs(pr - p) > WALL_NEAR) return;
          var v = pr * sz;
          if (v > b){ b = v; bp = pr; }
        });
        return {value: b, price: bp};
      }
      return {bid: best(book.bids), ask: best(book.asks)};
    }
    function forecastFor(m){
      var p = m.p0;
      if (p === null || p === undefined) return null;
      var now = Math.floor(Date.now() / 1000);
      var minsLeft = m.end ? Math.max(0, Math.round((m.end - now) / 60)) : null;
      var spread = (m.bid !== null && m.ask !== null) ? m.ask - m.bid : null;
      var vol24 = num(m.vol24);
      var adj = calibratedP(m);
      var fp = adj !== null ? adj : p;
      var asset = assetOf(m);
      var chg = chg24For(asset);
      var chartMove = (chg === null) ? chartMoveFor(m) : null;
      var movePct = chg !== null ? chg : chartMove;
      var moveSpan = chg !== null ? "on the day" : "over the last hour";
      var mood = newsMood();
      var topics = newsTopicsFor(asset);
      var wall = null;
      var b0 = m.outcomes[0] && m.outcomes[0].tokenId ? S.books[m.outcomes[0].tokenId] : null;
      var w = bookWalls(b0, p);
      if (w){
        var bidOk = w.bid.value >= WALL_MIN_USD, askOk = w.ask.value >= WALL_MIN_USD;
        if (bidOk || askOk) wall = {bid: bidOk ? w.bid : null, ask: askOk ? w.ask : null};
      }
      var oneSided = false;
      if (wall){
        if (wall.bid && (!wall.ask || wall.bid.value >= 2 * wall.ask.value)) oneSided = true;
        if (wall.ask && (!wall.bid || wall.ask.value >= 2 * wall.bid.value)) oneSided = true;
      }
      /* verdict: a label for the market, never a side. */
      var verdict;
      if (minsLeft !== null && minsLeft <= 0) verdict = "Closed";
      else if (movePct !== null && Math.abs(movePct) >= 0.03) verdict = "Moving";
      else if (oneSided) verdict = "One-sided";
      else if (vol24 !== null && vol24 >= 10000) verdict = "Crowded";
      else if (p >= 0.45 && p <= 0.55 && ((movePct !== null && movePct <= -0.01) || mood === "heavy")) verdict = "Tense";
      else verdict = "Quiet";
      var assetName = asset ? assetLabel(asset) : null;
      var sentences = [];
      if (assetName && movePct !== null){
        if (movePct <= -0.01) sentences.push(assetName + " is under pressure.");
        else if (movePct >= 0.01) sentences.push(assetName + " is climbing.");
        else sentences.push(assetName + " is holding steady.");
      }
      var parts = [];
      if (movePct !== null){
        if (movePct <= -0.01) parts.push("it has been sliding, down about " + fmtMovePct(movePct) + " " + moveSpan);
        else if (movePct >= 0.01) parts.push("it has been climbing, up about " + fmtMovePct(movePct) + " " + moveSpan);
        else parts.push("it has barely moved " + moveSpan);
      }
      if (mood === "heavy") parts.push("the mood in the headlines is heavy");
      else if (mood === "upbeat") parts.push("the mood in the headlines is upbeat");
      if (parts.length){
        var s2 = parts[0].charAt(0).toUpperCase() + parts[0].slice(1);
        for (var i = 1; i < parts.length; i++) s2 += ", and " + parts[i];
        if (topics.length) s2 += ", with " + topics.join(" and ") + " in the news today";
        s2 += ".";
        sentences.push(s2);
      } else if (topics.length){
        sentences.push("The headlines are talking about " + topics.join(" and ") + " today.");
      }
      if (wall){
        var wbits = [];
        if (wall.bid) wbits.push("the buy side is sitting at " + fmtWallUsd(wall.bid.value) + " in liquidity walls at " + wall.bid.price.toFixed(2));
        if (wall.ask) wbits.push("the sell side is sitting at " + fmtWallUsd(wall.ask.value) + " in liquidity walls at " + wall.ask.price.toFixed(2));
        if (wbits.length){
          var ws = wbits[0].charAt(0).toUpperCase() + wbits[0].slice(1);
          if (wbits.length > 1) ws += " and " + wbits[1];
          sentences.push(ws + ".");
        }
      }
      if (minsLeft !== null && minsLeft <= 0){
        sentences = ["Time is up, the market has closed."];
      } else {
        var timePart = null;
        if (minsLeft !== null){
          if (minsLeft < 5) timePart = "under five minutes left";
          else if (minsLeft < 60) timePart = "about " + minsLeft + " minutes left";
          else if (minsLeft < 1440){ var hrs = Math.round(minsLeft / 60); timePart = "about " + hrs + (hrs === 1 ? " hour" : " hours") + " left"; }
          else { var dys = Math.round(minsLeft / 1440); timePart = "about " + dys + (dys === 1 ? " day" : " days") + " left"; }
        }
        var subj = assetName ? " for " + assetName : "";
        var nextPart;
        if (movePct !== null && movePct <= -0.01) nextPart = "what comes next" + subj + " is a test of whether buyers step in at these levels or the slide carries on";
        else if (movePct !== null && movePct >= 0.01) nextPart = "what comes next" + subj + " is a test of whether the climb holds or the price gives back its gains";
        else nextPart = "what comes next" + subj + " is a test of which way the market breaks from here";
        if (timePart) sentences.push("With " + timePart + ", " + nextPart + ".");
        else sentences.push(nextPart.charAt(0).toUpperCase() + nextPart.slice(1) + ".");
      }
      var reason = sentences.join(" ");
      var basis = "Price " + fmtPrice(p) + " · spread " + (spread === null ? "-" : spread.toFixed(2)) + " · " +
        (minsLeft === null ? "time left -" : (minsLeft > 0 ? timeLeft(m.end - now) + " left" : "closed")) +
        " · volume in the last day " + fmtVol(vol24);
      return {verdict: verdict, reason: reason, basis: basis, p: fp, pRaw: p, learned: adj !== null};
    }

    /* daily PnL board and points. Every server string is put
     * on the page with textContent only, never innerHTML:
     * trader names are user input. */
    function mkEl(tag, cls, text){
      var e = document.createElement(tag);
      if (cls) e.className = cls;
      if (text !== undefined && text !== null) e.textContent = String(text);
      return e;
    }
    function fmtPnlMoney(v){
      var n = num(v);
      if (n === null) return "-";
      var s = Math.abs(n).toLocaleString("en-GB", {minimumFractionDigits: 2, maximumFractionDigits: 2});
      return (n > 0 ? "+$" : n < 0 ? "-$" : "$") + s;
    }
    /* pnl_pct arrives in percent units: 18.4 means 18.4%. */
    function fmtPnlPct(v){
      var n = num(v);
      if (n === null) return "-";
      return (n > 0 ? "+" : n < 0 ? "-" : "") + Math.abs(n).toFixed(1) + "%";
    }
    function pnlName(raw){
      var s = String(raw == null ? "" : raw).trim();
      if (!s) return "Trader";
      if (s.charAt(0) !== "@" && !/\s/.test(s)) s = "@" + s;
      return s;
    }
    function pnlInitial(raw){
      var s = String(raw == null ? "" : raw).replace(/^@+/, "").trim();
      var m = /[A-Za-z0-9]/.exec(s);
      return m ? m[0].toUpperCase() : "?";
    }
    var PNL_AVATAR_COLORS = ["#E8D9A8", "#B9D9B0", "#B9C4DE", "#E3B7A7", "#CFCFCF", "#AFC9D6", "#D9C6DE", "#B7D9CF"];
    function pnlAvatarColor(raw){
      var s = String(raw || "");
      var h = 0;
      for (var i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0;
      return PNL_AVATAR_COLORS[h % PNL_AVATAR_COLORS.length];
    }
    /* Fresh data says nothing. The status line appears only
     * while loading or when the board may be delayed. On
     * narrow screens it sits in the card footer row. */
    function placePnlLive(){
      var wrap = $("pnlLive"), slot = $("pnlLiveSlot"), head = document.querySelector(".pnl-card-head");
      if (!wrap || !slot || !head) return;
      if (window.innerWidth <= 640){ if (wrap.parentNode !== slot) slot.appendChild(wrap); }
      else if (wrap.parentNode !== head) head.appendChild(wrap);
      syncPnlFoot();
    }
    window.addEventListener("resize", placePnlLive);
    /* The card footer always carries the tie rule, in every
     * board state (Daniel, 2026-12-08). The narrow-screen
     * status line joins it in the right slot when it shows.
     * The footer never renders as an empty strip because the
     * tie rule text is always present. */
    function syncPnlFoot(){
      var foot = document.querySelector(".pnl-card-foot");
      if (!foot) return;
      foot.hidden = false;
    }
    function setPnlLive(state){
      var wrap = $("pnlLive"), dot = $("pnlLiveDot"), txt = $("pnlLiveText");
      if (!wrap || !dot || !txt) return;
      if (state === "live"){ wrap.hidden = true; txt.textContent = ""; syncPnlFoot(); return; }
      wrap.hidden = false;
      dot.classList.add("off");
      txt.textContent = state === "loading" ? "Loading" : "Board may be delayed";
      syncPnlFoot();
    }
    function pnlDataAgeMs(v){
      var t = null;
      if (typeof v === "number" && isFinite(v)) t = v < 1e12 ? v * 1000 : v;
      else if (typeof v === "string" && v.trim()){
        var n = Number(v.trim());
        if (isFinite(n)) t = n < 1e12 ? n * 1000 : n;
        else { var p = Date.parse(v); if (!isNaN(p)) t = p; }
      }
      return t === null ? null : Date.now() - t;
    }
    function pnlColHead(name, note){
      var h = mkEl("div", "pnl-col-head");
      h.appendChild(mkEl("span", "pnl-col-name", name));
      h.appendChild(mkEl("span", "pnl-col-line"));
      h.appendChild(mkEl("span", "pnl-col-note", note));
      return h;
    }
    function pnlRowHead(){
      var h = mkEl("div", "pnl-rowhead");
      h.appendChild(mkEl("span", null, "#"));
      h.appendChild(mkEl("span", null, "TRADER"));
      h.appendChild(mkEl("span", "r", "PNL"));
      h.appendChild(mkEl("span", "r", "%"));
      return h;
    }
    function pnlRow(r){
      var row = mkEl("div", "pnl-row" + (r && r.you ? " you" : ""));
      var rank = num(r && r.rank);
      row.appendChild(mkEl("span", "pnl-rank", rank === null ? "-" : String(Math.round(rank))));
      var tr = mkEl("span", "pnl-trader");
      var av = mkEl("span", "pnl-avatar", pnlInitial(r && r.name));
      av.style.background = (r && r.you) ? "var(--lime)" : pnlAvatarColor(r && r.name);
      av.setAttribute("aria-hidden", "true");
      tr.appendChild(av);
      var nm = mkEl("span", "pnl-name", pnlName(r && r.name));
      nm.title = pnlName(r && r.name);
      tr.appendChild(nm);
      if (r && r.tied) tr.appendChild(mkEl("span", "pnl-pill", "TIED"));
      if (r && r.you) tr.appendChild(mkEl("span", "pnl-pill you", "YOU"));
      row.appendChild(tr);
      row.appendChild(mkEl("span", "pnl-money", fmtPnlMoney(r && r.pnl)));
      row.appendChild(mkEl("span", "pnl-pct", fmtPnlPct(r && r.pnl_pct)));
      return row;
    }
    /* Five fixed-height rows per side, padded with blank rows
     * when fewer than five traders qualify, so a refresh
     * never moves the page. */
    function pnlColumn(cls, name, note, rows, emptyText){
      var col = mkEl("div", "pnl-col " + cls);
      col.appendChild(pnlColHead(name, note));
      col.appendChild(pnlRowHead());
      var list = (rows || []).slice(0, 5);
      if (!list.length) col.appendChild(mkEl("div", "pnl-col-empty", emptyText));
      list.forEach(function(r){ col.appendChild(pnlRow(r)); });
      for (var j = Math.max(list.length, 1); j < 5; j++){
        var f = mkEl("div", "pnl-row filler");
        f.setAttribute("aria-hidden", "true");
        col.appendChild(f);
      }
      return col;
    }
    function pnlSkelRow(withDot){
      var r = mkEl("div", "pnl-skel-row");
      var a = mkEl("span", "pnl-skel-bar"); a.style.width = "16px"; r.appendChild(a);
      if (withDot) r.appendChild(mkEl("span", "pnl-skel-dot"));
      var b = mkEl("span", "pnl-skel-bar"); b.style.width = "38%"; r.appendChild(b);
      var c = mkEl("span", "pnl-skel-bar"); c.style.width = "52px"; c.style.marginLeft = "auto"; r.appendChild(c);
      return r;
    }
    function renderPnlSkeleton(){
      var body = $("pnlBody");
      if (!body) return;
      placePnlLive();
      body.textContent = "";
      var wrap = mkEl("div", "pnl-tables");
      /* Skeleton heads carry the table names only. The side
       * notes belong to the populated board. */
      [["win", "WINNERS", ""], ["lose", "LOSERS", ""]].forEach(function(cfg){
        var col = mkEl("div", "pnl-col " + cfg[0]);
        col.appendChild(pnlColHead(cfg[1], cfg[2]));
        col.appendChild(pnlRowHead());
        for (var i = 0; i < 5; i++) col.appendChild(pnlSkelRow(true));
        wrap.appendChild(col);
      });
      body.appendChild(wrap);
      setPnlLive("loading");
    }
    function pnlEmptyPanel(){
      var wrap = mkEl("div", "pnl-empty");
      wrap.appendChild(mkEl("h4", null, "No trades yet today. The board opens with the first settled trade."));
      wrap.appendChild(mkEl("p", null, "Winners and losers appear here through the day, in money and percentage."));
      return wrap;
    }
    function renderPnlBoard(data){
      var body = $("pnlBody");
      if (!body) return;
      var winners = (data && data.winners) || [];
      var losers = (data && data.losers) || [];
      var age = pnlDataAgeMs(data && data.updated_at);
      var boardStale = age !== null && age > 120000;
      body.textContent = "";
      if ((data && data.empty) || (!winners.length && !losers.length)){
        body.appendChild(pnlEmptyPanel());
        setPnlLive(boardStale ? "off" : "live");
        return;
      }
      var wrap = mkEl("div", "pnl-tables");
      wrap.appendChild(pnlColumn("win", "WINNERS", "Top 5 today", winners, "No winners yet today."));
      wrap.appendChild(pnlColumn("lose", "LOSERS", "Largest loss first", losers, "No losers yet today."));
      body.appendChild(wrap);
      var me = data && data.me;
      if (me && !me.in_top){
        var line = mkEl("div", "pnl-me");
        line.appendChild(document.createTextNode("Your day: "));
        line.appendChild(mkEl("b", null, fmtPnlMoney(me.pnl)));
        var pct = fmtPnlPct(me.pnl_pct);
        if (pct !== "-") line.appendChild(document.createTextNode(" (" + pct + ")"));
        var rk = num(me.rank);
        if (rk !== null) line.appendChild(document.createTextNode(" · Rank " + Math.round(rk)));
        body.appendChild(line);
      }
      setPnlLive(boardStale ? "off" : "live");
    }
    function renderPnlError(){
      var body = $("pnlBody");
      if (!body) return;
      setPnlLive("off");
      if (S.pnl){
        /* A refresh failed: keep the last good board and say so. */
        var old = body.querySelector(".pnl-note");
        if (old) old.remove();
        var note = mkEl("p", "pnl-note");
        note.appendChild(document.createTextNode("Board may be delayed. "));
        var rb = mkEl("button", null, "Retry");
        rb.type = "button";
        rb.addEventListener("click", function(){ loadLeaderboard(); });
        note.appendChild(rb);
        body.appendChild(note);
        return;
      }
      body.textContent = "";
      var box = mkEl("div", "pnl-error");
      var inner = mkEl("div");
      inner.appendChild(mkEl("h4", null, "The board could not be loaded"));
      inner.appendChild(mkEl("p", null, "Check your connection and try again."));
      var btn = mkEl("button", "btn btn-lime", "Retry");
      btn.type = "button";
      btn.addEventListener("click", function(){ renderPnlSkeleton(); loadLeaderboard(); });
      inner.appendChild(btn);
      box.appendChild(inner);
      body.appendChild(box);

    }
    function loadLeaderboard(){
      if (S.pnlBusy || !$("pnlBody")) return Promise.resolve();
      S.pnlBusy = true;
      var walletAtStart = S.wallet || "";
      var path = "api.php?action=leaderboard" + (S.wallet ? "&address=" + encodeURIComponent(S.wallet) : "");
      return api(path).then(function(j){
        S.pnlBusy = false;
        if ((S.wallet || "") !== walletAtStart){ loadLeaderboard(); return; }
        if (!j || j.ok === false) throw new Error("bad board");
        S.pnl = j;
        S.pnlAt = Date.now();
        renderPnlBoard(j);
      }).catch(function(){
        S.pnlBusy = false;
        if ((S.wallet || "") !== walletAtStart){ loadLeaderboard(); return; }
        renderPnlError();
      });
    }
    function renderPointsGeneric(){
      var strip = $("pointsStrip");
      if (!strip) return;
      strip.textContent = "";
      var p = mkEl("p");
      p.appendChild(mkEl("b", null, "Prognos Points"));
      p.appendChild(document.createTextNode(" on your profile. 1 point for every $10 traded, on filled trades only."));
      strip.appendChild(p);
    }
    function renderPoints(data){
      var strip = $("pointsStrip");
      if (!strip) return;
      var total = num(data && data.points_total);
      if (total === null){ renderPointsGeneric(); return; }
      strip.textContent = "";
      strip.appendChild(mkEl("span", "pnl-points-num", Math.round(total).toLocaleString("en-GB")));
      var p = mkEl("p");
      p.appendChild(mkEl("b", null, "Prognos Points"));
      p.appendChild(document.createTextNode(" on your profile. 1 point for every $10 traded, on filled trades only."));
      strip.appendChild(p);
    }
    /* Points need a linked wallet: the address in the query,
     * the trading session in the header, as every wallet call. */
    function loadPoints(){
      if (!S.wallet || !S.session || S.pointsBusy) return Promise.resolve();
      S.pointsBusy = true;
      var walletAtStart = S.wallet;
      return api("api.php?action=points&address=" + encodeURIComponent(S.wallet)).then(function(j){
        S.pointsBusy = false;
        if (S.wallet !== walletAtStart) return;
        if (!j || j.ok === false) return;
        S.points = j;
        S.pointsFor = walletAtStart;
        renderPoints(j);
      }).catch(function(){ S.pointsBusy = false; });
    }
    /* The website has no account sign-in of its own yet: the
     * account token lives in the app. When a token is present
     * on this device under one of these keys, the linked
     * wallet is tied to the account profile, once per wallet
     * per page session. */
    function readAuthToken(){
      var keys = ["prognos-auth-v1", "prognos-auth-token", "auth_token"];
      for (var i = 0; i < keys.length; i++){
        try {
          var raw = localStorage.getItem(keys[i]);
          if (!raw) continue;
          raw = String(raw).trim();
          if (!raw) continue;
          if (raw.charAt(0) === "{"){
            var j = JSON.parse(raw);
            var t = j && (j.token || j.auth_token || j.authToken);
            if (t) return String(t);
            continue;
          }
          return raw;
        } catch (e) {}
      }
      return null;
    }
    function maybeProfileLink(){
      if (!S.wallet || !S.session) return;
      var key = S.wallet.toLowerCase();
      if (S.profileLinkDone[key]) return;
      var token = readAuthToken();
      if (!token) return;
      S.profileLinkDone[key] = true;
      apiPost("api.php?action=profile_link", {address: S.wallet, auth_token: token}).then(function(j){
        if (j && j.name) S.profileName = String(j.name);
        loadLeaderboard();
        loadPoints();
      }).catch(function(){});
    }
    /* Wallet or session changed: the board identity, the
     * points strip and the profile link follow. Guarded by
     * the identity key, so the many setWalletUI calls cost
     * nothing when nothing changed. */
    function onWalletIdentityChanged(){
      var key = (S.wallet ? S.wallet.toLowerCase() : "") + "|" + (S.session ? "1" : "0");
      if (key === S.pnlIdentity) return;
      S.pnlIdentity = key;
      loadLeaderboard();
      if (S.wallet && S.session) loadPoints();
      else { S.points = null; S.pointsFor = ""; renderPointsGeneric(); }
      maybeProfileLink();
    }
    /* The live market mini-card beside the board. Prices are
     * whole cents that always sum to 100. */
    function pnlMiniTarget(m){
      if (!m) return 0;
      return statusOf(m).key === "upcoming" ? (m.end - windowSecs(m)) : (m.end || 0);
    }
    function fmtMiniClock(secs){
      secs = Math.max(0, Math.floor(secs));
      var h = Math.floor(secs / 3600), mi = Math.floor(secs % 3600 / 60), s = secs % 60;
      var mm = String(mi).padStart(2, "0"), ss = String(s).padStart(2, "0");
      return h > 0 ? h + ":" + mm + ":" + ss : mm + ":" + ss;
    }
    function updatePnlMiniTime(now){
      var el = $("pnlMiniTime");
      if (!el) return;
      var m = S.featId ? S.markets.find(function(x){ return x.id === S.featId; }) : null;
      if (!m) m = S.markets.filter(function(x){ return statusOf(x).key === "upcoming"; }).sort(function(a, b){ return (a.end || 0) - (b.end || 0); })[0] || null;
      el.textContent = m ? fmtMiniClock(pnlMiniTarget(m) - now) : "--:--";
    }
    function renderPnlMini(m, nxt){
      var btn = $("pnlMiniBtn");
      if (!btn) return;
      var title = $("pnlMiniTitle"), sub = $("pnlMiniSub"), logo = $("pnlMiniLogo"), init = $("pnlMiniInit");
      var l0 = $("pnlMiniL0"), l1 = $("pnlMiniL1"), p0 = $("pnlMiniP0"), p1 = $("pnlMiniP1");
      var foot = $("pnlMiniFoot"), dot = $("pnlMiniDot"), time = $("pnlMiniTime");
      if (!m){
        btn.disabled = true;
        title.textContent = nxt ? "Next market opens soon" : "No live market right now";
        sub.textContent = nxt ? "Opens at " + fmtDate(nxt.end - windowSecs(nxt)) : "New windows open every few minutes";
        logo.style.display = "none";
        init.style.display = "";
        init.textContent = "P";
        l0.textContent = "UP"; l1.textContent = "DOWN";
        p0.textContent = "-"; p1.textContent = "-";
        foot.textContent = nxt ? "Trading opens soon" : "New windows open every few minutes";
        dot.classList.add("off");
        time.textContent = nxt ? fmtMiniClock((nxt.end - windowSecs(nxt)) - Math.floor(Date.now() / 1000)) : "--:--";
        return;
      }
      btn.disabled = false;
      var asset = assetOf(m);
      var label = asset ? (ASSET_LABELS[asset] || asset) : "";
      var w = windowOf(m);
      var mins = Math.round(windowSecs(m) / 60);
      title.textContent = label ? (w === "5M" || w === "15M" ? label + " up in " + mins + " min" : label + " up or down") : m.question;
      var subMap = {"5M": "5 minute market", "15M": "15 minute market", "1H": "1 hour market", "4H": "4 hour market", "1D": "1 day market"};
      sub.textContent = subMap[w] || "Live market";
      var src = assetIcon(asset);
      if (src && logo.dataset.failed !== src){
        if (logo.getAttribute("src") !== src) logo.src = src;
        logo.alt = (label || asset) + " logo";
        logo.style.display = "";
        init.style.display = "none";
        logo.onerror = function(){
          /* Remember the failure: later renders must not
           * re-show a broken image. */
          logo.dataset.failed = src;
          logo.style.display = "none";
          init.style.display = "";
          init.textContent = (label || "P").charAt(0);
        };
      } else {
        logo.style.display = "none";
        init.style.display = "";
        init.textContent = (label || m.question || "P").charAt(0).toUpperCase();
      }
      l0.textContent = (m.outcomes[0].label || "Up").toUpperCase();
      l1.textContent = (m.outcomes[1].label || "Down").toUpperCase();
      if (m.p0 === null || m.p0 === undefined){ p0.textContent = "-"; p1.textContent = "-"; }
      else {
        var c0 = Math.max(0, Math.min(100, Math.round(m.p0 * 100)));
        p0.textContent = c0 + "¢";
        p1.textContent = (100 - c0) + "¢";
      }
      foot.textContent = statusOf(m).key === "upcoming" ? "Opens soon" : "Live market";
      dot.classList.toggle("off", statusOf(m).key !== "open");
      time.textContent = fmtMiniClock(pnlMiniTarget(m) - Math.floor(Date.now() / 1000));
    }

    /* load */
    var retryTimer = null;
    /* Last good markets, kept on this device. On the next visit
     * they paint at once and the live fetch replaces them, so
     * the home view never sits on Loading markets while the
     * network and the server workers catch up. Ten minutes is
     * the limit: older than that, prices could mislead. */
    function saveMarketsCache(){
      try {
        if (S.markets && S.markets.length) localStorage.setItem("prognos-markets-v1", JSON.stringify({at: Date.now(), markets: S.markets}));
      } catch (e) {}
    }
    function restoreMarketsCache(){
      try {
        var raw = localStorage.getItem("prognos-markets-v1");
        if (!raw) return false;
        var saved = JSON.parse(raw);
        if (!saved || !saved.at || Date.now() - saved.at > 600000) return false;
        var now = Math.floor(Date.now() / 1000);
        var items = (saved.markets || []).filter(function(m){
          return m && m.id && m.question && (!m.end || m.end > now - 120) && !m.closed;
        });
        if (!items.length) return false;
        S.markets = items;
        renderHome();
        return true;
      } catch (e) { return false; }
    }
    function loadMarkets(){
      if (S.loadBusy) return Promise.resolve();
      S.loadBusy = true;
      return api("api.php?action=markets&limit=100").then(function(j){
        var items = (j && j.items) || [];
        var prev = {};
        S.markets.forEach(function(m){ prev[m.id] = {p0: m.p0, p1: m.p1}; });
        S.prevPrices = prev;
        S.flashDone = {};
        S.markets = items.map(normMarket).filter(function(m){ return m.id && m.question; });
        S.loadBusy = false;
        S.loadFailures = 0;
        if (retryTimer){ clearTimeout(retryTimer); retryTimer = null; }
        S.lastOk = Date.now();
        saveMarketsCache();
        $("homeError").style.display = "none";
        renderHome();
        if (S.current) renderMarket();
        loadWatchdog();
        loadLearning();
        loadTicker();
        recordForecasts();
        if (S.current && $("view-market").classList.contains("on")) loadChart(S.current);
        if ($("view-watchlist").classList.contains("on")) renderWatchlist();
      }).catch(function(e){
        S.loadBusy = false;
        S.loadFailures++;
        if (!S.markets.length && S.sportMode !== "sports"){
          $("homeError").style.display = "block";
          $("featQ").textContent = "Markets unavailable";
          $("featStatus").textContent = "RETRY";
          $("marketGrid").innerHTML = "";
        } else if (S.sportMode !== "sports") {
          toast("<b>Prices may be delayed.</b> These numbers are the newest we have.");
        }
        if (retryTimer) clearTimeout(retryTimer);
        retryTimer = setTimeout(function(){ retryTimer = null; loadMarkets(); }, Math.min(5000 * S.loadFailures, 30000));
      });
    }
    function loadDetail(id){
      var m = S.markets.find(function(x){ return x.id === id; });
      if (!m) return Promise.resolve();
      return api("api.php?action=market&id=" + encodeURIComponent(id)).then(function(j){
        S.detail = normMarket(j);
        var i = S.markets.findIndex(function(x){ return x.id === id; });
        if (i >= 0) S.markets[i] = S.detail;
        var t0 = S.detail.outcomes[0] && S.detail.outcomes[0].tokenId;
        var t1 = S.detail.outcomes[1] && S.detail.outcomes[1].tokenId;
        var calls = [];
        if (t0) calls.push(api("api.php?action=book&token_id=" + encodeURIComponent(t0) + "&depth=10").then(function(b){ S.books[t0] = b; }, function(){ S.books[t0] = null; }));
        if (t1) calls.push(api("api.php?action=book&token_id=" + encodeURIComponent(t1) + "&depth=10").then(function(b){ S.books[t1] = b; }, function(){ S.books[t1] = null; }));
        return Promise.all(calls).then(function(){ S.booksLoaded = true; });
      }).catch(function(){
        /* detail failed: keep the list data, books stay empty */
        S.detail = m;
        S.booksLoaded = true;
      }).then(function(){ loadChart(id); renderMarket(); });
    }

    /* price alerts */
    function loadWatchdog(){
      return fetchWithTimeout("api.php?action=watchdog", {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        S.flags = {};
        var flags = (j && j.flags) || [];
        flags.forEach(function(f){ S.flags[f.market_id] = f; });
        renderWatchdog(flags, j);
        /* re-render so the flag chips match the latest flags. */
        if ($("view-home").classList.contains("on")) renderHome();
        if ($("view-watchlist").classList.contains("on")) renderWatchlist();
      }).catch(function(){
        var sec = $("watchdogSection");
        if (sec) sec.style.display = "none";
      });
    }
    /* no flags, no section at all. */
    function renderWatchdog(flags, j){
      var sec = $("watchdogSection");
      var box = $("watchdogBox");
      if (!flags.length){
        if (sec) sec.style.display = "none";
        return;
      }
      if (sec) sec.style.display = "";
      var html = '<div class="alert-list">';
      flags.forEach(function(f){
        var kind = f.kind === "move" ? "PRICE MOVED" : f.kind === "spread" ? "SPREAD WIDENED" : "QUOTE WENT STALE";
        html += '<div class="alert-item"><div class="ak">' + esc(kind) + '</div>' +
          '<p class="aq">' + esc(f.question) + '</p><p class="ar">' + esc(f.text) + '</p></div>';
      });
      if (!items.length) html += '<div class="quiet">No news right now. Check back shortly.</div>';
      box.innerHTML = html + '</div>';
    }

    /* news */
    function loadNews(){
      return fetchWithTimeout("api.php?action=news", {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        if (!j || j.error || !j.items) throw new Error((j && j.error) || "Bad response");
        S.news = j;
        renderNews(j);
      }).catch(function(){
        $("newsBox").innerHTML = '<div class="quiet">Market news is unavailable right now. The news feeds could not be reached.</div>';
      });
    }
    function fmtNewsTime(iso){
      if (!iso) return "";
      var d = new Date(iso);
      if (isNaN(d.getTime())) return "";
      return d.toLocaleDateString("en-GB", {day:"numeric", month:"short"}) + " · " +
             d.toLocaleTimeString("en-GB", {hour:"2-digit", minute:"2-digit"});
    }
    function renderNews(j){
      var box = $("newsBox");
      var html = "";
      var scanned = j.mood ? Number(j.mood.scanned) : NaN;
      if (isFinite(scanned) && scanned > 0){
        var pos = Number(j.mood.positive), neg = Number(j.mood.negative);
        html += '<p class="mood-line">Market mood: ' + scanned + ' stories scanned in the last hour' +
          (isFinite(pos) ? ', ' + pos + ' read as positive' : '') +
          (isFinite(neg) ? ', ' + neg + ' read as negative' : '') + '.</p>';
      }
      var items = [];
      j.items.forEach(function(it){
        /* only http/https links ever reach an anchor. the server drops the rest too; this is the second check. */
        if (!it.link || !/^https?:\/\//.test(it.link)) return;
        items.push(it);
      });
      if (!items.length){
        html += '<div class="empty"><b>No stories right now.</b><br/>The news feed could not be loaded. Try again in a moment.</div>';
        box.innerHTML = html;
        return;
      }
      if (items.length){
        var first = items[0];
        var ftags = (first.tags || []).map(function(t){ return '<span class="news-tag">' + esc(t) + '</span>'; }).join("");
        html += '<div class="news-feature"><p class="news-kicker">TOP STORY</p><a href="' + escUrl(first.link) + '" target="_blank" rel="noopener noreferrer">' + esc(first.title) + '</a>' +
          '<div class="news-meta"><span>' + esc(first.source || "News") + '</span><span>' + esc(fmtNewsTime(first.time)) + '</span>' + ftags + '</div></div>';
      }
      html += '<div class="news-list">';
      items.slice(1).forEach(function(it){
        var tags = (it.tags || []).map(function(t){ return '<span class="news-tag">' + esc(t) + '</span>'; }).join("");
        html += '<div class="news-item"><div><a href="' + escUrl(it.link) + '" target="_blank" rel="noopener noreferrer">' + esc(it.title) + '</a>' +
          '<div class="news-meta"><span>' + esc(it.source || "News") + '</span><span>' + esc(fmtNewsTime(it.time)) + '</span>' + tags + '</div></div></div>';
      });
      box.innerHTML = html + '</div>';
    }

    /* chart */
    /* old chart stays up while new data loads, and the svg updates in place. never blanks after first load; a failed fetch leaves it alone. */
    function loadChart(id){
      S.chartFor = id;
      return fetchWithTimeout("api.php?action=chart&market_id=" + encodeURIComponent(id), {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        if (S.chartFor !== id) return;
        if (j && j.available === false && S.chart && S.chart.available && S.chart.market_id === id){
          renderChart();
          return;
        }
        S.chart = j;
        renderChart();
        if (S.current === id && $("view-market").classList.contains("on")) renderMarket();
      }).catch(function(){
        if (S.chartFor !== id) return;
        if (!S.chart || S.chart.market_id !== id){
          S.chart = {available: false, reason: "price_feed_unavailable", market_id: id};
          renderChart();
        }
      });
    }
    /* price line over the window, soft fill, dashed win line at the window-start price. fill green above the line, red below, neutral until the line is set. inline svg, no library. opts: panel, mini, animate. */
    /* Note: the win line has not been seen on a live market yet, no listed window has started. Check it shows once one does. */
    /* same geometry for the full build and the in-place update, so both draw the same picture. */
    function chartGeom(c, opts){
      opts = opts || {};
      var pts = c.points || [];
      var mini = !!opts.mini;
      var panel = opts.panel || document.querySelector('#chartPanel');
      var compact = mini;
      if (!mini && panel && panel.clientWidth && panel.clientWidth < 520) compact = true;
      var W, H, PL, PR, PT, PB, FS;
      if (mini){ W = 440; H = 150; PL = 10; PR = 10; PT = 12; PB = 10; FS = 11; }
      else if (compact){ W = 440; H = 220; PL = 52; PR = 12; PT = 18; PB = 26; FS = 15; }
      else { W = 640; H = 240; PL = 54; PR = 14; PT = 16; PB = 28; FS = 11; }
      var ys = pts.map(function(p){ return p[1]; });
      var line = (c.line !== null && c.line !== undefined) ? c.line : null;
      if (line !== null) ys.push(line);
      var lo = Math.min.apply(null, ys), hi = Math.max.apply(null, ys);
      var pad = (hi - lo) * 0.08;
      if (!(pad > 0)) pad = hi * 0.001 || 1;
      lo -= pad; hi += pad;
      var t0 = c.started ? c.win_start : pts[0][0];
      var t1 = c.started ? c.win_end : pts[pts.length - 1][0];
      if (t1 <= t0) t1 = t0 + 60;
      function X(t){ return PL + (t - t0) / (t1 - t0) * (W - PL - PR); }
      function Y(v){ return PT + (1 - (v - lo) / (hi - lo)) * (H - PT - PB); }
      var baseY = H - PB;
      var area = "", lineD = "", fill = "rgba(17,17,17,0.05)";
      if (pts.length > 1){
        area = pts.map(function(p, i){ return (i ? "L" : "M") + X(p[0]).toFixed(1) + " " + Y(p[1]).toFixed(1); }).join(" ");
        area += " L" + X(pts[pts.length - 1][0]).toFixed(1) + " " + baseY + " L" + X(pts[0][0]).toFixed(1) + " " + baseY + " Z";
        if (line !== null && c.average !== null && c.average !== undefined){
          fill = c.average >= line ? "rgba(30,125,50,0.15)" : "rgba(198,40,40,0.15)";
        }
        lineD = pts.map(function(p, i){ return (i ? "L" : "M") + X(p[0]).toFixed(1) + " " + Y(p[1]).toFixed(1); }).join(" ");
      }
      var dot = pts.length ? {x: X(pts[pts.length - 1][0]), y: Y(pts[pts.length - 1][1])} : null;
      var single = pts.length === 1 ? {x: X(pts[0][0]), y: Y(pts[0][1])} : null;
      return {
        W: W, H: H, PL: PL, PR: PR, PT: PT, PB: PB, FS: FS,
        mini: mini, compact: compact, lo: lo, hi: hi, pad: pad, t0: t0, t1: t1,
        area: area, lineD: lineD, fill: fill, line: line,
        winY: line !== null ? Y(line) : null,
        dot: dot, single: single, pts: pts.length
      };
    }
    function chartSVG(c, opts){
      opts = opts || {};
      var g = chartGeom(c, opts);
      var anim = !!opts.animate;
      var fadeCls = anim ? ' class="chart-fade"' : '';
      var html = '<svg class="chart-svg" data-market="' + esc(String(c.market_id)) + '" viewBox="0 0 ' + g.W + ' ' + g.H + '" role="img" aria-label="Price chart for the market window">';
      if (g.pts > 1){
        html += '<path class="chart-area" d="' + g.area + '" fill="' + g.fill + '"' + fadeCls + '/>';
      }
      if (g.line !== null){
        html += '<g class="chart-win"' + fadeCls + '><line class="chart-winline" x1="' + g.PL + '" y1="' + g.winY.toFixed(1) + '" x2="' + (g.W - g.PR) + '" y2="' + g.winY.toFixed(1) + '" stroke="#111111" stroke-width="1.5" stroke-dasharray="6 4"/>';
        html += '<text class="chart-wintext" x="' + (g.W - g.PR) + '" y="' + Math.max(12, g.winY - 6).toFixed(1) + '" text-anchor="end" font-family="ui-monospace,Menlo,monospace" font-size="' + g.FS + '" fill="#111111">Win line ' + fmtUsd(g.line) + '</text></g>';
      }
      if (g.pts > 1){
        html += '<path class="chart-price' + (anim ? ' chart-line' : '') + '" d="' + g.lineD + '" fill="none" stroke="#111111" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"' + (anim ? ' pathLength="100"' : '') + '/>';
        if (g.dot) html += '<circle class="chart-dot" cx="' + g.dot.x.toFixed(1) + '" cy="' + g.dot.y.toFixed(1) + '" r="3.5" fill="' + (opts.mini ? "#C8F542" : "#111111") + '"/>';
      }
      if (!g.mini && !g.compact){
        html += '<text class="chart-hi" x="' + g.PL + '" y="12" font-family="ui-monospace,Menlo,monospace" font-size="' + g.FS + '" fill="#6E6A61">' + fmtUsd(g.hi - g.pad) + '</text>';
        html += '<text class="chart-lo" x="' + g.PL + '" y="' + (g.H - g.PB - 4) + '" font-family="ui-monospace,Menlo,monospace" font-size="' + g.FS + '" fill="#6E6A61">' + fmtUsd(g.lo + g.pad) + '</text>';
      }
      if (!g.mini){
        html += '<text class="chart-t0" x="' + g.PL + '" y="' + (g.H - 6) + '" font-family="ui-monospace,Menlo,monospace" font-size="' + g.FS + '" fill="#6E6A61">' + fmtClock(g.t0) + '</text>';
        html += '<text class="chart-t1" x="' + (g.W - g.PR) + '" y="' + (g.H - 6) + '" text-anchor="end" font-family="ui-monospace,Menlo,monospace" font-size="' + g.FS + '" fill="#6E6A61">' + fmtClock(g.t1) + '</text>';
      }
      html += '</svg>';
      return html;
    }
    /* move the line, fill, win line, dot and labels inside the existing svg. returns false when it has to be rebuilt. */
    function updateChartSVG(c, opts){
      var box = $("chartBox");
      if (!box) return false;
      var svg = box.querySelector("svg.chart-svg");
      if (!svg) return false;
      if (svg.dataset.market !== String(c.market_id)) return false;
      var g = chartGeom(c, opts);
      if (svg.getAttribute("viewBox") !== "0 0 " + g.W + " " + g.H) return false;
      var area = svg.querySelector(".chart-area");
      var price = svg.querySelector(".chart-price");
      var dot = svg.querySelector(".chart-dot");
      var win = svg.querySelector(".chart-win");
      if (g.pts > 1){
        if (!area || !price) return false;
        area.setAttribute("d", g.area);
        area.setAttribute("fill", g.fill);
        price.setAttribute("d", g.lineD);
        if (dot){ dot.setAttribute("cx", g.dot.x.toFixed(1)); dot.setAttribute("cy", g.dot.y.toFixed(1)); }
      } else {
        return false;
      }
      if (g.line !== null){
        if (!win) return false;
        win.style.display = "";
        var wl = win.querySelector(".chart-winline");
        var wt = win.querySelector(".chart-wintext");
        wl.setAttribute("y1", g.winY.toFixed(1));
        wl.setAttribute("y2", g.winY.toFixed(1));
        wt.setAttribute("y", Math.max(12, g.winY - 6).toFixed(1));
        wt.textContent = "Win line " + fmtUsd(g.line);
      } else if (win){
        win.style.display = "none";
      }
      if (!g.mini){
        var hi = svg.querySelector(".chart-hi"), lo = svg.querySelector(".chart-lo"),
            t0 = svg.querySelector(".chart-t0"), t1 = svg.querySelector(".chart-t1");
        if (hi) hi.textContent = fmtUsd(g.hi - g.pad);
        if (lo) lo.textContent = fmtUsd(g.lo + g.pad);
        if (t0) t0.textContent = fmtClock(g.t0);
        if (t1) t1.textContent = fmtClock(g.t1);
      }
      return true;
    }
    function renderChart(){
      var note = $("chartNote"), box = $("chartBox"), kv = $("chartKv");
      if (!note || !box) return;
      var c = S.chart;
      var m = cur();
      if (!c){
        note.textContent = "Loading the chart…";
        box.innerHTML = "";
        kv.style.display = "none";
        return;
      }
      if (!c.available){
        note.textContent = c.reason === "no_price_feed"
          ? "The chart is unavailable for this market. There is no price feed for its asset."
          : "The chart is unavailable right now. The price feed could not be reached.";
        if (!box.querySelector("svg.chart-svg")) box.innerHTML = "";
        kv.style.display = "none";
        return;
      }
      var pts = c.points || [];
      if (!pts.length){
        note.textContent = "The chart is unavailable right now. No prices came back for this window.";
        if (!box.querySelector("svg.chart-svg")) box.innerHTML = "";
        kv.style.display = "none";
        return;
      }
      var l0 = m ? m.outcomes[0].label : "Up";
      var l1 = m ? m.outcomes[1].label : "Down";
      var line = (c.line !== null && c.line !== undefined) ? c.line : null;
      var ahead = (line !== null) ? (c.average >= line ? l0 : l1) : null;
      var text = "";
      if (!c.started){
        var waitSecs = c.win_start - Math.floor(Date.now() / 1000);
        var waitTxt;
        if (waitSecs < 3600){ var mm = Math.max(1, Math.round(waitSecs / 60)); waitTxt = "about " + mm + (mm === 1 ? " minute" : " minutes"); }
        else if (waitSecs < 172800){ var hh = Math.round(waitSecs / 3600); waitTxt = "about " + hh + (hh === 1 ? " hour" : " hours"); }
        else { var dd = Math.round(waitSecs / 86400); waitTxt = "about " + dd + (dd === 1 ? " day" : " days"); }
        text = "The window starts in " + waitTxt + ". The win line is the price when the window starts, so it is not set yet. This is the price over the last hour.";
      } else if (line !== null){
        text = "The dashed line is the price when the window started, " + fmtUsd(line) +
          (c.line_source === "earliest" ? " (the earliest price available)" : "") +
          ". " + l0 + " wins if the average price over the window ends above this line, " + l1 + " wins if it ends below it.";
        if (c.ended){
          var dp = (c.average - line) / line * 100;
          text += " The window has ended. The average price over the window was " + fmtUsd(c.average) + ", " + Math.abs(dp).toFixed(1) + "% " + (dp >= 0 ? "above" : "below") + " the line, so " + ahead + " was ahead at the end.";
        } else {
          var pct = (c.current - line) / line * 100;
          text += " The price now is " + fmtUsd(c.current) + ", " + Math.abs(pct).toFixed(1) + "% " + (pct >= 0 ? "above" : "below") + " the line. The average so far is " + fmtUsd(c.average) + ", so " + ahead + " is ahead right now.";
        }
      }
      note.textContent = text;
      /* only rebuild when the data actually changed, otherwise update in place. the note and key values still update every time. */
      var chartKey = c.market_id + "|" + (c.fetched_at || "");
      if (S.chartSvgKey !== chartKey){
        if (!updateChartSVG(c, {panel: $("chartPanel")})){
          box.innerHTML = chartSVG(c, {panel: $("chartPanel"), animate: S.chartAnimate});
        }
        S.chartSvgKey = chartKey;
      }
      S.chartAnimate = false;
      var kvHtml = "<span>PRICE NOW <b>" + fmtUsd(c.current) + "</b></span>" +
        "<span>" + (c.ended ? "AVERAGE OVER THE WINDOW" : "AVERAGE SO FAR") + " <b>" + fmtUsd(c.average) + "</b></span>";
      if (line !== null) kvHtml += "<span>WIN LINE <b>" + fmtUsd(line) + "</b></span>";
      else kvHtml += "<span>WIN LINE <b>NOT SET YET</b></span>";
      var vals = pts.map(function(p){ return p[1]; });
      var op = vals[0], hp = Math.max.apply(null, vals), lp = Math.min.apply(null, vals);
      kvHtml += "<span>OPEN <b>" + fmtUsd(op) + "</b></span><span>HIGH <b>" + fmtUsd(hp) + "</b></span><span>LOW <b>" + fmtUsd(lp) + "</b></span>";
      if (line !== null && line > 0){
        var dd = (c.current - line) / line * 100;
        kvHtml += "<span>DISTANCE <b>" + (dd >= 0 ? "+" : "") + dd.toFixed(2) + "%</b></span>";
      }
      kv.innerHTML = kvHtml;
      kv.style.display = "";
    }
    /* trend over the window and distance from the win line, real data only. */
    /* same drawing, smaller, no axis labels. only shows when the feed answers. */
    function loadFeatChart(id){
      S.featChartFor = id;
      S.featChartAt = Date.now();
      return fetchWithTimeout("api.php?action=chart&market_id=" + encodeURIComponent(id), {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        if (S.featChartFor !== id) return;
        S.featChart = j;
        renderFeatChart();
      }).catch(function(){
        if (S.featChartFor !== id) return;
        S.featChart = {available: false};
        renderFeatChart();
      });
    }
    function renderFeatChart(){
      var box = $("featChart");
      if (!box) return;
      var c = S.featChart;
      if (!c){
        box.style.display = "";
        box.innerHTML = '<p class="chart-note" style="margin:0">Loading the chart…</p>';
        return;
      }
      if (!c.available || !c.points || !c.points.length){
        box.innerHTML = "";
        box.style.display = "none";
        S.featChartSvgKey = null;
        return;
      }
      var key = c.market_id + "|" + (c.fetched_at || "");
      if (S.featChartSvgKey !== key){
        box.style.display = "";
        box.innerHTML = chartSVG(c, {panel: box, mini: true, animate: S.featChartAnimate});
        S.featChartSvgKey = key;
      }
      S.featChartAnimate = false;
      var wlEl = $("featWinLine");
      if (wlEl && c.line !== null && c.line !== undefined) wlEl.textContent = fmtUsd(c.line);
    }

    /* ticker */
    /* price and 24h move for the eight assets, green up red down, refreshes every 30s. keeps the last good read; hidden until it ever loads. */
    function loadTicker(){
      return fetchWithTimeout("api.php?action=ticker", {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        if (!j || j.error || !j.assets || !j.assets.length) throw new Error("Bad response");
        S.ticker = j.assets;
        renderTicker(j.assets);
        S.tickerLoaded = true;
      }).catch(function(){
      });
    }
    /* eight assets twice, so the strip can move back and forth. prices update in place, so the motion never restarts on refresh. */
    function tickerItemHTML(a){
      var chg = (a.chg24 === null || a.chg24 === undefined) ? "" :
        '<span class="' + (a.chg24 >= 0 ? "chg-up" : "chg-down") + '">' + (a.chg24 >= 0 ? "+" : "") + (a.chg24 * 100).toFixed(1) + "%</span>";
      return assetLogoHTML(a.asset, "asset-logo--ticker") + '<span class="sym">' + esc(a.asset) + '</span><span class="pr">' + fmtTickerPrice(a.price) + '</span>' + chg;
    }
    /* only moves when the doubled track is wider than the strip. */
    function fitTicker(){
      var strip = $("ticker"), box = $("tickerIn"), track = $("tickerTrack");
      if (!strip || !box || !track) return;
      strip.classList.toggle("anim", track.scrollWidth > box.clientWidth + 4);
    }
    function renderTicker(assets){
      var strip = $("ticker"), box = $("tickerIn");
      if (!strip || !box) return;
      var key = assets.map(function(a){ return a.asset; }).join(",");
      var track = $("tickerTrack");
      if (track && track.dataset.assets === key){
        assets.forEach(function(a){
          var items = track.querySelectorAll('[data-asset="' + a.asset + '"]');
          for (var i = 0; i < items.length; i++){
            items[i].innerHTML = tickerItemHTML(a);
          }
        });
        strip.style.display = "";
        fitTicker();
        return;
      }
      var html = "";
      assets.forEach(function(a){
        html += '<span class="ticker-item" data-asset="' + esc(a.asset) + '">' + tickerItemHTML(a) + '</span>';
      });
      box.innerHTML = '<div class="ticker-track" id="tickerTrack" data-assets="' + esc(key) + '">' + html + html + '</div>';
      strip.style.display = "";
      fitTicker();
    }

    /* learning */
    function loadLearning(){
      return fetchWithTimeout("api.php?action=learning", {headers: {"Accept": "application/json"}}, 15000).then(function(r){
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.json();
      }).then(function(j){
        var changed = !S.learn || S.learn.champion !== j.champion || JSON.stringify(S.learn.weights) !== JSON.stringify(j.weights);
        S.learn = j;
        renderLearnScore();
        if (changed && S.markets.length){
          renderHome();
          if (S.current) renderMarket();
          if ($("view-watchlist").classList.contains("on")) renderWatchlist();
        }
      }).catch(function(){
      });
    }
    /* scored samples only; until then it says the first samples are still being collected. */
    function renderLearnScore(){
      var el = $("learnScore");
      if (!el) return;
      var L = S.learn;
      if (!L || !L.scored){
        el.textContent = "Scored 0 forecasts so far. Still collecting the first samples.";
        return;
      }
      var pct = Math.round(L.correct / L.scored * 100);
      el.textContent = "Scored " + L.scored + " forecasts so far, " + pct + "% right" +
        (L.champion === "learned" ? ". The forecast now uses what past results taught it." : ". The forecast still uses its starting formula, and it will switch only when past results show a better way.");
    }
    /* record what the page showed, so it can be scored when the market ends. fire and forget. */
    function recordForecasts(){
      var list = visibleMarkets();
      var items = [];
      var now = Math.floor(Date.now() / 1000);
      list.forEach(function(m){
        var fc = forecastFor(m);
        if (!fc || m.p0 === null) return;
        items.push({
          id: m.id, asset: assetOf(m) || "", label0: m.outcomes[0].label,
          p: fc.p, price: m.p0,
          spread: (m.bid !== null && m.ask !== null) ? m.ask - m.bid : null,
          mins: m.end ? Math.max(0, Math.round((m.end - now) / 60)) : 0,
          vol: num(m.vol24) || 0, end: m.end, win: windowSecs(m)
        });
      });
      if (!items.length) return;
      fetchWithTimeout("api.php?action=record_forecasts", {
        method: "POST",
        headers: {"Content-Type": "application/json", "Accept": "application/json"},
        body: JSON.stringify({items: items})
      }, 15000).catch(function(){});
    }

    /* watchlist */
    var WATCH_KEY = "prognos-labs-watchlist-v1";
    function loadWatch(){
      try {
        var raw = localStorage.getItem(WATCH_KEY);
        var arr = raw ? JSON.parse(raw) : [];
        S.watch = Array.isArray(arr) ? arr.filter(function(w){ return w && w.id; }) : [];
      } catch (e) { S.watch = []; }
    }
    function saveWatch(){
      try { localStorage.setItem(WATCH_KEY, JSON.stringify(S.watch)); } catch (e) {}
    }
    function isWatched(id){
      return S.watch.some(function(w){ return w.id === id; });
    }
    function toggleWatch(id){
      var i = S.watch.findIndex(function(w){ return w.id === id; });
      if (i >= 0){
        S.watch.splice(i, 1);
        toast("Removed from your watchlist.");
      } else {
        var m = S.markets.find(function(x){ return x.id === id; }) || (S.detail && S.detail.id === id ? S.detail : null);
        S.watch.push({id: id, q: m ? m.question : "", addedAt: Date.now(), p: m ? m.p0 : null});
        toast("<b>Added to your watchlist.</b>");
      }
      saveWatch();
      syncStars();
      if ($("view-watchlist").classList.contains("on")) renderWatchlist();
    }
    function syncStars(){
      document.querySelectorAll("[data-star]").forEach(function(el){
        var on = isWatched(el.getAttribute("data-star"));
        el.textContent = on ? "★" : "☆";
        el.classList.toggle("on", on);
      });
      var ms = $("mStar");
      if (ms && S.current){
        var on = isWatched(S.current);
        ms.textContent = on ? "★" : "☆";
        ms.classList.toggle("on", on);
      }
    }
    function watchAlertsFor(m, w){
      var alerts = [];
      var now = Math.floor(Date.now() / 1000);
      if (m.p0 !== null && w.p !== null && w.p !== undefined){
        var dp = m.p0 - w.p;
        if (Math.abs(dp) >= 0.05){
          alerts.push("the price moved " + (Math.abs(dp) * 100).toFixed(1) + " points since you added it, from " + fmtPct(w.p) + " to " + fmtPct(m.p0) + " for " + m.outcomes[0].label);
        }
      }
      if (m.end && (m.end - now) > 0 && (m.end - now) < 300){
        alerts.push("less than 5 minutes left");
      }
      if (S.flags && S.flags[m.id]){
        alerts.push("flagged by price alerts: " + String(S.flags[m.id].text).replace(/\.$/, ""));
      }
      return alerts;
    }
    function renderWatchlist(){
      var list = $("watchList"), alertsBox = $("watchAlerts");
      $("watchCount").textContent = S.watch.length + (S.watch.length === 1 ? " MARKET" : " MARKETS");
      if (!S.watch.length){
        list.innerHTML = '<div class="quiet">Your watchlist is empty. Star a market to keep it here.</div>';
        alertsBox.innerHTML = '<div class="quiet">No alerts right now.</div>';
        return;
      }
      var allAlerts = [];
      var html = "";
      S.watch.forEach(function(w){
        var m = S.markets.find(function(x){ return x.id === w.id; });
        if (!m){
          html += '<div class="watch-item"><p class="wq">' + esc(w.q || "Market") + '</p>' +
            '<p class="watch-alert">This market is no longer listed.</p>' +
            '<div class="watch-kv"><button type="button" class="back-btn" data-unwatch="' + esc(w.id) + '">Remove</button></div></div>';
          return;
        }
        var fc = forecastFor(m);
        var alerts = watchAlertsFor(m, w);
        alerts.forEach(function(a){ allAlerts.push({q: m.question, a: a}); });
        var now = Math.floor(Date.now() / 1000);
        var left = m.end ? (m.end - now > 0 ? timeLeft(m.end - now) : "closed") : "-";
        var wa = assetOf(m);
        html += '<div class="watch-item"><p class="wq">' + assetLogoHTML(wa, "asset-logo--card") + '<button type="button" data-open="' + esc(m.id) + '">' + esc(m.question) + '</button></p>' +
          (fc ? '<p class="fc" style="padding-top:0"><b>' + esc(fc.verdict) + '.</b> ' + esc(fc.reason) + '</p>' : '') +
          '<div class="watch-kv"><span>PRICE <b>' + fmtPct1(m.p0) + '</b></span><span>TIME LEFT <b>' + esc(left) + '</b></span><span>VOLUME <b>' + fmtVol(m.volume) + '</b></span></div>' +
          (alerts.length ? '<p class="watch-alert"><b>Alert:</b> ' + esc(alerts.join("; ")) + '.</p>' : '') +
          '<div class="watch-kv"><button type="button" class="back-btn" data-unwatch="' + esc(m.id) + '">Remove</button></div></div>';
      });
      list.innerHTML = html;
      if (!allAlerts.length){
        alertsBox.innerHTML = '<div class="quiet">No alerts right now.</div>';
      } else {
        var ah = '<div class="alert-list">';
        allAlerts.forEach(function(x){
          ah += '<div class="alert-item"><p class="aq">' + esc(x.q) + '</p><p class="ar">' + esc(x.a) + '.</p></div>';
        });
        alertsBox.innerHTML = ah + '</div>';
      }
      list.querySelectorAll("[data-open]").forEach(function(b){
        b.addEventListener("click", function(){ openMarket(b.getAttribute("data-open")); });
      });
      list.querySelectorAll("[data-unwatch]").forEach(function(b){
        b.addEventListener("click", function(){ toggleWatch(b.getAttribute("data-unwatch")); });
      });
    }

    /* home */
    function splitHTML(){
      return '<div class="card-split"><div class="y" style="width:50%"></div><div class="n"></div></div>';
    }
    /* "All" plus one tab per sector, with counts. default is the biggest sector. */
    function renderSectors(){
      var tabs = $("sectorTabs");
      if (!tabs) return;
      var counts = sectorCounts();
      if (S.sector === null){
        S.sector = "all";
      }
      var total = S.markets.length;
      var title = $("gridTitle");
      if (title){
        if (S.query) title.textContent = "Search results";
        else if (S.sector === "all") title.textContent = "Live markets";
        else if (S.sector === "ended") title.textContent = "Ended markets";
        else {
          var cur = counts.filter(function(c){ return c.key === S.sector; })[0];
          title.textContent = cur ? cur.label + " markets" : "All markets";
        }
      }
      var endedN = S.markets.filter(function(m){ var k = statusOf(m).key; return k === "closed" || k === "resolved"; }).length;
      var html = '<button type="button" role="tab" class="sector-tab' + (S.sector === "all" ? " on" : "") + '" data-sector="all">All <span class="n">(' + (total - endedN) + ')</span></button>';
      counts.forEach(function(c){
        var col = sectorColor(c.key);
        var on = S.sector === c.key;
        var style = on ? ' style="border-bottom:3px solid ' + col + '"' : '';
        var logo = assetLogoHTML(c.key, "asset-logo--tab");
        html += '<button type="button" role="tab" class="sector-tab' + (on ? " on" : "") + '"' + style + ' data-sector="' + esc(c.key) + '">' + (logo || '<span class="sector-dot" style="background:' + col + '"></span>') + esc(c.label) + ' <span class="n">(' + c.n + ')</span></button>';
      });
      if (endedN) html += '<button type="button" role="tab" class="sector-tab' + (S.sector === "ended" ? " on" : "") + '" data-sector="ended">Ended <span class="n">(' + endedN + ')</span></button>';
      tabs.innerHTML = html;
      tabs.querySelectorAll("[data-sector]").forEach(function(b){
        b.addEventListener("click", function(){
          S.sector = b.getAttribute("data-sector");
          S.shown = pageSize();
          S.homeAnimate = true;
          renderHome();
        });
      });
    }

    /* ---- Sports loading and rendering ---- */
    var sportsRetryTimer = null;
    function sportsTagForFilter(){
      if (S.sportsFilter === "football") return "soccer";
      if (S.sportsFilter === "esports") return "esports";
      if (S.sportsFilter === "tennis") return "tennis";
      if (S.sportsFilter === "basketball") return "basketball";
      return "sports";
    }
    function loadSportsEvents(){
      if (S.sportsLoading){ S.sportsLoadQueued = true; return Promise.resolve(); }
      S.sportsLoading = true;
      var tag = sportsTagForFilter();
      return api("api.php?action=sports_events&tag=" + encodeURIComponent(tag) + "&limit=100").then(function(j){
        var items = (j && j.items) || [];
        S.sportsEvents = items.map(normSportsEvent).filter(function(e){ return e.id && e.title; });
        S.sportsLoadFailures = 0;
        S.sportsError = "";
        if (sportsRetryTimer){ clearTimeout(sportsRetryTimer); sportsRetryTimer = null; }
        /* Paint the events as soon as they arrive. Featured probing
           must not hold the first paint. */
        renderHome();
        return chooseFeaturedSports();
      }).catch(function(){
        S.sportsLoadFailures++;
        /* Keep the last cached list on screen and retry with
           backoff, up to 30s. A failed refresh shows the last list
           with a retry note, never a blank. */
        S.sportsError = S.sportsEvents.length ?
          "Sports data could not be refreshed. Showing the last list we loaded." :
          "Sports data is unavailable right now. Please try again shortly.";
        if (sportsRetryTimer) clearTimeout(sportsRetryTimer);
        sportsRetryTimer = setTimeout(function(){ sportsRetryTimer = null; loadSportsEvents(); }, Math.min(5000 * S.sportsLoadFailures, 30000));
      }).then(function(){
        /* Clear the flag before the final paint, and always repaint.
           Painting first left the loading screen up after a failure
           or an empty result, with nothing to clear it. */
        S.sportsLoading = false;
        renderHome();
        /* A filter or mode change during the fetch queued one more
           load, so the paint always matches the current filter. */
        if (S.sportsLoadQueued){ S.sportsLoadQueued = false; return loadSportsEvents(); }
      });
    }
    function loadSportsMarkets(eventId){
      if (!/^ge_[0-9]+$/.test(String(eventId || ""))) return Promise.resolve();
      return api("api.php?action=sports_markets&event_id=" + encodeURIComponent(eventId)).then(function(j){
        var items = (j && j.items) || [];
        var list = items.map(normSportsMarket).filter(function(m){ return m.id && m.question && sportsAllowedType(m.type); });
        S.sportsMarketsByEvent[eventId] = list;
        if (eventId === S.sportsEventId) S.sportsMarkets = list;
        S.sportsError = "";
      }).catch(function(){
        /* Keep the last cached markets for this event, if any. */
        if (!S.sportsMarketsByEvent[eventId]) S.sportsMarketsByEvent[eventId] = [];
        if (eventId === S.sportsEventId && !S.sportsMarkets.length) S.sportsMarkets = S.sportsMarketsByEvent[eventId];
        S.sportsError = "Sports markets could not be refreshed. Showing the last list we loaded.";
      });
    }
    function loadSportsHome(){
      return loadSportsEvents();
    }
    /* Featured eligibility is decided on the event first: never
       closed, ended, finished, inactive, or past its start without
       being live. Live events rank first, then the earliest start.
       There is no hardcoded curated event: a stale pick is how a
       closed event reached the featured card. */
    function sportsEventEligible(ev, now){
      if (!ev || ev.closed || ev.ended || ev.active === false) return false;
      if (ev.matchStatus === "finished" || ev.matchStatus === "cancelled" || ev.matchStatus === "canceled") return false;
      if (ev.live) return true;
      return !!ev.start && ev.start > now;
    }
    function sportsFeaturedCandidates(){
      var now = Math.floor(Date.now() / 1000);
      return sportsFilteredEvents().filter(function(e){ return sportsEventEligible(e, now); }).sort(function(a, b){
        if (!!a.live !== !!b.live) return a.live ? -1 : 1;
        return (a.start || 0) - (b.start || 0);
      });
    }
    function featuredSportsEvent(){
      var pool = sportsFeaturedCandidates();
      if (!pool.length) return null;
      var chosen = pool.filter(function(e){ return e.id === S.sportsEventId; })[0];
      return chosen || pool[0];
    }
    /* Market choice inside one event: qualifying markets only.
       Match Winner first, then a game or map winner, then any
       moneyline, then the rest. Accepting orders where known
       outranks unknown, then the tighter spread, then volume. */
    function featuredSportsMarket(list){
      var pool = (list || S.sportsMarkets || []).filter(sportsMarketQualifies);
      if (!pool.length) return null;
      function groupRank(m){
        if (m.group === "Match Winner") return 0;
        if (/^(Game|Map) 1 Winner$/.test(m.group || "")) return 1;
        if (m.type === "moneyline") return 2;
        if (m.type === "child_moneyline") return 3;
        return 4;
      }
      return pool.slice().sort(function(a, b){
        var r = groupRank(a) - groupRank(b);
        if (r) return r;
        var acc = (b.accepting === true ? 1 : 0) - (a.accepting === true ? 1 : 0);
        if (acc) return acc;
        var sa = (a.bid !== null && a.ask !== null) ? a.ask - a.bid : 9;
        var sb = (b.bid !== null && b.ask !== null) ? b.ask - b.bid : 9;
        if (sa !== sb) return sa - sb;
        return (num(b.volume) || 0) - (num(a.volume) || 0);
      })[0];
    }
    /* Probe ranked candidates in order until one has a qualifying
       market. A closed event, a market known to refuse orders, or
       an edge price can never be featured while a later candidate
       qualifies. If none qualifies, the featured card is a clean
       empty state and no stale event is kept. */
    function chooseFeaturedSports(){
      var candidates = sportsFeaturedCandidates().slice(0, 3);
      S.sportsFeaturedLoading = true;
      function step(i){
        if (i >= candidates.length){
          S.sportsEventId = null;
          S.sportsMarkets = [];
          S.sportsFeaturedLoading = false;
          return Promise.resolve(null);
        }
        var ev = candidates[i];
        return loadSportsMarkets(ev.id).then(function(){
          var list = S.sportsMarketsByEvent[ev.id] || [];
          if (featuredSportsMarket(list)){
            S.sportsEventId = ev.id;
            S.sportsMarkets = list;
            S.sportsFeaturedLoading = false;
            return ev;
          }
          return step(i + 1);
        });
      }
      return step(0);
    }
    function sportsFilteredEvents(){
      var evs = S.sportsEvents || [];
      var f = S.sportsFilter;
      if (f === "live") return evs.filter(function(e){ return e.live; });
      if (f === "football") return evs.filter(function(e){ return e.tags.indexOf("soccer") !== -1; });
      if (f === "esports") return evs.filter(function(e){ return e.tags.indexOf("esports") !== -1; });
      if (f === "tennis") return evs.filter(function(e){ return e.tags.indexOf("tennis") !== -1; });
      if (f === "basketball") return evs.filter(function(e){ return e.tags.indexOf("basketball") !== -1; });
      return evs;
    }
    function sportsVisibleMarkets(){
      var list = (S.sportsMarkets || []).slice();
      if (S.query){
        var q = S.query;
        var ev = null;
        (S.sportsEvents || []).forEach(function(e){ if (e.id === S.sportsEventId) ev = e; });
        list = list.filter(function(m){
          var hay = ((ev ? ev.title + " " + ev.teams.map(function(t){ return t.name; }).join(" ") + " " : "") + (m.question || "") + " " + (m.group || "")).toLowerCase();
          return hay.indexOf(q) !== -1;
        });
      }
      return list;
    }
    function renderSportsFilters(){
      var tabs = $("sectorTabs");
      if (!tabs) return;
      var filters = [
        {key: "live", label: "Live"},
        {key: "football", label: "Football"},
        {key: "esports", label: "Esports"},
        {key: "tennis", label: "Tennis"},
        {key: "basketball", label: "Basketball"},
        {key: "all", label: "All sports"}
      ];
      var html = "";
      filters.forEach(function(f){
        html += '<button type="button" role="tab" class="sector-tab' + (S.sportsFilter === f.key ? " on" : "") + '" data-sports-filter="' + esc(f.key) + '">' + esc(f.label) + '</button>';
      });
      tabs.innerHTML = html;
      tabs.querySelectorAll("[data-sports-filter]").forEach(function(b){
        b.addEventListener("click", function(){
          S.sportsFilter = b.getAttribute("data-sports-filter");
          S.shown = pageSize();
          S.homeAnimate = true;
          clearHomePaint("sports");
          loadSportsEvents();
        });
      });
    }
    /* Sports trading is off. The slip stays hidden: no stake, no
       payout, no Confirm. No order is placed, no fee is quoted. */
    var SPORTS_TRADING_ON = false;
    function updateSportsSlip(m, label, ask){
      var slip = $("sportsSlip");
      if (!slip) return;
      if (!SPORTS_TRADING_ON){ slip.style.display = "none"; return; }
      if (!m) return;
      var a = num(ask);
      if (!sportsPriceSane(a)){ slip.style.display = "none"; return; }
      S.sportsSlip = {marketId: m.id, label: label, ask: a};
      var payout = sportsPayout(5, a);
      var t = $("sportsSlipTitle");
      if (t) t.textContent = label + " · " + fmtCents(a);
      var ms = $("sportsSlipMaths");
      if (ms) ms.textContent = "Stake $5 · Payout $" + (payout === null ? "-" : payout.toFixed(2)) + " if correct · " + fmtMult(a);
      slip.style.display = "";
    }
    function sportsSlipPick(m){
      /* The slip shows the favourite outcome of a two-outcome market,
         or the Yes leg of a 1X2 leg. */
      var asks = sportsDetailAsks(m);
      if (m.outcomes.length && m.outcomes[0].label === "Yes"){
        return {label: (m.group || m.question) + " Yes", ask: asks[0]};
      }
      var fav = (asks[1] !== null && asks[0] !== null && asks[1] >= asks[0]) ? 1 : 0;
      var other = fav === 1 ? 0 : 1;
      if (asks[fav] === null) fav = other;
      var flabel = m.outcomes[fav] ? m.outcomes[fav].label : "";
      if (m.type === "totals") return {label: flabel + " " + (m.group || ""), ask: asks[fav]};
      return {label: flabel + " to win " + (m.group || ""), ask: asks[fav]};
    }
    function sportsCard(m, ev){
      var asks = sportsDetailAsks(m);
      var card = document.createElement("div");
      card.className = "card";
      var outs = "";
      m.outcomes.slice(0, 2).forEach(function(o, i){
        outs += '<div class="sports-out"><span>' + esc(o.label) + '</span><b>' + esc(fmtMult(asks[i])) + '</b><span>' + esc(sportsChance(asks[i])) + '</span></div>';
      });
      card.innerHTML =
        '<span class="card-top"><span class="sec-note">' + esc(sportsEventLeague(ev).toUpperCase()) + '</span><span class="pill pill--sm">' + esc(sportsStatusLabel(m, ev)) + '</span></span>' +
        '<button type="button" class="card-q card-open" data-sports-open="' + esc(m.id) + '" aria-label="Open market: ' + esc(m.question) + '">' + esc(m.question) + '</button>' +
        '<div class="sports-outcomes">' + outs + '</div>' +
        '<span class="card-meta"><span>VOLUME ' + fmtVol(m.volume) + '</span><span>' + esc((sportsEventFormat(ev) || m.type || "").toUpperCase()) + '</span></span>';
      card.addEventListener("click", function(){ openSportsMarket(m.id); });
      return card;
    }
    function sports1x2Card(combo, ev){
      var card = document.createElement("div");
      card.className = "card";
      function legHTML(m, label){
        return '<div class="sports-out"><span>' + esc(label) + '</span><b>' + esc(fmtMult(m.ask)) + '</b><span>' + esc(sportsChance(m.ask)) + '</span></div>';
      }
      card.innerHTML =
        '<span class="card-top"><span class="sec-note">' + esc(sportsEventLeague(ev).toUpperCase()) + '</span><span class="pill pill--sm">1X2</span></span>' +
        '<h3 class="card-q" style="cursor:default">' + esc(ev ? ev.title : "1X2") + '</h3>' +
        '<div class="sports-outcomes sports-out--3">' +
          legHTML(combo.home, combo.home.group) + legHTML(combo.draw, "Draw") + legHTML(combo.away, combo.away.group) +
        '</div>' +
        '<span class="card-meta"><span>VOLUME ' + fmtVol(combo.home.volume) + '</span></span>';
      card.querySelectorAll(".sports-out").forEach(function(el, i){
        el.style.cursor = "pointer";
        el.addEventListener("click", function(e){
          e.stopPropagation();
          var leg = [combo.home, combo.draw, combo.away][i];
          var pick = sportsSlipPick(leg);
          updateSportsSlip(leg, pick.label, pick.ask);
        });
      });
      return card;
    }
    function renderSportsHome(){
      var grid = $("marketGrid");
      var banner = $("sportsPausedBanner");
      if (banner) banner.style.display = "";
      var pnl = $("pnlSection");
      if (pnl) pnl.style.display = "none";
      var wd = $("watchdogSection");
      if (wd) wd.style.display = "none";
      var hx = $("homeExtras");
      if (hx) hx.style.display = "none";
      var title = document.querySelector(".page-title");
      if (title) title.textContent = "Sports";
      var sub = document.querySelector(".page-sub");
      if (sub) sub.textContent = "Prices from the order book.";
      var si = $("searchInput");
      if (si) si.placeholder = "Search sports by team, league or market";
      var ftn = $("featTradeNote"); if (ftn) ftn.textContent = "Sports trading opens soon.";
      var gt = $("gridTitle");
      if (gt) gt.textContent = S.sportsFilter === "all" ? "Sports markets" : (S.sportsFilter === "live" ? "Live sports" : S.sportsFilter.charAt(0).toUpperCase() + S.sportsFilter.slice(1) + " markets");
      var gn = $("gridNote");
      if (gn) gn.textContent = "PRICES FROM THE ORDER BOOK";
      renderSportsFilters();
      var slip = $("sportsSlip");
      /* Error states: zero events, or DexBuilder down or rate-limited. */
      if (!S.sportsEvents.length && !S.sportsLoading){
        var errBox = $("homeError");
        if (errBox){
          errBox.style.display = "block";
          var h = errBox.querySelector("h3");
          if (h) h.textContent = S.sportsError ? "Sports data is unavailable" : "No sports events listed";
          var p = errBox.querySelector("p");
          if (p) p.textContent = S.sportsError || "No sports events are listed right now. Check back shortly.";
        }
        grid.innerHTML = '<div class="empty"><b>' + esc(S.sportsError ? "Sports data is unavailable." : "No sports events listed right now.") + '</b><br/>' + esc(S.sportsError || "When an event is listed it will appear here on its own.") + '<br/><button type="button" class="btn btn-black" id="sportsRetryBtn">Retry</button></div>';
        var rb = $("sportsRetryBtn");
        if (rb) rb.addEventListener("click", function(){ S.sportsLoadFailures = 0; loadSportsEvents(); });
        clearFeaturedPaint("No sports event listed right now", "NO EVENTS", S.sportsError || "No sports events are listed right now. Check back shortly.");
        if (slip) slip.style.display = "none";
        var mb = $("showMoreBox"); if (mb) mb.style.display = "none";
        return;
      }
      var errBox2 = $("homeError");
      if (errBox2) errBox2.style.display = "none";
      var ev = featuredSportsEvent();
      var fm = (ev && ev.id === S.sportsEventId) ? featuredSportsMarket() : null;
      var fob = $("featOpenBtn");
      if (ev && fm){
        $("featBox").classList.remove("feat-empty");
        var st = sportsStatusLabel(fm, ev);
        var asks = sportsDetailAsks(fm);
        var team0 = ev.teams[0] || {};
        setFeatLogo(team0.logo || "", team0.abbr || team0.name || "");
        $("featQ").textContent = fm.question;
        var pill = $("featStatus");
        pill.textContent = st;
        pill.className = "pill" + (fm.closed ? " closed" : "");
        var fcd = $("featCountdown");
        if (fcd) fcd.textContent = ev.live ? "LIVE NOW" : (ev.start ? ("STARTS " + fmtDate(ev.start)) : "");
        $("featP0").textContent = fmtMult(asks[0]);
        $("featP1").textContent = fmtMult(asks[1]);
        $("featL0").textContent = (fm.outcomes[0] ? fm.outcomes[0].label : "OUTCOME").toUpperCase();
        $("featL1").textContent = (fm.outcomes[1] ? fm.outcomes[1].label : "OUTCOME").toUpperCase();
        $("featBid0").textContent = sportsChance(asks[0]).toUpperCase();
        $("featBid1").textContent = sportsChance(asks[1]).toUpperCase();
        var lead0 = asks[0] !== null && asks[1] !== null && asks[0] >= asks[1];
        $("featBlock0").classList.toggle("lead", lead0);
        $("featBlock1").classList.toggle("lead", !lead0);
        $("featBarY").style.width = (sportsPriceSane(asks[0]) ? asks[0] * 100 : 50).toFixed(1) + "%";
        $("featBarLabL").textContent = ((fm.outcomes[0] ? fm.outcomes[0].label : "").toUpperCase() + " SHARE OF PRICE");
        $("featBarLab").textContent = ((fm.outcomes[0] ? fm.outcomes[0].label : "").toUpperCase() + " " + fmtCents(asks[0]) + " · " + (fm.outcomes[1] ? fm.outcomes[1].label : "").toUpperCase() + " " + fmtCents(asks[1]));
        $("featVolume").textContent = fmtVol(fm.volume);
        var spr = (fm.bid !== null && fm.ask !== null) ? Math.round((fm.ask - fm.bid) * 100) + "c" : "-";
        $("featSpread").textContent = spr;
        $("featLast").textContent = fmtLast(fm.last);
        var fwl = $("featWinLineLabel"); if (fwl) fwl.textContent = "FORMAT";
        $("featWinLine").textContent = sportsEventFormat(ev) || sportsEventLeague(ev);
        var fcCard = $("featFc");
        if (fcCard) fcCard.style.display = "none";
        var fnote = $("featEmptyNote");
        if (fnote){ fnote.textContent = fm.accepting === false ? "This market is not accepting orders." : ""; fnote.style.display = fnote.textContent ? "block" : ""; }
        /* All sports buy buttons are disabled from the first paint. */
        var fb0 = $("featBuyUpBtn"), fb1 = $("featBuyDownBtn");
        if (fb0){
          fb0.disabled = true;
          if (fb0.childNodes[0]) fb0.childNodes[0].textContent = "Buy " + (fm.outcomes[0] ? fm.outcomes[0].label : "Up") + " ";
          $("featBuyUp").textContent = sportsPriceSane(asks[0]) ? fmtCents(asks[0]) : "";
        }
        if (fb1){
          fb1.disabled = true;
          if (fb1.childNodes[0]) fb1.childNodes[0].textContent = "Buy " + (fm.outcomes[1] ? fm.outcomes[1].label : "Down") + " ";
          $("featBuyDown").textContent = sportsPriceSane(asks[1]) ? fmtCents(asks[1]) : "";
        }
        if (fob) fob.disabled = false;
        $("featBox").style.cursor = "pointer";
        var pick = sportsSlipPick(fm);
        updateSportsSlip(fm, pick.label, pick.ask);
      } else if (S.sportsLoading || S.sportsFeaturedLoading) {
        clearFeaturedPaint("Loading sports markets", "LOADING", "");
        if (slip) slip.style.display = "none";
      } else {
        clearFeaturedPaint("No qualifying sports event right now", "NO MARKETS", "No live or upcoming sports event with a usable price is listed right now. Check back shortly.");
        if (slip) slip.style.display = "none";
      }
      /* Grid: one card per market of the featured event. The 1X2
         legs of a football event combine into one row. */
      var list = (ev && ev.id === S.sportsEventId) ? sportsVisibleMarkets() : [];
      var combo = ev ? combine1x2(list, ev) : null;
      var cards = [];
      if (combo) cards.push(sports1x2Card(combo, ev));
      list.forEach(function(mk){
        if (combo && (mk === combo.home || mk === combo.draw || mk === combo.away)) return;
        cards.push(sportsCard(mk, ev));
      });
      var moreBox = $("showMoreBox");
      if (!cards.length){
        var emptyMsg = (S.sportsLoading || S.sportsFeaturedLoading) ? "" :
          !ev ? "No qualifying sports event right now. Check back shortly." :
          S.query ? "Nothing matches your search. Try a different word, or clear it." :
          S.sportsFilter === "football" ? "No football markets listed right now." :
          S.sportsFilter === "live" ? "No live sports events right now." :
          (S.sportsError || "No sports markets listed right now.");
        grid.innerHTML = '<div class="empty"><b>' + esc((S.sportsLoading || S.sportsFeaturedLoading) ? "Loading sports markets." : "No sports markets to show.") + '</b>' + (emptyMsg ? '<br/>' + esc(emptyMsg) : '') + '</div>';
        if (moreBox) moreBox.style.display = "none";
        return;
      }
      if (S.shown > cards.length) S.shown = cards.length;
      var shown = cards.slice(0, S.shown);
      var gr = document.createElement("div"); gr.className = "grid painted";
      shown.forEach(function(c){ gr.appendChild(c); });
      grid.innerHTML = "";
      grid.appendChild(gr);
      if (moreBox){
        if (cards.length > S.shown){
          moreBox.style.display = "";
          var smb = $("showMoreBtn");
          if (smb) smb.textContent = "Show more markets (" + (cards.length - S.shown) + " more)";
        } else {
          moreBox.style.display = "none";
        }
      }
      S.gridPainted = true;
    }
    function openSportsMarket(marketId){
      var m = null;
      Object.keys(S.sportsMarketsByEvent).forEach(function(k){
        (S.sportsMarketsByEvent[k] || []).forEach(function(x){ if (x.id === marketId) m = x; });
      });
      if (!m) return;
      S.sportsCurrent = m;
      S.current = marketId;
      showView("market");
      renderSportsMarket();
      window.scrollTo(0, 0);
    }
    function renderSportsMarket(){
      var m = S.sportsCurrent; if (!m) return;
      var ev = null;
      (S.sportsEvents || []).forEach(function(e){ if (e.id === m.eventId) ev = e; });
      var asks = sportsDetailAsks(m);
      $("mQ").textContent = m.question;
      var pill = $("mStatus");
      pill.textContent = sportsStatusLabel(m, ev);
      pill.className = "pill" + (m.closed ? " closed" : "");
      $("mP0").textContent = fmtMult(asks[0]);
      $("mP1").textContent = fmtMult(asks[1]);
      $("mL0").textContent = (m.outcomes[0] ? m.outcomes[0].label : "OUTCOME").toUpperCase();
      $("mL1").textContent = (m.outcomes[1] ? m.outcomes[1].label : "OUTCOME").toUpperCase();
      $("mBid0").textContent = sportsPriceSane(asks[0]) ? "ASK " + fmtCents(asks[0]) : "No price yet";
      $("mBid1").textContent = sportsPriceSane(asks[1]) ? "ASK " + fmtCents(asks[1]) : "No price yet";
      $("mBarY").style.width = (sportsPriceSane(asks[0]) ? asks[0] * 100 : 50).toFixed(1) + "%";
      $("mBarLabL").textContent = ((m.outcomes[0] ? m.outcomes[0].label : "").toUpperCase() + " SHARE OF PRICE");
      $("mBarLab").textContent = ((m.outcomes[0] ? m.outcomes[0].label : "").toUpperCase() + " " + fmtCents(asks[0]) + " · " + (m.outcomes[1] ? m.outcomes[1].label : "").toUpperCase() + " " + fmtCents(asks[1]));
      var mel = $("mExpiryLabel"); if (mel) mel.textContent = "STARTS";
      $("mExpiry").textContent = ev && ev.start ? fmtDate(ev.start) : fmtDate(m.end);
      $("mVolume").textContent = fmtVol(m.volume);
      $("mLast").textContent = fmtLast(m.last);
      var mwl = $("mWindowLabel"); if (mwl) mwl.textContent = "FORMAT";
      $("mWindow").textContent = sportsEventFormat(ev) || sportsEventLeague(ev);
      $("tradeL0").textContent = (m.outcomes[0] ? m.outcomes[0].label : "UP").toUpperCase();
      $("tradeL1").textContent = (m.outcomes[1] ? m.outcomes[1].label : "DOWN").toUpperCase();
      var tsl0 = $("tradeSideL0"), tsl1 = $("tradeSideL1");
      if (tsl0) tsl0.textContent = m.outcomes[0] ? m.outcomes[0].label : "Up";
      if (tsl1) tsl1.textContent = m.outcomes[1] ? m.outcomes[1].label : "Down";
      $("tradeP0").textContent = fmtCents(asks[0]);
      $("tradeP1").textContent = fmtCents(asks[1]);
      /* Trade panel: paused first, wallet second. Every control is
         disabled. No fee line, no place_order, no transfer call. */
      $("tradeSub").textContent = "Sports trading opens soon.";
      ["tradeSide0", "tradeSide1", "tradeAmount", "tradeBuyBtn"].forEach(function(id){ var el = $(id); if (el) el.disabled = true; });
      var buyBtnEl = $("tradeBuyBtn");
      if (buyBtnEl){ buyBtnEl.style.display = ""; buyBtnEl.textContent = "Buy disabled"; }
      var tnote = $("tradeNote"); if (tnote) tnote.textContent = "Sports trading opens soon.";
      var liveBtn = $("tradeLiveBtn"); if (liveBtn) liveBtn.style.display = "";
      var amtRow = $("tradeAmountRow"); if (amtRow) amtRow.style.display = "none";
      hideTradeFee();
      var cp = $("chartPanel"); if (cp) cp.style.display = "none";
      var bk = $("mBooks"); if (bk) bk.style.display = "none";
      var fpc = $("mForecastPanel"); if (fpc) fpc.style.display = "none";
      var ms = $("mStar"); if (ms) ms.style.display = "none";
      var mRow = $("mAssetRow"); if (mRow) mRow.style.display = "none";
      /* The DexBuilder events payload returns no score, elapsed or
         clock field, so this view shows start time and match status
         only. A live score is never invented. */
      $("mCountdown").textContent = ev && ev.start ? ("STARTS " + fmtDate(ev.start)) : "";
      $("mDesc").textContent = (ev && ev.desc) ? ev.desc : "This market settles on the outcome stated in its question, from the source shown below.";
      var src = $("mSource");
      if (ev && ev.source && /^https?:\/\//.test(ev.source)){
        src.innerHTML = '<a href="' + esc(ev.source) + '" target="_blank" rel="noopener noreferrer">' + esc(ev.source) + ' ↗</a>';
      } else {
        src.textContent = (ev && ev.source) || "-";
      }
      $("mResStatus").textContent = sportsStatusLabel(m, ev);
      var pick = sportsSlipPick(m);
      updateSportsSlip(m, pick.label, pick.ask);
    }
    /* One active nav item only. Sports is a mode of the home view,
       so on the sports home the Sports item is active and Markets
       is not. Everywhere else the view item is active. */
    function syncNavActive(){
      var sportsHome = S.sportMode === "sports" && S.view === "home";
      document.querySelectorAll("[data-nav]").forEach(function(b){
        b.classList.toggle("on", !sportsHome && b.getAttribute("data-nav") === S.view);
      });
      document.querySelectorAll("[data-sport-mode]").forEach(function(b){
        var mode = b.getAttribute("data-sport-mode");
        var inSeg = !!(b.closest && b.closest(".mode-seg"));
        b.classList.toggle("on", inSeg ? mode === S.sportMode : (sportsHome && mode === "sports"));
      });
    }
    function syncSportModeUI(){
      document.body.classList.toggle("sports-mode", S.sportMode === "sports");
      var banner = $("sportsPausedBanner");
      if (banner) banner.style.display = S.sportMode === "sports" ? "" : "none";
      var slip = $("sportsSlip");
      if (S.sportMode !== "sports" && slip) slip.style.display = "none";
      syncNavActive();
    }
    /* Clean featured card with no stale price, logo, label or buy
       text from the other mode. */
    function clearFeaturedPaint(title, status, note){
      $("featBox").classList.add("feat-empty");
      setFeatLogo("", "");
      $("featQ").textContent = title;
      var pill = $("featStatus"); pill.textContent = status; pill.className = "pill closed";
      var fcd = $("featCountdown"); if (fcd) fcd.textContent = "";
      $("featP0").textContent = "-"; $("featP1").textContent = "-";
      $("featL0").textContent = "OUTCOME"; $("featL1").textContent = "OUTCOME";
      $("featBid0").textContent = ""; $("featBid1").textContent = "";
      $("featBarY").style.width = "50%";
      $("featBarLab").textContent = "";
      $("featVolume").textContent = "-"; $("featSpread").textContent = "-";
      $("featLast").textContent = "-"; $("featWinLine").textContent = "-";
      var fnote = $("featEmptyNote"); if (fnote){ fnote.textContent = note || ""; fnote.style.display = ""; }
      var fb0 = $("featBuyUpBtn"), fb1 = $("featBuyDownBtn");
      if (fb0){ fb0.disabled = true; if (fb0.childNodes[0]) fb0.childNodes[0].textContent = "Buy Up "; }
      if (fb1){ fb1.disabled = true; if (fb1.childNodes[0]) fb1.childNodes[0].textContent = "Buy Down "; }
      $("featBuyUp").textContent = ""; $("featBuyDown").textContent = "";
      var fob = $("featOpenBtn"); if (fob) fob.disabled = true;
      var fc = $("featFc"); if (fc) fc.style.display = "none";
    }
    /* Synchronous paint on a mode or filter switch. The home view
       is shared by both modes, so without this the previous mode
       stays on screen until the fetch lands and the two views
       appear to paint over each other. */
    function clearHomePaint(mode){
      var home = $("view-home");
      if (home) home.classList.add("mode-painted");
      var title = document.querySelector(".page-title");
      var sub = document.querySelector(".page-sub");
      if (mode === "sports"){
        if (title) title.textContent = "Sports";
        if (sub) sub.textContent = "Prices from the order book.";
        var ftn = $("featTradeNote"); if (ftn) ftn.textContent = "Sports trading opens soon.";
        clearFeaturedPaint("Loading sports markets", "LOADING", "");
      } else {
        if (title) title.textContent = "Trade the question.";
        if (sub) sub.textContent = "Each market asks one question. Price moves with trades. Settles on the outcome.";
        var ftn2 = $("featTradeNote");
        if (ftn2) ftn2.textContent = "CONNECT YOUR WALLET TO TRADE \u00b7 YOUR FUNDS STAY IN YOUR WALLET UNTIL YOU DEPOSIT";
        var fwl = $("featWinLineLabel"); if (fwl) fwl.textContent = "WIN LINE";
        clearFeaturedPaint("Loading markets", "LOADING", "");
      }
      var grid = $("marketGrid");
      if (grid) grid.innerHTML = '<div class="empty"><b>' + (mode === "sports" ? "Loading sports markets." : "Loading markets.") + '</b></div>';
      var tabs = $("sectorTabs"); if (tabs) tabs.innerHTML = "";
      var mb = $("showMoreBox"); if (mb) mb.style.display = "none";
      var err = $("homeError"); if (err) err.style.display = "none";
      var pnl = $("pnlSection"); if (pnl) pnl.style.display = mode === "sports" ? "none" : "";
      var hx = $("homeExtras"); if (hx) hx.style.display = mode === "sports" ? "none" : "";
      var wd = $("watchdogSection"); if (wd && mode === "sports") wd.style.display = "none";
      var slip = $("sportsSlip"); if (slip) slip.style.display = "none";
    }
    function setSportMode(mode){
      if (mode !== "sports" && mode !== "crypto") mode = "crypto";
      S.sportMode = mode;
      S.sportsCurrent = null;
      S.shown = pageSize();
      try { localStorage.setItem("prognos-sport-mode-v1", mode); } catch (e) {}
      syncSportModeUI();
      clearHomePaint(mode);
      showView("home");
      if (mode === "sports"){
        if (!S.sportsEvents.length) loadSportsHome();
        else renderHome();
      } else {
        if (!S.markets.length) loadMarkets();
        else renderHome();
      }
      window.scrollTo(0, 0);
    }
    /* 6 cards on desktop, 3 on a phone, then Show more. */
    function pageSize(){ return window.innerWidth <= 680 ? 3 : 6; }
    function renderHome(){
      if (S.sportMode === "sports"){ renderSportsHome(); return; }
      var hx = $("homeExtras"); if (hx) hx.style.display = "";
      var pnl0 = $("pnlSection"); if (pnl0) pnl0.style.display = "";
      var grid = $("marketGrid");
      /* first paint and visitor-driven renders only, or the grid would fade in again every 30s. */
      var animateHome = !S.gridPainted || !!S.homeAnimate;
      S.homeAnimate = false;
      if (!S.markets.length){
        grid.innerHTML = '<div class="empty"><b>No markets right now.</b><br/>No market is listed at the moment. When one is listed it will appear here on its own.</div>';
        renderSectors();
        clearFeaturedPaint("No market listed right now", "NO MARKETS", "No market is listed at the moment. When one is listed it will appear here on its own.");
        renderPnlMini(null, null);
        return;
      }
      $("featBuyUpBtn").disabled = false; $("featBuyDownBtn").disabled = false;
      renderSectors();
      var si = $("searchInput"); if (si) si.placeholder = "Search " + S.markets.length + " markets by asset or question";
      var m = featuredMarket();
      S.featId = m ? m.id : null;
      $("featBox").classList.toggle("feat-empty", !m);
      if (m){
        var st = statusOf(m);
        /* v1.1.4: featured market shows the real asset logo. */
        var featAsset = assetOf(m);
        setFeatLogo(featAsset ? assetIcon(featAsset) : "", featAsset || "");
        var fwl0 = $("featWinLineLabel"); if (fwl0) fwl0.textContent = "WIN LINE";
        var ftn0 = $("featTradeNote");
        if (ftn0) ftn0.textContent = "CONNECT YOUR WALLET TO TRADE \u00b7 YOUR FUNDS STAY IN YOUR WALLET UNTIL YOU DEPOSIT";
        var fbUp = $("featBuyUpBtn"), fbDown = $("featBuyDownBtn");
        if (fbUp && fbUp.childNodes[0]) fbUp.childNodes[0].textContent = "Buy Up ";
        if (fbDown && fbDown.childNodes[0]) fbDown.childNodes[0].textContent = "Buy Down ";
        $("featQ").textContent = m.question;
        var pill = $("featStatus");
        pill.textContent = st.label;
        pill.className = "pill" + (st.key === "closed" ? " closed" : st.key === "resolved" ? " resolved" : "");
        $("featP0").textContent = fmtPct1(m.p0);
        $("featP1").textContent = fmtPct1(m.p1);
        var fprev = S.prevPrices ? S.prevPrices[m.id] : null;
        flashPrice($("featP0"), fprev ? fprev.p0 : null, m.p0, m.id + ":0");
        flashPrice($("featP1"), fprev ? fprev.p1 : null, m.p1, m.id + ":1");
        $("featL0").textContent = m.outcomes[0].label.toUpperCase();
        $("featL1").textContent = m.outcomes[1].label.toUpperCase();
        $("featBid0").textContent = "BID " + fmtPrice(m.bid) + " · ASK " + fmtPrice(m.ask);
        $("featBid1").textContent = "BID " + fmtPrice(m.ask === null ? null : 1 - m.ask) + " · ASK " + fmtPrice(m.bid === null ? null : 1 - m.bid);
        $("featBlock0").classList.toggle("lead", m.p0 !== null && m.p1 !== null && m.p0 >= m.p1);
        $("featBlock1").classList.toggle("lead", m.p0 !== null && m.p1 !== null && m.p1 > m.p0);
        $("featBarY").style.width = (m.p0 === null ? 50 : m.p0 * 100).toFixed(1) + "%";
        $("featBarLabL").textContent = m.outcomes[0].label.toUpperCase() + " SHARE OF PRICE";
        $("featBarLab").textContent = m.outcomes[0].label.toUpperCase() + " " + fmtPct1(m.p0) + " · " + m.outcomes[1].label.toUpperCase() + " " + fmtPct1(m.p1);
        $("featVolume").textContent = fmtVol(m.volume);
        var spr = (m.bid !== null && m.ask !== null) ? Math.round((m.ask - m.bid) * 100) + "c" : "-";
        $("featSpread").textContent = spr;
        $("featLast").textContent = fmtLast(m.last);
        var wl = (S.featChart && S.featChart.line !== null && S.featChart.line !== undefined) ? fmtUsd(S.featChart.line) : "NOT SET YET";
        $("featWinLine").textContent = wl;
        $("featBuyUp").textContent = fmtPrice(m.ask);
        $("featBuyDown").textContent = fmtPrice(m.bid === null ? null : 1 - m.bid);
        var featOpen = st.key === "open";
        $("featBuyUpBtn").disabled = !featOpen; $("featBuyDownBtn").disabled = !featOpen;
        var ffc = forecastFor(m);
        var fcCard = $("featFc");
        if (ffc){
          $("featFcVerdict").textContent = ffc.verdict;
          $("featFcReason").textContent = ffc.reason;
          fcCard.style.display = "";
        } else {
          $("featFcVerdict").textContent = "…";
          $("featFcReason").textContent = "";
          fcCard.style.display = "none";
        }
        $("featBox").style.cursor = "pointer";
        var fob = $("featOpenBtn"); if (fob) fob.disabled = false;
        /* The click handler lives at boot (one listener only):
           a second handler here would load the market twice. */
        if (S.featChartFor !== m.id){
          S.featChartFor = m.id;
          S.featChart = null;
          S.featChartAnimate = true;
          S.featChartAt = 0;
        }
        if (!S.featChartAt || Date.now() - S.featChartAt > 45000) loadFeatChart(m.id);
        else renderFeatChart();
        renderPnlMini(m);
      } else {
        var nxt = S.markets.filter(function(x){ return statusOf(x).key === "upcoming"; }).sort(function(a, b){ return (a.end || 0) - (b.end || 0); })[0];
        $("featQ").textContent = nxt ? "Next market opens soon." : "No live market right now.";
        var fpill = $("featStatus");
        fpill.textContent = nxt ? "OPENS SOON" : "NO LIVE MARKETS";
        fpill.className = "pill";
        $("featP0").textContent = "-";
        $("featP1").textContent = "-";
        $("featBuyUpBtn").disabled = true; $("featBuyDownBtn").disabled = true;
        $("featBuyUp").textContent = ""; $("featBuyDown").textContent = "";
        var fob2 = $("featOpenBtn"); if (fob2) fob2.disabled = true;
        var ffc2 = $("featFc"); if (ffc2) ffc2.style.display = "none";
        var fcd = $("featCountdown");
        if (fcd) fcd.textContent = nxt ? "NEXT WINDOW " + fmtDate(nxt.end - windowSecs(nxt)) : "";
        var fnote = $("featEmptyNote");
        if (fnote) fnote.textContent = nxt ? "The next window opens at " + fmtDate(nxt.end - windowSecs(nxt)) + "." : "New windows open every few minutes.";
        renderPnlMini(null, nxt);
      }
      var si = $("searchInput");
      if (si && S.markets.length) si.placeholder = "Search " + S.markets.length + " markets by asset or question";
      var focusKey = null;
      var ae = document.activeElement;
      if (ae && grid.contains(ae) && ae.dataset){
        if (ae.dataset.star) focusKey = {star: ae.dataset.star};
        else if (ae.dataset.open) focusKey = {open: ae.dataset.open};
      }
      grid.innerHTML = "";
      var list = visibleMarkets();
      var moreBox = $("showMoreBox");
      if (!list.length){
        var endedN2 = S.markets.filter(function(m){ var k = statusOf(m).key; return k === "closed" || k === "resolved"; }).length;
        grid.innerHTML = '<div class="empty"><b>No live markets right now.</b><br/>' + (S.query ? 'Nothing matches your search. Try a different word, or clear it.<br/><button type="button" class="btn btn-black" id="clearSearchBtn">Clear search</button>' : (S.sector === "ended" ? 'No ended markets to show yet.' : 'New windows open every few minutes.' + (endedN2 ? '<br/><button type="button" class="btn btn-black" id="seeEndedBtn">See ended markets (' + endedN2 + ')</button>' : ''))) + '</div>';
        var seb = $("seeEndedBtn"); if (seb) seb.addEventListener("click", function(){ S.sector = "ended"; S.shown = pageSize(); renderHome(); });
        var csb = $("clearSearchBtn");
        if (csb) csb.addEventListener("click", function(){ S.query = ""; var s2 = $("searchInput"); if (s2) s2.value = ""; S.shown = pageSize(); renderHome(); });
        if (moreBox) moreBox.style.display = "none";
        return;
      }
      list = list.slice().sort(function(a, b){
        var r = statusRank(a) - statusRank(b);
        return r !== 0 ? r : (a.end || 0) - (b.end || 0);
      });
      if (S.shown > list.length) S.shown = list.length;
      var shown = list.slice(0, S.shown);
      var gr = document.createElement("div"); gr.className = "grid" + (animateHome ? "" : " painted");
      shown.forEach(function(mk){ gr.appendChild(marketCard(mk)); });
      grid.appendChild(gr);
      if (focusKey){
        var target = focusKey.star ? gr.querySelector('[data-star="' + focusKey.star + '"]') : gr.querySelector('[data-open="' + focusKey.open + '"]');
        if (!target) target = gr.querySelector("[data-open]");
        if (target) target.focus();
      }
      if (moreBox){
        if (list.length > S.shown){
          moreBox.style.display = "";
          var smb = $("showMoreBtn");
          if (smb) smb.textContent = "Show more markets (" + (list.length - S.shown) + " more)";
        } else {
          moreBox.style.display = "none";
        }
      }
      S.gridPainted = true;
    }
    function marketCard(mk){
      var stk = statusOf(mk);
      var fc = forecastFor(mk);
      var fl = S.flags && S.flags[mk.id];
      var flagLab = fl ? (fl.kind === "move" ? "PRICE MOVED" : fl.kind === "spread" ? "SPREAD WIDENED" : "NO QUOTE") : "";
      var prev = S.prevPrices ? S.prevPrices[mk.id] : null;
      /* v1.1.4: real asset logo in place of the coloured dot. */
      var mkAsset = assetOf(mk);
      var markHTML = mkAsset ? assetLogoHTML(mkAsset, "asset-logo--card") : '<span class="sector-dot" style="background:' + sectorColor(sectorOf(mk).key) + '"></span>';
      var shortLabel = stk.key === "open" ? "OPEN" : stk.key === "upcoming" ? "SOON" : stk.key === "resolved" ? "RESOLVED" : "CLOSED";
      var card = document.createElement("div");
      card.className = "card";
      card.innerHTML =
        '<span class="card-top"><span style="display:inline-flex;align-items:center;gap:10px">' + markHTML + '<span class="sec-note">' + esc(groupOf(mk).toUpperCase()) + '</span></span><span style="display:flex;align-items:center;gap:4px"><span class="pill pill--sm">' + esc(shortLabel) + '</span>' + (fl ? '<span class="flag-chip">! ' + esc(flagLab) + '</span>' : '') + '<button type="button" class="star' + (isWatched(mk.id) ? " on" : "") + '" aria-label="Keep this market on your watchlist" data-star="' + esc(mk.id) + '">' + (isWatched(mk.id) ? "★" : "☆") + '</button></span></span>' +
        '<button type="button" class="card-q card-open" data-open="' + esc(mk.id) + '" aria-label="Open market: ' + esc(mk.question) + '">' + esc(mk.question) + '</button>' +
        splitHTML() +
        '<span class="card-outcomes"><span class="oc' + ((mk.p0 === null || mk.p1 === null || mk.p0 >= mk.p1) ? " first" : "") + '"><span class="s">' + esc(mk.outcomes[0].label) + '</span><span class="p' + flashClass(prev ? prev.p0 : null, mk.p0, mk.id + ":0") + '">' + fmtPct1(mk.p0) + '</span></span>' +
        '<span class="oc' + ((mk.p0 !== null && mk.p1 !== null && mk.p1 > mk.p0) ? " first" : "") + '"><span class="s">' + esc(mk.outcomes[1].label) + '</span><span class="p' + flashClass(prev ? prev.p1 : null, mk.p1, mk.id + ":1") + '">' + fmtPct1(mk.p1) + '</span></span></span>' +
        (fc ? '<span class="fc"><b>' + esc(fc.verdict) + '.</b> ' + esc(fc.reason) + '</span>' : '') +
        '<span class="card-meta"><span>VOLUME ' + fmtVol(mk.volume) + '</span><span>ENDS ' + fmtDate(mk.end) + '</span></span>';
      var bar = card.querySelector(".card-split .y");
      if (bar) bar.style.width = (mk.p0 === null ? 50 : mk.p0 * 100).toFixed(1) + "%";
      var star = card.querySelector("[data-star]");
      if (star){
        star.addEventListener("click", function(e){ e.stopPropagation(); toggleWatch(mk.id); });
      }
      card.addEventListener("click", function(e){
        if (e.target && e.target.closest && e.target.closest("[data-star]")) return;
        openMarket(mk.id);
      });
      return card;
    }

    /* market page */
    function cur(){
      /* detail has the description and the resolution source; the list copy does not. */
      if (S.detail && S.detail.id === S.current) return S.detail;
      return S.markets.find(function(m){ return m.id === S.current; });
    }
    function openMarket(id){
      S.sportsCurrent = null;
      var cp0 = $("chartPanel"); if (cp0) cp0.style.display = "";
      var bk0 = $("mBooks"); if (bk0) bk0.style.display = "";
      var fp0 = $("mForecastPanel"); if (fp0) fp0.style.display = "";
      var ms0 = $("mStar"); if (ms0) ms0.style.display = "";
      S.current = id; S.detail = null; S.books = {}; S.booksLoaded = false;
      hideTradeFee();
      S.chart = null; S.chartFor = null; S.chartAnimate = true;
      showView("market");
      var known = null; (S.markets || []).forEach(function(m){ if (m.id === id) known = m; });
      $("mQ").textContent = known ? known.question : "Loading market…";
      $("mStatus").textContent = "LOADING";
      $("mCountdown").textContent = "";
      renderChart();
      $("book0").querySelector(".book-empty, table") && renderBookEmpty(0);
      $("book1").querySelector(".book-empty, table") && renderBookEmpty(1);
      window.scrollTo(0, 0);
      if (known) renderMarket();
      loadDetail(id);
    }
    function renderBookEmpty(i){
      var box = $("book" + i);
      var head = box.querySelector(".book-head");
      box.innerHTML = "";
      box.appendChild(head);
      var d = document.createElement("div"); d.className = "book-empty"; d.textContent = "Loading the order book…";
      box.appendChild(d);
    }
    function renderBook(i, book, label){
      var box = $("book" + i);
      var head = box.querySelector(".book-head");
      var title = $("book" + i + "Title"), best = $("book" + i + "Best");
      title.textContent = label;
      box.innerHTML = "";
      box.appendChild(head);
      if (!book || (!book.bids && !book.asks)){
        var d = document.createElement("div"); d.className = "book-empty"; d.textContent = S.booksLoaded ? "No orders in the book right now." : "Loading the order book…";
        box.appendChild(d);
        best.textContent = "-";
        return;
      }
      var bids = (book.bids || []).slice(0, 10);
      var asks = (book.asks || []).slice(0, 10);
      var topBid = bids.length ? num(bids[0].price) : null;
      var topAsk = asks.length ? num(asks[0].price) : null;
      best.innerHTML = '<span class="bp-bid">BID ' + fmtPrice(topBid) + '</span> · <span class="bp-ask">ASK ' + fmtPrice(topAsk) + '</span>';
      var html = '<table><tr><th>PRICE</th><th>SIZE</th></tr>';
      if (asks.length){
        html += '<tr><td colspan="2" class="asks-lab">ASKS · SELLING AT</td></tr>';
        var maxAsk = 0; asks.forEach(function(a){ var s = num(a.size); if (s !== null && s > maxAsk) maxAsk = s; });
        asks.slice().reverse().forEach(function(a, idx){
          var p = num(a.price); var sz = num(a.size);
          var dep = (sz !== null && maxAsk > 0) ? Math.round(sz / maxAsk * 100) : 0;
          html += '<tr class="depth-ask" style="--depth:' + dep + '%"><td class="ask' + (idx === asks.length - 1 ? " best" : "") + '">' + fmtPrice(p) + '</td><td class="ask">' + fmtNum(sz, 2) + '</td></tr>';
        });
      }
      if (bids.length){
        html += '<tr><td colspan="2" class="bids-lab">BIDS · BUYING AT</td></tr>';
        var maxBid = 0; bids.forEach(function(b){ var s = num(b.size); if (s !== null && s > maxBid) maxBid = s; });
        bids.forEach(function(b, idx){
          var p = num(b.price); var sz = num(b.size);
          var dep = (sz !== null && maxBid > 0) ? Math.round(sz / maxBid * 100) : 0;
          html += '<tr class="depth" style="--depth:' + dep + '%"><td class="bid' + (idx === 0 ? " best" : "") + '">' + fmtPrice(p) + '</td><td class="bid">' + fmtNum(sz, 2) + '</td></tr>';
        });
      }
      html += '</table>';
      if (!asks.length && !bids.length) html = '<div class="book-empty">No orders in the book right now.</div>';
      var wrap = document.createElement("div");
      wrap.innerHTML = html;
      while (wrap.firstChild) box.appendChild(wrap.firstChild);
    }
    function renderMarket(){
      if (S.sportsCurrent){ renderSportsMarket(); return; }
      var cp = $("chartPanel"); if (cp) cp.style.display = "";
      var bk = $("mBooks"); if (bk) bk.style.display = "";
      var fp = $("mForecastPanel"); if (fp) fp.style.display = "";
      var ms = $("mStar"); if (ms) ms.style.display = "";
      var m = cur(); if (!m) return;
      var st = statusOf(m);
      /* v1.1.4: market page shows the real asset logo next to the asset name. */
      var mAsset = assetOf(m);
      var mRow = $("mAssetRow");
      if (mAsset && mRow){
        $("mLogo").style.display = "";
        $("mLogo").src = assetIcon(mAsset);
        $("mLogo").alt = (ASSET_LABELS[mAsset] || mAsset) + " logo";
        $("mAssetName").textContent = (ASSET_LABELS[mAsset] || mAsset) + " · " + mAsset;
        mRow.style.display = "flex";
      } else if (mRow){ mRow.style.display = "none"; }
      $("mQ").textContent = m.question;
      var pill = $("mStatus");
      pill.textContent = st.label;
      pill.className = "pill" + (st.key === "closed" ? " closed" : st.key === "resolved" ? " resolved" : "");
      $("mP0").textContent = fmtPct1(m.p0);
      $("mP1").textContent = fmtPct1(m.p1);
      var mprev = S.prevPrices ? S.prevPrices[m.id] : null;
      flashPrice($("mP0"), mprev ? mprev.p0 : null, m.p0, m.id + ":0");
      flashPrice($("mP1"), mprev ? mprev.p1 : null, m.p1, m.id + ":1");
      $("mL0").textContent = m.outcomes[0].label.toUpperCase();
      $("mL1").textContent = m.outcomes[1].label.toUpperCase();
      $("mBid0").textContent = "BID " + fmtPrice(m.bid) + " · ASK " + fmtPrice(m.ask);
      $("mBid1").textContent = "BID " + fmtPrice(m.ask === null ? null : 1 - m.ask) + " · ASK " + fmtPrice(m.bid === null ? null : 1 - m.bid);
      $("mBarY").style.width = (m.p0 === null ? 50 : m.p0 * 100).toFixed(1) + "%";
      $("mBarLabL").textContent = m.outcomes[0].label.toUpperCase() + " SHARE OF PRICE";
      $("mBarLab").textContent = m.outcomes[0].label.toUpperCase() + " " + fmtPct(m.p0) + " · " + m.outcomes[1].label.toUpperCase() + " " + fmtPct(m.p1);
      var mel2 = $("mExpiryLabel"); if (mel2) mel2.textContent = "EXPIRES";
      $("mExpiry").textContent = fmtDate(m.end);
      $("mVolume").textContent = fmtVol(m.volume);
      $("mLast").textContent = fmtLast(m.last);
      var mwl2 = $("mWindowLabel"); if (mwl2) mwl2.textContent = "WINDOW";
      $("mWindow").textContent = windowOf(m);
      var tnote2 = $("tradeNote"); if (tnote2) tnote2.textContent = "YOUR ORDER GOES TO THE LIVE ORDER BOOK AT THE CURRENT PRICE.";
      $("tradeL0").textContent = m.outcomes[0].label.toUpperCase();
      $("tradeL1").textContent = m.outcomes[1].label.toUpperCase();
      $("tradeP0").textContent = fmtPrice(m.ask);
      $("tradeP1").textContent = fmtPrice(m.bid === null ? null : 1 - m.bid);
      setTradeSide(S.tradeSide);
      var tradeOpen = st.key === "open";
      ["tradeSide0", "tradeSide1", "tradeAmount", "tradeBuyBtn"].forEach(function(id){ var el = $(id); if (el) el.disabled = !tradeOpen; });
      var liveBtn = $("tradeLiveBtn"); if (liveBtn) liveBtn.style.display = tradeOpen ? "none" : "";
      var amtRow = $("tradeAmountRow"); if (amtRow) amtRow.style.display = tradeOpen ? "" : "none";
      var buyBtnEl = $("tradeBuyBtn"); if (buyBtnEl) buyBtnEl.style.display = tradeOpen ? "" : "none";
      if (!tradeOpen) $("tradeSub").textContent = st.key === "upcoming" ? "This market opens soon. Trading starts when the window opens." : "This market is closed. Pick a live market to trade.";
      else $("tradeSub").textContent = "Pick a side and an amount in USDT. Connect your wallet and link it first.";
      updateTradeConfirmLabel();
      if (tradeOpen) scheduleTradeFee(); else hideTradeFee();
      var lead0 = m.p0 === null || m.p1 === null || m.p0 >= m.p1;
      var sn0 = $("mP0") ? $("mP0").closest(".split-num") : null, sn1 = $("mP1") ? $("mP1").closest(".split-num") : null;
      if (sn0) sn0.classList.toggle("first", lead0);
      if (sn1) sn1.classList.toggle("first", !lead0);
      var bt0 = $("book0Title"), bt1 = $("book1Title");
      if (bt0) bt0.classList.toggle("first", lead0);
      if (bt1) bt1.classList.toggle("first", !lead0);
      var dfc = forecastFor(m);
      var ftext = dfc ? dfc.verdict + ". " + dfc.reason : "No forecast for this market yet. There is no live price to work from.";
      $("mForecastText").textContent = ftext;
      $("mForecastBasis").textContent = dfc ? dfc.basis : "-";
      var lineRow = $("mForecastLineRow");
      if (S.chart && S.chart.available && S.chart.market_id === m.id && S.chart.line !== null && S.chart.line !== undefined && S.chart.line > 0){
        var dd = (S.chart.current - S.chart.line) / S.chart.line * 100;
        var ah = S.chart.average >= S.chart.line ? m.outcomes[0].label : m.outcomes[1].label;
        $("mForecastLine").textContent = Math.abs(dd).toFixed(1) + "% " + (dd >= 0 ? "above" : "below") + " the line · " + ah + " ahead";
        lineRow.style.display = "";
      } else {
        lineRow.style.display = "none";
      }
      syncStars();
      $("mDesc").textContent = m.desc || "This market settles on the outcome stated in its question, from the source shown below.";
      var src = $("mSource");
      if (m.source && /^https?:\/\//.test(m.source)){
        src.innerHTML = '<a href="' + esc(m.source) + '" target="_blank" rel="noopener noreferrer">' + esc(m.source) + ' ↗</a>';
      } else {
        src.textContent = m.source || "-";
      }
      $("mResStatus").textContent = st.label;
      var t0 = m.outcomes[0] && m.outcomes[0].tokenId;
      var t1 = m.outcomes[1] && m.outcomes[1].tokenId;
      renderBook(0, t0 ? S.books[t0] : null, m.outcomes[0].label);
      renderBook(1, t1 ? S.books[t1] : null, m.outcomes[1].label);
      renderChart();
    }

    /* nav */
    function showView(name){
      S.view = name;
      document.body.setAttribute("data-view", name);
      ["home", "market", "docs", "watchlist", "news"].forEach(function(v){
        $("view-" + v).classList.toggle("on", v === name);
      });
      syncNavActive();
      if (name === "watchlist") { renderWatchlist(); renderPositions(); if (S.wallet){ loadBalance(); loadPositions(); } }
      /* Back on the homepage with a stale board: refresh it now
       * instead of waiting for the next 30s tick. */
      if (name === "home" && Date.now() - S.pnlAt > 30000){ loadLeaderboard(); loadPoints(); }
    }
    document.querySelectorAll("[data-nav]").forEach(function(b){
      b.addEventListener("click", function(e){
        e.preventDefault();
        var v = b.getAttribute("data-nav");
        if (v === "market") v = "home";
        showView(v);
        window.scrollTo(0, 0);
      });
    });

    /* events */
    $("refreshBtn").addEventListener("click", function(){
      var rb = $("refreshBtn");
      rb.disabled = true; rb.classList.add("spin");
      (S.sportMode === "sports" ? loadSportsHome() : loadMarkets()).then(function(){ if (S.sportMode === "crypto" && S.markets.length) toast("<b>Prices refreshed.</b>"); }).catch(function(){}).then(function(){
        rb.disabled = false; rb.classList.remove("spin");
      });
    });
    $("retryBtn").addEventListener("click", function(){ if (S.sportMode === "sports"){ S.sportsLoadFailures = 0; loadSportsEvents(); } else loadMarkets(); });
    /* nav: bell, menu, and wallet. */
    ["createBtn", "mCreateBtn"].forEach(function(id){
      var b = $(id); if (b) b.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); connectWallet(); });
    });
    var lkBtn = $("linkBtn");
    if (lkBtn) lkBtn.addEventListener("click", function(){ linkWallet(); });
    var depBtn = $("depositBtn");
    if (depBtn) depBtn.addEventListener("click", function(){ openDeposit(); });
    var mDepBtn = $("mDepositBtn");
    if (mDepBtn) mDepBtn.addEventListener("click", function(){ openDeposit(); });
    var depConnBtn = $("depConnectBtn");
    if (depConnBtn) depConnBtn.addEventListener("click", function(){
      connectWallet().then(function(w){ if (w) openDeposit(); });
    });
    var mmDepBtn = $("mMenuDepositBtn");
    if (mmDepBtn) mmDepBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); openDeposit(); });
    var wdBtn = $("withdrawBtn");
    if (wdBtn) wdBtn.addEventListener("click", function(){ openWithdraw(); });
    var mmWdBtn = $("mMenuWithdrawBtn");
    if (mmWdBtn) mmWdBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); openWithdraw(); });
    var mmTfBtn = $("mMenuTransferBtn");
    if (mmTfBtn) mmTfBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); openTransfer(); });
    var tfClose = $("transferClose");
    if (tfClose) tfClose.addEventListener("click", function(){ closeTransfer(); });
    var tfRev = $("tfReviewBtn");
    if (tfRev) tfRev.addEventListener("click", function(){ transferReview(); });
    var tfSend = $("tfSendBtn");
    if (tfSend) tfSend.addEventListener("click", function(){ transferSend(); });
    var tfAmt = $("tfAmount");
    var tfAmtEl = $("tfAmount"); if (tfAmtEl) tfAmtEl.addEventListener("input", function(){ sanitizeAmount(tfAmtEl); });
    if (tfAmt) tfAmt.addEventListener("input", function(){ tfReset(); });
    var tfModal = $("transferModal");
    if (tfModal) tfModal.addEventListener("click", function(e){ if (e.target === tfModal) closeTransfer(); });
    var tfNavBtn = $("transferBtn");
    if (tfNavBtn) tfNavBtn.addEventListener("click", function(){ openTransfer(); });
    var liveBtn2 = $("tradeLiveBtn");
    if (liveBtn2) liveBtn2.addEventListener("click", function(){ showView("home"); window.scrollTo(0, 0); });
    var tradeAmtEl = $("tradeAmount");
    if (tradeAmtEl) tradeAmtEl.addEventListener("input", function(){ sanitizeAmount(tradeAmtEl); updateTradeConfirmLabel(); scheduleTradeFee(); });
    document.addEventListener("keydown", function(e){
      if (e.key !== "Escape") return;
      if (modalIsOpen("transferModal")) closeTransfer();
      else if (modalIsOpen("withdrawModal")) closeWithdraw();
      else if (modalIsOpen("depositModal")) closeDeposit();
      else { var mm2 = $("mobileMenu"); if (mm2) mm2.classList.remove("open"); }
    });
    $("menuBtn").addEventListener("click", function(){ $("mobileMenu").classList.toggle("open"); });
    document.addEventListener("click", function(e){ var mm = $("mobileMenu"); if (mm && mm.classList.contains("open") && !mm.contains(e.target) && e.target.id !== "menuBtn" && !$("menuBtn").contains(e.target)) mm.classList.remove("open"); });
    var pillBtn = $("walletPill");
    if (pillBtn) pillBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.toggle("open"); });
    var mLinkBtn = $("mMenuLinkBtn");
    if (mLinkBtn) mLinkBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); linkWallet(); });
    var mDiscBtn = $("mDisconnectBtn");
    if (mDiscBtn) mDiscBtn.addEventListener("click", function(){ disconnectWallet(); });
    document.querySelectorAll("#mobileMenu [data-nav]").forEach(function(b){ b.addEventListener("click", function(){ $("mobileMenu").classList.remove("open"); }); });
    $("bellBtn").addEventListener("click", function(){
      var n = Object.keys(S.flags || {}).length;
      if (n){ showView("home"); var sec = $("watchdogSection"); if (sec) sec.scrollIntoView({block: "start"}); }
      else { toast("No price alerts right now."); }
    });
    $("showMoreBtn").addEventListener("click", function(){
      S.shown += pageSize();
      S.homeAnimate = false;
      renderHome();
    });
    document.querySelectorAll("[data-doc]").forEach(function(a){
      a.addEventListener("click", function(e){
        e.preventDefault();
        document.querySelectorAll("[data-doc]").forEach(function(x){ x.classList.remove("on"); });
        a.classList.add("on");
        var t = document.getElementById(a.getAttribute("data-doc"));
        if (t) t.scrollIntoView({block: "start"});
      });
    });
    $("mStar").addEventListener("click", function(){ if (S.current) toggleWatch(S.current); });
    var searchTimer = null;
    $("searchInput").addEventListener("input", function(){
      clearTimeout(searchTimer);
      var v = $("searchInput").value;
      searchTimer = setTimeout(function(){
        S.query = v.trim().toLowerCase();
        S.shown = pageSize();
        S.homeAnimate = true;
        renderHome();
      }, 150);
    });
    $("featBox").addEventListener("click", function(){
      if (S.sportMode === "sports"){
        var sm = featuredSportsMarket();
        if (sm) openSportsMarket(sm.id);
        return;
      }
      var m = featuredMarket();
      if (m) openMarket(m.id);
    });
    var featOpenBtn = $("featOpenBtn");
    if (featOpenBtn) featOpenBtn.addEventListener("click", function(e){
      e.stopPropagation();
      if (S.sportMode === "sports"){
        var sm = featuredSportsMarket();
        if (sm) openSportsMarket(sm.id);
        return;
      }
      var m = featuredMarket();
      if (m) openMarket(m.id);
    });
    /* featured Buy buttons: open the market with that side chosen. */
    var alertsBtn = $("mMenuAlertsBtn");
    if (alertsBtn) alertsBtn.addEventListener("click", function(){ var mm = $("mobileMenu"); if (mm) mm.classList.remove("open"); showView("watchlist"); var s = $("watchAlerts"); if (s) s.scrollIntoView({block: "start"}); });
    var fb0 = $("featBuyUpBtn"), fb1 = $("featBuyDownBtn");
    if (fb0) fb0.addEventListener("click", function(e){
      e.stopPropagation();
      var m = featuredMarket();
      if (!m) return;
      S.tradeSide = 0;
      openMarket(m.id);
      setTradeSide(0);
    });
    if (fb1) fb1.addEventListener("click", function(e){
      e.stopPropagation();
      var m = featuredMarket();
      if (!m) return;
      S.tradeSide = 1;
      openMarket(m.id);
      setTradeSide(1);
    });
    /* trade panel */
    var ts0 = $("tradeSide0"), ts1 = $("tradeSide1");
    if (ts0) ts0.addEventListener("click", function(){ setTradeSide(0); });
    if (ts1) ts1.addEventListener("click", function(){ setTradeSide(1); });
    var tb = $("tradeBuyBtn");
    if (tb) tb.addEventListener("click", function(){ placeTrade(); });
    /* deposit modal */
    var dq = $("depQuoteBtn");
    if (dq) dq.addEventListener("click", function(){ depositQuote(); });
    var ds = $("depSendBtn");
    if (ds) ds.addEventListener("click", function(){ depositSend(); });
    var depAmt = $("depAmount"); if (depAmt) depAmt.addEventListener("input", function(){ sanitizeAmount(depAmt); resetDepositQuote(); });
    var depChainSel = $("depChain"); if (depChainSel) depChainSel.addEventListener("change", resetDepositQuote);
    var dc = $("depositClose");
    if (dc) dc.addEventListener("click", function(){ closeDeposit(); });
    var dm = $("depositModal");
    if (dm) dm.addEventListener("click", function(e){ if (e.target === dm) closeDeposit(); });
    /* withdraw modal */
    var wr = $("wdReviewBtn");
    if (wr) wr.addEventListener("click", function(){ withdrawReview(); });
    var ws = $("wdSendBtn");
    if (ws) ws.addEventListener("click", function(){ withdrawSend(); });
    var wdAmt = $("wdAmount"); if (wdAmt) wdAmt.addEventListener("input", function(){ sanitizeAmount(wdAmt); var had = !!S.wdReview; resetWithdrawReview(); if (had) wdStatus("Amount changed. Review the withdrawal again."); });
    var wdChainSel = $("wdChain"); if (wdChainSel) wdChainSel.addEventListener("change", function(){ resetWithdrawReview(); var info = WITHDRAW_CHAINS[wdChainSel.value]; var mn = $("wdMinNote"); if (mn && info) mn.textContent = "Minimum " + info.min + " USDT on " + info.label + ". Network fee up to " + info.fee + " USDT."; });
    var wc = $("withdrawClose");
    if (wc) wc.addEventListener("click", function(){ closeWithdraw(); });
    var wm = $("withdrawModal");
    if (wm) wm.addEventListener("click", function(e){ if (e.target === wm) closeWithdraw(); });
    /* deep link from the app Withdraw button: prognoslabs.xyz/?withdraw=1.
     * Waits for the saved-wallet restore to settle first. */
    try {
      if (/[?&]withdraw=1/.test(location.search)) setTimeout(function(){ openWithdraw(); }, 1500);
    } catch (e) {}

    /* countdowns tick every second off the end time, between 30s fetches. */
    setInterval(function(){
      if (S.sportMode === "sports") return;
      var now = Math.floor(Date.now() / 1000);
      if ($("view-market").classList.contains("on")){
        var m = cur();
        if (m){
          var mKey = statusOf(m).key;
          /* A window opening or closing under the reader must
           * flip the status pill and the trade panel at once,
           * not at the next 30s fetch. */
          if (S._tickStatus !== mKey){ S._tickStatus = mKey; renderMarket(); }
          $("mCountdown").textContent = m.winOutcome ? "" : (mKey === "upcoming" ? opensText((m.end - windowSecs(m)) - now) : countdownText((m.end || 0) - now));
        }
      }
      if ($("view-home").classList.contains("on")){
        var fc = $("featCountdown");
        if (fc){
          if (!S.featId){
            var nx = S.markets.filter(function(x){ return statusOf(x).key === "upcoming"; }).sort(function(a, b){ return (a.end || 0) - (b.end || 0); })[0];
            fc.textContent = nx ? "NEXT WINDOW " + opensText((nx.end - windowSecs(nx)) - now) : "";
            updatePnlMiniTime(now);
          } else {
            var fm = S.markets.find(function(x){ return x.id === S.featId; });
            if (fm){
              var fKey = statusOf(fm).key;
              if (S._tickFeatStatus !== fKey){ S._tickFeatStatus = fKey; renderHome(); }
            }
            fc.textContent = fm ? (fm.winOutcome ? "RESOLVED" : (statusOf(fm).key === "upcoming" ? opensText((fm.end - windowSecs(fm)) - now) : countdownText((fm.end || 0) - now))) : "";
            updatePnlMiniTime(now);
          }
        }
      }
    }, 1000);

    /* redraw charts on resize, e.g. rotating a phone. the svg keys are cleared so it actually redraws. */
    var resizeTimer = null;
    window.addEventListener("resize", function(){
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(function(){
        S.chartSvgKey = null; S.featChartSvgKey = null;
        if (S.current && $("view-market").classList.contains("on")) renderChart();
        if ($("view-home").classList.contains("on")) renderFeatChart();
        fitTicker();
      }, 200);
    });

    /* boot */
    /* Sports/Crypto toggle: default Crypto. A stored choice is
       restored, so a returning sports user lands on Sports, but a
       first-time or cleared-storage user always lands on Crypto. */
    try {
      var savedMode = localStorage.getItem("prognos-sport-mode-v1");
      if (savedMode === "sports") S.sportMode = "sports";
    } catch (e) {}
    document.querySelectorAll("[data-sport-mode]").forEach(function(b){
      b.addEventListener("click", function(){ setSportMode(b.getAttribute("data-sport-mode")); });
    });
    syncSportModeUI();
    if (S.sportMode === "sports") clearHomePaint("sports");
    /* background refresh every 30s; the page itself never reloads. */
    loadWatch();
    if (S.sportMode === "sports") loadSportsHome();
    else { restoreMarketsCache(); loadMarkets(); }
    /* News, ticker, learning and the board wait a beat. Firing
     * every call at once queues the markets call behind slow
     * ones on a small worker pool, and markets paint first. */
    setTimeout(function(){
      loadNews();
      loadTicker();
      loadLearning();
      renderLearnScore();
    }, 1200);
    /* v1.1.32: the Prognos Labs app asked to link a wallet
     * (?app_link_nonce=...). Show the banner, but never open a
     * wallet on load: the user taps the button to start. */
    (function () {
      var banner = document.getElementById("appLinkBanner");
      var btn = document.getElementById("appLinkBtn");
      if (!banner || !btn) return;
      if (!appLinkNonce()) return;
      banner.style.display = "block";
      btn.addEventListener("click", function () { linkWallet(); });
    })();
    /* restore a connected wallet from this device, then refresh its balance and positions. */
    try {
      var savedW = walletDisconnected() ? null : localStorage.getItem("prognos-wallet-v1");
      if (savedW && isEvmAddr(savedW)){
        S.wallet = savedW;
        S.walletLinked = false;
        /* restore the trading session for this wallet, if it is still valid (24h). */
        try {
          var savedS = JSON.parse(localStorage.getItem("prognos-session-v1") || "null");
          if (savedS && savedS.address && savedS.address.toLowerCase() === savedW.toLowerCase() && savedS.session) {
            S.session = savedS.session;
          }
        } catch (e) {}
        setWalletUI();
        checkLinkStatus();
        loadBalance();
        loadPositions();
      }
    } catch (e) {}
    if (window.ethereum && window.ethereum.on){
      window.ethereum.on("accountsChanged", function(accs){
        if (walletDisconnected()) return;
        if (accs && accs.length && isEvmAddr(accs[0])){
          S.wallet = accs[0];
          S.walletLinked = false;
          S.session = null;
          clearWalletState();
          closeDeposit(); closeWithdraw(); closeTransfer();
          try { localStorage.setItem("prognos-wallet-v1", S.wallet); } catch (e) {}
          try { localStorage.removeItem("prognos-session-v1"); } catch (e) {}
          setWalletUI(); checkLinkStatus(); loadBalance(); loadPositions();
        } else {
          S.wallet = null; S.walletLinked = false; S.session = null;
          clearWalletState();
          closeDeposit(); closeWithdraw(); closeTransfer();
          try { localStorage.removeItem("prognos-wallet-v1"); } catch (e) {}
          try { localStorage.removeItem("prognos-session-v1"); } catch (e) {}
          setWalletUI(); renderPositions();
        }
      });
    }
    /* daily PnL board: first load behind a skeleton, a 30s
     * refresh while the tab is visible and the homepage is
     * on screen, and an immediate refresh when the tab
     * becomes visible again. */
    renderPnlSkeleton();
    setTimeout(function(){ loadLeaderboard(); loadWithdrawFees(); }, 1200);
    var pnlMkBtn = $("pnlMarketsBtn");
    if (pnlMkBtn) pnlMkBtn.addEventListener("click", function(){
      if (S.sector === "ended"){ S.sector = "all"; S.shown = pageSize(); renderHome(); }
      var t = $("gridTitle");
      if (t) t.scrollIntoView({block: "start"});
    });
    var pnlHowBtn = $("pnlHowBtn");
    if (pnlHowBtn) pnlHowBtn.addEventListener("click", function(){
      var t = $("pointsExplainer");
      if (t) t.scrollIntoView({block: "start"});
    });
    var pnlMiniBtn = $("pnlMiniBtn");
    if (pnlMiniBtn) pnlMiniBtn.addEventListener("click", function(){
      var m = featuredMarket();
      if (m) openMarket(m.id);
    });
    document.addEventListener("visibilitychange", function(){
      if (!document.hidden){ loadLeaderboard(); loadPoints(); }
    });
    setInterval(function(){
      if (!document.hidden && $("view-home").classList.contains("on")){
        if (S.pnl && Date.now() - S.pnlAt > 120000) setPnlLive("off");
        loadLeaderboard(); loadPoints();
      }
    }, 30000);
    setInterval(function(){ if (!document.hidden){ if (S.sportMode === "sports") loadSportsEvents(); else loadMarkets(); } }, 30000);
    setInterval(function(){ if (!document.hidden && S.wallet) loadBalance(); }, 30000);
    setInterval(function(){ if (!document.hidden) loadNews(); }, 300000);
    setInterval(function(){ if (!document.hidden) loadLearning(); }, 300000);

/* early registration */
(function(){
  var form=document.getElementById('earlyForm'); if(!form) return;
  var target=new Date('2026-12-24T00:00:00+01:00').getTime();
  var btn=document.getElementById('earlyBtn'), msg=document.getElementById('earlyMsg');
  function pad(n){return (n<10?'0':'')+n;}
  function tick(){
    var left=target-Date.now();
    if(left<=0){
      document.getElementById('earlyD').textContent='00';
      document.getElementById('earlyH').textContent='00';
      document.getElementById('earlyM').textContent='00';
      document.getElementById('earlyS').textContent='00';
      var box=document.getElementById('earlyBox'); if(box) box.style.display='none';
      return false;
    }
    var s=Math.floor(left/1000);
    document.getElementById('earlyD').textContent=pad(Math.floor(s/86400));
    document.getElementById('earlyH').textContent=pad(Math.floor(s%86400/3600));
    document.getElementById('earlyM').textContent=pad(Math.floor(s%3600/60));
    document.getElementById('earlyS').textContent=pad(s%60);
    return true;
  }
  tick(); var timer=setInterval(function(){ if(!tick()) clearInterval(timer); },1000);
  function show(text,ok){ msg.textContent=text; msg.className='early-msg '+(ok?'ok':'err'); msg.style.display='block'; }
  form.addEventListener('submit',function(ev){
    ev.preventDefault();
    if(Date.now()>=target){ tick(); return; }
    var email=document.getElementById('earlyEmail').value.trim();
    var wallet=document.getElementById('earlyWallet').value.trim();
    if(!email){ show('Enter your email.',false); return; }
    if(!wallet){ show('Enter your wallet.',false); return; }
    btn.disabled=true; btn.textContent='Registering...';
    fetch('api.php?action=early_register',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({email:email,wallet:wallet})})
      .then(function(r){ return r.json().then(function(j){ return {status:r.status,j:j}; }); })
      .then(function(x){
        if(x.status===200 && x.j && x.j.ok){
          form.innerHTML='<p class="early-msg ok" style="display:block;font-size:20px">Thanks for registering.</p><p class="early-note" style="text-align:left">You are on the list. We will email you first.</p>';
        } else {
          btn.disabled=false; btn.textContent='Register early';
          show((x.j&&x.j.error)||'Could not register. Try again.',false);
        }
      })
      .catch(function(){ btn.disabled=false; btn.textContent='Register early'; show('Could not register. Try again.',false); });
  });
})();
