// Starlit Journey Night-Sky layer: mounts lightweight CSS starfield + hero dune SVG, auto-disables for reduced motion, Data Saver, or low-end devices (<=4 cores), and pauses when tab is hidden.
(function () {
    'use strict';

    function shouldDisableStars() {
        if (typeof window.matchMedia === 'function'
                && window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            return true;
        }
        var conn = navigator.connection || navigator.mozConnection || navigator.webkitConnection;
        if (conn && conn.saveData) {
            return true;
        }
        if (typeof navigator.hardwareConcurrency === 'number' && navigator.hardwareConcurrency > 0
                && navigator.hardwareConcurrency <= 4) {
            return true;
        }
        return false;
    }

    function mountStarfield() {
        if (shouldDisableStars()) {
            document.documentElement.classList.add('sj-stars-disabled');
            return;
        }
        if (document.getElementById('sj-starfield')) return;
        var wrap = document.createElement('div');
        wrap.id = 'sj-starfield';
        wrap.className = 'sj-starfield';
        wrap.setAttribute('aria-hidden', 'true');

        var layerA = document.createElement('div');
        layerA.className = 'sj-stars-a';
        var layerB = document.createElement('div');
        layerB.className = 'sj-stars-b';
        wrap.appendChild(layerA);
        wrap.appendChild(layerB);
        document.body.insertBefore(wrap, document.body.firstChild);
    }

    function mountDuneSilhouette(container) {
        if (!container || container.querySelector('.sj-dune-silhouette')) return;
        var ns = 'http://www.w3.org/2000/svg';
        var svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('class', 'sj-dune-silhouette');
        svg.setAttribute('viewBox', '0 0 1440 80');
        svg.setAttribute('preserveAspectRatio', 'none');
        svg.setAttribute('aria-hidden', 'true');

        var backDune = document.createElementNS(ns, 'path');
        backDune.setAttribute('d', 'M0,52 C260,12 520,66 860,34 C1120,10 1300,44 1440,30 L1440,80 L0,80 Z');
        backDune.setAttribute('fill', 'rgba(27, 31, 94, 0.55)');

        var frontDune = document.createElementNS(ns, 'path');
        frontDune.setAttribute('d', 'M0,62 C320,28 660,76 1020,42 C1220,24 1350,52 1440,46 L1440,80 L0,80 Z');
        frontDune.setAttribute('fill', '#0b1130');

        svg.appendChild(backDune);
        svg.appendChild(frontDune);
        container.appendChild(svg);
    }

    function syncVisibility() {
        document.documentElement.classList.toggle('sj-paused', Boolean(document.hidden));
    }

    function init() {
        document.body.classList.add('sj-night-theme');
        mountStarfield();
        document.querySelectorAll('.landing-hero, .syllabus-hero-card').forEach(mountDuneSilhouette);
        document.addEventListener('visibilitychange', syncVisibility);
        syncVisibility();
    }

    window.StarlitNightSky = { shouldDisableStars: shouldDisableStars, mountDuneSilhouette: mountDuneSilhouette };
    document.addEventListener('DOMContentLoaded', init);
})();
