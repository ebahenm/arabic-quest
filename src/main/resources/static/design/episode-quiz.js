// Phase D3 Presentation Layer: one-question-at-a-time quiz flow with progress stars & sticky nav (zero changes to form inputs/payload), live reflection word counter, and encouraging result screens.
(function () {
    'use strict';

    var currentIndex = 0;

    function el(tag, cls, text) {
        var n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function getQuestionBlocks() {
        var container = document.getElementById('questions-container');
        if (!container) return [];
        return Array.from(container.querySelectorAll('.question-block'));
    }

    function isBlockAnswered(block) {
        return Boolean(block && block.querySelector('input[type="radio"]:checked'));
    }

    function syncQuizPresentation() {
        var blocks = getQuestionBlocks();
        var bar = document.getElementById('sj-quiz-progress-bar');
        var navGroup = document.getElementById('sj-quiz-nav-group');
        if (!blocks.length) {
            if (bar) bar.style.display = 'none';
            if (navGroup) navGroup.style.display = 'none';
            return;
        }
        if (currentIndex >= blocks.length) currentIndex = blocks.length - 1;
        if (currentIndex < 0) currentIndex = 0;

        blocks.forEach(function (blk, idx) {
            if (idx === currentIndex) {
                blk.classList.remove('sj-q-hidden');
                blk.classList.add('sj-q-active');
            } else {
                blk.classList.add('sj-q-hidden');
                blk.classList.remove('sj-q-active');
            }
        });

        if (bar) {
            bar.style.display = 'flex';
            var label = document.getElementById('sj-quiz-progress-label');
            if (label) label.textContent = 'Question ' + (currentIndex + 1) + ' of ' + blocks.length;
            var starsBox = document.getElementById('sj-quiz-stars');
            if (starsBox) {
                starsBox.textContent = '';
                blocks.forEach(function (blk, idx) {
                    var answered = isBlockAnswered(blk);
                    var cls = 'sj-q-star' + (answered ? ' answered' : '') + (idx === currentIndex ? ' current' : '');
                    var btn = el('button', cls, answered ? '★' : String(idx + 1));
                    btn.type = 'button';
                    btn.setAttribute('aria-label', 'Go to question ' + (idx + 1));
                    btn.addEventListener('click', function () {
                        currentIndex = idx;
                        syncQuizPresentation();
                    });
                    starsBox.appendChild(btn);
                });
            }
        }

        if (navGroup) {
            navGroup.style.display = 'flex';
            var prevBtn = document.getElementById('sj-btn-quiz-prev');
            var nextBtn = document.getElementById('sj-btn-quiz-next');
            if (prevBtn) prevBtn.disabled = currentIndex === 0;
            if (nextBtn) nextBtn.style.display = currentIndex < blocks.length - 1 ? 'inline-flex' : 'none';
        }
    }

    function ensureQuizChrome() {
        var container = document.getElementById('questions-container');
        if (!container) return;
        if (!document.getElementById('sj-quiz-progress-bar')) {
            var bar = el('div', 'sj-quiz-progress-bar');
            bar.id = 'sj-quiz-progress-bar';
            bar.style.display = 'none';
            var label = el('span', 'sj-quiz-progress-label', 'Question 1 of 10');
            label.id = 'sj-quiz-progress-label';
            var stars = el('div', 'sj-quiz-stars');
            stars.id = 'sj-quiz-stars';
            bar.appendChild(label);
            bar.appendChild(stars);
            container.parentNode.insertBefore(bar, container);
        }

        var sticky = document.querySelector('.quiz-submit-sticky-bar');
        if (sticky && !document.getElementById('sj-quiz-nav-group')) {
            var navGroup = el('div', 'sj-quiz-nav-group');
            navGroup.id = 'sj-quiz-nav-group';
            navGroup.style.display = 'none';

            var prevBtn = el('button', 'btn-ghost', '← Previous');
            prevBtn.id = 'sj-btn-quiz-prev';
            prevBtn.type = 'button';
            prevBtn.addEventListener('click', function () {
                if (currentIndex > 0) {
                    currentIndex--;
                    syncQuizPresentation();
                }
            });

            var nextBtn = el('button', 'btn-ghost', 'Next →');
            nextBtn.id = 'sj-btn-quiz-next';
            nextBtn.type = 'button';
            nextBtn.addEventListener('click', function () {
                var blocks = getQuestionBlocks();
                if (currentIndex < blocks.length - 1) {
                    currentIndex++;
                    syncQuizPresentation();
                }
            });

            navGroup.appendChild(prevBtn);
            navGroup.appendChild(nextBtn);
            sticky.insertBefore(navGroup, sticky.firstChild);
        }
    }

    function bindReflectionWordCounter() {
        var area = document.getElementById('open-answer-textarea');
        var charLabel = document.getElementById('open-answer-char-count');
        if (!area || !charLabel || document.getElementById('sj-reflection-word-counter')) return;

        var badge = el('span', 'sj-word-counter', '0 / 40 words');
        badge.id = 'sj-reflection-word-counter';
        charLabel.parentNode.insertBefore(badge, charLabel);

        function updateWords() {
            var trimmed = String(area.value || '').trim();
            var count = trimmed ? trimmed.split(/\s+/).length : 0;
            badge.textContent = count + ' / 40 words' + (count >= 40 ? ' ✓' : '');
            badge.classList.toggle('met', count >= 40);
        }
        area.addEventListener('input', updateWords);
        updateWords();
    }

    function enhanceResultModal() {
        var modal = document.getElementById('result-modal');
        if (!modal) return;
        new MutationObserver(function () {
            if (!modal.style.display || modal.style.display === 'none') return;
            var scoreEl = document.getElementById('modal-score');
            var msgEl = document.getElementById('modal-message');
            var oldTip = document.getElementById('sj-modal-fail-tip');
            if (oldTip) oldTip.remove();

            var rawScore = scoreEl ? String(scoreEl.textContent || '') : '';
            if (rawScore.indexOf('100%') !== -1) {
                if (window.TurathtonaMotion && typeof window.TurathtonaMotion.animateCountUp === 'function' && scoreEl) {
                    window.TurathtonaMotion.animateCountUp(scoreEl, 100, function (v) { return Math.round(v) + '%'; });
                }
            } else if (msgEl) {
                var tip = el('div', 'sj-fail-tip',
                    'Every star takes a little patience! Re-watch the parts that felt tricky, then try a fresh set of questions once the cooldown finishes.');
                tip.id = 'sj-modal-fail-tip';
                msgEl.parentNode.insertBefore(tip, msgEl.nextSibling);
            }
        }).observe(modal, { attributes: true, attributeFilter: ['style'] });
    }

    function init() {
        ensureQuizChrome();
        bindReflectionWordCounter();
        enhanceResultModal();

        var container = document.getElementById('questions-container');
        if (container) {
            new MutationObserver(function () {
                currentIndex = 0;
                syncQuizPresentation();
            }).observe(container, { childList: true });
            container.addEventListener('change', syncQuizPresentation);
        }
    }

    window.StarlitEpisodeQuiz = { syncQuizPresentation: syncQuizPresentation };
    document.addEventListener('DOMContentLoaded', init);
})();
