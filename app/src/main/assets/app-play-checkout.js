(function () {
    'use strict';
    if (window.__kbPlayCheckoutLoaded) return;
    window.__kbPlayCheckoutLoaded = true;

    var config = window.MKMoviesPlayConfig;
    var bridge = window.KBMoviesPlayCheckout;
    var cards = Array.from(document.querySelectorAll('[data-kb-play-plan]'));
    var status = document.querySelector('[data-kb-play-status]');
    var accountLink = document.querySelector('[data-kb-play-account]');
    var recoverButton = document.querySelector('[data-kb-play-recover]');
    var prices = {};
    var busy = false;
    var verifying = new Set();

    function show(message) {
        if (status) status.textContent = message;
    }

    if (!config || !bridge || typeof bridge.postMessage !== 'function') {
        show('Google Play checkout needs an up-to-date Android System WebView and Google Play Store.');
        if (recoverButton) recoverButton.disabled = true;
        return;
    }

    function send(action, fields) {
        bridge.postMessage(JSON.stringify(Object.assign({action: action, account: config.account}, fields || {})));
    }

    function request(url, payload) {
        var endpoint = new URL(url, window.location.origin);
        if (endpoint.origin !== window.location.origin || endpoint.protocol !== 'https:' ||
                !/^\/wp-json\/kb-movies\/v1\/google-play\/(checkout|purchase)\/?$/.test(endpoint.pathname)) {
            return Promise.reject(new Error('Checkout is unavailable.'));
        }
        return fetch(endpoint.href, {
            method: 'POST',
            credentials: 'same-origin',
            cache: 'no-store',
            headers: {'Content-Type': 'application/json', 'X-WP-Nonce': config.nonce},
            body: JSON.stringify(payload)
        }).then(function (response) {
            return response.json().then(function (data) {
                if (response.ok) return data;
                var error = new Error(response.status === 401 || data.code === 'rest_cookie_invalid_nonce'
                    ? 'Please reopen this page and sign in to check your purchase.'
                    : (data.message || 'Checkout could not be completed. Please try again.'));
                error.retry = response.status >= 500;
                throw error;
            });
        });
    }

    function priceFor(product) {
        return Object.prototype.hasOwnProperty.call(prices, product) ? prices[product] : '';
    }

    function setBusy(value) {
        busy = value;
        cards.forEach(function (card) {
            card.querySelector('[data-kb-play-buy]').disabled = value || !priceFor(card.dataset.kbPlayProduct);
        });
        if (recoverButton) recoverButton.disabled = value;
    }

    function verify(token) {
        return request(config.purchaseUrl, {token: token}).catch(function (error) {
            if (!error.retry) throw error;
            return new Promise(function (resolve) { window.setTimeout(resolve, 2500); }).then(function () {
                return request(config.purchaseUrl, {token: token});
            });
        });
    }

    function confirmPurchases(items, startedHere) {
        var current = Array.isArray(items) ? items.filter(function (item) {
            if (!item || typeof item.token !== 'string' || verifying.has(item.token)) return false;
            verifying.add(item.token);
            return true;
        }) : [];
        if (!current.length) {
            if (startedHere) {
                show('No completed purchase was found on this account. Check again after Google Play confirms the payment.');
                setBusy(false);
            }
            return;
        }

        setBusy(true);
        show('Verifying the purchase with Google Play…');
        var activated = [];
        var pending = false;
        var lastError = '';
        current.reduce(function (sequence, item) {
            return sequence.then(function () {
                return verify(item.token).then(function (result) {
                    if (result.status === 'activated') activated.push(result.plan);
                    if (result.status === 'pending') pending = true;
                }, function (error) {
                    lastError = error.message || 'Please check your recent purchase again.';
                });
            });
        }, Promise.resolve()).then(function () {
            current.forEach(function (item) { verifying.delete(item.token); });
            if (activated.length) {
                show('Access activated for ' + activated.join(', ') + '.' + (pending ? ' Another payment is pending.' : ''));
                if (accountLink) accountLink.hidden = false;
                // Account/expiry cards should use the newly verified server state.
                window.dispatchEvent(new Event('kb-play-activated'));
            } else if (lastError) {
                show(lastError);
            } else if (pending) {
                show('Your payment is pending in Google Play. Check again once Google Play confirms it.');
            }
            setBusy(verifying.size > 0);
        });
    }

    bridge.onmessage = function (event) {
        var message;
        try {
            message = JSON.parse(event.data);
        } catch (error) {
            return;
        }
        if (!message || typeof message !== 'object') return;
        switch (message.event) {
            case 'catalog':
                prices = message.data || {};
                cards.forEach(function (card) {
                    card.querySelector('[data-kb-play-price]').textContent = priceFor(card.dataset.kbPlayProduct) || 'Currently unavailable';
                });
                if (!busy) show(Object.keys(prices).length ? 'Choose a pass.' : 'Google Play did not return prices for these passes. Try again from a Nigerian Play account.');
                setBusy(busy);
                break;
            case 'catalog-error':
                if (!busy) show('Could not connect to Google Play. Check your connection and reopen this page.');
                break;
            case 'purchase':
                confirmPurchases(message.data, true);
                break;
            case 'recovery':
                confirmPurchases(message.data, recoverButton && recoverButton.dataset.kbPlayChecking === 'yes');
                if (recoverButton) delete recoverButton.dataset.kbPlayChecking;
                break;
            case 'purchase-cancelled':
                show('Purchase cancelled.');
                setBusy(verifying.size > 0);
                break;
            case 'purchase-error':
                show(message.data === 'already-owned'
                    ? 'Google Play found an existing purchase. Checking it now…'
                    : 'Google Play could not start this purchase. Try again shortly.');
                if (message.data === 'already-owned' && recoverButton) recoverButton.dataset.kbPlayChecking = 'yes';
                setBusy(verifying.size > 0);
                break;
            case 'recovery-error':
                if (recoverButton && recoverButton.dataset.kbPlayChecking === 'yes') {
                    delete recoverButton.dataset.kbPlayChecking;
                    show('Could not check recent purchases. Try again shortly.');
                    setBusy(verifying.size > 0);
                }
                break;
        }
    };

    cards.forEach(function (card) {
        card.querySelector('[data-kb-play-buy]').addEventListener('click', function () {
            if (busy || !priceFor(card.dataset.kbPlayProduct)) return;
            setBusy(true);
            show('Opening Google Play checkout…');
            request(config.checkoutUrl, {plan: card.dataset.kbPlayPlan}).then(function (checkout) {
                if (checkout.product !== card.dataset.kbPlayProduct) {
                    throw new Error('The Google Play product changed. Reopen this page to see the current plan.');
                }
                send('buy', checkout);
            }).catch(function (error) {
                show(error.message || 'Checkout is currently unavailable.');
                setBusy(verifying.size > 0);
            });
        });
    });

    if (cards.length) send('catalog', {products: cards.map(function (card) { return card.dataset.kbPlayProduct; })});
    if (recoverButton) {
        recoverButton.addEventListener('click', function () {
            if (busy) return;
            recoverButton.dataset.kbPlayChecking = 'yes';
            show('Checking your recent Google Play purchases…');
            setBusy(true);
            send('recover');
        });
    }

    // Also restore a completed purchase after the app was closed or the account was reloaded.
    window.addEventListener('kb-play-resume', function () {
        if (busy || document.hidden) return;
        send('recover');
    });
    var recoveryKey = 'kbmovies-play-recovery-' + config.account;
    try {
        var lastRecovery = Number(window.sessionStorage.getItem(recoveryKey) || 0);
        if (!cards.length && Date.now() - lastRecovery < 60000) return;
        window.sessionStorage.setItem(recoveryKey, String(Date.now()));
    } catch (error) {
        // Checkout pages can still restore purchases when the WebView disables session storage.
        if (!cards.length) return;
    }
    send('recover');
}());
