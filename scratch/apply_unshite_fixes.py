import re

print("Applying Unshite fixes to styles.css...")
with open(r'static/styles.css', 'r', encoding='utf-8') as f:
    css = f.read()

# 1. Update font import with Outfit
css = re.sub(
    r"@import url\('https://fonts\.googleapis\.com/css2\?family=Plus\+Jakarta\+Sans[^']*'\);",
    "@import url('https://fonts.googleapis.com/css2?family=Outfit:wght@500;600;700;800;900&family=Plus+Jakarta+Sans:ital,wght@0,300;0,400;0,500;0,600;0,700;1,400&family=JetBrains+Mono:wght@400;500;600;700&display=swap');",
    css
)

# 2. Add --font-display and warm charcoal
if '--font-display:' not in css:
    css = css.replace(
        "--font-sans: 'Plus Jakarta Sans', system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;",
        "--font-sans: 'Plus Jakarta Sans', system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;\n  --font-display: 'Outfit', 'Plus Jakarta Sans', system-ui, sans-serif;\n  --color-charcoal: #272c29;"
    )

# 3. Add global fixes at top of BASE & RESET
base_patch = """/* ==================== BASE & RESET ==================== */
html, body {
  overflow-x: hidden !important;
  max-width: 100vw !important;
}

h1, h2, h3, h4, .font-display {
  font-family: var(--font-display);
  color: #242825;
  letter-spacing: -0.015em;
}

.text-slate-900 {
  color: #262b28 !important;
}

.hidden {
  display: none !important;
}

section[id], div[id^="view-"], #withdrawalAlertBox, #calendarTasksSection {
  scroll-margin-top: 110px !important;
}
"""
css = css.replace("/* ==================== BASE & RESET ==================== */", base_patch)

# 4. Soften body color
css = re.sub(r'color:\s*#0f172a;', 'color: #272c29;', css)

# 5. Fix glass-panel and modal-backdrop blur
css = re.sub(
    r'\.glass-panel\s*\{[^}]*\}',
    '''.glass-panel {
  background: #ffffff;
  border: 1px solid rgba(226, 232, 240, 0.9);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.05);
}''',
    css
)
css = re.sub(
    r'\.dark \.glass-panel\s*\{[^}]*\}',
    '''.dark .glass-panel {
  background: #1e293b;
  border: 1px solid rgba(51, 65, 85, 0.8);
}''',
    css
)
css = re.sub(
    r'\.modal-backdrop\s*\{[^}]*\}',
    '''.modal-backdrop {
  background-color: rgba(15, 23, 42, 0.75);
  transition: opacity 0.25s ease-out;
}''',
    css
)

with open(r'static/styles.css', 'w', encoding='utf-8') as f:
    f.write(css)

print("styles.css updated successfully.")

print("Applying Unshite fixes to index.html...")
with open(r'static/index.html', 'r', encoding='utf-8') as f:
    html = f.read()

# 1. Update font link
html = re.sub(
    r'<link href="https://fonts\.googleapis\.com/css2\?family=Plus\+Jakarta\+Sans[^"]*" rel="stylesheet">',
    '<link href="https://fonts.googleapis.com/css2?family=Outfit:wght@500;600;700;800;900&family=Plus+Jakarta+Sans:ital,wght@0,300;0,400;0,500;0,600;0,700;1,400&family=JetBrains+Mono:wght@400;500;600;700&display=swap" rel="stylesheet">',
    html
)

# 2. Add display font to tailwind config
if "'Outfit'" not in html:
    html = html.replace(
        "sans: ['\"Plus Jakarta Sans\"', 'system-ui', '-apple-system', 'sans-serif'],",
        "sans: ['\"Plus Jakarta Sans\"', 'system-ui', '-apple-system', 'sans-serif'],\n            display: ['\"Outfit\"', '\"Plus Jakarta Sans\"', 'system-ui', 'sans-serif'],"
    )

# 3. Add overflow-x-hidden on body and html
html = html.replace('class="min-h-full"', 'class="min-h-full overflow-x-hidden"')
html = html.replace(
    'class="min-h-screen text-slate-900 dark:text-slate-100 antialiased font-sans select-none sm:select-auto"',
    'class="min-h-screen text-slate-900 dark:text-slate-100 antialiased font-sans select-none sm:select-auto overflow-x-hidden"'
)

# 4. Header action group overflow fixes
html = html.replace(
    '<span class="text-xs font-bold hidden md:inline">Planilla Excel</span>',
    '<span class="text-xs font-bold hidden 2xl:inline">Planilla Excel</span>'
)
html = html.replace(
    '<span class="text-xs font-bold hidden md:inline">Copia DB</span>',
    '<span class="text-xs font-bold hidden 2xl:inline">Copia DB</span>'
)
html = html.replace(
    '<div class="flex-1 max-w-xs mx-4 hidden md:block">',
    '<div class="flex-1 max-w-[220px] mx-2 hidden xl:block">'
)
html = html.replace(
    '<div class="hidden lg:flex flex-col text-left">',
    '<div class="hidden 2xl:flex flex-col text-left">'
)

# 5. Replace emoji icons in header & navbar
html = html.replace(
    '<span class="text-sm">☀️</span>',
    '<i data-lucide="sun" class="w-4 h-4 text-amber-500"></i>'
)
html = html.replace(
    '<span id="themeToggleIcon" class="text-sm">🌙</span>',
    '<span id="themeToggleIcon" class="inline-flex items-center"><i data-lucide="moon" class="w-4 h-4 text-slate-400"></i></span>'
)
html = html.replace(
    '<span id="navUserAvatar">👤</span>',
    '<span id="navUserAvatar" class="inline-flex items-center justify-center"><i data-lucide="user" class="w-3.5 h-3.5 text-white"></i></span>'
)
html = html.replace(
    '<span id="roleBadgeIcon">👑</span>',
    '<span id="roleBadgeIcon" class="inline-flex items-center"><i data-lucide="crown" class="w-3.5 h-3.5 text-amber-500"></i></span>'
)
html = html.replace('<span>👑 OWNER (Dueño Total)</span>', '<span><i data-lucide="crown" class="w-3.5 h-3.5 text-amber-500 inline mr-1"></i> OWNER (Dueño Total)</span>')
html = html.replace('<span>🩺 VET (Veterinario)</span>', '<span><i data-lucide="stethoscope" class="w-3.5 h-3.5 text-emerald-500 inline mr-1"></i> VET (Veterinario)</span>')
html = html.replace('<span>🤠 FOREMAN (Capataz)</span>', '<span><i data-lucide="compass" class="w-3.5 h-3.5 text-amber-500 inline mr-1"></i> FOREMAN (Capataz)</span>')
html = html.replace('<span>📊 VIEWER (Inversor)</span>', '<span><i data-lucide="bar-chart-2" class="w-3.5 h-3.5 text-purple-500 inline mr-1"></i> VIEWER (Inversor)</span>')
html = html.replace('<span>🌾 Don Pedro (Principal)</span>', '<span><i data-lucide="sprout" class="w-4 h-4 text-emerald-600 inline mr-1"></i> Don Pedro (Principal)</span>')
html = html.replace('<span>🐂 Cabaña Los Ombúes</span>', '<span><i data-lucide="shield" class="w-4 h-4 text-slate-500 inline mr-1"></i> Cabaña Los Ombúes</span>')

# 6. Withdrawal Alert Box
html = html.replace(
    '<h3 class="text-base sm:text-lg font-extrabold text-rose-900 dark:text-rose-200 tracking-tight">⚠️ Período de Carencia Farmacológica Activo (SENASA)</h3>',
    '<h3 class="text-base sm:text-lg font-extrabold text-rose-900 dark:text-rose-200 tracking-tight flex items-center gap-2"><i data-lucide="alert-triangle" class="w-5 h-5 text-rose-600 inline"></i><span>Período de Carencia Farmacológica Activo (SENASA)</span></h3>'
)
html = html.replace('backdrop-blur-md', '')

# 7. Calendar Tasks Section & Pills
html = html.replace(
    '<div id="calendarTasksSection" class="bg-white dark:bg-slate-900 rounded-2xl shadow-sm border border-slate-200/80 dark:border-slate-800/80 overflow-hidden agro-card">',
    '<div id="calendarTasksSection" class="bg-white dark:bg-slate-900 rounded-2xl shadow-sm border border-slate-200/80 dark:border-slate-800/80 agro-card">'
)
html = html.replace(
    '<div class="bg-slate-800 dark:bg-slate-700 text-slate-200 border border-slate-700 p-2.5 rounded-xl font-bold text-lg">\n              📅\n            </div>',
    '<div class="bg-slate-800 dark:bg-slate-700 text-slate-200 border border-slate-700 p-2.5 rounded-xl font-bold text-lg inline-flex items-center justify-center">\n              <i data-lucide="calendar" class="w-5 h-5 text-slate-200"></i>\n            </div>'
)
html = html.replace('<span>🚨</span>', '<i data-lucide="alert-circle" class="w-3.5 h-3.5 text-rose-400"></i>')
html = html.replace('>🚨 Urgentes<', '><i data-lucide="alert-circle" class="w-3.5 h-3.5 mr-1 inline"></i> Urgentes<')
html = html.replace('>🤰 Partos Próximos<', '><i data-lucide="heart" class="w-3.5 h-3.5 mr-1 inline"></i> Partos Próximos<')
html = html.replace('>🌾 Pastoreo<', '><i data-lucide="sprout" class="w-3.5 h-3.5 mr-1 inline"></i> Pastoreo<')
html = html.replace('>🛡️ Carencias Sanitarias<', '><i data-lucide="shield" class="w-3.5 h-3.5 mr-1 inline"></i> Carencias Sanitarias<')
html = html.replace('>🔪 Faenas<', '><i data-lucide="check-circle-2" class="w-3.5 h-3.5 mr-1 inline"></i> Faenas<')

# 8. Croquis & Gráficos Cards
html = html.replace(
    '<div class="p-2.5 bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 rounded-xl text-xl border border-slate-200 dark:border-slate-700">\n                🗺️\n              </div>',
    '<div class="p-2.5 bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 rounded-xl text-xl border border-slate-200 dark:border-slate-700 inline-flex items-center justify-center">\n                <i data-lucide="map" class="w-5 h-5 text-slate-700 dark:text-slate-300"></i>\n              </div>'
)
html = html.replace(
    '<div class="p-2.5 bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 rounded-xl text-xl border border-slate-200 dark:border-slate-700">\n                📊\n              </div>',
    '<div class="p-2.5 bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 rounded-xl text-xl border border-slate-200 dark:border-slate-700 inline-flex items-center justify-center">\n                <i data-lucide="pie-chart" class="w-5 h-5 text-slate-700 dark:text-slate-300"></i>\n              </div>'
)

# 9. KPI Dashboard Cards (lines 750-785)
html = html.replace('>🎯 Listos para Faena<', '><i data-lucide="check-circle" class="w-3.5 h-3.5 mr-1 inline text-emerald-500"></i> Listos para Faena<')
html = html.replace('>🌱 En Engorde Activo<', '><i data-lucide="sprout" class="w-3.5 h-3.5 mr-1 inline text-blue-500"></i> En Engorde Activo<')
html = html.replace('>🌾 Demanda Forraje<', '><i data-lucide="leaf" class="w-3.5 h-3.5 mr-1 inline text-amber-500"></i> Demanda Forraje<')
html = html.replace('>🚨 Desvíos Clínicos<', '><i data-lucide="alert-triangle" class="w-3.5 h-3.5 mr-1 inline text-rose-500"></i> Desvíos Clínicos<')

# 10. Manga Dock
html = html.replace('🌱 +1 Sumar', '<i data-lucide="plus-circle" class="w-4 h-4 mr-1 inline"></i> +1 Sumar')
html = html.replace('⚖️ Pesar', '<i data-lucide="scale" class="w-4 h-4 mr-1 inline"></i> Pesar')
html = html.replace('⚠️ -1 Baja', '<i data-lucide="minus-circle" class="w-4 h-4 mr-1 inline"></i> -1 Baja')

# 11. Login Modal cleanups
html = html.replace('<div class="font-extrabold text-xs text-blue-700 dark:text-blue-300">👑 Dueño</div>', '<div class="font-extrabold text-xs text-blue-700 dark:text-blue-300 flex items-center gap-1"><i data-lucide="crown" class="w-3.5 h-3.5"></i> Dueño</div>')
html = html.replace('<div class="font-extrabold text-xs text-emerald-700 dark:text-emerald-300">🩺 Veterinaria</div>', '<div class="font-extrabold text-xs text-emerald-700 dark:text-emerald-300 flex items-center gap-1"><i data-lucide="stethoscope" class="w-3.5 h-3.5"></i> Veterinaria</div>')
html = html.replace('<div class="font-extrabold text-xs text-amber-700 dark:text-amber-300">🤠 Capataz</div>', '<div class="font-extrabold text-xs text-amber-700 dark:text-amber-300 flex items-center gap-1"><i data-lucide="compass" class="w-3.5 h-3.5"></i> Capataz</div>')
html = html.replace('<div class="font-extrabold text-xs text-purple-700 dark:text-purple-300">📊 Inversor</div>', '<div class="font-extrabold text-xs text-purple-700 dark:text-purple-300 flex items-center gap-1"><i data-lucide="bar-chart-2" class="w-3.5 h-3.5"></i> Inversor</div>')
html = html.replace('🛡️ Protegido contra ataques de fuerza bruta', 'Protegido contra ataques de fuerza bruta')
html = html.replace('<span class="text-3xl">⚙️</span>', '<i data-lucide="settings" class="w-8 h-8 text-emerald-600"></i>')
html = html.replace('<span>👥</span> Equipo y Cuentas', '<span><i data-lucide="users" class="w-5 h-5 text-emerald-600 inline mr-1"></i></span> Equipo y Cuentas')

# 12. Ensure lucide.createIcons() runs after load
if 'window.addEventListener("DOMContentLoaded", () => { if (window.lucide) lucide.createIcons(); });' not in html:
    html = html.replace(
        '</body>',
        '<script>window.addEventListener("DOMContentLoaded", () => { if (window.lucide) lucide.createIcons(); });</script>\n</body>'
    )

with open(r'static/index.html', 'w', encoding='utf-8') as f:
    f.write(html)

print("index.html updated successfully.")
