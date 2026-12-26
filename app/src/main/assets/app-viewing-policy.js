(function () {
    'use strict';
    if (window.__kbViewingOnly) return;
    window.__kbViewingOnly = true;
    var hosts = ['flutterwave.com', 'ravepay.co', 'paystack.com', 'paydsd.com'];
    function paymentAction(action) {
        return /^(mkmas_|paydsd_|mkvs_)/i.test(action || '') &&
            /(payment|paydsd|flutterwave|checkout|subscription|redeem)/i.test(action);
    }
    function blocked(value) {
        try {
            var url = new URL(value, location.href), host = url.hostname.toLowerCase();
            if (hosts.some(function (h) { return host === h || host.endsWith('.' + h); })) return true;
            if (host !== 'kbmovies.ng' && host !== 'www.kbmovies.ng') return false;
            var path = decodeURIComponent(url.pathname).toLowerCase();
            return /^\/(subscribe|subscription|subscriptions|checkout|payment|payments|payment-callback|redeem|redeem-code)(\/|$)/.test(path) ||
                path.indexOf('/wp-json/kb-movies/v1/google-play/') === 0 || paymentAction(url.searchParams.get('action'));
        } catch (_) { return false; }
    }
    var selectors = '.mkmas-membership-card,.mkmas-account-primary,.mkmas-account-hero .mkmas-status,' +
        '.mk-header-menu__link--subscribe,#kbmiap-overlay,.mkmas-offer-overlay,' +
        '.mkmas-subscription-offer,.mkmas-subscribe-popup';
    var css = selectors + '{display:none!important;visibility:hidden!important;pointer-events:none!important}' +
        'html.kbmiap-open,body.kbmiap-open,html.mkmas-subscription-offer-open,body.mkmas-subscription-offer-open{overflow:auto!important}';
    function hide(el) {
        if (el.style.getPropertyValue('display') !== 'none' || el.style.getPropertyPriority('display') !== 'important') {
            el.style.setProperty('display', 'none', 'important');
        }
    }
    function clean() {
        if (!window.document || !document.documentElement) return;
        if (!document.getElementById('kb-app-viewing-style')) {
            var style = document.createElement('style');
            style.id = 'kb-app-viewing-style'; style.textContent = css;
            (document.head || document.documentElement).appendChild(style);
        }
        document.querySelectorAll(selectors).forEach(hide);
        document.querySelectorAll('a[href],form').forEach(function (el) {
            var action = el.querySelector('input[name="action"]');
            if (blocked(el.getAttribute('href') || el.getAttribute('action') || location.href) ||
                    (action && paymentAction(action.value))) hide(el);
        });
        document.querySelectorAll('.mkmas-account-heading p:not(.mkmas-eyebrow)').forEach(function (el) {
            if (el.textContent !== 'Manage your profile.') el.textContent = 'Manage your profile.';
        });
    }
    document.addEventListener('click', function (event) {
        var link = event.target.closest && event.target.closest('a[href]');
        if (link && blocked(link.href)) { event.preventDefault(); event.stopImmediatePropagation(); }
    }, true);
    document.addEventListener('submit', function (event) {
        var form = event.target, action = form.querySelector('input[name="action"]');
        if (blocked(form.action) || (action && paymentAction(action.value))) {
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
})();
