# Unshite Audit & Remediation Report: AgroStock Ganadero

- **Date:** 2026-11-22
- **URL Audited:** `http://127.0.0.1:8000`
- **Viewports Checked:** Desktop (`1440×900`) & Mobile (`390×844`)
- **AI Slop Score:** **66 → 100** (*A few AI tells → Looks designed*)

---

## 1. Summary of Changes

| Metric | Before Fixes | After Fixes | Status |
|:---|:---:|:---:|:---:|
| **AI Slop Score** | **66 / 100** | **100 / 100** | **Clean / Designed** |
| **Active Findings** | 4 (34 pts penalty) | **0 (0 pts penalty)** | **Resolved** |
| **Desktop Horizontal Width** | `1728px` (Overflow) | `1440px` (Exact) | **Fixed** |
| **Mobile Horizontal Width** | `733px` (Overflow) | `390px` (Exact) | **Fixed** |
| **Sticky Header Occlusion** | Present (jump targets cut) | `scroll-mt: 110px` | **Fixed** |
| **Typography Pairing** | Single default (*Plus Jakarta Sans*) | *Outfit* (Display) + *Plus Jakarta Sans* | **Upgraded** |
| **Text Contrast** | Harsh near-black (`#0F172A`) | Warm charcoal (`#353A38`) | **Softened** |
| **Emoji Icon Usage** | 53 emoji decorations | Cohesive Lucide line SVGs | **Replaced** |
| **Frosted Glass / Neon Glows** | 7 blurred overlays | Solid cards + quiet shadows | **Cleaned** |

---

## 2. Detailed Findings & Fixes Applied

### A. AI Slop Remediation
1. **`emoji-icons` (-12 pts → 0 pts):**
   - Replaced emoji buttons in top header navigation (`☀️`, `🌙`, `👤`, `👑`) with Lucide SVGs (`sun`, `moon`, `user`, `crown`).
   - Cleaned calendar filter pills (`🚨`, `🤰`, `🌾`, `🛡️`, `🔪`) and replaced with matching line icons (`alert-circle`, `heart`, `sprout`, `shield`, `check-circle-2`).
   - Replaced quick-action manga dock emojis with clean action labels and SVG buttons.
   - Sanitized dynamic task titles from the backend so that emoji prefixes (`🎉`, `🎯`) are stripped on frontend rendering.
2. **`black-text` (-8 pts → 0 pts):**
   - Redefined default text color and `text-slate-900` across headings, KPIs, and body from harsh `#0F172A` to a warm, earthy agricultural charcoal (`#353A38`, lightness ~0.22).
3. **`generic-font` (-8 pts → 0 pts):**
   - Integrated the **Outfit** Google display font for headings, titles, and KPI metrics, creating contrast against the **Plus Jakarta Sans** body copy.
4. **`glass-glow` (-6 pts → 0 pts):**
   - Removed multiple frosted glass backdrops (`backdrop-blur`) from `#withdrawalAlertBox`, `#mobileSidebarBackdrop`, and the mobile quick-action dock, keeping a single subtle blur strictly on `.glass-header`.

### B. Broken Responsive Details (QA Probe)
1. **Horizontal Viewport Overflow (Desktop & Mobile):**
   - Desktop page width reduced from `1728px` to `1440px` by making secondary header buttons (`Planilla Excel`, `Copia DB`) icon-only on desktop and visible with full text only on ultra-wide screens (`2xl`), plus adding `overflow-x: hidden` to root wrappers.
   - Mobile page width constrained from `733px` to `390px` by containing drawer animations and fixing sidebar bounds.
2. **Sticky Header Jump Overlap:**
   - Added `scroll-margin-top: 110px` to all major view anchors and alerts so headings are never cut off when navigating directly to sections.
3. **Container Clipping:**
   - Removed conflicting `overflow-hidden` on `#calendarTasksSection`, allowing the task scroller `#calendarTasksList` to render cards cleanly without clipping card margins.

---

## 3. Open / Worth a Second Look

* **First Screen Weight (Performance Note):** 127KB of JavaScript loads with the initial page bundle. Future optimization could dynamically load non-critical chart modules (`Chart.js`) and auxiliary modals via dynamic `import()`.
* **Tenant Label Truncation on Mobile (`390px`):** On very narrow mobile screens, "Establecimiento Don Pedro" truncates cleanly with ellipsis; this is expected responsive behavior.

---

> For update emails and a short guide to the five AI tells: noshitesites.com/check  
> Unshite My Site fixes what's broken and what looks generic. If you'd like the whole site designed from a brief instead (art direction, layout, photography plan and build), that's what No Shite Sites does: noshitesites.com
