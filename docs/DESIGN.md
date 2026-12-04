# Turathtona Design System — "Starlit Journey"

Learning history is a journey across a desert at night: **every episode passed lights a star**, and finishing a course completes a constellation.

---

## 1. Design Tokens (`static/design/tokens.css`)

| Token | Value | Purpose |
|---|---|---|
| `--sj-indigo-deep` | `#0b1130` | Deep night sky base |
| `--sj-indigo-mid` | `#1b1f5e` | Mid-sky gradient |
| `--sj-dusk-violet` | `#5b3f8c` | Twilight horizon glow |
| `--sj-horizon-amber` | `#f59e0b` | Primary CTA & highlight |
| `--sj-warm-peach` | `#ffb36b` | Primary CTA gradient accent |
| `--sj-star-white` | `#f8fafc` | Primary copy (WCAG AA >= 4.5:1) |
| `--sj-teal` | `#2dd4bf` | Emblem-matched accent & focus rings |
| `--sj-gold` | `#c9a24d` | Rewards & milestones |
| `--sj-emerald` | `#34d399` | Passed / ready states |
| `--sj-radius-md` / `lg` / `xl` | `16px` / `20px` / `24px` | Friendly rounded geometry |

Legacy variables (`--bg-main`, `--bg-card`, `--border`, `--text-main`, `--gold`, `--emerald`) are mapped directly to `--sj-*` tokens so older views inherit the palette without regressions.

---

## 2. Night-Sky Background & Assets (`static/design/night-sky.css` & `night-sky.js`)

- **Pre-blurred background**: `/images/desert-night-bg-1600.webp` sits under a night-indigo gradient overlay (`background-size: cover`). Never render the 512px source sharp at large sizes; use `desert-night-512.webp` only for small thumbnails or cards, and `desert-night-wide-1600.webp` for wide bands.
- **Twinkling starfield**: Pure CSS `box-shadow` dots (zero `<canvas>`), animating `opacity` only.
- **Automatic performance guards**: `night-sky.js` disables stars automatically when `prefers-reduced-motion: reduce`, `navigator.connection.saveData`, or `navigator.hardwareConcurrency <= 4`, and pauses animations whenever `document.hidden` is true.
- **Dune silhouette**: Lightweight inline SVG mounted cleanly at the bottom of `.landing-hero` and `.syllabus-hero-card`.

---

## 3. Base Components (`static/design/components.css`)

- **Cards (`.sj-card`)**: Frosted glass surface (`--sj-surface-card`) with subtle border and `20px` radius. Empty journey/banner containers auto-hide (`:empty` / `[hidden]`).
- **Buttons (`.sj-btn-primary`, `.sj-btn-ghost`, `.sj-btn-danger`)**: `min-height: 44px`, `touch-action: manipulation`, press scale `0.975`.
- **Pills (`.sj-pill`, `.sj-pill-gold`, `.sj-pill-success`)**, **Progress bars (`.sj-progress-track` / `.sj-progress-fill`)**, **Inputs (`.sj-input`)**, **Modals (`.sj-modal`)**, and **Toasts**.
- **Focus & Reduced Motion**: Clear `2px solid var(--sj-teal)` `:focus-visible` outlines and strict `@media (prefers-reduced-motion: reduce)` overrides.

---

## 4. Do / Don't & Adding a New Screen

- **Do**: Put new UI code in small `<300`-line modules under `static/` or `static/design/`; render text with `textContent` only; animate only `transform` and `opacity`; test at `360×800`, `390×844`, `430×932`, and `1366×768`.
- **Don't**: Never use `innerHTML`; never add external CDN scripts or heavy JS libraries; never change reward, grading, watch-credit, or payout rules; never show numeric watch timers to students; keep total new CSS under `40 KB`.
- **Adding a screen**: Load `/design/tokens.css`, `/design/night-sky.css`, `/design/components.css`, and `/design/night-sky.js`, compose with `.sj-card` / `.sj-btn-*` / `.sj-pill`, and register any new static path in `SecurityConfig.java` if outside `/design/**` or `/images/**`.

---

## 5. Feature Modules (Phases D2–D5)

- **Student Home & Catalog (`catalog-home.js`, `catalog-home.css`, `constellation-progress.js`)**: Personalized greeting over `desert-night-wide-1600.webp`, cosmetic levels (`Seeker`, `Traveler`, `Explorer`, `Scholar`, `Sage`), emoji avatar + accent color (`localStorage` `aq_sj_avatar` / `aq_sj_accent`), and rows-of-10 constellation star maps per course.
- **Episode & Quiz (`episode-quiz.js`, `episode-quiz.css`)**: Rounded theater player card, presentation-only one-question-at-a-time quiz flow with clickable progress stars and sticky Previous/Next/Submit bar (never alters form inputs or submit payload), and live `"N / 40 words"` written reflection badge.
- **Admin Polish (`admin-polish.css`, `private-hq/components/admin-polish-ux.js`)**: Calmer dark variant + persisted Dark/Light toggle (`aq_admin_theme`), inline SVG sprite, daily greeting, and plain-SVG activity sparkline.
- **QA & Budgets**: Total CSS across `static/design/*.css` stays well under `40 KB` (~22 KB), `0px` horizontal overflow at `360px`, `>= 44px` mobile tap targets, WCAG AA contrast, zero `innerHTML`, and zero external CDN scripts.
