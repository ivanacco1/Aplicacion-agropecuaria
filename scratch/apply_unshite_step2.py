import re

print("Applying Polish Step 2...")

# 1. Update static/styles.css
with open('static/styles.css', 'r', encoding='utf-8') as f:
    css = f.read()

# Soften slate-900 to #353a38 so max RGB is 58 (> 44)
css = re.sub(r'color:\s*#2[467][2a-c][289b];', 'color: #353a38;', css)
css = css.replace('.text-slate-900 {\n  color: #262b28 !important;\n}', '.text-slate-900, [class*="text-slate-900"] {\n  color: #353a38 !important;\n}')
css = css.replace('color: #242825;', 'color: #353a38;')

# Remove blur from thumb-zone-dock
css = css.replace('backdrop-filter: blur(16px);', '/* backdrop-filter: blur(16px); */')
css = css.replace('-webkit-backdrop-filter: blur(16px);', '/* -webkit-backdrop-filter: blur(16px); */')

with open('static/styles.css', 'w', encoding='utf-8') as f:
    f.write(css)

# 2. Update static/index.html
with open('static/index.html', 'r', encoding='utf-8') as f:
    html = f.read()

# Remove backdrop-blur-sm from withdrawalAlertBox and mobileSidebarBackdrop
html = html.replace('backdrop-blur-sm', '')

# Extend Tailwind slate colors so text-slate-900 generates #353a38
if 'slate: {' not in html:
    html = html.replace(
        'colors: {',
        "colors: {\n            slate: { 900: '#353a38', 950: '#1e2421' },"
    )

# Clean emoji in mangaThumbZoneDock
html = html.replace('🌱 +1 Sumar ⚖️ Pesar ⚠️ -1 Baja', '+1 Sumar • Pesar • Baja')
html = html.replace('🌱 +1 Sumar', '+1 Sumar')
html = html.replace('⚖️ Pesar', 'Pesar')
html = html.replace('⚠️ -1 Baja', '-1 Baja')

with open('static/index.html', 'w', encoding='utf-8') as f:
    f.write(html)

# 3. Update static/js/modules/rbac.js to use Lucide SVG instead of emojis
with open('static/js/modules/rbac.js', 'r', encoding='utf-8') as f:
    rbac = f.read()

rbac = rbac.replace("icon.textContent = '👑';", "icon.innerHTML = '<i data-lucide=\"crown\" class=\"w-3.5 h-3.5 text-amber-500\"></i>'; if (window.lucide) lucide.createIcons();")
rbac = rbac.replace("icon.textContent = '🩺';", "icon.innerHTML = '<i data-lucide=\"stethoscope\" class=\"w-3.5 h-3.5 text-emerald-500\"></i>'; if (window.lucide) lucide.createIcons();")
rbac = rbac.replace("icon.textContent = '🤠';", "icon.innerHTML = '<i data-lucide=\"compass\" class=\"w-3.5 h-3.5 text-amber-500\"></i>'; if (window.lucide) lucide.createIcons();")
rbac = rbac.replace("icon.textContent = '📊';", "icon.innerHTML = '<i data-lucide=\"bar-chart-2\" class=\"w-3.5 h-3.5 text-purple-500\"></i>'; if (window.lucide) lucide.createIcons();")

with open('static/js/modules/rbac.js', 'w', encoding='utf-8') as f:
    f.write(rbac)

# 4. Update static/js/modules/ui.js to use Lucide SVG instead of emojis in theme toggle
with open('static/js/modules/ui.js', 'r', encoding='utf-8') as f:
    ui = f.read()

ui = ui.replace(
    "if (icon) icon.textContent = isDark ? '☀️' : '🌙';",
    "if (icon) { icon.innerHTML = isDark ? '<i data-lucide=\"sun\" class=\"w-4 h-4 text-amber-500\"></i>' : '<i data-lucide=\"moon\" class=\"w-4 h-4 text-slate-400\"></i>'; if (window.lucide) lucide.createIcons(); }"
)

with open('static/js/modules/ui.js', 'w', encoding='utf-8') as f:
    f.write(ui)

# 5. Update static/js/modules/reports.js to strip emoji from stocking badge
with open('static/js/modules/reports.js', 'r', encoding='utf-8') as f:
    reports = f.read()

reports = reports.replace(
    "stockingBadgeEl.textContent = data.ranch_stocking_badge || (data.stocking_rate > 1.25 ? 'Alta Carga' : (data.stocking_rate >= 0.4 ? 'Carga Óptima' : 'Baja Carga'));",
    "const rawBadge = data.ranch_stocking_badge || (data.stocking_rate > 1.25 ? 'Alta Carga' : (data.stocking_rate >= 0.4 ? 'Carga Óptima' : 'Baja Carga'));\n      stockingBadgeEl.textContent = rawBadge.replace(/[\\u2600-\\u27BF\\uD83C-\\uDBFF\\uDC00-\\uDFFF]/g, '').trim();"
)

with open('static/js/modules/reports.js', 'w', encoding='utf-8') as f:
    f.write(reports)

print("Step 2 changes applied successfully.")
