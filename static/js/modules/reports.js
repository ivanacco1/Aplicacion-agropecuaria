// AgroStock Ganadero - Módulo de Reportes, KPIs, Dashboard, Gráficos y Ajustes de Establecimiento
import { state } from '../state.js';
import { dashboardApi, reportsApi } from '../api.js';
import { showToast, closeModal, animateCountUp } from '../utils/helpers.js';
import { renderPaddockCroquis, renderCalendarTasks } from './paddocks.js';

const DISMISSED_ALERTS_KEY = 'agrostock_dismissed_alerts';
const latestAlertSignatures = {};

function getDismissedAlerts() {
  try {
    return JSON.parse(sessionStorage.getItem(DISMISSED_ALERTS_KEY) || '{}');
  } catch {
    return {};
  }
}

function saveDismissedAlerts(map) {
  try {
    sessionStorage.setItem(DISMISSED_ALERTS_KEY, JSON.stringify(map));
  } catch {
    // Ignore storage errors in restricted environments
  }
}

export function dismissDashboardAlert(alertKey) {
  const boxId = alertKey === 'withdrawal' ? 'withdrawalAlertBox' : 'sanitaryScheduleAlertBox';
  const box = document.getElementById(boxId);
  if (box) box.classList.add('hidden');

  const dismissed = getDismissedAlerts();
  dismissed[alertKey] = latestAlertSignatures[alertKey] || 'dismissed';
  saveDismissedAlerts(dismissed);
}

export async function loadSummary() {
  try {
    const data = await dashboardApi.getSummary();
    if (!data) return;
    state.summary = data;

    animateCountUp(document.getElementById('kpiTotalHeads'), data.total_heads);
    animateCountUp(document.getElementById('kpiTotalPaddocks'), data.total_paddocks);

    const kpiHa = document.getElementById('kpiHectares');
    if (kpiHa) kpiHa.textContent = `${data.total_hectares} ha totales`;

    const kpiStocking = document.getElementById('kpiStockingRate');
    if (kpiStocking) {
      kpiStocking.textContent = (data.ranch_avg_ev_ha !== undefined ? data.ranch_avg_ev_ha.toFixed(2) : data.stocking_rate);
    }

    const stockingBadgeEl = document.getElementById('kpiStockingBadge');
    if (stockingBadgeEl) {
      const rawBadge = data.ranch_stocking_badge || (data.stocking_rate > 1.25 ? 'Alta Carga' : (data.stocking_rate >= 0.4 ? 'Carga Óptima' : 'Baja Carga'));
      stockingBadgeEl.textContent = rawBadge.replace(/[\u2600-\u27BF\uD83C-\uDBFF\uDC00-\uDFFF]/g, '').trim();
    }

    const kpiCrit = document.getElementById('kpiCriticalSupplies');
    if (kpiCrit) kpiCrit.textContent = (data.critical_supplies || []).length;

    const gTotalHeads = document.getElementById('graficosKpiTotalHeads');
    const gStocking = document.getElementById('graficosKpiStocking');
    const gHerdGdp = document.getElementById('graficosKpiHerdGdp');
    const gPaddocks = document.getElementById('graficosKpiPaddocks');
    if (gTotalHeads) gTotalHeads.textContent = (data.total_heads || 0).toLocaleString('es-AR');
    if (gStocking) gStocking.textContent = data.stocking_rate;
    if (gHerdGdp) gHerdGdp.textContent = data.herd_gdp_text || '+0.51 kg/d';
    if (gPaddocks) gPaddocks.textContent = data.total_paddocks;

    const herdGdpEl = document.getElementById('kpiHerdGdp');
    const herdGdpDescEl = document.getElementById('kpiHerdGdpDesc');
    const caravanasGdpVal = document.getElementById('caravanasHerdGdpVal');

    if (herdGdpEl) herdGdpEl.textContent = data.herd_gdp_text || '+0.51 kg/d';
    if (caravanasGdpVal) caravanasGdpVal.textContent = data.herd_gdp_text || '+0.51 kg/d';
    if (herdGdpDescEl) {
      if (data.herd_avg_gdp >= 0.8) {
        herdGdpDescEl.textContent = 'Régimen Excelente';
      } else if (data.herd_avg_gdp >= 0.4) {
        herdGdpDescEl.textContent = 'Régimen Óptimo';
      } else if (data.herd_avg_gdp >= 0) {
        herdGdpDescEl.textContent = 'Mantenimiento';
      } else {
        herdGdpDescEl.textContent = 'Alerta Pérdida';
      }
      herdGdpDescEl.className = 'text-xs text-slate-600 dark:text-slate-400 font-medium bg-slate-100 dark:bg-slate-800/80 px-2 py-0.5 rounded-lg w-max border border-slate-200/60 dark:border-slate-700/60';
    }

    // Alerta de Carencia Sanitaria
    const alertBox = document.getElementById('withdrawalAlertBox');
    const alertList = document.getElementById('withdrawalAlertList');
    if (alertBox && alertList) {
      if (data.active_withdrawals && data.active_withdrawals.length > 0) {
        const sig = data.active_withdrawals
          .map(w => `${w.batch_name}|${w.medicine_name}|${w.withdrawal_end_date}`)
          .sort()
          .join(';');
        latestAlertSignatures.withdrawal = sig;
        const dismissed = getDismissedAlerts();
        if (dismissed.withdrawal === sig) {
          alertBox.classList.add('hidden');
        } else {
          alertBox.classList.remove('hidden');
        }
        alertList.innerHTML = data.active_withdrawals.map(w => `
          <div class="bg-white p-3 rounded-md border border-rose-300 flex flex-col sm:flex-row justify-between sm:items-center gap-2">
            <div>
              <span class="font-black text-rose-900 text-base">${w.batch_name}</span>
              <span class="text-xs text-slate-500 font-semibold block">En ${w.paddock_name} | Medicamento: <strong>${w.medicine_name}</strong></span>
            </div>
            <div class="flex items-center space-x-2">
              <span class="bg-rose-600 text-white text-xs sm:text-sm font-black px-3 py-1 rounded whitespace-nowrap">
                Faltan ${w.days_left} días de espera
              </span>
              <span class="text-xs text-rose-700 font-bold hidden sm:inline">(Hasta el ${w.withdrawal_end_date})</span>
            </div>
          </div>
        `).join('');
      } else {
        alertBox.classList.add('hidden');
      }
    }

    // Alerta de Calendario Sanitario Preventivo
    const schedBox = document.getElementById('sanitaryScheduleAlertBox');
    const schedSummary = document.getElementById('sanitaryScheduleAlertSummary');
    const schedList = document.getElementById('sanitaryScheduleAlertList');
    if (schedBox && schedSummary && schedList) {
      const overdue = data.overdue_campaigns_count || 0;
      const upcoming = data.upcoming_campaigns_count || 0;
      if (overdue > 0 || upcoming > 0) {
        const alerts = data.sanitary_alerts || [];
        const sig = `${overdue}:${upcoming}:${alerts.map(a => `${a.name}|${a.scheduled_date}|${a.computed_status}`).join(';')}`;
        latestAlertSignatures.sanitarySchedule = sig;
        const dismissed = getDismissedAlerts();
        if (dismissed.sanitarySchedule === sig) {
          schedBox.classList.add('hidden');
        } else {
          schedBox.classList.remove('hidden');
        }
        schedSummary.textContent = `${overdue} campaña(s) vencida(s) y ${upcoming} próxima(s) en los siguientes 15 días.`;
        schedList.innerHTML = (data.sanitary_alerts || []).slice(0, 4).map(a => `
          <span class="inline-flex items-center gap-1.5 text-xs font-bold px-2.5 py-1 rounded-lg border ${
            a.computed_status === 'vencida'
              ? 'bg-rose-100 border-rose-300 text-rose-900'
              : 'bg-white border-amber-300 text-amber-900'
          }">
            <i data-lucide="${a.computed_status === 'vencida' ? 'alert-triangle' : 'calendar'}" class="w-3.5 h-3.5 shrink-0"></i>
            <span>${a.name} (${a.scheduled_date})</span>
          </span>
        `).join('');
        if (window.lucide) window.lucide.createIcons({ nodes: [schedList] });
      } else {
        schedBox.classList.add('hidden');
      }
    }

    // Tareas semanales y semáforo
    if (data.calendar_tasks) {
      renderCalendarTasks(data.calendar_tasks);
    }

    // Barra de pastoreo rotativo
    if (data.rotation_summary) {
      const optEl = document.getElementById('rotationStatOptimo');
      const alertEl = document.getElementById('rotationStatAlert');
      const restEl = document.getElementById('rotationStatResting');
      const recovEl = document.getElementById('rotationStatRecovered');
      if (optEl) optEl.textContent = Math.max(0, data.rotation_summary.occupied_count - data.rotation_summary.overgrazing_alerts);
      if (alertEl) alertEl.textContent = data.rotation_summary.overgrazing_alerts;
      if (restEl) restEl.textContent = data.rotation_summary.resting_count;
      if (recovEl) recovEl.textContent = data.rotation_summary.recovered_count;
    }

    // Croquis visual 2D
    if (data.paddocks) {
      renderPaddockCroquis(data.paddocks);
    }

    // Grilla tradicional de Potreros
    const paddocksGrid = document.getElementById('paddocksGrid');
    if (paddocksGrid && data.paddocks) {
      paddocksGrid.innerHTML = data.paddocks.map(p => {
        const isOccupied = p.total_heads > 0;
        const rotationBadgeClass = {
          'optimo': 'rotation-badge-optimo',
          'atencion': 'rotation-badge-atencion',
          'sobrepastoreo': 'rotation-badge-sobrepastoreo',
          'descanso': 'rotation-badge-descanso',
          'recuperado': 'rotation-badge-recuperado'
        }[p.rotation_level] || 'bg-slate-100 text-slate-700';

        const stockingBadgeClass = {
          'optimo': 'bg-emerald-100 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-300 font-bold',
          'baja_carga': 'bg-amber-100 text-amber-800 dark:bg-amber-500/20 dark:text-amber-300 font-bold',
          'sobrepastoreo': 'bg-rose-100 text-rose-800 dark:bg-rose-500/20 dark:text-rose-300 font-black',
          'descanso': 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300 font-semibold'
        }[p.stocking_level] || 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300';

        const breakdown = Array.isArray(p.categories_breakdown) ? p.categories_breakdown : [];
        const breakdownHtml = breakdown.length > 0
          ? `<div class="flex flex-wrap gap-1 mb-2">${breakdown.map(c => `<span class="px-2 py-0.5 rounded text-[10px] font-extrabold bg-emerald-500/10 text-emerald-800 dark:text-emerald-300 border border-emerald-500/20">${escapeHtml(c.category_name)}: ${c.heads}</span>`).join('')}</div>`
          : '';

        return `
          <div class="bg-white p-4 sm:p-5 rounded-lg shadow-sm border-2 border-slate-200 flex flex-col justify-between agro-card">
            <div>
              <div class="flex justify-between items-start mb-1">
                <h4 class="font-black text-slate-900 dark:text-white text-base sm:text-lg">${p.name}</h4>
                <span class="text-xs font-black px-2.5 py-1 rounded ${isOccupied ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-300' : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'}">
                  ${isOccupied ? 'Ocupado' : 'Libre'}
                </span>
              </div>
              <div class="flex justify-between items-center text-xs font-bold text-slate-500 mb-2">
                <span>${p.hectares} Hectáreas</span>
                <span>Biomasa: ${Math.round(p.total_weight_kg || 0).toLocaleString('es-AR')} kg</span>
              </div>
              ${breakdownHtml}

              <div class="mb-2 p-2 rounded-md border border-slate-100 bg-slate-50 flex items-center justify-between text-xs">
                <span class="font-bold text-slate-600">Carga Pastoreo:</span>
                <span class="text-xs font-black px-2 py-0.5 rounded-lg ${stockingBadgeClass}">
                  ${p.stocking_badge || (p.stocking_ev_ha ? p.stocking_ev_ha + ' EV/ha' : '0.00 EV/ha')}
                </span>
              </div>

              <div class="mb-3">
                <span class="text-xs font-black px-2.5 py-1 rounded-lg ${rotationBadgeClass} inline-block w-full text-center shadow-xs">
                  ${p.rotation_badge || ''}
                </span>
                <p class="text-[11px] text-slate-500 font-medium mt-1 text-center">${p.stocking_desc || p.rotation_desc || ''}</p>
              </div>
            </div>

            <div>
              <div class="border-t-2 border-slate-100 pt-3 flex justify-between items-center">
                <div>
                  <span class="text-xs font-bold text-slate-500 block uppercase">Hacienda:</span>
                  <span class="text-2xl font-black text-slate-900">${p.total_heads} <span class="text-xs font-bold text-slate-500">cab</span></span>
                </div>
                <div class="text-right">
                  <span class="text-xs font-bold text-slate-500 block uppercase">Capacidad:</span>
                  <span class="text-sm font-black text-slate-800">
                    ${p.total_ev || 0} <span class="text-xs font-normal text-slate-500">EV Totales</span>
                  </span>
                </div>
              </div>

              <button onclick="window.openMovePaddockFor('${p.id}')" class="mt-3 w-full py-2 bg-slate-100 hover:bg-emerald-50 hover:text-emerald-900 hover:border-emerald-300 text-slate-700 text-xs font-black rounded-xl border border-slate-200 transition active:scale-95 flex items-center justify-center space-x-1.5">
                <span>🔄</span>
                <span>${isOccupied ? 'Mudar / Rotar Hacienda' : 'Ingresar Hacienda Aquí'}</span>
              </button>
            </div>
          </div>
        `;
      }).join('');
    }

    // Lista de categorías
    const catList = document.getElementById('categoriesList');
    if (catList && data.categories) {
      catList.innerHTML = data.categories.map(c => `
        <div class="bg-slate-50 p-3 rounded-md border-2 border-slate-100 text-center">
          <span class="text-xs font-bold text-slate-600 block truncate">${c.name}</span>
          <span class="text-2xl font-black text-slate-900">${c.heads}</span>
        </div>
      `).join('');
    }

    renderDashboardCharts(data);
  } catch (err) {
    console.error('Error al cargar resumen:', err);
  }
}

export async function loadHistory() {
  try {
    const history = await dashboardApi.getHistory();
    const timeline = document.getElementById('historyTimeline');
    if (!timeline) return;

    if (!history || history.length === 0) {
      timeline.innerHTML = `<p class="text-xs text-slate-400 font-bold text-center py-4">No hay movimientos registrados.</p>`;
      return;
    }

    timeline.innerHTML = history.map(h => {
      let color = 'bg-slate-100 text-slate-700';
      let label = h.movement_type;
      let emoji = '📌';

      if (h.movement_type === 'nacimiento') { color = 'bg-emerald-100 text-emerald-900'; label = 'NACIMIENTO / ENTRADA'; emoji = '🌱'; }
      else if (h.movement_type === 'muerte') { color = 'bg-rose-100 text-rose-900'; label = 'BAJA / MUERTE'; emoji = '⚠️'; }
      else if (h.movement_type === 'traslado_potrero') { color = 'bg-blue-100 text-blue-900'; label = 'MUDANZA DE POTRERO'; emoji = '🚚'; }
      else if (h.movement_type === 'venta') { color = 'bg-purple-100 text-purple-900'; label = 'VENTA'; emoji = '💰'; }

      return `
        <div class="p-3 bg-white rounded-xl border border-slate-200 flex items-start space-x-3 text-xs sm:text-sm">
          <span class="text-2xl">${emoji}</span>
          <div class="flex-1">
            <div class="flex justify-between items-baseline">
              <span class="font-black text-slate-900">${h.batch_name}</span>
              <span class="text-slate-400 font-bold text-xs">${h.movement_date}</span>
            </div>
            <p class="text-slate-700 mt-0.5 font-medium">
              <span class="px-2 py-0.5 rounded font-black text-xs ${color}">${label}</span>
              <strong>${h.quantity > 0 ? '+' : ''}${h.quantity} cabezas</strong>.
              ${h.cause_reason ? `<span class="text-rose-700 font-bold">[Causa: ${h.cause_reason}]</span>` : ''}
              ${h.origin_paddock && h.destination_paddock ? `(De ${h.origin_paddock} a ${h.destination_paddock})` : ''}
              ${h.notes ? ` - ${h.notes}` : ''}
            </p>
          </div>
        </div>
      `;
    }).join('');
  } catch (err) {
    console.error('Error al cargar historial:', err);
  }
}

export function renderDashboardCharts(summary) {
  if (typeof Chart === 'undefined' || !summary) return;

  const isDark = state.theme === 'dark';
  const textColor = isDark ? '#e2e8f0' : '#1e293b';
  const gridColor = isDark ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.06)';

  // 1. Gráfico de Torta / Donut: Categorías de Hacienda
  const catCanvas = document.getElementById('dashboardCategoryChart');
  if (catCanvas && summary.categories && summary.categories.length > 0) {
    if (state.dashboardCategoryChart) {
      state.dashboardCategoryChart.destroy();
      state.dashboardCategoryChart = null;
    }

    const labels = summary.categories.map(c => c.name);
    const dataValues = summary.categories.map(c => c.heads);
    const colors = [
      '#10b981', '#3b82f6', '#f59e0b', '#8b5cf6', '#ec4899', '#06b6d4', '#64748b'
    ];

    state.dashboardCategoryChart = new Chart(catCanvas, {
      type: 'doughnut',
      data: {
        labels: labels,
        datasets: [{
          data: dataValues,
          backgroundColor: colors.slice(0, labels.length),
          borderColor: isDark ? '#1e293b' : '#ffffff',
          borderWidth: 2,
          hoverOffset: 6
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: {
            position: 'right',
            labels: {
              boxWidth: 12,
              font: { size: 11, weight: 'bold' },
              color: textColor
            }
          },
          tooltip: {
            callbacks: {
              label: function(ctx) {
                const total = ctx.dataset.data.reduce((a, b) => a + b, 0);
                const val = ctx.raw || 0;
                const pct = total > 0 ? Math.round((val / total) * 100) : 0;
                return ` ${ctx.label}: ${val} cab (${pct}%)`;
              }
            }
          }
        },
        cutout: '62%'
      }
    });

    const badge = document.getElementById('chartCategoriesTotalBadge');
    if (badge) badge.textContent = `${summary.total_heads || 0} cabezas`;
  }

  // 2. Gráfico de Barras: Carga y Stocking por Potrero
  const stockCanvas = document.getElementById('dashboardStockingChart');
  if (stockCanvas && summary.paddocks && summary.paddocks.length > 0) {
    if (state.dashboardStockingChart) {
      state.dashboardStockingChart.destroy();
      state.dashboardStockingChart = null;
    }

    const pLabels = summary.paddocks.map(p => p.name);
    const rates = summary.paddocks.map(p => p.stocking_rate || 0);
    const heads = summary.paddocks.map(p => p.total_heads || 0);
    const barColors = summary.paddocks.map(p => {
      if (p.rotation_level === 'sobrepastoreo') return '#f43f5e';
      if (p.rotation_level === 'atencion') return '#f59e0b';
      if (p.rotation_level === 'descanso') return '#0284c7';
      if (p.rotation_level === 'recuperado') return '#10b981';
      return '#059669';
    });

    state.dashboardStockingChart = new Chart(stockCanvas, {
      type: 'bar',
      data: {
        labels: pLabels,
        datasets: [{
          label: 'Carga (cab/ha)',
          data: rates,
          backgroundColor: barColors,
          borderRadius: 8,
          borderSkipped: false
        }]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
          tooltip: {
            callbacks: {
              afterLabel: function(ctx) {
                const idx = ctx.dataIndex;
                return `Hacienda: ${heads[idx]} cabezas`;
              }
            }
          }
        },
        scales: {
          x: {
            grid: { display: false },
            ticks: {
              color: textColor,
              font: { size: 10, weight: 'bold' }
            }
          },
          y: {
            beginAtZero: true,
            grid: { color: gridColor },
            ticks: {
              color: textColor,
              callback: val => `${val} v/ha`
            }
          }
        }
      }
    });
  }
}

export function downloadExcelReport() {
  showToast('Generando planilla de existencias para Excel...', 'success');
  window.location.href = reportsApi.stockCsvUrl;
}

export function downloadBackupDb() {
  showToast('Descargando copia de seguridad (ganaderia.db)...', 'success');
  window.location.href = reportsApi.backupDownloadUrl;
}

// ==================== AJUSTES DE ESTABLECIMIENTO ====================

export function loadEstanciaSettings() {
  const defaultSettings = {
    name: 'Estancia Santa María',
    location: 'Ruta Nac. 5 Km 240, 9 de Julio, Buenos Aires',
    renspa: '01.234.0.01234/00',
    cuit: '30-71123456-9',
    owner: 'Juan Gómez'
  };

  try {
    const raw = localStorage.getItem('agrostock_settings');
    state.estanciaSettings = raw ? { ...defaultSettings, ...JSON.parse(raw) } : defaultSettings;
  } catch (e) {
    state.estanciaSettings = defaultSettings;
  }

  applyEstanciaSettingsUI();
}

export function applyEstanciaSettingsUI() {
  const s = state.estanciaSettings;
  if (!s) return;

  const hName = document.getElementById('headerEstanciaName');
  if (hName) hName.innerHTML = `<span>${s.name}</span><i data-lucide="edit-3" class="w-3 h-3 text-emerald-400"></i>`;

  const rName = document.querySelector('.printable-receipt h2');
  if (rName) rName.textContent = s.name.toUpperCase();
}

export function openSettingsModal() {
  const s = state.estanciaSettings || {};
  const nameEl = document.getElementById('settingEstanciaName');
  const locEl = document.getElementById('settingLocation');
  const renspaEl = document.getElementById('settingRenspa');
  const cuitEl = document.getElementById('settingCuit');
  const ownerEl = document.getElementById('settingOwner');

  if (nameEl) nameEl.value = s.name || 'Estancia Santa María';
  if (locEl) locEl.value = s.location || '';
  if (renspaEl) renspaEl.value = s.renspa || '';
  if (cuitEl) cuitEl.value = s.cuit || '';
  if (ownerEl) ownerEl.value = s.owner || '';

  const modal = document.getElementById('settingsModal');
  if (modal) modal.classList.remove('hidden');
}

export function saveEstanciaSettings() {
  const name = document.getElementById('settingEstanciaName')?.value.trim();
  if (!name) {
    showToast('El nombre del establecimiento no puede estar vacío', 'error');
    return;
  }

  state.estanciaSettings = {
    name: name,
    location: document.getElementById('settingLocation')?.value.trim(),
    renspa: document.getElementById('settingRenspa')?.value.trim(),
    cuit: document.getElementById('settingCuit')?.value.trim(),
    owner: document.getElementById('settingOwner')?.value.trim()
  };

  localStorage.setItem('agrostock_settings', JSON.stringify(state.estanciaSettings));
  applyEstanciaSettingsUI();
  closeModal('settingsModal');
  showToast('Datos del establecimiento actualizados', 'success');
  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons();
  }
}
