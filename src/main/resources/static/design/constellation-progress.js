// Renders a Starlit Journey constellation progress map per course: rows of 10 stars (lit passed, pulsing next, dim locked, full glow on complete).
(function () {
    'use strict';

    function el(tag, cls, text) {
        var n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function render(container, opts) {
        if (!container) return;
        var o = opts || {};
        var total = Math.max(0, Number(o.totalCount || 0));
        var passed = Math.max(0, Math.min(total, Number(o.passedCount || 0)));
        var complete = total > 0 && passed >= total;

        container.textContent = '';
        var wrap = el('div', 'sj-constellation' + (complete ? ' sj-constellation-complete' : ''));
        wrap.setAttribute('aria-label', passed + ' of ' + total + ' stars lit');

        var header = el('div', 'sj-constellation-head');
        header.appendChild(el('span', 'sj-constellation-label', complete ? '✨ Constellation complete!' : '✨ Star Map'));
        header.appendChild(el('span', 'sj-constellation-count', passed + ' / ' + total + ' stars'));
        wrap.appendChild(header);

        if (total === 0) {
            wrap.appendChild(el('div', 'sj-constellation-empty', 'Episodes coming soon.'));
            container.appendChild(wrap);
            return;
        }

        // Group stars into clean rows of 10 for long courses
        var maxDisplay = Math.min(total, 100);
        for (var start = 0; start < maxDisplay; start += 10) {
            var row = el('div', 'sj-star-row');
            var end = Math.min(start + 10, maxDisplay);
            for (var i = start; i < end; i++) {
                var state = i < passed ? 'lit' : (i === passed ? 'next' : 'dim');
                var dot = el('span', 'sj-star-dot sj-star-' + state);
                dot.title = 'Episode ' + (i + 1) + (state === 'lit' ? ' (Passed)' : (state === 'next' ? ' (Up next)' : ' (Locked)'));
                row.appendChild(dot);
            }
            wrap.appendChild(row);
        }

        if (total > maxDisplay) {
            wrap.appendChild(el('div', 'sj-constellation-more', '+' + (total - maxDisplay) + ' more episodes'));
        }

        container.appendChild(wrap);
    }

    window.StarlitConstellation = { render: render };
})();
