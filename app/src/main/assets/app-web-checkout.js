(function () {
    'use strict';
    if (window.__kbWebsiteCheckout) return;
    window.__kbWebsiteCheckout = true;
    // Hide payment menu links and promotional overlays; preserve the actual plans and payment form.
    var hidden = '.mk-header-menu__link--subscribe,#kbmiap-overlay,#mkmas-subscription-offer,' +
        '.mkmas-subscription-offer,.mkmas-offer-overlay,.mkmas-subscribe-popup,#mkmas-expiry-reminder,' +
        '#mk-wa-team,.mk-wa-team,.mk-wa-team-float,.mk-wa-team-panel,.mk-wa-channel-float,.mk-wa-channel,' +
        '.mk-whatsapp-team,.mk-whatsapp-float,.whatsapp-float,[data-whatsapp-team]';
    function hide(el) {
        if (el.style.getPropertyValue('display') !== 'none' || el.style.getPropertyPriority('display') !== 'important') {
            el.style.setProperty('display', 'none', 'important');
        }
    }
    function clean() {
        if (!window.document || !document.documentElement) return;
        if (!document.getElementById('kb-web-checkout-style')) {
            var style = document.createElement('style'); style.id = 'kb-web-checkout-style';
            style.textContent = hidden + '{display:none!important;visibility:hidden!important;pointer-events:none!important}';
            (document.head || document.documentElement).appendChild(style);
        }
        document.querySelectorAll(hidden).forEach(hide);
        document.querySelectorAll('header a[href],nav a[href],[role="navigation"] a[href]').forEach(function (el) {
            try {
                var url = new URL(el.getAttribute('href'), location.href);
                if (/^\/(subscribe|subscription|subscriptions|checkout|plans)(\/|$)/i.test(url.pathname)) hide(el);
            } catch (_) {}
        });
        [document.documentElement, document.body].forEach(function (el) {
            if (!el) return;
            ['kbmiap-open', 'mkmas-subscription-offer-open'].forEach(function (name) {
                if (el.classList.contains(name)) el.classList.remove(name);
            });
        });
    }
    var pending = false;
    new MutationObserver(function () {
        if (pending) return;
        pending = true;
        Promise.resolve().then(function () { pending = false; clean(); });
    }).observe(document, {childList:true, subtree:true, attributes:true, attributeFilter:['href','class','style']});
    clean();
}());
