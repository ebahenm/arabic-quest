// Shared per-episode cache and in-flight request deduplicator for lightweight transcript status metadata across admin panels.
(function () {
    'use strict';

    const CACHE_TTL_MS = 15000;
    const entries = new Map();

    function doAdminFetch(url, opts) {
        if (window.AdminApi && typeof window.AdminApi.apiFetch === 'function') return window.AdminApi.apiFetch(url, opts);
        if (typeof apiFetch === 'function') return apiFetch(url, opts);
        return Promise.reject(new Error('Admin apiFetch unavailable'));
    }

    function getStatus(episodeId, forceRefresh) {
        const key = String(episodeId || '');
        if (!key) return Promise.resolve({ ok: false, status: 400, data: null });
        const now = Date.now();
        const existing = entries.get(key);
        if (!forceRefresh && existing) {
            if (existing.promise) return existing.promise;
            if (existing.result && (now - existing.ts) < CACHE_TTL_MS) return Promise.resolve(existing.result);
        }

        const reqPromise = doAdminFetch('/api/admin/episodes/' + encodeURIComponent(key) + '/transcript')
            .then(async (res) => {
                if (!res || !res.ok) {
                    entries.delete(key);
                    return { ok: false, status: res ? res.status : 'unknown', data: null };
                }
                try {
                    const data = await res.json();
                    const result = { ok: true, status: res.status, data: data };
                    entries.set(key, { result: result, ts: Date.now(), promise: null });
                    return result;
                } catch (parseErr) {
                    entries.delete(key);
                    return { ok: false, status: 'invalid JSON', parseError: parseErr, data: null };
                }
            })
            .catch((err) => {
                entries.delete(key);
                throw err;
            });

        entries.set(key, { result: null, ts: now, promise: reqPromise });
        return reqPromise;
    }

    function invalidate(episodeId) {
        if (episodeId === undefined || episodeId === null) {
            entries.clear();
            return;
        }
        entries.delete(String(episodeId));
    }

    window.TranscriptStatusCache = {
        getStatus: getStatus,
        invalidate: invalidate
    };
})();
