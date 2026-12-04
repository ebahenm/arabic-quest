// Teen-friendly reactive UX helpers: encouraging mini-toasts on pause-save/pass, streak glow tagging, and subtle pointer press feedback.
(function () {
    'use strict';

    let activeToast = null;
    let toastTimer = null;

    function showMiniToast(message, durationMs) {
        if (!message) return;
        if (activeToast && activeToast.parentNode) activeToast.remove();
        clearTimeout(toastTimer);
        const toast = document.createElement('div');
        toast.className = 'aq-teen-toast';
        toast.setAttribute('role', 'status');
        toast.setAttribute('aria-live', 'polite');
        toast.textContent = String(message);
        document.body.appendChild(toast);
        activeToast = toast;
        toastTimer = setTimeout(() => {
            if (toast.parentNode) toast.remove();
            if (activeToast === toast) activeToast = null;
        }, durationMs || 3600);
    }

    function enhanceJourneyElements() {
        const hub = document.getElementById('student-journey-hub');
        if (!hub) return;
        hub.querySelectorAll('strong').forEach(el => {
            if (String(el.textContent || '').indexOf('🔥') !== -1) {
                el.classList.add('aq-streak-glow');
            }
        });
    }

    function init() {
        const hub = document.getElementById('student-journey-hub');
        if (hub) {
            new MutationObserver(enhanceJourneyElements).observe(hub, { childList: true, subtree: true });
            enhanceJourneyElements();
        }
        const modal = document.getElementById('result-modal');
        if (modal) {
            new MutationObserver(() => {
                if (modal.style.display && modal.style.display !== 'none') {
                    const score = document.getElementById('modal-score');
                    if (score && String(score.textContent || '').indexOf('100%') !== -1) {
                        showMiniToast('🔥 100% Mastery! Keep the streak rolling!', 4000);
                    }
                }
            }).observe(modal, { attributes: true, attributeFilter: ['style'] });
        }
    }

    window.TeenUx = { showMiniToast };
    document.addEventListener('DOMContentLoaded', init);
})();
