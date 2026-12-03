// Turathtona lightweight motion helpers (<5 KB): View Transitions API fallback, count-up, tab indicator, and pass celebration.
(function () {
    'use strict';

    function prefersReducedMotion() {
        return typeof window.matchMedia === 'function'
            && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    }

    function runViewTransition(updateFn, fallbackTarget) {
        if (typeof updateFn !== 'function') return;
        if (!prefersReducedMotion() && typeof document.startViewTransition === 'function') {
            try {
                document.startViewTransition(updateFn);
                return;
            } catch (_) { /* fallback below */ }
        }
        updateFn();
        if (!prefersReducedMotion() && fallbackTarget && fallbackTarget.classList) {
            fallbackTarget.classList.remove('aq-view-enter');
            void fallbackTarget.offsetWidth;
            fallbackTarget.classList.add('aq-view-enter');
        }
    }

    function animateCountUp(el, targetValue, formatter) {
        if (!el) return;
        const fmt = typeof formatter === 'function' ? formatter : (v) => String(Math.round(v));
        const end = Number(targetValue || 0);
        if (prefersReducedMotion() || isNaN(end) || end === 0) {
            el.textContent = fmt(end);
            return;
        }
        const duration = 360;
        const start = performance.now();
        function frame(now) {
            const p = Math.min(1, (now - start) / duration);
            const eased = 1 - Math.pow(1 - p, 3);
            el.textContent = fmt(end * eased);
            if (p < 1) requestAnimationFrame(frame);
        }
        requestAnimationFrame(frame);
    }

    function celebratePass(isCourseComplete) {
        if (prefersReducedMotion()) return;
        const layer = document.createElement('div');
        layer.className = 'aq-celebration-layer';
        layer.setAttribute('aria-hidden', 'true');
        const colors = ['#10b981', '#f59e0b', '#60a5fa', '#c084fc', '#fde68a'];
        const count = isCourseComplete ? 36 : 22;
        for (let i = 0; i < count; i++) {
            const dot = document.createElement('span');
            dot.className = 'aq-celebration-dot';
            const angle = (Math.PI * 2 * i) / count + (Math.random() * 0.25);
            const dist = 70 + Math.random() * (isCourseComplete ? 170 : 120);
            dot.style.background = colors[i % colors.length];
            dot.style.setProperty('--dx', Math.round(Math.cos(angle) * dist) + 'px');
            dot.style.setProperty('--dy', Math.round(Math.sin(angle) * dist - 40) + 'px');
            layer.appendChild(dot);
        }
        document.body.appendChild(layer);
        setTimeout(() => { if (layer.parentNode) layer.remove(); }, 1350);
    }

    function bindTabIndicator(navEl) {
        if (!navEl || navEl.querySelector('.aq-tab-indicator')) return;
        const indicator = document.createElement('span');
        indicator.className = 'aq-tab-indicator';
        indicator.setAttribute('aria-hidden', 'true');
        navEl.appendChild(indicator);

        function sync() {
            const active = navEl.querySelector('.admin-tab-btn.active');
            if (!active) return;
            const navRect = navEl.getBoundingClientRect();
            const btnRect = active.getBoundingClientRect();
            const x = Math.max(0, btnRect.left - navRect.left + navEl.scrollLeft);
            const scale = Math.max(0.2, btnRect.width / 100);
            indicator.style.transform = 'translateX(' + Math.round(x) + 'px) scaleX(' + scale.toFixed(3) + ')';
        }
        navEl.addEventListener('click', () => setTimeout(sync, 20));
        window.addEventListener('resize', sync);
        window.addEventListener('admin:tab-changed', () => setTimeout(sync, 20));
        setTimeout(sync, 120);
    }

    document.addEventListener('DOMContentLoaded', () => {
        const nav = document.querySelector('.admin-tabs-nav');
        if (nav) bindTabIndicator(nav);

        // Auto-celebrate when the student result modal opens with a pass score (100%)
        const modal = document.getElementById('result-modal');
        if (modal) {
            new MutationObserver(() => {
                if (modal.style.display && modal.style.display !== 'none') {
                    const score = document.getElementById('modal-score');
                    if (score && String(score.textContent || '').indexOf('100%') !== -1) {
                        celebratePass(false);
                    }
                }
            }).observe(modal, { attributes: true, attributeFilter: ['style'] });
        }
    });

    window.TurathtonaMotion = { prefersReducedMotion, runViewTransition, animateCountUp, celebratePass, bindTabIndicator };
})();
