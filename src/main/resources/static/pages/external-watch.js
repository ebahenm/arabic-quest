// Show the teacher's decision only for the episode still open in the player.
import {unlockRequest} from '../data/unlock-api.js';

const area = document.querySelector('.extension-support-banner > div');
const button = document.createElement('button');
button.className = 'external-request';
button.type = 'button';
button.textContent = 'I watched this on YouTube: ask for an unlock';
button.hidden = true;
const message = document.createElement('div');
message.className = 'external-status';
message.setAttribute('role', 'status');
area.append(button, message);
let selection;

function unlocked() {
    button.hidden = true;
    message.textContent = 'Unlocked';
}

async function update(item, method = 'GET') {
    if (!item || item.busy || item.ep.id !== currentEpisode?.id) return;
    if (currentEpisode.passed || currentEpisode.watchStatus?.quizUnlocked) {
        item.pending = false;
        return unlocked();
    }
    item.busy = button.disabled = true;
    try {
        const result = await unlockRequest(item.ep.id, method);
        if (selection !== item || item.ep.id !== currentEpisode?.id) return;
        if (!result) {
            button.hidden = true;
            message.textContent = '';
            item.pending = false;
            return;
        }
        item.pending = result.status === 'PENDING';
        if (currentEpisode.passed || currentEpisode.watchStatus?.quizUnlocked) return unlocked();
        if (result.watchStatus?.quizUnlocked) {
            currentEpisode.watchStatus = result.watchStatus;
            applyWatchStatus(result.watchStatus, currentEpisode.passed);
            return unlocked();
        }
        button.hidden = item.pending;
        message.textContent = item.pending ? 'Waiting for your teacher'
            : result.status === 'DISMISSED' ? 'Your teacher dismissed this request.' : '';
    } catch (error) {
        if (selection === item) {
            button.hidden = !!item.pending;
            message.textContent = error.message;
        }
    } finally {
        item.busy = false;
        if (selection === item) button.disabled = false;
    }
}

function select(ep) {
    button.hidden = true;
    message.textContent = '';
    selection = {ep};
    update(selection);
}

function refresh() {
    if (selection?.pending && !document.hidden && area.getClientRects().length) update(selection);
}
button.addEventListener('click', () => update(selection, 'POST'));
document.addEventListener('visibilitychange', refresh);
window.addEventListener('focus', refresh);
window.addEventListener('aq:watch-heartbeat-ok', () => {
    if (selection?.ep.id === currentEpisode?.id && currentEpisode?.watchStatus?.quizUnlocked) {
        selection.pending = false;
        unlocked();
    }
});
setInterval(refresh, 20000);
window.ExternalWatch = {select};
if (currentEpisode) select(currentEpisode);
