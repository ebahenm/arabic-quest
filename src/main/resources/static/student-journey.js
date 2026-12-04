// Student "My Journey" home hub: Continue Episode card, per-course progress rings, streak & weekly goal, passed timeline, Badges, and Favorites.
(function () {
    'use strict';

    let journeyData = null;
    let activeSubTab = 'timeline';

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_student_token');
        return t ? { 'Authorization': 'Bearer ' + t, 'Content-Type': 'application/json' } : { 'Content-Type': 'application/json' };
    }

    function formatTime(sec) {
        const s = Math.max(0, Number(sec || 0));
        return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
    }

    function openEpisodeTarget(courseId, episodeId, resumeSeconds) {
        if (resumeSeconds && resumeSeconds > 0) {
            window.__aqPendingResumeSeconds = resumeSeconds;
        }
        const go = () => {
            if (typeof window.openCourseWorkspace === 'function' && courseId) {
                window.openCourseWorkspace(courseId, episodeId);
            } else if (typeof window.selectEpisode === 'function' && episodeId) {
                window.selectEpisode(episodeId);
            }
        };
        if (window.TurathtonaMotion && typeof window.TurathtonaMotion.runViewTransition === 'function') {
            window.TurathtonaMotion.runViewTransition(go);
        } else {
            go();
        }
    }

    function buildProgressRing(percent) {
        const ns = 'http://www.w3.org/2000/svg';
        const svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('width', '54');
        svg.setAttribute('height', '54');
        svg.setAttribute('viewBox', '0 0 54 54');
        svg.setAttribute('aria-hidden', 'true');
        const r = 22;
        const c = 2 * Math.PI * r;
        const bg = document.createElementNS(ns, 'circle');
        bg.setAttribute('cx', '27'); bg.setAttribute('cy', '27'); bg.setAttribute('r', String(r));
        bg.setAttribute('fill', 'none'); bg.setAttribute('stroke', 'rgba(148,163,184,0.22)'); bg.setAttribute('stroke-width', '5');
        const fg = document.createElementNS(ns, 'circle');
        fg.setAttribute('cx', '27'); fg.setAttribute('cy', '27'); fg.setAttribute('r', String(r));
        fg.setAttribute('fill', 'none'); fg.setAttribute('stroke', '#10b981'); fg.setAttribute('stroke-width', '5');
        fg.setAttribute('stroke-linecap', 'round');
        fg.setAttribute('stroke-dasharray', String(c));
        fg.setAttribute('stroke-dashoffset', String(c * (1 - Math.min(100, Math.max(0, percent)) / 100)));
        fg.setAttribute('transform', 'rotate(-90 27 27)');
        const txt = document.createElementNS(ns, 'text');
        txt.setAttribute('x', '27'); txt.setAttribute('y', '31'); txt.setAttribute('text-anchor', 'middle');
        txt.setAttribute('fill', '#f8fafc'); txt.setAttribute('font-size', '12'); txt.setAttribute('font-weight', '800');
        txt.textContent = percent + '%';
        svg.appendChild(bg); svg.appendChild(fg); svg.appendChild(txt);
        return svg;
    }

    function renderSubTab(box) {
        box.textContent = '';
        if (!journeyData) return;

        if (activeSubTab === 'timeline') {
            const items = journeyData.passedTimeline || [];
            if (!items.length) {
                box.appendChild(el('p', '', 'Complete your first episode to start your learning timeline!'));
                return;
            }
            items.forEach(it => {
                const row = el('div');
                row.style.cssText = 'display:flex;justify-content:space-between;align-items:center;gap:0.5rem;padding:0.55rem 0.75rem;background:var(--bg-subtle);border-radius:10px;border:1px solid var(--border);font-size:0.86rem;';
                row.appendChild(el('span', '', '✅ Ep ' + it.episodeNumber + ' — ' + it.title));
                const dt = el('span', '', it.passedAt ? String(it.passedAt).slice(0, 10) : '');
                dt.style.color = 'var(--text-muted)';
                row.appendChild(dt);
                box.appendChild(row);
            });
        } else if (activeSubTab === 'badges') {
            const grid = el('div');
            grid.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(145px,1fr));gap:0.65rem;';
            (journeyData.badges || []).forEach(b => {
                const card = el('div');
                card.style.cssText = 'padding:0.75rem;border-radius:12px;border:1px solid '
                    + (b.earned ? 'rgba(245,158,11,0.55)' : 'var(--border)')
                    + ';background:' + (b.earned ? 'rgba(245,158,11,0.1)' : 'var(--bg-subtle)')
                    + ';opacity:' + (b.earned ? '1' : '0.62') + ';text-align:center;';
                const ic = el('div', '', b.icon || '🏅');
                ic.style.fontSize = '1.5rem';
                card.appendChild(ic);
                card.appendChild(el('strong', '', b.title));
                const desc = el('div', '', b.description);
                desc.style.cssText = 'font-size:0.76rem;color:var(--text-muted);margin-top:0.2rem;';
                card.appendChild(desc);
                grid.appendChild(card);
            });
            box.appendChild(grid);
        } else if (activeSubTab === 'favorites') {
            const favs = journeyData.favorites || [];
            if (!favs.length) {
                box.appendChild(el('p', '', 'No favorite episodes yet. Tap the star on any episode to save it here.'));
                return;
            }
            favs.forEach(f => {
                const btn = el('button', 'btn-ghost');
                btn.type = 'button';
                btn.style.cssText = 'width:100%;display:flex;justify-content:space-between;align-items:center;padding:0.65rem 0.85rem;text-align:left;min-height:44px;';
                btn.appendChild(el('span', '', '⭐ Ep ' + f.episodeNumber + ' — ' + f.title));
                btn.appendChild(el('span', '', f.passed ? 'Passed' : 'Open →'));
                btn.addEventListener('click', () => openEpisodeTarget(f.courseId, f.episodeId, 0));
                box.appendChild(btn);
            });
        }
    }

    function renderJourney(root) {
        if (!root || !journeyData) return;
        root.textContent = '';

        // Top row: Continue Card + Streak & Weekly Goal
        const topRow = el('div');
        topRow.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:0.85rem;margin-bottom:0.9rem;';

        if (journeyData.continueEpisode) {
            const ce = journeyData.continueEpisode;
            const cCard = el('div');
            cCard.style.cssText = 'background:linear-gradient(135deg,rgba(16,185,129,0.16),rgba(15,23,42,0.9));border:1px solid rgba(16,185,129,0.45);border-radius:14px;padding:1rem 1.15rem;display:flex;flex-direction:column;justify-content:space-between;gap:0.6rem;';
            const k = el('div', '', 'CONTINUE LEARNING');
            k.style.cssText = 'font-size:0.72rem;font-weight:800;letter-spacing:0.06em;color:#6ee7b7;';
            cCard.appendChild(k);
            cCard.appendChild(el('strong', '', 'Continue Episode ' + ce.episodeNumber + ': ' + ce.title));
            const sub = el('div', '', ce.resumeSeconds > 0
                ? 'Resume at ' + formatTime(ce.resumeSeconds) + (ce.courseTitle ? ' • ' + ce.courseTitle : '')
                : (ce.courseTitle || 'Ready to watch'));
            sub.style.cssText = 'font-size:0.82rem;color:var(--text-muted);';
            cCard.appendChild(sub);
            const goBtn = el('button', 'btn-primary', ce.resumeSeconds > 0 ? '▶ Resume Episode' : '▶ Start Episode');
            goBtn.type = 'button';
            goBtn.style.minHeight = '44px';
            goBtn.addEventListener('click', () => openEpisodeTarget(ce.courseId, ce.episodeId, ce.resumeSeconds));
            cCard.appendChild(goBtn);
            topRow.appendChild(cCard);
        }

        // Streak & Weekly Goal card
        const goalCard = el('div');
        goalCard.style.cssText = 'background:var(--bg-card);border:1px solid var(--border);border-radius:14px;padding:1rem 1.15rem;display:flex;flex-direction:column;justify-content:space-between;gap:0.6rem;';
        const streakLine = el('div');
        streakLine.style.cssText = 'display:flex;justify-content:space-between;align-items:center;gap:0.5rem;';
        streakLine.appendChild(el('strong', '', '🔥 ' + (journeyData.streakDays || 0) + '-day streak'));
        streakLine.appendChild(el('span', '', 'This week: ' + (journeyData.weeklyPassedCount || 0) + ' / ' + (journeyData.weeklyGoalEpisodes || 3)));
        goalCard.appendChild(streakLine);

        const goalRow = el('div');
        goalRow.style.cssText = 'display:flex;align-items:center;gap:0.5rem;flex-wrap:wrap;font-size:0.82rem;color:var(--text-muted);';
        goalRow.appendChild(el('label', '', 'My weekly goal:'));
        const sel = el('select', 'select-input');
        sel.setAttribute('aria-label', 'Weekly episode goal');
        sel.style.cssText = 'width:auto;min-height:44px;padding:0.3rem 0.65rem;';
        [1, 2, 3, 5, 7, 10].forEach(n => {
            const opt = el('option', '', n + ' ep' + (n === 1 ? '' : 's') + '/week');
            opt.value = String(n);
            if (Number(journeyData.weeklyGoalEpisodes) === n) opt.selected = true;
            sel.appendChild(opt);
        });
        sel.addEventListener('change', async () => {
            const r = await fetch('/api/student/journey/weekly-goal', {
                method: 'PUT', headers: authHeaders(), body: JSON.stringify({ weeklyGoalEpisodes: Number(sel.value) })
            });
            if (r.ok) loadJourney();
        });
        goalRow.appendChild(sel);
        goalCard.appendChild(goalRow);
        topRow.appendChild(goalCard);
        root.appendChild(topRow);

        // Per-Course Progress Rings
        const courses = journeyData.courses || [];
        if (courses.length) {
            const ringsWrap = el('div');
            ringsWrap.style.cssText = 'display:flex;gap:0.75rem;flex-wrap:wrap;margin-bottom:0.9rem;';
            courses.forEach(c => {
                const chip = el('div');
                chip.style.cssText = 'display:flex;align-items:center;gap:0.65rem;background:var(--bg-card);border:1px solid var(--border);border-radius:12px;padding:0.55rem 0.85rem;flex:1;min-width:210px;';
                chip.appendChild(buildProgressRing(c.percent || 0));
                const info = el('div');
                info.appendChild(el('strong', '', c.title));
                const sub = el('div', '', (c.passedCount || 0) + ' of ' + (c.totalCount || 0) + ' episodes passed');
                sub.style.cssText = 'font-size:0.78rem;color:var(--text-muted);';
                info.appendChild(sub);
                chip.appendChild(info);
                ringsWrap.appendChild(chip);
            });
            root.appendChild(ringsWrap);
        }

        // Sub-tabs: Timeline / Badges / Favorites
        const tabRow = el('div');
        tabRow.style.cssText = 'display:flex;gap:0.45rem;flex-wrap:wrap;margin-bottom:0.65rem;';
        const subBox = el('div');
        subBox.style.cssText = 'display:flex;flex-direction:column;gap:0.45rem;';
        [['timeline', '📜 Timeline'], ['badges', '🏅 Badges'], ['favorites', '⭐ Favorites']].forEach(([key, label]) => {
            const b = el('button', activeSubTab === key ? 'btn-primary' : 'btn-ghost', label);
            b.type = 'button';
            b.style.minHeight = '44px';
            b.addEventListener('click', () => {
                activeSubTab = key;
                renderJourney(root);
            });
            tabRow.appendChild(b);
        });
        root.appendChild(tabRow);
        renderSubTab(subBox);
        root.appendChild(subBox);
    }

    async function loadJourney() {
        const root = document.getElementById('student-journey-hub');
        if (!root) return;
        try {
            const res = await fetch('/api/student/journey', { credentials: 'same-origin', headers: authHeaders() });
            if (!res.ok) { root.hidden = true; return; }
            journeyData = await res.json();
            renderJourney(root);
            root.hidden = root.childNodes.length === 0;
        } catch (_) {
            root.hidden = true;
        }
    }

    function init() {
        const catalog = document.getElementById('catalog-view');
        if (!catalog || document.getElementById('student-journey-hub')) return;
        const section = el('section', 'aq-journey-section');
        section.id = 'student-journey-hub';
        section.hidden = true;
        section.style.cssText = 'margin:0 auto 1.25rem;max-width:1180px;padding:1rem;border-radius:16px;';
        catalog.insertBefore(section, catalog.firstChild);
        loadJourney();
    }

    window.StudentJourneyUi = { refresh: loadJourney };
    document.addEventListener('DOMContentLoaded', init);
})();
