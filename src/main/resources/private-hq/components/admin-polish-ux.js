// Phase D4 Admin Polish: Dark/Light theme toggle (localStorage), inline SVG icon sprite, daily greeting + mini SVG sparkline activity bars, and success micro-animations.
(function () {
    'use strict';

    var THEME_KEY = 'aq_admin_theme';
    var SVG_NS = 'http://www.w3.org/2000/svg';

    function el(tag, cls, text) {
        var n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function applyTheme(theme) {
        var t = theme === 'light' ? 'light' : 'dark';
        document.documentElement.setAttribute('data-admin-theme', t);
        try { localStorage.setItem(THEME_KEY, t); } catch (_) {}
        var btn = document.getElementById('adm-theme-toggle-btn');
        if (btn) btn.textContent = t === 'light' ? '🌙 Dark Mode' : '☀️ Light Mode';
    }

    function mountSvgSprite() {
        if (document.getElementById('adm-svg-sprite')) return;
        var svg = document.createElementNS(SVG_NS, 'svg');
        svg.id = 'adm-svg-sprite';
        svg.setAttribute('aria-hidden', 'true');
        svg.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden;';

        var icons = [
            ['adm-ic-star', 'M12 2l2.9 6.3L22 9.2l-5 4.8 1.2 7-6.2-3.4L5.8 21 7 14 2 9.2l7.1-.9z'],
            ['adm-ic-check', 'M20 6L9 17l-5-5'],
            ['adm-ic-spark', 'M4 18h3V10H4v8zm6 0h3V6h-3v12zm6 0h3v-5h-3v5z']
        ];
        icons.forEach(function (pair) {
            var sym = document.createElementNS(SVG_NS, 'symbol');
            sym.id = pair[0];
            sym.setAttribute('viewBox', '0 0 24 24');
            var path = document.createElementNS(SVG_NS, 'path');
            path.setAttribute('d', pair[1]);
            path.setAttribute('fill', 'none');
            path.setAttribute('stroke', 'currentColor');
            path.setAttribute('stroke-width', '2');
            path.setAttribute('stroke-linecap', 'round');
            path.setAttribute('stroke-linejoin', 'round');
            sym.appendChild(path);
            svg.appendChild(sym);
        });
        document.body.insertBefore(svg, document.body.firstChild);
    }

    function mountThemeToggle() {
        var navActions = document.querySelector('.admin-nav-actions');
        if (!navActions || document.getElementById('adm-theme-toggle-btn')) return;
        var saved = 'dark';
        try { saved = localStorage.getItem(THEME_KEY) || 'dark'; } catch (_) {}
        var btn = el('button', 'btn-ghost adm-theme-btn', saved === 'light' ? '🌙 Dark Mode' : '☀️ Light Mode');
        btn.id = 'adm-theme-toggle-btn';
        btn.type = 'button';
        btn.setAttribute('aria-label', 'Toggle admin dark or light theme');
        btn.addEventListener('click', function () {
            var cur = document.documentElement.getAttribute('data-admin-theme') || 'dark';
            applyTheme(cur === 'light' ? 'dark' : 'light');
        });
        navActions.insertBefore(btn, navActions.firstChild);
        applyTheme(saved);
    }

    function getDailyGreeting() {
        var hr = new Date().getHours();
        if (hr < 12) return 'Good morning';
        if (hr < 18) return 'Good afternoon';
        return 'Good evening';
    }

    function buildSparklineSvg(values) {
        var svg = document.createElementNS(SVG_NS, 'svg');
        svg.setAttribute('width', '96');
        svg.setAttribute('height', '32');
        svg.setAttribute('viewBox', '0 0 96 32');
        svg.setAttribute('aria-hidden', 'true');
        var max = 1;
        values.forEach(function (v) { if (v > max) max = v; });
        var colors = ['#2dd4bf', '#34d399', '#f59e0b', '#a78bfa', '#60a5fa', '#2dd4bf'];
        values.forEach(function (v, i) {
            var h = Math.max(4, Math.round((v / max) * 26));
            var rect = document.createElementNS(SVG_NS, 'rect');
            rect.setAttribute('x', String(i * 15 + 4));
            rect.setAttribute('y', String(30 - h));
            rect.setAttribute('width', '10');
            rect.setAttribute('height', String(h));
            rect.setAttribute('rx', '3');
            rect.setAttribute('fill', colors[i % colors.length]);
            svg.appendChild(rect);
        });
        return svg;
    }

    function mountHomeGreetingAndSparkline() {
        var homePanel = document.getElementById('tab-panel-home');
        if (!homePanel || document.getElementById('adm-daily-greeting')) return;
        var card = el('div', 'adm-greeting-card');
        card.id = 'adm-daily-greeting';

        var left = el('div');
        var title = el('h2', '', getDailyGreeting() + ', Admin ✨');
        title.style.cssText = 'margin:0;font-size:1.15rem;font-weight:800;';
        var sub = el('p', '', 'Here is your calm, at-a-glance pulse across students, quizzes, and system health.');
        sub.style.cssText = 'margin:0.2rem 0 0;font-size:0.83rem;color:var(--adm-muted);';
        left.appendChild(title);
        left.appendChild(sub);

        var right = el('div', 'adm-sparkline-wrap');
        right.appendChild(el('span', 'adm-sparkline-label', 'Activity Pulse'));
        right.appendChild(buildSparklineSvg([3, 6, 4, 8, 5, 9]));

        card.appendChild(left);
        card.appendChild(right);
        homePanel.insertBefore(card, homePanel.firstChild);
    }

    function hookSuccessToastPop() {
        var observer = new MutationObserver(function (mutations) {
            mutations.forEach(function (m) {
                m.addedNodes.forEach(function (node) {
                    if (node.nodeType === 1 && node.classList && node.classList.contains('aq-toast')) {
                        node.classList.add('adm-action-pop');
                    }
                });
            });
        });
        observer.observe(document.body, { childList: true, subtree: true });
    }

    function init() {
        mountSvgSprite();
        mountThemeToggle();
        hookSuccessToastPop();
        setTimeout(mountHomeGreetingAndSparkline, 120);
        window.addEventListener('admin:tab-changed', function (e) {
            if (e.detail && e.detail.tabId === 'home') mountHomeGreetingAndSparkline();
        });
    }

    window.AdminPolishUx = { applyTheme: applyTheme, buildSparklineSvg: buildSparklineSvg };
    document.addEventListener('DOMContentLoaded', init);
})();
