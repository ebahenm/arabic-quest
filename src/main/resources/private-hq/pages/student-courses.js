// Edit the courses of the student selected in the admin context bar.
import { studentCourses } from '../data/student-courses-api.js';

let currentCard;

function element(tag, text, className) {
    const node = document.createElement(tag);
    if (text) node.textContent = text;
    if (className) node.className = className;
    return node;
}

export async function showStudentCourses(studentId) {
    const overview = document.getElementById('student-context-overview-card');
    if (!overview) return;
    const card = element('section', '', 'admin-card-section');
    card.id = 'student-courses-card';
    card.style.marginBottom = '1rem';
    currentCard?.remove();
    currentCard = card;
    overview.insertAdjacentElement('afterend', card);
    const header = element('div', '', 'card-header-bar');
    const summary = element('strong');
    summary.style.color = '#6ee7b7';
    header.append(element('h3', 'Student courses'), summary);
    const hint = element('p');
    hint.style.cssText = 'color:var(--text-muted);font-size:.88rem;margin-bottom:.9rem';
    const grid = element('div');
    grid.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,16rem),1fr));gap:.65rem';
    const actions = element('div');
    actions.style.cssText = 'display:flex;align-items:center;gap:.8rem;flex-wrap:wrap;margin-top:1rem';
    const save = element('button', 'Save Student Courses', 'btn-primary');
    save.type = 'button';
    save.disabled = true;
    const status = element('span');
    status.setAttribute('role', 'status');
    actions.append(save, status);
    card.append(header, hint, grid, actions);
    if (!studentId) {
        status.textContent = 'Select a student above to manage access.';
        return;
    }

    const boxes = [];
    const selected = () => boxes.filter(box => box.checked).map(box => Number(box.value));
    function updateCount() {
        summary.textContent = selected().length + ' of ' + boxes.length + ' courses assigned';
    }

    function render(courses) {
        grid.textContent = '';
        boxes.length = 0;
        hint.textContent = courses[0]?.inherited
            ? 'All active courses are available by default. Saving limits access to your selection, including future courses.'
            : 'Only selected, published courses are available. Removing access keeps watch and quiz history.';
        for (const course of courses) {
            const label = element('label');
            label.style.cssText = 'display:flex;gap:.75rem;align-items:center;padding:.85rem;cursor:pointer;' +
                'background:var(--bg-subtle);border:1px solid var(--border);border-radius:var(--radius-md)';
            const box = element('input');
            box.type = 'checkbox';
            box.value = String(course.id);
            box.checked = course.assigned;
            box.style.cssText = 'width:1.15rem;height:1.15rem;flex-shrink:0;accent-color:#34d399';
            box.addEventListener('change', () => {
                updateCount();
                status.textContent = 'Unsaved changes';
                status.style.color = '';
            });
            const detail = element('span');
            detail.style.cssText = 'display:grid;gap:.25rem;overflow-wrap:anywhere';
            const state = course.archived ? ' · Archived' : course.published ? '' : ' · Draft';
            const count = course.episodeCount + (course.episodeCount === 1 ? ' episode' : ' episodes');
            const meta = element('small', count + state);
            meta.style.color = 'var(--text-muted)';
            detail.append(element('strong', course.title), meta);
            label.append(box, detail);
            grid.appendChild(label);
            boxes.push(box);
        }
        updateCount();
    }

    async function refresh(ids) {
        if (currentCard !== card) return;
        const saving = ids !== undefined;
        save.disabled = true;
        for (const box of boxes) box.disabled = true;
        status.style.color = '';
        status.textContent = saving ? 'Saving…' : 'Loading courses…';
        try {
            const courses = await studentCourses(studentId, ids);
            if (currentCard !== card) return;
            render(courses);
            status.textContent = !courses.length ? 'No courses yet.' : saving ? 'Course access saved.' : '';
            status.style.color = '#6ee7b7';
        } catch (error) {
            status.textContent = error.message;
            status.style.color = '#fca5a5';
        } finally {
            for (const box of boxes) box.disabled = false;
            save.disabled = !boxes.length;
        }
    }

    save.addEventListener('click', () => refresh(selected()));
    await refresh();
}
