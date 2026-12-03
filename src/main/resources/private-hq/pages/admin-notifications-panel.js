// Admin Settings cards for Telegram/In-App notification toggles, BotFather guide, test push, and per-student daily reminder schedule.
(function () {
    'use strict';

    var ALL_EVENTS = [
        'EPISODE_PASSED',
        'WRITTEN_ANSWER_SUBMITTED',
        'COURSE_COMPLETED',
        'STUDENT_INACTIVE',
        'GENERATION_JOB_FAILED',
        'SYSTEM_HEALTH_ALERT'
    ];

    function doFetch(url, opts) {
        if (window.AdminApi && typeof window.AdminApi.apiFetch === 'function') return window.AdminApi.apiFetch(url, opts);
        if (typeof apiFetch === 'function') return apiFetch(url, opts);
        return fetch(url, Object.assign({ credentials: 'same-origin' }, opts || {}));
    }

    function el(tag, text, styles) {
        var node = document.createElement(tag);
        if (text !== undefined && text !== null) node.textContent = String(text);
        if (styles) Object.assign(node.style, styles);
        return node;
    }

    function mountNotificationsSettingsCards() {
        var settingsPanel = document.getElementById('tab-panel-settings');
        if (!settingsPanel || document.getElementById('admin-notif-settings-card')) return;

        // Card 1: Admin Channels & Telegram BotFather
        var card = el('div', null, { borderColor: 'rgba(201, 162, 77, 0.5)', marginTop: '1.25rem' });
        card.id = 'admin-notif-settings-card';
        card.className = 'admin-card-section';

        var header = document.createElement('div');
        header.className = 'card-header-bar';
        var titleWrap = document.createElement('div');
        titleWrap.appendChild(el('h3', '🔔 Admin Notifications (In-App Bell & Telegram)', { color: 'var(--gold)' }));
        titleWrap.appendChild(el('p', 'Configure which student and system events notify you in the Admin header bell and on Telegram.', {
            fontSize: '0.84rem', color: 'var(--text-muted)', marginTop: '0.2rem'
        }));

        var testBtn = el('button', '📨 Send Test Notification', null);
        testBtn.type = 'button';
        testBtn.id = 'btn-send-test-notif';
        testBtn.className = 'btn-ghost';
        testBtn.addEventListener('click', sendTestNotification);
        header.append(titleWrap, testBtn);
        card.appendChild(header);

        var statusLine = el('div', 'Loading notification settings...', { fontSize: '0.82rem', color: '#93c5fd', marginBottom: '0.75rem' });
        statusLine.id = 'admin-notif-config-status';
        card.appendChild(statusLine);

        var channelRow = el('div', null, { display: 'flex', gap: '1.2rem', flexWrap: 'wrap', alignItems: 'center', marginBottom: '0.85rem' });
        channelRow.append(
            makeCheck('chk-notif-inapp', 'In-App Header Bell'),
            makeCheck('chk-notif-telegram', 'Telegram Bot Channel')
        );
        var inactiveWrap = el('label', 'Inactive Student Alert (days): ', { fontSize: '0.83rem', color: '#e2e8f0' });
        var inactiveInput = document.createElement('input');
        Object.assign(inactiveInput, { type: 'number', id: 'input-notif-inactive-days', min: '1', max: '90', value: '3', className: 'text-input' });
        Object.assign(inactiveInput.style, { width: '78px', display: 'inline-block', padding: '0.35rem 0.55rem', marginLeft: '0.35rem' });
        inactiveWrap.appendChild(inactiveInput);
        channelRow.appendChild(inactiveWrap);
        card.appendChild(channelRow);

        var eventsGrid = el('div', null, {
            display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(210px, 1fr))', gap: '0.45rem', marginBottom: '0.9rem'
        });
        ALL_EVENTS.forEach(function (ev) {
            eventsGrid.appendChild(makeCheck('chk-ev-' + ev, ev));
        });
        card.appendChild(eventsGrid);

        var saveBtn = el('button', 'Save Notification Settings', null);
        saveBtn.type = 'button';
        saveBtn.className = 'btn-primary';
        saveBtn.addEventListener('click', saveAdminSettings);
        card.appendChild(saveBtn);

        var msg = el('div', '', null);
        msg.id = 'admin-notif-save-msg';
        msg.className = 'feedback-msg';
        card.appendChild(msg);

        var guide = el('div', '', {
            marginTop: '0.85rem', padding: '0.75rem 1rem', background: 'var(--bg-subtle)',
            border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)', fontSize: '0.8rem', color: '#cbd5e1'
        });
        guide.id = 'admin-botfather-guide';
        guide.textContent = 'Telegram @BotFather Setup: 1) Message @BotFather on Telegram and send /newbot to receive TELEGRAM_BOT_TOKEN. 2) Send a message to your new bot, then open https://api.telegram.org/bot<TOKEN>/getUpdates once to copy your chat ID into TELEGRAM_ADMIN_CHAT_ID on Render.';
        card.appendChild(guide);

        settingsPanel.appendChild(card);

        // Card 2: Per-Student Reminder Settings
        mountStudentReminderCard(settingsPanel);
        setTimeout(loadAdminSettings, 850);
    }

    function mountStudentReminderCard(settingsPanel) {
        var card = el('div', null, { borderColor: 'rgba(167, 139, 250, 0.45)', marginTop: '1.25rem' });
        card.id = 'admin-student-reminders-card';
        card.className = 'admin-card-section';

        var h3 = el('h3', '⏰ Per-Student Study Reminder Schedule (Web Push)', { color: '#ddd6fe', marginBottom: '0.3rem' });
        var desc = el('p', 'Configure daily reminder time, days, timezone, and quiet hours for the student selected in Overview. Sends at most 1 reminder/day when inactive today and pauses automatically after 3 ignored days.', {
            fontSize: '0.83rem', color: 'var(--text-muted)', marginBottom: '0.85rem'
        });
        card.append(h3, desc);

        var row = document.createElement('div');
        row.className = 'form-row';
        row.append(
            labeledInput('rem-time', 'Preferred Time (HH:mm)', '19:00'),
            labeledInput('rem-days', 'Days (CSV)', 'MON,TUE,WED,THU,FRI,SAT,SUN'),
            labeledInput('rem-tz', 'Timezone (IANA)', 'America/New_York'),
            labeledInput('rem-quiet-start', 'Quiet Hours Start', '22:00'),
            labeledInput('rem-quiet-end', 'Quiet Hours End', '08:00')
        );
        card.appendChild(row);

        var bottomRow = el('div', null, { display: 'flex', gap: '1rem', alignItems: 'center', flexWrap: 'wrap' });
        bottomRow.appendChild(makeCheck('chk-rem-enabled', 'Enable Daily Reminders for Selected Student'));
        var saveRemBtn = el('button', 'Save Student Reminder Schedule', null);
        saveRemBtn.type = 'button';
        saveRemBtn.className = 'btn-primary';
        saveRemBtn.addEventListener('click', saveStudentReminderSettings);
        bottomRow.appendChild(saveRemBtn);
        card.appendChild(bottomRow);

        var remMeta = el('div', 'Select a student in Overview to load their reminder schedule.', {
            fontSize: '0.8rem', color: '#cbd5e1', marginTop: '0.6rem'
        });
        remMeta.id = 'rem-student-meta';
        card.appendChild(remMeta);

        settingsPanel.appendChild(card);

        var studentSel = document.getElementById('admin-student-select');
        if (studentSel) studentSel.addEventListener('change', loadSelectedStudentReminder);
        setTimeout(loadSelectedStudentReminder, 1100);
    }

    function makeCheck(id, labelText) {
        var lbl = el('label', null, { display: 'inline-flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.83rem', cursor: 'pointer' });
        var cb = document.createElement('input');
        cb.type = 'checkbox';
        cb.id = id;
        cb.checked = true;
        lbl.append(cb, el('span', labelText));
        return lbl;
    }

    function labeledInput(id, labelText, placeholder) {
        var wrap = document.createElement('div');
        wrap.appendChild(el('label', labelText, { fontSize: '0.74rem', fontWeight: '700', color: 'var(--text-muted)', display: 'block', marginBottom: '0.25rem' }));
        var inp = document.createElement('input');
        Object.assign(inp, { type: 'text', id: id, className: 'text-input', value: placeholder });
        wrap.appendChild(inp);
        return wrap;
    }

    async function loadAdminSettings() {
        try {
            var res = await doFetch('/api/admin/notifications/settings');
            if (!res || !res.ok) return;
            var s = await res.json();
            document.getElementById('chk-notif-inapp').checked = Boolean(s.inAppEnabled);
            document.getElementById('chk-notif-telegram').checked = Boolean(s.telegramEnabled);
            document.getElementById('input-notif-inactive-days').value = String(s.inactiveDaysThreshold || 3);
            var enabledSet = new Set(s.enabledEvents || []);
            ALL_EVENTS.forEach(function (ev) {
                var cb = document.getElementById('chk-ev-' + ev);
                if (cb) cb.checked = enabledSet.has(ev);
            });
            document.getElementById('admin-notif-config-status').textContent =
                'Telegram Bot: ' + (s.telegramConfigured ? 'Configured ✓' : 'Not configured (env vars missing)') +
                ' • Student Web Push VAPID: ' + (s.vapidConfigured ? 'Configured ✓' : 'In-App Fallback Mode');
            if (s.botFatherInstructions) document.getElementById('admin-botfather-guide').textContent = s.botFatherInstructions;
        } catch (_) {}
    }

    async function saveAdminSettings() {
        var msg = document.getElementById('admin-notif-save-msg');
        var enabledEvents = ALL_EVENTS.filter(function (ev) {
            var cb = document.getElementById('chk-ev-' + ev);
            return cb && cb.checked;
        });
        var body = {
            inAppEnabled: document.getElementById('chk-notif-inapp').checked,
            telegramEnabled: document.getElementById('chk-notif-telegram').checked,
            inactiveDaysThreshold: Number(document.getElementById('input-notif-inactive-days').value || 3),
            enabledEvents: enabledEvents
        };
        var res = await doFetch('/api/admin/notifications/settings', {
            method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body)
        });
        if (msg) {
            msg.className = res && res.ok ? 'feedback-msg ok' : 'feedback-msg err';
            msg.style.display = 'block';
            msg.textContent = res && res.ok ? '✓ Saved notification settings.' : 'Failed to save notification settings.';
        }
    }

    async function sendTestNotification() {
        var msg = document.getElementById('admin-notif-save-msg');
        var res = await doFetch('/api/admin/notifications/test', { method: 'POST' });
        if (msg) {
            msg.className = res && res.ok ? 'feedback-msg ok' : 'feedback-msg err';
            msg.style.display = 'block';
            msg.textContent = res && res.ok ? '✓ Test notification sent! Check the bell icon above (and Telegram if configured).' : 'Failed to send test notification.';
        }
        if (window.AdminNotificationBell) window.AdminNotificationBell.refresh();
    }

    async function loadSelectedStudentReminder() {
        var sel = document.getElementById('admin-student-select');
        var meta = document.getElementById('rem-student-meta');
        if (!sel || !sel.value || !meta) return;
        var res = await doFetch('/api/admin/students/' + encodeURIComponent(sel.value) + '/reminder-settings');
        if (!res || !res.ok) return;
        var r = await res.json();
        document.getElementById('chk-rem-enabled').checked = Boolean(r.enabled);
        document.getElementById('rem-time').value = r.preferredTime || '19:00';
        document.getElementById('rem-days').value = r.daysOfWeekCsv || 'MON,TUE,WED,THU,FRI,SAT,SUN';
        document.getElementById('rem-tz').value = r.timezone || 'America/New_York';
        document.getElementById('rem-quiet-start').value = r.quietHoursStart || '22:00';
        document.getElementById('rem-quiet-end').value = r.quietHoursEnd || '08:00';
        meta.textContent = 'Student #' + r.studentId + ' • Muted by student: ' + (r.studentMuted ? 'Yes' : 'No') +
            ' • Ignored days: ' + (r.consecutiveIgnoredDays || 0) + '/3 • Last reminder: ' + (r.lastReminderAt || 'Never');
    }

    async function saveStudentReminderSettings() {
        var sel = document.getElementById('admin-student-select');
        var meta = document.getElementById('rem-student-meta');
        if (!sel || !sel.value) return;
        var body = {
            enabled: document.getElementById('chk-rem-enabled').checked,
            preferredTime: document.getElementById('rem-time').value,
            daysOfWeekCsv: document.getElementById('rem-days').value,
            timezone: document.getElementById('rem-tz').value,
            quietHoursStart: document.getElementById('rem-quiet-start').value,
            quietHoursEnd: document.getElementById('rem-quiet-end').value
        };
        var res = await doFetch('/api/admin/students/' + encodeURIComponent(sel.value) + '/reminder-settings', {
            method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body)
        });
        if (meta) meta.textContent = res && res.ok ? '✓ Saved reminder schedule for student #' + sel.value + '.' : 'Failed to save student reminder schedule.';
    }

    document.addEventListener('DOMContentLoaded', mountNotificationsSettingsCards);
})();
