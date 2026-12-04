// Phase D2 Student Home & Catalog: "Welcome back" greeting, cosmetic levels (Seeker..Sage) + XP bar, emoji avatar & accent picker, constellation maps, fallback description fix, and landing subtitle.
(function () {
    'use strict';

    var AVATARS = ['🌙', '⭐', '🧭', '🦉', '🏜️', '📜'];
    var ACCENTS = [
        { key: 'teal', label: 'Teal' },
        { key: 'violet', label: 'Violet' },
        { key: 'amber', label: 'Amber' }
    ];
    var LEVELS = [
        { name: 'Seeker', min: 0, next: 3 },
        { name: 'Traveler', min: 3, next: 8 },
        { name: 'Explorer', min: 8, next: 15 },
        { name: 'Scholar', min: 15, next: 25 },
        { name: 'Sage', min: 25, next: 25 }
    ];
    var OLD_FALLBACK_DESC = 'Master Arabic listening comprehension episode by episode.';

    function el(tag, cls, text) {
        var n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function computeLevel(passedCount) {
        var n = Math.max(0, Number(passedCount || 0));
        var current = LEVELS[0];
        for (var i = 0; i < LEVELS.length; i++) {
            if (n >= LEVELS[i].min) current = LEVELS[i];
        }
        var span = Math.max(1, current.next - current.min);
        var pct = current.name === 'Sage' ? 100 : Math.min(100, Math.round(((n - current.min) / span) * 100));
        var xpToNext = current.name === 'Sage' ? 0 : Math.max(0, current.next - n);
        return { name: current.name, percent: pct, xpToNext: xpToNext, totalPassed: n };
    }

    function applySavedAccent() {
        var saved = 'teal';
        try { saved = localStorage.getItem('aq_sj_accent') || 'teal'; } catch (_) {}
        document.documentElement.setAttribute('data-sj-accent', saved);
        return saved;
    }

    function getSavedAvatar() {
        try { return localStorage.getItem('aq_sj_avatar') || '🌙'; } catch (_) { return '🌙'; }
    }

    function getStudentDisplayName() {
        var nameEl = document.getElementById('student-name-display');
        var raw = nameEl ? String(nameEl.textContent || '').trim() : '';
        if (!raw || raw === 'Loading...') return 'Explorer';
        return raw.split(' ')[0];
    }

    function renderGreetingBar(journeyRoot) {
        if (!journeyRoot || journeyRoot.hidden) return;
        var old = document.getElementById('sj-greeting-bar');
        if (old) old.remove();

        var passedMatch = String(journeyRoot.textContent || '').match(/(\d+)\s+of\s+(\d+)\s+episodes passed/g) || [];
        var totalPassed = 0;
        passedMatch.forEach(function (m) {
            var parts = m.match(/(\d+)\s+of/);
            if (parts) totalPassed += Number(parts[1] || 0);
        });
        var lvl = computeLevel(totalPassed);
        var currentAvatar = getSavedAvatar();
        var currentAccent = applySavedAccent();

        var bar = el('div', 'sj-greeting-bar');
        bar.id = 'sj-greeting-bar';

        var left = el('div', 'sj-greeting-left');
        var avatarBtn = el('button', 'sj-avatar-btn', currentAvatar);
        avatarBtn.type = 'button';
        avatarBtn.title = 'Switch avatar';
        avatarBtn.setAttribute('aria-label', 'Switch avatar emoji');
        avatarBtn.addEventListener('click', function () {
            var nextIdx = (AVATARS.indexOf(avatarBtn.textContent) + 1) % AVATARS.length;
            var nextAv = AVATARS[nextIdx];
            avatarBtn.textContent = nextAv;
            try { localStorage.setItem('aq_sj_avatar', nextAv); } catch (_) {}
        });

        var copy = el('div', 'sj-greeting-copy');
        copy.appendChild(el('h2', 'sj-greeting-title', 'Welcome back, ' + getStudentDisplayName()));
        var lvlRow = el('div', 'sj-level-row');
        lvlRow.appendChild(el('span', 'sj-pill sj-pill-gold', '★ ' + lvl.name));
        lvlRow.appendChild(el('span', 'sj-level-sub',
            lvl.xpToNext > 0 ? (lvl.xpToNext + ' more to next rank') : 'Highest rank reached!'));
        copy.appendChild(lvlRow);

        var xpTrack = el('div', 'sj-progress-track sj-xp-track');
        var xpFill = el('div', 'sj-progress-fill');
        xpFill.style.width = lvl.percent + '%';
        xpTrack.appendChild(xpFill);
        copy.appendChild(xpTrack);

        left.appendChild(avatarBtn);
        left.appendChild(copy);

        // Accent color picker (teal, violet, amber)
        var picker = el('div', 'sj-accent-picker');
        picker.setAttribute('role', 'group');
        picker.setAttribute('aria-label', 'Choose accent color');
        ACCENTS.forEach(function (a) {
            var b = el('button', 'sj-accent-dot sj-accent-' + a.key + (a.key === currentAccent ? ' active' : ''), '');
            b.type = 'button';
            b.title = a.label + ' accent';
            b.setAttribute('aria-label', a.label + ' accent color');
            b.addEventListener('click', function () {
                try { localStorage.setItem('aq_sj_accent', a.key); } catch (_) {}
                document.documentElement.setAttribute('data-sj-accent', a.key);
                picker.querySelectorAll('.sj-accent-dot').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
            });
            picker.appendChild(b);
        });

        bar.appendChild(left);
        bar.appendChild(picker);
        journeyRoot.insertBefore(bar, journeyRoot.firstChild);
    }

    function enhanceCourseCards() {
        var grid = document.getElementById('course-catalog-grid');
        if (!grid) return;
        grid.querySelectorAll('.course-catalog-card').forEach(function (card) {
            if (card.dataset.sjEnhanced === '1') return;
            card.dataset.sjEnhanced = '1';

            // Fix legacy fallback course description or missing description
            var epMeta = card.querySelector('.course-card-meta-row');
            var epCountMatch = epMeta ? String(epMeta.textContent || '').match(/(\d+)/) : null;
            var totalEps = epCountMatch ? Number(epCountMatch[1]) : 0;
            var descEl = card.querySelector('.course-card-desc');
            var neutralDesc = totalEps + ' episode' + (totalEps === 1 ? '' : 's') + ' • Follow this journey at your own pace.';
            if (descEl) {
                var txt = String(descEl.textContent || '').trim();
                if (!txt || txt === OLD_FALLBACK_DESC) {
                    descEl.textContent = neutralDesc;
                }
            } else {
                var body = card.querySelector('.course-card-body');
                var title = body ? body.querySelector('.course-card-title') : null;
                if (body && title) {
                    var p = el('p', 'course-card-desc', neutralDesc);
                    body.insertBefore(p, title.nextSibling);
                }
            }

            // Parse passed / total from progress header and mount Constellation Progress map
            var progHead = card.querySelector('.progress-header');
            var m = progHead ? String(progHead.textContent || '').match(/(\d+)\s*\/\s*(\d+)/) : null;
            var passed = m ? Number(m[1]) : 0;
            var total = m ? Number(m[2]) : totalEps;
            if (window.StarlitConstellation && typeof window.StarlitConstellation.render === 'function') {
                var mount = el('div', 'sj-card-constellation');
                var bodyEl = card.querySelector('.course-card-body');
                if (bodyEl) {
                    bodyEl.appendChild(mount);
                    window.StarlitConstellation.render(mount, { passedCount: passed, totalCount: total });
                }
            }
        });
    }

    function enhanceLandingPage() {
        var tagline = document.getElementById('landing-tagline');
        if (!tagline || document.getElementById('sj-landing-subline')) return;
        var sub = el('p', 'sj-landing-subline', 'Light a star with every episode you complete.');
        sub.id = 'sj-landing-subline';
        tagline.parentNode.insertBefore(sub, tagline.nextSibling);
    }

    function init() {
        applySavedAccent();
        enhanceLandingPage();

        var grid = document.getElementById('course-catalog-grid');
        if (grid) {
            new MutationObserver(enhanceCourseCards).observe(grid, { childList: true });
            enhanceCourseCards();
        }

        var hub = document.getElementById('student-journey-hub');
        if (hub) {
            new MutationObserver(function () {
                if (!hub.hidden && !document.getElementById('sj-greeting-bar')) {
                    renderGreetingBar(hub);
                }
            }).observe(hub, { childList: true, attributes: true, attributeFilter: ['hidden'] });
            if (!hub.hidden) renderGreetingBar(hub);
        }
    }

    window.StarlitCatalogHome = { computeLevel: computeLevel, enhanceCourseCards: enhanceCourseCards };
    document.addEventListener('DOMContentLoaded', init);
})();
