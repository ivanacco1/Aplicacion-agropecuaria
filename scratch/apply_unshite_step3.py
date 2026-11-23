import re

print("Applying Polish Step 3...")

# 1. Update static/index.html
with open('static/index.html', 'r', encoding='utf-8') as f:
    html = f.read()

html = html.replace('>🌾 Pastoreo y Descanso<', '><i data-lucide="sprout" class="w-3.5 h-3.5 mr-1 inline"></i> Pastoreo y Descanso<')
html = html.replace('>🌾 Demanda<', '><i data-lucide="leaf" class="w-3.5 h-3.5 mr-1 inline text-amber-500"></i> Demanda<')
html = html.replace('<span>🌾</span>', '<span><i data-lucide="sprout" class="w-4 h-4 inline"></i></span>')
html = html.replace('<span class="text-2xl">🌾</span>', '<span class="text-2xl inline-flex items-center"><i data-lucide="sprout" class="w-6 h-6 text-emerald-400"></i></span>')

with open('static/index.html', 'w', encoding='utf-8') as f:
    f.write(html)

# 2. Update static/js/modules/economics.js
with open('static/js/modules/economics.js', 'r', encoding='utf-8') as f:
    econ = f.read()

econ = econ.replace(
    "badgeEl.textContent = `🎯 ${data.total_ready_for_slaughter} Faena Inmediata`;",
    "badgeEl.innerHTML = `<i data-lucide=\"check-circle-2\" class=\"w-3 h-3 mr-1 inline\"></i>${data.total_ready_for_slaughter} Faena Inmediata`; if (window.lucide) lucide.createIcons();"
)
econ = econ.replace(
    "badgeEl.textContent = `🌱 En Engorde (~${data.average_days_to_finish}d)`;",
    "badgeEl.innerHTML = `<i data-lucide=\"sprout\" class=\"w-3 h-3 mr-1 inline\"></i>En Engorde (~${data.average_days_to_finish}d)`; if (window.lucide) lucide.createIcons();"
)

with open('static/js/modules/economics.js', 'w', encoding='utf-8') as f:
    f.write(econ)

# 3. Update static/js/modules/paddocks.js
with open('static/js/modules/paddocks.js', 'r', encoding='utf-8') as f:
    pad = f.read()

pad = pad.replace(
    "'urgente': '<span class=\"bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase\">🚨 Urgente</span>',",
    "'urgente': '<span class=\"bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 text-[10px] font-bold px-2 py-0.5 rounded-full uppercase inline-flex items-center gap-1\"><i data-lucide=\"alert-circle\" class=\"w-3 h-3 text-rose-500\"></i> Urgente</span>',"
)

pad = pad.replace(
    """    const icon = {
      'parto': '🤰',
      'pastoreo': '🌾',
      'potrero_listo': '🌿',
      'carencia': '🛡️',
      'faena': '🔪'
    }[t.category] || '📌';""",
    """    const icon = {
      'parto': '<i data-lucide=\"heart\" class=\"w-4 h-4 text-rose-500\"></i>',
      'pastoreo': '<i data-lucide=\"sprout\" class=\"w-4 h-4 text-emerald-600\"></i>',
      'potrero_listo': '<i data-lucide=\"leaf\" class=\"w-4 h-4 text-green-600\"></i>',
      'carencia': '<i data-lucide=\"shield\" class=\"w-4 h-4 text-amber-500\"></i>',
      'faena': '<i data-lucide=\"check-circle-2\" class=\"w-4 h-4 text-blue-600\"></i>'
    }[t.category] || '<i data-lucide=\"check\" class=\"w-4 h-4 text-slate-500\"></i>';"""
)

pad = pad.replace(
    """  container.innerHTML = filtered.map(t => {""",
    """  // render calendar tasks
  setTimeout(() => { if (window.lucide) lucide.createIcons(); }, 50);
  container.innerHTML = filtered.map(t => {"""
)

with open('static/js/modules/paddocks.js', 'w', encoding='utf-8') as f:
    f.write(pad)

print("Step 3 applied successfully.")
