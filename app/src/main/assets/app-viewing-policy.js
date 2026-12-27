(function () {
    'use strict';
    if (window.__kbGooglePlayOnly) return;
    window.__kbGooglePlayOnly = true;
    var checkout = 'https://kbmovies.ng/subscribe/';
    var hosts = ['flutterwave.com', 'ravepay.co', 'paystack.com', 'paydsd.com',
        'paypal.com', 'stripe.com', 'monnify.com', 'wa.me', 'whatsapp.com'];
    function site(url) {
        return url.protocol === 'https:' && !url.username && !url.password && !url.port &&
            (url.hostname === 'kbmovies.ng' || url.hostname === 'www.kbmovies.ng');
    }
    function actionIsPayment(value) {
        return /^(mkmas_|paydsd_|mkvs_)/i.test(value || '') &&
            /(payment|paydsd|flutterwave|checkout|subscription|redeem)/i.test(value);
    }
    function urlFor(value) {
        try { return new URL(value, location.href); } catch (_) { return null; }
    }
    function payment(url) {
        if (!url) return false;
        if (hosts.some(function (h) { return url.hostname === h || url.hostname.endsWith('.' + h); })) return true;
        if (!site(url)) return false;
        var path;
        try { path = decodeURIComponent(url.pathname).toLowerCase(); } catch (_) { return true; }
        return /^\/(checkout|payment|payments|payment-callback|redeem|redeem-code)(\/|$)/.test(path) ||
            actionIsPayment(url.searchParams.get('action')) || /^(start|bank_transfer)$/i.test(url.searchParams.get('mkmas_payment') || '');
    }
    function subscribe(url) {
        if (!url || !site(url)) return false;
        try { return /^\/(subscribe|subscription|subscriptions)(\/|$)/i.test(decodeURIComponent(url.pathname)); }
        catch (_) { return false; }
    }
    function store(url) {
        return url && url.searchParams.get('id') === 'com.kbmovies.app' &&
            ((url.protocol === 'market:' && url.hostname === 'details') ||
             (url.protocol === 'https:' && url.hostname === 'play.google.com' && url.pathname === '/store/apps/details'));
    }
    function allowed(url) { return url && ((site(url) && !payment(url)) || store(url)); }
    function hide(el) {
        if (el.style.getPropertyValue('display') !== 'none' || el.style.getPropertyPriority('display') !== 'important') {
            el.style.setProperty('display', 'none', 'important');
        }
    }
    // Sales popups, bank details and chat-to-pay funnels never appear inside the app.
    var hidden = '#kbmiap-overlay,#mkmas-subscription-offer,.mkmas-offer-overlay,.mkmas-subscription-offer,' +
        '.mkmas-subscribe-popup,.mkmas-bank-transfer-box,.mkmas-bank-details-grid,' +
        '.mk-whatsapp-team,.mk-whatsapp-float,.whatsapp-float,[data-whatsapp-team]';
    var css = hidden + '{display:none!important;visibility:hidden!important;pointer-events:none!important}' +
        'html.kbmiap-open,body.kbmiap-open,html.mkmas-subscription-offer-open,body.mkmas-subscription-offer-open{overflow:auto!important}';
    function clean() {
        if (!window.document || !document.documentElement) return;
        if (!document.getElementById('kb-app-play-style')) {
            var style = document.createElement('style'); style.id = 'kb-app-play-style'; style.textContent = css;
            (document.head || document.documentElement).appendChild(style);
        }
        document.querySelectorAll(hidden).forEach(hide);
        document.querySelectorAll('a[href]').forEach(function (el) {
            var url = urlFor(el.getAttribute('href'));
            if (subscribe(url) || (url && site(url) && payment(url))) {
                if (el.href !== checkout) el.href = checkout;
                if (el.matches('.mkmas-account-primary,.mk-header-menu__link--subscribe') && el.textContent !== 'Subscribe with Google Play') {
                    el.textContent = 'Subscribe with Google Play';
                }
            } else if (!allowed(url)) hide(el);
        });
        document.querySelectorAll('form').forEach(function (el) {
            var action = el.querySelector('input[name="action"]');
            var alternative = el.querySelector('input[name="mkmas_payment"]');
            if (payment(urlFor(el.getAttribute('action') || location.href)) ||
                    (action && actionIsPayment(action.value)) || (alternative && /^(start|bank_transfer)$/i.test(alternative.value))) hide(el);
        });
        document.querySelectorAll('.mkmas-plan-card:not([data-kb-play-plan])').forEach(hide);
        if (/^\/account\/?$/i.test(location.pathname) && !document.querySelector('.mkmas-account-primary,#kb-app-play-entry')) {
            var target = document.querySelector('.mkmas-account,.mk-login-shell');
            if (target) {
                var entry = document.createElement('a'); entry.id = 'kb-app-play-entry'; entry.className = 'mkmas-button';
                entry.href = checkout; entry.textContent = 'Subscribe with Google Play'; target.appendChild(entry);
            }
        }
    }
    document.addEventListener('click', function (event) {
        var el = event.target.closest && event.target.closest('a[href]');
        if (!el) return;
        var url = urlFor(el.getAttribute('href'));
        if (subscribe(url) || (url && site(url) && payment(url))) {
            // Stop legacy website checkout click handlers as well as following links.
            event.preventDefault(); event.stopImmediatePropagation(); location.assign(checkout);
        } else if (!allowed(url)) { event.preventDefault(); event.stopImmediatePropagation(); }
    }, true);
    document.addEventListener('submit', function (event) {
        var form = event.target, action = form.querySelector('input[name="action"]');
        var alternative = form.querySelector('input[name="mkmas_payment"]');
        var url = urlFor(form.getAttribute('action') || location.href);
        if (!allowed(url) || (action && actionIsPayment(action.value)) ||
                (alternative && /^(start|bank_transfer)$/i.test(alternative.value))) {
            event.preventDefault(); event.stopImmediatePropagation();
        }
    }, true);
    var pending = false;
    new MutationObserver(function () {
        if (pending) return;
        pending = true;
        Promise.resolve().then(function () { pending = false; clean(); });
    }).observe(document, {childList: true, subtree: true, attributes: true, attributeFilter: ['href', 'action', 'class', 'style']});
    clean();
}());
