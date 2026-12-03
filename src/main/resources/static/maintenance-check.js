// Polls /actuator/health while on the maintenance screen and reloads automatically once the database recovers.
(function () {
    'use strict';

    var statusEl = document.getElementById('retry-status');
    var btn = document.getElementById('btn-retry-now');

    function checkHealth() {
        if (statusEl) statusEl.textContent = 'Checking server status...';
        fetch('/actuator/health', { cache: 'no-store' })
            .then(function (res) {
                if (res && res.ok) {
                    if (statusEl) statusEl.textContent = 'Back online! Reloading...';
                    window.location.reload();
                } else if (statusEl) {
                    statusEl.textContent = 'Still reconnecting — retrying automatically in 10 seconds.';
                }
            })
            .catch(function () {
                if (statusEl) statusEl.textContent = 'Still reconnecting — retrying automatically in 10 seconds.';
            });
    }

    if (btn) {
        btn.addEventListener('click', checkHealth);
    }
    setInterval(checkHealth, 10000);
})();
