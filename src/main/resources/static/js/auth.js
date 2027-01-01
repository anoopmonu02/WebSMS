(function () {
    'use strict';

    var card = document.getElementById('authCard');
    var panel = document.getElementById('brandPanel');
    var initialView = card.dataset.view;
    var phone = window.matchMedia('(max-width: 700px)');
    var reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
    var titles = { login: 'United Avadh - Shiksha Portal Login', forgot: 'Forgot Password — E-Siksha Portal' };
    var running = null;

    // The form hidden behind the panel must not be reachable by keyboard or screen reader.
    function lockHiddenSide(view) {
        card.querySelectorAll('[data-side]').forEach(function (side) {
            side.inert = side.dataset.side !== view;
        });
    }

    function apply(view) {
        card.dataset.view = view;
        document.title = titles[view];
        lockHiddenSide(view);
    }

    // The blue panel first grows over the whole card, the view changes underneath, then it shrinks to the other side.
    function show(view) {
        if (card.dataset.view === view) return;
        if (running) running.cancel();
        if (reducedMotion.matches || !panel.animate) { apply(view); return; }

        var from, cover_, reveal_, to;
        if (phone.matches) {
            from = { height: panel.offsetHeight + 'px' };
            cover_ = reveal_ = { height: card.offsetHeight + 'px' };
            to = from;
        } else {
            // 40px extra keeps the wave edge outside the card while the panel covers it.
            var wide = 'calc(100% + 40px)';
            from = { left: view === 'forgot' ? '0%' : '58%', width: '42%' };
            to = { left: view === 'forgot' ? '58%' : '0%', width: '42%' };
            cover_ = { left: view === 'forgot' ? '0px' : '-40px', width: wide };
            reveal_ = { left: view === 'forgot' ? '-40px' : '0px', width: wide };
        }
        // Accelerate into the cover and decelerate out of it, so the panel never stops half way.
        var coverTiming = { duration: 340, easing: 'cubic-bezier(.55,.06,.68,.19)', fill: 'forwards' };
        var revealTiming = { duration: 520, easing: 'cubic-bezier(.22,.61,.36,1)', fill: 'forwards' };

        panel.classList.remove('revealing');
        panel.classList.add('moving');
        var cover = panel.animate([from, cover_], coverTiming);
        running = cover;
        cover.onfinish = function () {
            apply(view);
            var reveal = panel.animate([reveal_, to], revealTiming);
            panel.classList.add('revealing');
            cover.cancel();
            running = reveal;
            reveal.onfinish = function () {
                reveal.cancel();
                panel.classList.remove('moving', 'revealing');
                running = null;
                var input = card.querySelector('[data-side="' + view + '"] input:not([type="hidden"])');
                if (input && !phone.matches) input.focus({ preventScroll: true });
            };
        };
    }

    document.querySelectorAll('[data-go]').forEach(function (link) {
        link.addEventListener('click', function (e) {
            if (e.ctrlKey || e.metaKey || e.shiftKey || e.button !== 0) return; // open-in-new-tab still works
            e.preventDefault();
            history.pushState(null, '', link.href);
            show(link.dataset.go);
        });
    });

    window.addEventListener('popstate', function () {
        var path = location.pathname;
        show(/\/auth\/forgot-password$/.test(path) ? 'forgot' : /\/login$/.test(path) ? 'login' : initialView);
    });

    var password = document.getElementById('password');
    var toggle = document.getElementById('togglePassword');
    toggle.addEventListener('click', function () {
        var visible = password.type === 'password';
        password.type = visible ? 'text' : 'password';
        toggle.setAttribute('aria-pressed', visible);
        toggle.setAttribute('aria-label', visible ? 'Hide password' : 'Show password');
        toggle.firstElementChild.className = visible ? 'bi bi-eye-slash' : 'bi bi-eye';
    });

    // Spinner on submit; the button is disabled so the form cannot be sent twice.
    var busy = [];
    document.querySelectorAll('form').forEach(function (form) {
        form.addEventListener('submit', function () {
            var button = form.querySelector('[type="submit"]');
            busy.push({ button: button, html: button.innerHTML });
            button.disabled = true;
            button.innerHTML = '<span class="spinner-border spinner-border-sm" role="status"></span><span>'
                + button.dataset.busy + '</span>';
        });
    });

    // Browser "Back" can restore this page from memory with the spinner still on.
    window.addEventListener('pageshow', function (e) {
        if (!e.persisted) return;
        busy.splice(0).forEach(function (b) { b.button.disabled = false; b.button.innerHTML = b.html; });
    });

    document.querySelectorAll('.yr').forEach(function (el) { el.textContent = new Date().getFullYear(); });
    lockHiddenSide(initialView);
})();
