(function () {
    'use strict';
    if (window.__kbWebCheckoutFlow) return;
    window.__kbWebCheckoutFlow = true;
    var account = 'https://kbmovies.ng/account/';
    var checkoutOpen = false, handledLocks = new WeakSet();
    var paymentHosts = ['flutterwave.com', 'ravepay.co', 'paystack.com', 'paydsd.com',
        'paypal.com', 'stripe.com', 'monnify.com', 'wa.me', 'whatsapp.com'];
    var returnFields = ['redirect_to', 'redirect', 'return_to', '_wp_http_referer'];
    var hidden = '#kbmiap-overlay,#mkmas-subscription-offer,.mkmas-offer-overlay,.mkmas-subscription-offer,' +
        '.mkmas-subscribe-popup,#mkmas-expiry-reminder,.mkmas-expiry-reminder,' +
        '.mkmas-account-primary,' +
        '.mk-header-menu__link--subscribe,.mkmas-bank-transfer-box,.mkmas-bank-details-grid,' +
        '.mkmas-plan-grid,.mkmas-plan-card,[data-kb-play-plan],[data-kb-play-recover],[data-kb-play-account],#kb-app-play-entry,' +
        '#mk-wa-team,.mk-wa-team,.mk-wa-team-float,.mk-wa-team-panel,.mk-wa-channel-float,.mk-wa-channel,' +
        '.mk-whatsapp-team,.mk-whatsapp-float,.whatsapp-float,[data-whatsapp-team],' +
        '.mk-google-wrap,.mk-google-button';
    var css = hidden + '{display:none!important;visibility:hidden!important;pointer-events:none!important}' +
        'html.kbmiap-open,body.kbmiap-open,html.mkmas-subscription-offer-open,body.mkmas-subscription-offer-open{overflow:auto!important}';

    function urlFor(value) { try { return new URL(value, location.href); } catch (_) { return null; } }
    function site(url) {
        return url && url.protocol === 'https:' && !url.username && !url.password && !url.port &&
            (url.hostname === 'kbmovies.ng' || url.hostname === 'www.kbmovies.ng');
    }
    function pathFor(value) {
        try {
            for (var i = 0; i < 3; i++) {
                var next = decodeURIComponent(value);
                if (next === value) break;
                value = next;
            }
        } catch (_) { return null; }
        var parts = [];
        value.replace(/\\/g, '/').split(/\/+/).forEach(function (part) {
            if (!part || part === '.') return;
            if (part === '..') parts.pop(); else parts.push(part);
        });
        return '/' + parts.join('/').toLowerCase();
    }
    function blockedPath(value) {
        var path = pathFor(value || '/');
        return path === null || /^\/(subscribe|subscription|subscriptions|checkout|payment|payments|payment-callback|redeem|redeem-code|bank-transfer|manual-payment|buy|plans|admin-dashboard|customer-care)(\/|$)/.test(path) ||
            (path === '/wp-admin' || (path.indexOf('/wp-admin/') === 0 && path !== '/wp-admin/admin-post.php' && path !== '/wp-admin/admin-ajax.php')) ||
            /^\/(wp-json\/)?kb-movies\/v1\/google-play(\/|$)/.test(path);
    }
    function paymentAction(value) {
        return /^(mkmas_|paydsd_|mkvs_)/i.test(value || '') &&
            /(payment|paydsd|paystack|flutterwave|checkout|subscription|redeem|bank_transfer|purchase|billing)/i.test(value);
    }
    function blockedParams(params) {
        return params.getAll('action').some(paymentAction) ||
            params.getAll('mkmas_payment').some(function (v) { return /^(start|bank_transfer|callback)$/i.test(v); }) ||
            params.getAll('page_id').some(function (v) { return v === '11'; }) ||
            params.getAll('rest_route').some(blockedPath) || params.getAll('pagename').some(blockedPath);
    }
    function payment(url) {
        if (!url) return true;
        if (paymentHosts.some(function (h) { return url.hostname === h || url.hostname.endsWith('.' + h); })) return true;
        if (!site(url)) return false;
        var path = pathFor(url.pathname);
        return blockedPath(url.pathname) || /\/(mk-google-play-checkout|mk-subscription-offer|whatsapp-team)\.js$/.test(path || '') ||
            (path || '').indexOf('/kb-movies-inapp-popups/') !== -1 || blockedParams(url.searchParams);
    }
    function store(url) {
        return url && !url.username && !url.password && !url.port && url.searchParams.get('id') === 'com.kbmovies.app' &&
            ((url.protocol === 'market:' && url.hostname === 'details') ||
             (url.protocol === 'https:' && url.hostname === 'play.google.com' && url.pathname === '/store/apps/details'));
    }
    function movieDownload(url) {
        return url && url.protocol === 'https:' && !url.username && !url.password &&
            /\.(mp4|mkv|avi|mov|webm|m4v|3gp)$/i.test(url.pathname) && !payment(url);
    }
    function allowed(url) { return url && !payment(url) && (site(url) || store(url) || movieDownload(url)); }
    function hide(el) {
        if (el.style.getPropertyValue('display') !== 'none' || el.style.getPropertyPriority('display') !== 'important') {
            el.style.setProperty('display', 'none', 'important');
        }
        if (el.style.getPropertyValue('visibility') !== 'hidden' || el.style.getPropertyPriority('visibility') !== 'important') {
            el.style.setProperty('visibility', 'hidden', 'important');
        }
    }
    function safeReturn(value, depth) {
        var url = urlFor(value);
        if (!site(url) || payment(url) || depth > 3) return account;
        returnFields.forEach(function (key) {
            if (url.searchParams.has(key)) url.searchParams.set(key, safeReturn(url.searchParams.get(key), depth + 1));
        });
        return url.href;
    }
    function cleanReturns(el) {
        el.querySelectorAll('input[name]').forEach(function (input) {
            if (returnFields.indexOf(input.name) === -1 || !input.value) return;
            var value = safeReturn(input.value, 0);
            if (value !== input.value) input.value = value;
        });
    }
    function paramsFromBody(body) {
        if (!body) return new URLSearchParams();
        if (body instanceof URLSearchParams || body instanceof FormData) return body;
        if (typeof body === 'string') {
            if (/^\s*\{/.test(body)) {
                try { return new URLSearchParams(JSON.parse(body)); } catch (_) {}
            }
            return new URLSearchParams(body);
        }
        return new URLSearchParams();
    }
    function blockedBody(body) { return blockedParams(paramsFromBody(body)); }
    function blockedForm(form, submitter) {
        cleanReturns(form);
        var target = submitter && submitter.getAttribute('formaction');
        var url = urlFor(target || form.getAttribute('action') || location.href);
        if (!site(url) || payment(url) || blockedBody(new FormData(form))) return true;
        return submitter && submitter.name === 'action' && paymentAction(submitter.value);
    }
    function premiumLink(el) {
        if (!el || !el.closest('[data-mkr2vp]')) return false;
        var url = urlFor(el.getAttribute('href'));
        return site(url) && /^\/(subscribe|subscription|subscriptions)(\/|$)/.test(pathFor(url.pathname) || '');
    }
    function openCheckout() {
        if (checkoutOpen) return true;
        if (!window.KBMoviesAndroidBridge || typeof window.KBMoviesAndroidBridge.openSubscriptionCheckout !== 'function') return false;
        checkoutOpen = true;
        try { window.KBMoviesAndroidBridge.openSubscriptionCheckout(); return true; }
        catch (_) { checkoutOpen = false; return false; }
    }
    window.addEventListener('kb-web-checkout-return', function () { checkoutOpen = false; });
    function needsPlan(player) { return player && player.getAttribute('data-mkr2vp-preview') === '1'; }
    function visibleLock(lock) {
        for (var el = lock; el; el = el.parentElement) {
            if (el.hidden) return false;
            var style = getComputedStyle(el);
            if (style.display === 'none' || style.visibility === 'hidden') return false;
        }
        return true;
    }
    function stop(event) { event.preventDefault(); event.stopImmediatePropagation(); }
    function denied() { return new DOMException('Use the subscription checkout window for payments.', 'NotAllowedError'); }

    function clean() {
        if (!window.document || !document.documentElement) return;
        if (!document.getElementById('kb-app-viewing-style')) {
            var style = document.createElement('style'); style.id = 'kb-app-viewing-style'; style.textContent = css;
            (document.head || document.documentElement).appendChild(style);
        }
        document.querySelectorAll(hidden).forEach(hide);
        [document.documentElement, document.body].forEach(function (el) {
            if (!el) return;
            ['kbmiap-open', 'mkmas-subscription-offer-open'].forEach(function (name) {
                if (el.classList.contains(name)) el.classList.remove(name);
            });
        });
        document.querySelectorAll('a[href],area[href]').forEach(function (el) {
            var url = urlFor(el.getAttribute('href'));
            if (!allowed(url) && !premiumLink(el)) { hide(el); return; }
            if (site(url) && /^(\/account\/?|\/wp-login\.php|\/wp-admin\/admin-post\.php)$/i.test(url.pathname)) {
                var changed = false;
                returnFields.forEach(function (key) {
                    if (!url.searchParams.has(key)) return;
                    var before = url.searchParams.get(key), after = safeReturn(before, 0);
                    if (before !== after) { url.searchParams.set(key, after); changed = true; }
                });
                if (changed) el.href = url.href;
            }
        });
        document.querySelectorAll('form').forEach(function (form) { if (blockedForm(form)) hide(form); });
        document.querySelectorAll('[formaction]').forEach(function (button) {
            if (!site(urlFor(button.getAttribute('formaction'))) || payment(urlFor(button.getAttribute('formaction')))) hide(button);
        });
        document.querySelectorAll('button[name="action"],input[type="submit"][name="action"]').forEach(function (button) {
            if (paymentAction(button.value)) hide(button);
        });
        document.querySelectorAll('iframe[src]').forEach(function (frame) {
            var url = urlFor(frame.getAttribute('src'));
            if (frame.getAttribute('src') !== 'about:blank' && (!site(url) || payment(url))) hide(frame);
        });
        document.querySelectorAll('.mkmas-account-heading p').forEach(function (p) {
            if (p.textContent.trim() === 'Manage your profile and subscription.') p.textContent = 'Manage your profile.';
        });
        document.querySelectorAll('[data-mkr2vp-preview-lock]').forEach(function (lock) {
            var player = lock.closest('[data-mkr2vp]');
            if (!player || handledLocks.has(lock) || !visibleLock(lock)) return;
            if (openCheckout()) handledLocks.add(lock);
        });
        if (document.activeElement && document.activeElement.closest && document.activeElement.closest(hidden)) document.activeElement.blur();
    }

    // Registered before website scripts: dynamic menus and synthetic clicks use the same rules.
    document.addEventListener('click', function (event) {
        var target = event.target && event.target.closest ? event.target : null;
        if (!target) return;
        var player = target.closest('[data-mkr2vp]');
        var play = target.closest('[data-mkr2vp-big-play],[data-mkr2vp-play],[data-mkr2vp-video],.mkr2vp-screen');
        if (needsPlan(player) && play && !target.closest('.mkr2vp-controls button:not([data-mkr2vp-play]),input,a,[data-mkr2vp-rewarded-watch],[data-mkr2vp-rewarded-cancel]')) {
            var lock = player.querySelector('[data-mkr2vp-preview-lock]');
            if (lock) handledLocks.add(lock);
            if (openCheckout()) { stop(event); return; }
        }
        var el = target.closest('a[href],area[href]');
        if (el && premiumLink(el) && !el.closest(hidden)) {
            if (openCheckout()) { stop(event); return; }
            return; // Native URL navigation opens the same checkout window.
        }
        if (el && (!allowed(urlFor(el.getAttribute('href'))) || el.closest(hidden))) stop(event);
        var button = event.target.closest && event.target.closest('button,input[type="submit"],input[type="image"]');
        if (button && button.form && blockedForm(button.form, button)) stop(event);
    }, true);
    document.addEventListener('play', function (event) {
        var video = event.target;
        if (!video || !video.matches || !video.matches('[data-mkr2vp-video]')) return;
        var player = video.closest('[data-mkr2vp]');
        if (needsPlan(player)) {
            var lock = player.querySelector('[data-mkr2vp-preview-lock]');
            if (lock) handledLocks.add(lock);
            try { video.pause(); } catch (_) {}
            openCheckout();
        }
    }, true);
    document.addEventListener('submit', function (event) { if (blockedForm(event.target, event.submitter)) stop(event); }, true);
    var originalSubmit = HTMLFormElement.prototype.submit, originalRequestSubmit = HTMLFormElement.prototype.requestSubmit;
    HTMLFormElement.prototype.submit = function () { if (!blockedForm(this)) return originalSubmit.apply(this, arguments); };
    if (originalRequestSubmit) HTMLFormElement.prototype.requestSubmit = function (submitter) {
        if (!blockedForm(this, submitter)) return originalRequestSubmit.apply(this, arguments);
    };
    var originalOpen = window.open;
    window.open = function (url) { if (allowed(urlFor(url || 'about:blank'))) return originalOpen.apply(this, arguments); return null; };
    if (window.fetch) {
        var originalFetch = window.fetch;
        window.fetch = function (input, init) {
            var args = arguments, self = this, url = urlFor(typeof input === 'string' || input instanceof URL ? String(input) : input.url);
            if (payment(url) || blockedBody(init && init.body)) return Promise.reject(denied());
            if (window.Request && input instanceof Request && !/^(GET|HEAD)$/i.test(input.method) && !(init && init.body)) {
                return input.clone().text().then(function (body) {
                    if (blockedBody(body)) throw denied();
                    return originalFetch.apply(self, args);
                });
            }
            return originalFetch.apply(self, args);
        };
    }
    var requests = new WeakMap(), originalXhrOpen = XMLHttpRequest.prototype.open, originalXhrSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function (method, url) { requests.set(this, payment(urlFor(url))); return originalXhrOpen.apply(this, arguments); };
    XMLHttpRequest.prototype.send = function (body) { if (requests.get(this) || blockedBody(body)) throw denied(); return originalXhrSend.apply(this, arguments); };
    if (navigator.sendBeacon) {
        var originalBeacon = navigator.sendBeacon.bind(navigator);
        navigator.sendBeacon = function (url, body) { if (payment(urlFor(url)) || blockedBody(body)) return false; return originalBeacon(url, body); };
    }
    var pending = false;
    new MutationObserver(function () {
        if (pending) return;
        pending = true;
        Promise.resolve().then(function () { pending = false; clean(); });
    }).observe(document, {childList: true, subtree: true, attributes: true,
        attributeFilter: ['href', 'action', 'formaction', 'class', 'style', 'src', 'value', 'name', 'hidden', 'data-mkr2vp-preview']});
    clean();
}());
