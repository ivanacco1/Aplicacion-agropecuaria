// AgroStock Ganadero - Módulo de Inteligencia de Decisiones, Proyecciones y Finanzas Ganaderas
import { state } from '../state.js';
import { intelligenceApi, economicsApi } from '../api.js';
import { showToast } from '../utils/helpers.js';

let rawIntelProjections = [];

export async function loadDashboardIntelligencePreview() {
  try {
    const data = await intelligenceApi.getSlaughterProjections();
    if (!data) return;

    const readyEl = document.getElementById('dashIntelReady');
    const badgeEl = document.getElementById('dashIntelBadge');
    const descEl = document.getElementById('dashIntelDesc');

    if (readyEl) readyEl.textContent = `${data.total_ready_for_slaughter} listos para venta`;
    if (badgeEl) {
      if (data.total_ready_for_slaughter > 0) {
        badgeEl.innerHTML = `<i data-lucide="check-circle-2" class="w-3 h-3 mr-1 inline"></i>${data.total_ready_for_slaughter} Faena Inmediata`; if (window.lucide) lucide.createIcons();
        badgeEl.className = 'text-[11px] font-bold bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 px-2 py-0.5 rounded';
      } else {
        badgeEl.innerHTML = `<i data-lucide="sprout" class="w-3 h-3 mr-1 inline"></i>En Engorde (~${data.average_days_to_finish}d)`; if (window.lucide) lucide.createIcons();
        badgeEl.className = 'text-[11px] font-bold bg-sky-500/20 text-sky-300 border border-sky-500/30 px-2 py-0.5 rounded';
      }
    }
    if (descEl) {
      descEl.textContent = `Demanda de forraje: ${data.herd_daily_intake_tons_dm} ton MS/d • ${data.total_anomalies} desvíos clínicos detectados.`;
    }
  } catch (e) {
    console.error('Error al cargar preview IA:', e);
  }
}

export async function loadDashboardEconomicsPreview() {
  try {
    const data = await economicsApi.getSummary();
    if (!data) return;

    const valEl = document.getElementById('dashEconValuation');
    const marginEl = document.getElementById('dashEconMargin');
    const costKgEl = document.getElementById('dashEconCostKg');

    if (valEl) valEl.textContent = `$${(data.total_livestock_valuation || 0).toLocaleString('es-AR')}`;
    if (marginEl) marginEl.textContent = `(${data.projected_gross_margin_pct}% margen est.)`;
    if (costKgEl) costKgEl.textContent = `$${(data.cost_per_kg_produced || 0).toLocaleString('es-AR')}/kg costo prod.`;
  } catch (e) {
    console.error('Error al cargar preview finanzas:', e);
  }
}

export async function loadIntelligenceData() {
  try {
    const [pData, rData] = await Promise.all([
      intelligenceApi.getSlaughterProjections(),
      intelligenceApi.getRotationAdvice()
    ]);

    if (pData) {
      rawIntelProjections = pData.projections || [];

      const readyEl = document.getElementById('intelReadyCount');
      const fatEl = document.getElementById('intelFatteningCount');
      const daysEl = document.getElementById('intelAvgDaysFinish');
      const forageEl = document.getElementById('intelForageDemand');
      const anomEl = document.getElementById('intelAnomaliesCount');

      if (readyEl) readyEl.textContent = pData.total_ready_for_slaughter;
      if (fatEl) fatEl.textContent = pData.total_in_fattening;
      if (daysEl) daysEl.textContent = `~${pData.average_days_to_finish} días prom. a faena`;
      if (forageEl) forageEl.textContent = pData.herd_daily_intake_tons_dm;
      if (anomEl) anomEl.textContent = pData.total_anomalies;

      const anomBox = document.getElementById('intelAnomaliesContainer');
      const anomList = document.getElementById('intelAnomaliesList');
      if (anomBox && anomList) {
        if (pData.anomalies && pData.anomalies.length > 0) {
          anomBox.classList.remove('hidden');
          anomList.innerHTML = pData.anomalies.map(a => `
            <div class="p-3.5 rounded-xl border border-rose-500/40 bg-rose-500/10 dark:bg-rose-950/40 flex items-start space-x-3">
              <div class="p-2 bg-rose-500 text-white rounded-lg flex-shrink-0">
                <i data-lucide="alert-triangle" class="w-4 h-4"></i>
              </div>
              <div class="flex-1">
                <div class="flex items-center justify-between">
                  <h4 class="text-xs font-black text-rose-900 dark:text-rose-200">Caravana ${a.tag_number} (${a.name})</h4>
                  <span class="text-[10px] font-bold uppercase tracking-wider bg-rose-500/20 text-rose-700 dark:text-rose-300 px-2 py-0.5 rounded">${a.type}</span>
                </div>
                <p class="text-xs text-rose-800 dark:text-rose-300 mt-1">${a.detail}</p>
                <div class="mt-2 text-[11px] font-bold text-rose-900 dark:text-rose-200 bg-white/60 dark:bg-slate-900/60 p-2 rounded-lg border border-rose-500/20">
                  🩺 Acción sugerida: ${a.action_required}
                </div>
              </div>
            </div>
          `).join('');
        } else {
          anomBox.classList.add('hidden');
        }
      }

      renderIntelAnimalsTable(rawIntelProjections);
    }

    if (rData) {
      const rotList = document.getElementById('intelRotationList');
      if (rotList) {
        const recs = rData.rotation_recommendations || [];
        if (recs.length === 0) {
          rotList.innerHTML = `
            <div class="p-4 bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 rounded-xl text-center">
              <span class="text-sm font-bold text-emerald-800 dark:text-emerald-300">🌿 Régimen forrajero equilibrado</span>
              <p class="text-xs text-emerald-700 dark:text-emerald-400 mt-1">Todos los potreros se encuentran dentro de los tiempos sustentables de pastoreo. No se requieren traslados urgentes.</p>
            </div>
          `;
        } else {
          rotList.innerHTML = recs.map(r => `
            <div class="p-4 rounded-xl border ${r.priority === 'alta' ? 'border-rose-400 bg-rose-50/50 dark:bg-rose-950/20 dark:border-rose-800' : 'border-amber-400 bg-amber-50/50 dark:bg-amber-950/20 dark:border-amber-800'} flex flex-col md:flex-row md:items-center justify-between gap-4">
              <div class="space-y-1.5 flex-1">
                <div class="flex items-center space-x-2">
                  <span class="text-[10px] uppercase font-black px-2 py-0.5 rounded ${r.priority === 'alta' ? 'bg-rose-500 text-white' : 'bg-amber-500 text-white'}">
                    ${r.priority === 'alta' ? '🔴 Rotación Crítica' : '🟡 Planificar'}
                  </span>
                  <span class="text-xs font-bold text-slate-700 dark:text-slate-300">Lote: ${r.batch_name} (${r.head_count} cab)</span>
                </div>
                <h4 class="text-sm font-black text-slate-900 dark:text-white">${r.action_text}</h4>
                <p class="text-xs text-slate-600 dark:text-slate-400 leading-relaxed">${r.technical_justification}</p>
                <div class="flex flex-wrap items-center gap-2 pt-1 text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                  <span class="bg-white dark:bg-slate-800 px-2 py-0.5 rounded border border-slate-200 dark:border-slate-700">Origen: ${r.origin_paddock} (${r.origin_grazing_days}d pastoreo • ${r.origin_stocking_ev || 0} EV/ha)</span>
                  ${r.origin_forage ? `<span class="bg-emerald-50 dark:bg-emerald-950/50 text-emerald-800 dark:text-emerald-300 px-2 py-0.5 rounded border border-emerald-200 dark:border-emerald-800">🌾 ${r.origin_forage}</span>` : ''}
                  ${r.days_of_forage_left !== null && r.days_of_forage_left !== undefined ? `<span class="bg-amber-50 dark:bg-amber-950/50 text-amber-800 dark:text-amber-300 px-2 py-0.5 rounded border border-amber-200 dark:border-amber-800">⏳ ~${r.days_of_forage_left}d forraje útil</span>` : ''}
                  <span class="bg-white dark:bg-slate-800 px-2 py-0.5 rounded border border-slate-200 dark:border-slate-700">Destino: ${r.destination_paddock} (${r.destination_rest_days || 0}d descanso)</span>
                </div>
              </div>
              <button onclick="window.switchTab('hacienda'); window.openBatchMoveModalByName('${r.batch_name}', '${r.destination_paddock}')" class="px-3.5 py-2 bg-slate-900 hover:bg-slate-800 dark:bg-indigo-600 dark:hover:bg-indigo-500 text-white font-bold text-xs rounded-xl transition flex items-center justify-center space-x-1.5 whitespace-nowrap shadow-sm">
                <i data-lucide="arrow-right-left" class="w-3.5 h-3.5"></i>
                <span>Mover Hacienda</span>
              </button>
            </div>
          `).join('');
        }
      }
    }

    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  } catch (err) {
    console.error('Error al cargar datos de IA:', err);
    showToast('Error al procesar algoritmos de IA', 'error');
  }
}

export function renderIntelAnimalsTable(list) {
  const tbody = document.getElementById('intelAnimalsTableBody');
  if (!tbody) return;

  if (!list || list.length === 0) {
    tbody.innerHTML = '<tr><td colspan="9" class="p-4 text-center text-slate-400">No se encontraron animales registrados</td></tr>';
    return;
  }

  tbody.innerHTML = list.map(a => {
    let badgeClass = 'bg-sky-50 dark:bg-sky-950/60 text-sky-700 dark:text-sky-300 border border-sky-300 dark:border-sky-800';
    if (a.status_code === 'listo_para_faena') {
      badgeClass = 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-300 dark:border-emerald-800';
    } else if (a.status_code === 'alerta_perdida_peso') {
      badgeClass = 'bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-300 dark:border-rose-800';
    } else if (a.status_code === 'estancado') {
      badgeClass = 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-300 dark:border-amber-800';
    }

    const gdpText = a.gdp_kg_day != null ? `${a.gdp_kg_day > 0 ? '+' : ''}${a.gdp_kg_day.toFixed(2)} kg/d` : 'Sin datos (≥2 pesajes)';
    const daysText = a.days_to_slaughter == null ? '—' : (a.days_to_slaughter <= 0 ? '🎯 0 días' : `${a.days_to_slaughter} días`);
    const projDateText = a.projected_slaughter_date || 'Faltan pesajes';
    if (a.status_code === 'INSUFFICIENT_DATA') {
      badgeClass = 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-300 dark:border-slate-700';
    }

    return `
      <tr class="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
        <td class="py-3 px-4 font-bold text-slate-900 dark:text-white">
          <div class="flex items-center space-x-1.5">
            <span class="font-mono">${a.tag_number}</span>
          </div>
          <span class="text-[11px] text-slate-400 font-normal block">${a.name || a.breed || ''}</span>
        </td>
        <td class="py-3 px-3">
          <span class="font-semibold block">${a.batch_name || 'Sin lote'}</span>
          <span class="text-[11px] text-slate-400">${a.paddock_name || 'Sin potrero'}</span>
        </td>
        <td class="py-3 px-3 font-bold text-slate-900 dark:text-white">${a.weight_kg} kg</td>
        <td class="py-3 px-3 text-slate-500">${a.target_weight_kg} kg</td>
        <td class="py-3 px-3 font-mono font-bold ${a.gdp_kg_day != null && a.gdp_kg_day < 0 ? 'text-rose-600' : 'text-slate-700 dark:text-slate-300'}">${gdpText}</td>
        <td class="py-3 px-3 font-bold">${daysText}</td>
        <td class="py-3 px-3 font-mono text-slate-500">${projDateText}</td>
        <td class="py-3 px-3 text-slate-500">${a.daily_intake_kg_dm} kg MS/d</td>
        <td class="py-3 px-4 text-right">
          <span class="text-[10px] font-bold px-2 py-0.5 rounded uppercase tracking-wider inline-block ${badgeClass}">
            ${a.status_badge}
          </span>
        </td>
      </tr>
    `;
  }).join('');
}

export function filterIntelAnimals() {
  const query = (document.getElementById('intelAnimalSearch')?.value || '').toLowerCase().trim();
  if (!query) {
    renderIntelAnimalsTable(rawIntelProjections);
    return;
  }
  const filtered = rawIntelProjections.filter(a =>
    (a.tag_number && a.tag_number.toLowerCase().includes(query)) ||
    (a.name && a.name.toLowerCase().includes(query)) ||
    (a.batch_name && a.batch_name.toLowerCase().includes(query)) ||
    (a.paddock_name && a.paddock_name.toLowerCase().includes(query))
  );
  renderIntelAnimalsTable(filtered);
}

export function getSelectedShrinkagePct() {
  const sel = document.getElementById('econShrinkageSelect');
  if (sel) {
    const val = parseFloat(sel.value);
    if (!isNaN(val)) return val;
  }
  const saved = parseFloat(localStorage.getItem('agrostock_shrinkage_pct'));
  return !isNaN(saved) ? saved : 6.0;
}

export function onShrinkageChange() {
  const pct = getSelectedShrinkagePct();
  localStorage.setItem('agrostock_shrinkage_pct', String(pct));
  loadEconomicsData();
  loadDashboardEconomicsPreview();
}

export async function loadEconomicsData() {
  try {
    const savedShrinkage = localStorage.getItem('agrostock_shrinkage_pct');
    const sel = document.getElementById('econShrinkageSelect');
    if (sel && savedShrinkage != null && sel.value !== savedShrinkage) {
      sel.value = savedShrinkage;
    }
    const shrinkagePct = getSelectedShrinkagePct();

    const [s, prices, batches, expenses, prodResult, settlements, purchases, fixedCosts] = await Promise.all([
      economicsApi.getSummary(shrinkagePct),
      economicsApi.getMarketPrices(),
      economicsApi.getBatchMargins(shrinkagePct),
      economicsApi.getExpenses().catch(() => []),
      economicsApi.getProductionResult({
        from: document.getElementById('prodFromDate')?.value || '',
        to: document.getElementById('prodToDate')?.value || '',
        initialInventoryKg: document.getElementById('prodInitialKgInput')?.value || ''
      }).catch(() => null),
      economicsApi.getSettlements().catch(() => []),
      economicsApi.getPurchases().catch(() => []),
      economicsApi.getFixedCosts().catch(() => [])
    ]);

    if (s) {
      const netVal = s.net_livestock_valuation ?? s.total_livestock_valuation ?? 0;
      const grossVal = s.gross_livestock_valuation ?? s.total_livestock_valuation ?? 0;
      const netKg = s.net_commercial_weight_kg ?? s.total_weight_kg ?? 0;
      const grossKg = s.gross_live_weight_kg ?? s.total_weight_kg ?? 0;
      const netMargin = s.net_commercial_margin ?? s.projected_gross_margin ?? 0;
      const netMarginPct = s.net_commercial_margin_pct ?? s.projected_gross_margin_pct ?? 0;

      document.getElementById('econTotalValuation').textContent = `$${netVal.toLocaleString('es-AR')}`;
      const grossSubEl = document.getElementById('econGrossValuationSub');
      if (grossSubEl) {
        grossSubEl.textContent = `Bruto campo: $${grossVal.toLocaleString('es-AR')} (-${s.shrinkage_pct ?? shrinkagePct}% desb.)`;
      }
      document.getElementById('econTotalWeight').textContent = `${netKg.toLocaleString('es-AR')} kg netos (${grossKg.toLocaleString('es-AR')} kg brutos • ${s.total_heads} cab)`;
      document.getElementById('econAvgPriceKg').textContent = `$${(s.weighted_avg_price_per_kg || 0).toLocaleString('es-AR')}`;
      document.getElementById('econValuePerHead').textContent = `$${(s.net_avg_value_per_head ?? s.avg_value_per_head ?? 0).toLocaleString('es-AR')}`;
      document.getElementById('econGrossMargin').textContent = `$${netMargin.toLocaleString('es-AR')}`;
      document.getElementById('econGrossMarginPct').textContent = `${netMarginPct}% s/neto`;
      document.getElementById('econCostPerKg').textContent = `$${(s.cost_per_kg_produced || 0).toLocaleString('es-AR')}`;
    }

    // Poblar selector de lotes para registro de gastos directos
    const expBatchSelect = document.getElementById('expenseBatchSelect');
    if (expBatchSelect && state.batches) {
      const currentVal = expBatchSelect.value;
      expBatchSelect.innerHTML = state.batches.map(b => `<option value="${b.id}">${b.name} (${b.head_count} cab)</option>`).join('');
      if (currentVal) expBatchSelect.value = currentVal;
    }

    if (prices) {
      const listEl = document.getElementById('econMarketPricesList');
      if (listEl) {
        listEl.innerHTML = prices.map(p => `
          <div class="flex items-center justify-between p-2.5 rounded-md border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50">
            <div>
              <span class="text-xs font-bold text-slate-800 dark:text-slate-200 block">${p.category_name}</span>
              <span class="text-[10px] text-slate-400">Actualizado: ${(p.updated_at || '').substring(0, 10)}</span>
            </div>
            <div class="flex items-center space-x-1.5">
              <span class="text-xs font-semibold text-slate-400">$</span>
              <input type="number" step="10" id="inputPrice_${p.category_name}" value="${p.price_per_kg}" class="w-20 text-xs font-bold font-mono py-1 px-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-1 focus:ring-emerald-500 text-right">
              <button onclick="window.saveMarketPrice('${p.category_name}')" class="px-2 py-1 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-[10px] font-bold transition shadow-xs">
                Guardar
              </button>
            </div>
          </div>
        `).join('');
      }
    }

    if (batches) {
      const tbody = document.getElementById('econBatchTableBody');
      if (tbody) {
        tbody.innerHTML = batches.map(b => `
          <tr class="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
            <td class="py-3 px-4 font-bold text-slate-900 dark:text-white">
              ${b.batch_name}
              <span class="text-[11px] text-slate-400 font-normal block">${b.paddock_name}</span>
            </td>
            <td class="py-3 px-3 text-slate-600 dark:text-slate-300 font-medium">${b.category_name}</td>
            <td class="py-3 px-3 font-bold">${b.head_count} cab</td>
            <td class="py-3 px-3 font-bold text-emerald-600 dark:text-emerald-400">
              <span>$${(b.net_valuation ?? b.valuation ?? 0).toLocaleString('es-AR')}</span>
              <span class="text-[10px] text-slate-400 font-normal block">Bruto: $${(b.valuation || 0).toLocaleString('es-AR')}</span>
            </td>
            <td class="py-3 px-3 font-mono text-slate-500">
              <span>$${((b.health_expenses || 0) + (b.direct_expenses || 0)).toLocaleString('es-AR')}</span>
              <span class="text-[10px] text-slate-400 block">San: $${(b.health_expenses || 0).toLocaleString('es-AR')} • Dir: $${(b.direct_expenses || 0).toLocaleString('es-AR')}</span>
            </td>
            <td class="py-3 px-4 text-right">
              <span class="font-bold ${(b.estimated_margin || 0) < 0 ? 'text-rose-600' : 'text-slate-900 dark:text-white'} block">$${(b.estimated_margin || 0).toLocaleString('es-AR')}</span>
              <span class="text-[11px] text-emerald-600 dark:text-emerald-400 font-semibold">$${(b.margin_per_head || 0).toLocaleString('es-AR')} /cab</span>
            </td>
          </tr>
        `).join('');
      }
    }

    renderExpensesList(expenses || []);
    renderProductionResultAndBooks(prodResult, settlements, purchases, fixedCosts);

    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  } catch (err) {
    console.error('Error al cargar datos económicos:', err);
    showToast('Error al cargar datos financieros', 'error');
  }
}

export function renderExpensesList(expenses) {
  const listEl = document.getElementById('econExpensesList');
  if (!listEl) return;

  if (!expenses || expenses.length === 0) {
    listEl.innerHTML = `<div class="p-4 text-center text-xs text-slate-400 font-medium">Sin gastos directos registrados aún. Carga facturas de alimento, rollos, compras o fletes para calcular el resultado real.</div>`;
    return;
  }

  const typeLabels = {
    alimentacion: '🌾 Alimentación',
    rollos_forraje: '🚜 Rollos / Forraje',
    compra_hacienda: '🐄 Compra Hacienda',
    flete: '🚚 Flete / Traslado',
    mano_obra: '👷 Mano de Obra',
    otros: '🧾 Otros'
  };

  listEl.innerHTML = expenses.map(e => `
    <div class="flex items-center justify-between p-3 rounded-md border border-slate-200/80 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40">
      <div class="min-w-0 pr-2">
        <div class="flex items-center space-x-2">
          <span class="text-[11px] font-bold px-2 py-0.5 rounded bg-slate-200/80 dark:bg-slate-700 text-slate-700 dark:text-slate-200">${typeLabels[e.expense_type] || e.expense_type}</span>
          <span class="text-xs font-bold text-slate-900 dark:text-white truncate">${e.batch_name}</span>
          <span class="text-[10px] text-slate-400 font-mono">${e.expense_date || ''}</span>
        </div>
        <p class="text-xs text-slate-600 dark:text-slate-300 mt-1 truncate">${e.description}</p>
      </div>
      <div class="flex items-center space-x-3 flex-shrink-0">
        <span class="text-sm font-black font-mono text-rose-600 dark:text-rose-400">-$${(e.amount || 0).toLocaleString('es-AR')}</span>
        <button onclick="window.deleteBatchExpense('${e.id}')" class="p-1.5 text-slate-400 hover:text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/50 rounded-lg transition" title="Eliminar gasto">
          <i data-lucide="trash-2" class="w-3.5 h-3.5"></i>
        </button>
      </div>
    </div>
  `).join('');
}

export async function submitBatchExpense() {
  const batchId = document.getElementById('expenseBatchSelect')?.value;
  const expenseType = document.getElementById('expenseTypeSelect')?.value || 'alimentacion';
  const description = document.getElementById('expenseDescInput')?.value.trim();
  const amount = parseFloat(document.getElementById('expenseAmountInput')?.value);

  if (!batchId) {
    showToast('Selecciona un lote', 'error');
    return;
  }
  if (!description) {
    showToast('Ingresa una descripción para el gasto', 'error');
    return;
  }
  if (isNaN(amount) || amount <= 0) {
    showToast('Ingresa un monto válido mayor a 0', 'error');
    return;
  }

  try {
    await economicsApi.createExpense({
      batch_id: batchId,
      expense_type: expenseType,
      description,
      amount
    });
    const descEl = document.getElementById('expenseDescInput');
    const amtEl = document.getElementById('expenseAmountInput');
    if (descEl) descEl.value = '';
    if (amtEl) amtEl.value = '';
    showToast('Gasto directo imputado al lote', 'success');
    await loadEconomicsData();
    await loadDashboardEconomicsPreview();
  } catch (e) {
    showToast(e.message || 'Error al registrar el gasto directo', 'error');
  }
}

export async function deleteBatchExpense(id) {
  try {
    await economicsApi.deleteExpense(id);
    showToast('Gasto eliminado', 'info');
    await loadEconomicsData();
    await loadDashboardEconomicsPreview();
  } catch (e) {
    showToast(e.message || 'Error al eliminar gasto', 'error');
  }
}

export async function saveMarketPrice(categoryName) {
  const input = document.getElementById(`inputPrice_${categoryName}`);
  if (!input) return;
  const price = parseFloat(input.value);
  if (isNaN(price) || price <= 0) {
    showToast('El precio debe ser un número mayor a cero', 'error');
    return;
  }

  try {
    await economicsApi.updateMarketPrice(categoryName, price);
    showToast(`Precio de ${categoryName} actualizado a $${price}/kg`, 'success');
    await loadEconomicsData();
    await loadDashboardEconomicsPreview();
  } catch (e) {
    showToast('Error al actualizar el precio de mercado', 'error');
  }
}

export function openBatchMoveModalByName(batchName, destinationPaddockName) {
  const batch = (state.batches || []).find(b => b.name === batchName);
  if (batch) {
    if (window.openMovePaddock) window.openMovePaddock(batch.id);
  } else {
    showToast(`Seleccione el lote ${batchName} en la lista`, 'info');
  }
}

export function renderProductionResultAndBooks(prodResult, settlements, purchases, fixedCosts) {
  if (prodResult) {
    const elKgHa = document.getElementById('prodKgHaYear');
    const elTotalKg = document.getElementById('prodTotalMeatKg');
    const elNetSales = document.getElementById('prodNetSales');
    const elDressing = document.getElementById('prodAvgDressing');
    const elPurCost = document.getElementById('prodPurchasesCost');
    const elPurKg = document.getElementById('prodPurchasesKg');
    const elFixed = document.getElementById('prodFixedCosts');
    const elGross = document.getElementById('prodGrossMargin');
    const elNet = document.getElementById('prodNetMargin');
    const elNetHa = document.getElementById('prodNetMarginHa');

    if (elKgHa) elKgHa.textContent = `${(prodResult.meat_production_kg_ha_year || 0).toLocaleString('es-AR')} kg/ha/año`;
    if (elTotalKg) elTotalKg.textContent = `${(prodResult.meat_production_kg || 0).toLocaleString('es-AR')} kg totales`;
    if (elNetSales) elNetSales.textContent = `$${(prodResult.net_sales_revenue || 0).toLocaleString('es-AR')}`;
    if (elDressing) elDressing.textContent = `Rinde prom: ${prodResult.avg_dressing_pct || 0}%`;
    if (elPurCost) elPurCost.textContent = `$${(prodResult.total_purchase_cost || 0).toLocaleString('es-AR')}`;
    if (elPurKg) elPurKg.textContent = `${(prodResult.purchased_weight_kg || 0).toLocaleString('es-AR')} kg comprados`;
    if (elFixed) elFixed.textContent = `$${(prodResult.fixed_structure_costs || 0).toLocaleString('es-AR')}`;
    if (elGross) elGross.textContent = `$${(prodResult.productive_gross_margin || 0).toLocaleString('es-AR')}`;
    if (elNet) elNet.textContent = `$${(prodResult.productive_net_margin || 0).toLocaleString('es-AR')}`;
    if (elNetHa) elNetHa.textContent = `$${(prodResult.productive_net_margin_per_ha || 0).toLocaleString('es-AR')} / ha`;
  }

  const settleDispSel = document.getElementById('settleDispatchSelect');
  if (settleDispSel) {
    settleDispSel.innerHTML = '<option value="">Sin remito vinculado (venta directa)</option>' +
      (state.dispatches || []).map(d => `<option value="${d.id}">${d.dispatch_number} — ${d.destination_name} (${d.head_count} cab)</option>`).join('');
  }

  const settleList = document.getElementById('econSettlementsList');
  if (settleList) {
    settleList.innerHTML = (!settlements || settlements.length === 0)
      ? `<p class="text-slate-400 italic">Sin liquidaciones registradas</p>`
      : settlements.slice(0, 6).map(s => `
        <div class="p-2 bg-white rounded-lg border border-slate-200 flex justify-between items-center gap-2">
          <div class="min-w-0">
            <span class="font-bold text-slate-900 block truncate">${s.buyer_name} (${s.head_count} cab)</span>
            <span class="text-[10px] text-slate-500">${s.settlement_date} • ${s.live_weight_kg} kg vivos${s.dressing_pct ? ' • Rinde ' + s.dressing_pct + '%' : ''}</span>
          </div>
          <div class="flex items-center gap-1.5 shrink-0">
            <span class="font-black text-emerald-700">+$${(s.net_amount || 0).toLocaleString('es-AR')}</span>
            <button onclick="window.deleteSaleSettlement('${s.id}')" class="text-slate-400 hover:text-rose-600">🗑️</button>
          </div>
        </div>
      `).join('');
  }

  const purList = document.getElementById('econPurchasesList');
  if (purList) {
    purList.innerHTML = (!purchases || purchases.length === 0)
      ? `<p class="text-slate-400 italic">Sin compras registradas</p>`
      : purchases.slice(0, 6).map(p => `
        <div class="p-2 bg-white rounded-lg border border-slate-200 flex justify-between items-center gap-2">
          <div class="min-w-0">
            <span class="font-bold text-slate-900 block truncate">${p.supplier_name || 'Compra'} (${p.head_count} cab)</span>
            <span class="text-[10px] text-slate-500">${p.purchase_date} • ${p.total_weight_kg} kg</span>
          </div>
          <div class="flex items-center gap-1.5 shrink-0">
            <span class="font-black text-amber-700">-$${(p.total_cost || 0).toLocaleString('es-AR')}</span>
            <button onclick="window.deleteLivestockPurchase('${p.id}')" class="text-slate-400 hover:text-rose-600">🗑️</button>
          </div>
        </div>
      `).join('');
  }

  const fcList = document.getElementById('econFixedCostsList');
  if (fcList) {
    fcList.innerHTML = (!fixedCosts || fixedCosts.length === 0)
      ? `<p class="text-slate-400 italic">Sin costos fijos registrados</p>`
      : fixedCosts.slice(0, 6).map(f => `
        <div class="p-2 bg-white rounded-lg border border-slate-200 flex justify-between items-center gap-2">
          <div class="min-w-0">
            <span class="font-bold text-slate-900 block truncate">${f.description}</span>
            <span class="text-[10px] text-slate-500">${f.cost_date} • ${f.cost_category}</span>
          </div>
          <div class="flex items-center gap-1.5 shrink-0">
            <span class="font-black text-rose-700">-$${(f.amount || 0).toLocaleString('es-AR')}</span>
            <button onclick="window.deleteFixedCost('${f.id}')" class="text-slate-400 hover:text-rose-600">🗑️</button>
          </div>
        </div>
      `).join('');
  }
}

export async function submitSaleSettlement() {
  const buyer_name = document.getElementById('settleBuyerName')?.value.trim();
  const head_count = parseInt(document.getElementById('settleHeads')?.value, 10);
  const live_weight_kg = parseFloat(document.getElementById('settleLiveKg')?.value);
  const dressing_pct = parseFloat(document.getElementById('settleDressingPct')?.value) || null;
  const price_per_kg = parseFloat(document.getElementById('settlePriceKg')?.value);
  const deductions = parseFloat(document.getElementById('settleDeductions')?.value) || 0;
  const price_is_carcass = document.getElementById('settlePriceIsCarcass')?.checked || false;
  const dispatch_note_id = document.getElementById('settleDispatchSelect')?.value || null;

  try {
    await economicsApi.createSettlement({
      dispatch_note_id,
      buyer_name,
      head_count,
      live_weight_kg,
      dressing_pct,
      price_per_kg,
      price_is_carcass,
      commission_amount: deductions
    });
    showToast('Liquidación real registrada', 'success');
    ['settleBuyerName', 'settleHeads', 'settleLiveKg', 'settlePriceKg', 'settleDeductions'].forEach(id => {
      const el = document.getElementById(id);
      if (el) el.value = '';
    });
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al registrar liquidación', 'error');
  }
}

export async function deleteSaleSettlement(id) {
  try {
    await economicsApi.deleteSettlement(id);
    showToast('Liquidación eliminada', 'info');
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al eliminar liquidación', 'error');
  }
}

export async function submitLivestockPurchase() {
  const supplier_name = document.getElementById('purSupplier')?.value.trim() || null;
  const head_count = parseInt(document.getElementById('purHeads')?.value, 10);
  const total_weight_kg = parseFloat(document.getElementById('purTotalKg')?.value);
  const price_per_kg = parseFloat(document.getElementById('purPriceKg')?.value);
  const freight_cost = parseFloat(document.getElementById('purExtraCosts')?.value) || 0;

  try {
    await economicsApi.createPurchase({ supplier_name, head_count, total_weight_kg, price_per_kg, freight_cost });
    showToast('Compra de hacienda registrada', 'success');
    ['purSupplier', 'purHeads', 'purTotalKg', 'purPriceKg', 'purExtraCosts'].forEach(id => {
      const el = document.getElementById(id);
      if (el) el.value = '';
    });
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al registrar compra', 'error');
  }
}

export async function deleteLivestockPurchase(id) {
  try {
    await economicsApi.deletePurchase(id);
    showToast('Compra eliminada', 'info');
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al eliminar compra', 'error');
  }
}

export async function submitFixedCost() {
  const cost_category = document.getElementById('fixedCostCategory')?.value || 'otros';
  const description = document.getElementById('fixedCostDesc')?.value.trim();
  const amount = parseFloat(document.getElementById('fixedCostAmount')?.value);

  try {
    await economicsApi.createFixedCost({ cost_category, description, amount });
    showToast('Costo fijo registrado', 'success');
    ['fixedCostDesc', 'fixedCostAmount'].forEach(id => {
      const el = document.getElementById(id);
      if (el) el.value = '';
    });
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al registrar costo fijo', 'error');
  }
}

export async function deleteFixedCost(id) {
  try {
    await economicsApi.deleteFixedCost(id);
    showToast('Costo fijo eliminado', 'info');
    await loadEconomicsData();
  } catch (e) {
    showToast(e.message || 'Error al eliminar costo fijo', 'error');
  }
}
