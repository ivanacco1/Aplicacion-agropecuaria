// AgroStock Ganadero - Módulo de Caravanas, Trazabilidad, Gestación y Proyección de Faena
import { state } from '../state.js';
import { animalsApi } from '../api.js';
import { showToast, closeModal, escapeHtml } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';
import { getActiveRole } from './rbac.js';
import { executeWithOfflineFallback } from '../utils/offlineQueue.js';

let animalFilterDebounceTimer = null;

export async function loadAnimals(page = state.animalPage || 0) {
  try {
    const q = (document.getElementById('animalSearchInput')?.value || '').trim();
    const categoryId = document.getElementById('animalCategoryFilter')?.value || '';
    const size = state.animalPageSize || 24;
    const res = await animalsApi.getAll({
      page,
      size,
      q: q || undefined,
      category_id: categoryId || undefined
    });

    if (res && Array.isArray(res.items)) {
      state.animals = res.items;
      state.animalPage = res.page ?? page;
      state.animalTotal = res.total ?? res.items.length;
      state.animalTotalPages = res.totalPages ?? 1;
    } else {
      state.animals = Array.isArray(res) ? res : [];
      state.animalPage = 0;
      state.animalTotal = state.animals.length;
      state.animalTotalPages = 1;
    }

    populateAnimalCategoryFilter();
    renderAnimals();
  } catch (e) {
    console.error('Error al cargar animales:', e);
  }
}

export function goToAnimalPage(page) {
  const maxPage = Math.max(0, (state.animalTotalPages || 1) - 1);
  const target = Math.max(0, Math.min(maxPage, page));
  if (target !== state.animalPage) {
    loadAnimals(target);
  }
}

function renderAnimalsPagination() {
  const bar = document.getElementById('animalsPaginationBar');
  if (!bar) return;
  const total = state.animalTotal || 0;
  const totalPages = state.animalTotalPages || 1;
  const page = state.animalPage || 0;

  if (totalPages <= 1) {
    bar.classList.add('hidden');
    return;
  }

  bar.classList.remove('hidden');
  bar.innerHTML = `
    <div class="text-xs font-semibold text-slate-500 dark:text-slate-400">
      Página <span class="font-black text-slate-800 dark:text-slate-100">${page + 1}</span> de <span class="font-black">${totalPages}</span> (${total} registros)
    </div>
    <div class="flex items-center gap-2">
      <button onclick="window.goToAnimalPage(${page - 1})" ${page <= 0 ? 'disabled' : ''}
        class="px-3 py-1.5 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed transition">
        ← Anterior
      </button>
      <button onclick="window.goToAnimalPage(${page + 1})" ${page >= totalPages - 1 ? 'disabled' : ''}
        class="px-3 py-1.5 rounded-xl text-xs font-bold border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-700 disabled:opacity-40 disabled:cursor-not-allowed transition">
        Siguiente →
      </button>
    </div>
  `;
}

export function populateAnimalCategoryFilter() {
  const select = document.getElementById('animalCategoryFilter');
  if (!select || !state.categories) return;
  const currentVal = select.value;
  select.innerHTML = '<option value="">Todas las categorías</option>' +
    state.categories.map(c => `<option value="${c.id}" ${c.id === currentVal ? 'selected' : ''}>${c.name}</option>`).join('');
}

export function setAnimalFilterChip(chip) {
  state.animalFilterChip = chip;
  const chips = ['todos', 'toro', 'vaca', 'prenada', 'celo', 'lactando', 'faena', 'carencia'];
  chips.forEach(c => {
    const el = document.getElementById(`chip-animal-${c}`);
    if (el) {
      if (c === chip) {
        el.className = "animal-filter-chip px-3 py-1.5 rounded-xl bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900 font-bold shadow-xs transition";
      } else {
        el.className = "animal-filter-chip px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-700 border border-slate-200/60 dark:border-slate-700/60 font-medium transition";
      }
    }
  });
  renderAnimals();
}

export function filterAnimals() {
  clearTimeout(animalFilterDebounceTimer);
  animalFilterDebounceTimer = setTimeout(() => {
    state.animalPage = 0;
    loadAnimals(0);
  }, 200);
}

export function renderAnimals() {
  const grid = document.getElementById('animalsGrid');
  const countLabel = document.getElementById('animalCountLabel');
  if (!grid || !state.animals) return;

  const search = (document.getElementById('animalSearchInput')?.value || '').trim().toLowerCase();
  const catFilter = document.getElementById('animalCategoryFilter')?.value || '';
  const chip = state.animalFilterChip;

  const filtered = state.animals.filter(a => {
    const textMatch = !search ||
      a.tag_number.toLowerCase().includes(search) ||
      (a.name && a.name.toLowerCase().includes(search)) ||
      (a.breed && a.breed.toLowerCase().includes(search));
    if (!textMatch) return false;

    if (catFilter && a.category_id !== catFilter) return false;

    if (chip === 'todos') return true;
    if (chip === 'carencia') return a.is_under_withdrawal;
    if (chip === 'toro') return (a.category_name || '').toLowerCase().includes('toro');
    if (chip === 'vaca') return (a.category_name || '').toLowerCase().includes('vaca');
    if (chip === 'prenada') return a.reproductive_status === 'prenada';
    if (chip === 'celo') return a.reproductive_status === 'en_celo';
    if (chip === 'lactando') return a.reproductive_status === 'lactando';
    if (chip === 'faena') return Boolean(a.slaughter_target_date);
    if (chip === 'gdp_alta') return a.gdp_kg_day !== null && a.gdp_kg_day !== undefined && a.gdp_kg_day >= 0.5;
    if (chip === 'gdp_baja') return a.gdp_kg_day === null || a.gdp_kg_day === undefined || a.gdp_kg_day < 0.5;
    return true;
  });

  if (countLabel) {
    const total = state.animalTotal || state.animals.length;
    countLabel.textContent = `Mostrando ${filtered.length} en esta página (${total} totales)`;
  }
  renderAnimalsPagination();

  if (state.animalSortColumn) {
    const col = state.animalSortColumn;
    const dir = state.animalSortDirection === 'desc' ? -1 : 1;
    filtered.sort((a, b) => {
      if (col === 'tag') return dir * (a.tag_number || '').localeCompare(b.tag_number || '');
      if (col === 'name') return dir * (a.name || '').localeCompare(b.name || '');
      if (col === 'weight') return dir * ((a.weight_kg || 0) - (b.weight_kg || 0));
      if (col === 'gdp') return dir * ((a.gdp_kg_day || 0) - (b.gdp_kg_day || 0));
      return 0;
    });
  }

  const canManage = ['OWNER', 'FOREMAN'].includes(getActiveRole());
  state.visibleAnimals = filtered;
  updateBulkActionsBar();

  if (filtered.length === 0) {
    grid.innerHTML = `
      <div class="col-span-full bg-white p-8 rounded-lg border-2 border-dashed border-slate-300 text-center space-y-3">
        <span class="text-4xl">🏷️</span>
        <h4 class="font-black text-slate-700 text-lg">No se encontraron caravanas con ese filtro</h4>
        <p class="text-xs text-slate-500 font-medium">Prueba con otro filtro o registra una nueva caravana.</p>
        ${canManage ? `
          <button onclick="window.openNewAnimalModal()" class="px-4 py-2 bg-amber-400 text-slate-950 font-black rounded-xl text-xs shadow">
            + Registrar Nueva Caravana
          </button>
        ` : `<span class="text-xs text-slate-400 font-semibold italic">Modo solo lectura</span>`}
      </div>
    `;
    const tableBody = document.getElementById('animalsTableBody');
    if (tableBody) {
      tableBody.innerHTML = `<tr><td colspan="10" class="py-8 text-center text-slate-400 font-bold">No se encontraron caravanas con ese filtro</td></tr>`;
    }
    return;
  }

  grid.innerHTML = filtered.map(a => {
    const isWithdrawal = a.is_under_withdrawal;
    const isSelected = state.selectedAnimalIds && state.selectedAnimalIds.has(a.id);
    const genderIcon = a.gender === 'hembra' ? '♀' : '♂';

    let reproBadge = '';
    if (a.reproductive_status === 'prenada') {
      const isMaternity = a.is_maternity_alert || (a.days_to_calving !== null && a.days_to_calving <= 25 && a.days_to_calving >= 0);
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border ${isMaternity ? 'border-rose-400/80' : 'border-slate-200 dark:border-slate-700'} p-2 rounded-md text-xs font-semibold space-y-1 my-1.5">
          <div class="flex items-center justify-between">
            <span class="flex items-center space-x-1.5 font-bold">
              <span>🤰</span>
              <span>${isMaternity ? 'Parto próximo: ' + a.days_to_calving + 'd' : 'Gestación: Día ' + (a.gestation_days || 0) + ' / 283d'}</span>
            </span>
            <span class="text-[10px] bg-slate-200 dark:bg-slate-700 px-1.5 py-0.2 rounded font-bold">${a.gestation_progress_pct || 0}%</span>
          </div>
          <div class="w-full bg-slate-200 dark:bg-slate-700 h-1.5 rounded-full overflow-hidden">
            <div class="${isMaternity ? 'bg-rose-500' : 'bg-slate-700 dark:bg-slate-300'} h-full rounded-full" style="width: ${a.gestation_progress_pct || 0}%"></div>
          </div>
          <div class="flex justify-between items-center text-[10px] text-slate-500 dark:text-slate-400 font-medium">
            <span>Parto: ${a.expected_calving_date || 'A confirmar'}</span>
            <span>${a.tacto_badge ? '🩺 ' + a.tacto_badge : ''}</span>
          </div>
        </div>
      `;
    } else if (a.reproductive_status === 'en_celo') {
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-1.5 rounded-md text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>❤️</span>
          <span>En Celo (Apta servicio o IA)</span>
        </div>
      `;
    } else if (a.reproductive_status === 'lactando') {
      reproBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-1.5 rounded-md text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>🍼</span>
          <span>Lactando / Ternero al pie</span>
        </div>
      `;
    }

    let slaughterBadge = '';
    if (a.is_slaughter_ready) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-2 rounded-md text-xs font-semibold flex items-center space-x-1.5 my-1.5">
          <span>🎯</span>
          <span class="truncate">¡Listo para Faena! (${a.weight_kg} kg de ${a.target_weight_kg || 420}k)</span>
        </div>
      `;
    } else if (a.slaughter_progress_pct && a.slaughter_progress_pct >= 50) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 p-2 rounded-md text-xs font-medium space-y-1 my-1.5">
          <div class="flex justify-between items-center text-[11px]">
            <span class="font-bold text-slate-700 dark:text-slate-300 flex items-center gap-1">
              <span>🎯</span>
              <span>A Faena: ${a.weight_kg} / ${a.target_weight_kg || 420} kg</span>
            </span>
            <span class="font-bold bg-slate-200 dark:bg-slate-700 px-1.5 py-0.5 rounded text-[10px]">${a.slaughter_progress_pct}%</span>
          </div>
          <div class="w-full bg-slate-200 dark:bg-slate-700 h-1.5 rounded-full overflow-hidden">
            <div class="bg-slate-700 dark:bg-slate-300 h-full rounded-full" style="width: ${a.slaughter_progress_pct}%"></div>
          </div>
          <p class="text-[10px] text-slate-500 dark:text-slate-400 font-medium truncate">${a.slaughter_projection_text || ''}</p>
        </div>
      `;
    } else if (a.slaughter_target_date) {
      slaughterBadge = `
        <div class="bg-slate-50 dark:bg-slate-800/80 text-slate-700 dark:text-slate-300 border border-slate-200 dark:border-slate-700 p-1.5 rounded-md text-xs font-medium flex items-center space-x-1.5 my-1.5">
          <span>🔪</span>
          <span class="truncate">${a.slaughter_status_text || 'Faena programada: ' + a.slaughter_target_date}</span>
        </div>
      `;
    }

    return `
      <div class="bg-white dark:bg-slate-900 p-4 sm:p-5 rounded-lg shadow-sm border ${isSelected ? 'border-slate-900 dark:border-slate-100 ring-2 ring-slate-900/20 dark:ring-white/20' : (isWithdrawal ? 'border-rose-400/50' : 'border-slate-200/80 dark:border-slate-800/80')} ear-tag-card flex flex-col justify-between">
        <div>
          <div class="flex justify-between items-center mb-2">
            <div class="flex items-center space-x-2">
              ${canManage ? `
                <input type="checkbox" onchange="window.toggleAnimalSelection('${a.id}')" ${isSelected ? 'checked' : ''} class="w-4 h-4 text-slate-900 rounded border border-slate-300 focus:ring-slate-500 cursor-pointer" title="Seleccionar para acción en lote">
              ` : ''}
              <div class="ear-tag-badge text-base">
                <span>🏷️</span>
                <span>${escapeHtml(a.tag_number)}</span>
              </div>
            </div>
            <span class="text-xs font-semibold px-2 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200/60 dark:border-slate-700/60">
              ${genderIcon} ${a.gender === 'hembra' ? 'Hembra' : 'Macho'}
            </span>
          </div>

          <h4 class="font-extrabold text-slate-900 dark:text-white text-base leading-tight mt-1">${escapeHtml(a.name || 'Sin apodo')}</h4>
          <p class="text-xs font-semibold text-slate-400 dark:text-slate-500 mb-1.5">${escapeHtml(a.breed)} • ${escapeHtml(a.category_name || 'Hacienda')}</p>

          ${reproBadge}
          ${slaughterBadge}

          <div class="bg-slate-50 dark:bg-slate-800/50 p-2.5 rounded-md border border-slate-200/60 dark:border-slate-700/60 my-1.5 space-y-1 text-xs">
            <div class="flex justify-between font-medium text-slate-500 dark:text-slate-400">
              <span>📍 Potrero:</span>
              <span class="font-bold text-slate-900 dark:text-slate-100 truncate ml-1">${escapeHtml(a.paddock_name || 'Sin asignar')}</span>
            </div>
            <div class="flex justify-between font-medium text-slate-500 dark:text-slate-400">
              <span>🐄 Rodeo:</span>
              <span class="font-bold text-slate-900 dark:text-slate-100 truncate ml-1">${escapeHtml(a.batch_name || 'Sin lote')}</span>
            </div>
          </div>

          <div class="my-1.5">
            ${isWithdrawal ? `
              <div class="bg-rose-500/10 border border-rose-500/30 text-rose-800 dark:text-rose-300 p-2 rounded-md text-xs font-semibold flex items-center space-x-1.5">
                <span class="text-rose-600">⚠️</span>
                <span>Carencia activa (${a.withdrawal_days_left}d)</span>
              </div>
            ` : `
              <div class="bg-slate-50 dark:bg-slate-800/60 border border-slate-200/80 dark:border-slate-700/80 text-slate-600 dark:text-slate-400 p-1.5 rounded-md text-xs font-medium flex items-center space-x-1.5">
                <span>🟢</span>
                <span>Apto Faena / Sano</span>
              </div>
            `}
          </div>
        </div>

        <div class="pt-3 border-t border-slate-100 dark:border-slate-800 mt-2">
          <div class="flex justify-between items-end mb-3">
            <div>
              <span class="text-[10px] font-bold text-slate-400 uppercase block">Peso Actual:</span>
              <span class="text-2xl font-black text-slate-900 dark:text-white tabular-nums">${a.weight_kg} <span class="text-xs font-bold text-slate-400">kg</span></span>
            </div>
            <div class="text-right">
              <span class="text-[10px] font-bold text-slate-400 uppercase block">Ganancia Diaria:</span>
              ${a.gdp_kg_day !== null && a.gdp_kg_day !== undefined ? `
                <span class="inline-flex items-center gap-1 font-bold text-xs px-2 py-0.5 rounded-lg ${a.gdp_kg_day >= 0.8 ? 'gdp-badge-excelente' : (a.gdp_kg_day >= 0.4 ? 'gdp-badge-bueno' : (a.gdp_kg_day >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'))}">
                  <span>${a.gdp_kg_day >= 0 ? '📈' : '📉'}</span>
                  <span>${a.gdp_text}</span>
                </span>
              ` : `
                <span class="text-[11px] text-slate-400 font-semibold italic">${a.gdp_text || 'Sin datos'}</span>
              `}
            </div>
          </div>

          <div class="${canManage ? 'grid grid-cols-2 gap-2' : ''}">
            <button onclick="window.openAnimalCard('${a.id}')" class="${canManage ? 'py-2' : 'w-full py-2'} bg-slate-900 hover:bg-slate-800 text-white font-bold text-xs rounded-xl shadow-xs transition active:scale-95 flex items-center justify-center space-x-1">
              <span>🔍 Ver Ficha</span>
            </button>
            ${canManage ? `
              <button onclick="window.openAnimalWeigh('${a.id}')" class="py-2 bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 font-bold text-xs rounded-xl border border-slate-200/80 dark:border-slate-700/80 transition active:scale-95 flex items-center justify-center space-x-1">
                <span>⚖️ Pesar</span>
              </button>
            ` : ''}
          </div>
        </div>
      </div>
    `;
  }).join('');

  const tableBody = document.getElementById('animalsTableBody');
  if (tableBody) {
    tableBody.innerHTML = filtered.map(a => {
      const isSelected = state.selectedAnimalIds && state.selectedAnimalIds.has(a.id);
      const gdpClass = a.gdp_kg_day >= 0.8 ? 'gdp-badge-excelente' : (a.gdp_kg_day >= 0.4 ? 'gdp-badge-bueno' : (a.gdp_kg_day >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'));
      const gdpText = a.gdp_kg_day !== null && a.gdp_kg_day !== undefined ? `${a.gdp_kg_day >= 0 ? '+' : ''}${a.gdp_kg_day} kg/d` : '-';
      
      let reproText = '<span class="text-slate-500">Normal</span>';
      if (a.reproductive_status === 'prenada') {
        const isMat = a.is_maternity_alert || (a.days_to_calving !== null && a.days_to_calving <= 25 && a.days_to_calving >= 0);
        reproText = `<span class="${isMat ? 'bg-rose-100 text-rose-900 border border-rose-300 font-black' : 'bg-purple-100 text-purple-900 border border-purple-300 font-bold'} px-2 py-0.5 rounded text-[11px] block text-center">${isMat ? '🚨 Parto ' + a.days_to_calving + 'd' : '🤰 ' + (a.gestation_progress_pct || 0) + '% (' + (a.gestation_days || 0) + 'd)'}</span>`;
      } else if (a.reproductive_status === 'en_celo') {
        reproText = `<span class="bg-pink-100 text-pink-900 border border-pink-300 px-2 py-0.5 rounded text-[11px] font-black">❤️ En Celo</span>`;
      } else if (a.reproductive_status === 'lactando') {
        reproText = `<span class="bg-sky-100 text-sky-900 border border-sky-300 px-2 py-0.5 rounded text-[11px] font-black">🍼 Lactando</span>`;
      }
      
      if (a.is_slaughter_ready) {
        reproText += ` <span class="bg-emerald-100 text-emerald-950 border border-emerald-400 px-2 py-0.5 rounded text-[10px] font-black block mt-0.5">🎉 Listo Faena</span>`;
      } else if (a.slaughter_progress_pct && a.slaughter_progress_pct >= 50) {
        reproText += ` <span class="bg-amber-100 text-amber-950 border border-amber-300 px-2 py-0.5 rounded text-[10px] font-bold block mt-0.5">🎯 Faena ${a.slaughter_progress_pct}%</span>`;
      } else if (a.slaughter_target_date) {
        reproText += ` <span class="bg-amber-100 text-amber-950 border border-amber-300 px-2 py-0.5 rounded text-[10px] font-bold block mt-0.5">🔪 Faena</span>`;
      }

      return `
        <tr class="hover:bg-slate-50 transition ${isSelected ? 'bg-amber-50/40' : ''}">
          <td class="py-3 px-3 text-center">
            ${canManage ? `
              <input type="checkbox" onchange="window.toggleAnimalSelection('${a.id}')" ${isSelected ? 'checked' : ''} class="w-4 h-4 text-amber-600 rounded cursor-pointer">
            ` : `
              <input type="checkbox" disabled class="w-4 h-4 text-slate-300 opacity-20 cursor-not-allowed">
            `}
          </td>
          <td class="py-3 px-3">
            <div class="ear-tag-badge text-xs"><span>🏷️</span><span>${escapeHtml(a.tag_number)}</span></div>
          </td>
          <td class="py-3 px-3 font-black text-slate-900">${a.name ? escapeHtml(a.name) : '<span class="text-slate-400 font-normal italic">Sin apodo</span>'}</td>
          <td class="py-3 px-3 text-xs font-bold text-slate-700">${escapeHtml(a.category_name || '-')}</td>
          <td class="py-3 px-3 text-xs text-slate-600">${escapeHtml(a.breed)} (${a.gender === 'hembra' ? '♀ Hembra' : '♂ Macho'})</td>
          <td class="py-3 px-3 text-right font-black text-slate-900">${a.weight_kg} kg</td>
          <td class="py-3 px-3 text-center">
            <span class="text-xs font-black px-2 py-0.5 rounded-lg ${gdpClass}">${gdpText}</span>
          </td>
          <td class="py-3 px-3 text-center text-xs font-bold">${reproText}</td>
          <td class="py-3 px-3 text-xs font-bold text-slate-700">${escapeHtml(a.paddock_name || 'Sin potrero')}</td>
          <td class="py-3 px-3 text-center">
            <div class="flex items-center justify-center space-x-1.5">
              <button onclick="window.openAnimalCard('${a.id}')" class="px-2.5 py-1 bg-slate-900 hover:bg-slate-800 text-white font-bold text-xs rounded-lg shadow-xs" title="Ver Ficha">🔍 Ficha</button>
              ${canManage ? `
                <button onclick="window.openAnimalWeigh('${a.id}')" class="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-700 text-white font-black text-xs rounded-lg shadow-xs" title="Pesar">⚖️ Pesar</button>
              ` : ''}
            </div>
          </td>
        </tr>
      `;
    }).join('');
  }
}

export function setAnimalViewMode(mode) {
  state.animalViewMode = mode;
  const cardsBtn = document.getElementById('btnAnimalViewCards');
  const tableBtn = document.getElementById('btnAnimalViewTable');
  const grid = document.getElementById('animalsGrid');
  const table = document.getElementById('animalsTableView');

  if (mode === 'table') {
    if (cardsBtn) cardsBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-amber-200 hover:text-white';
    if (tableBtn) tableBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-amber-400 text-slate-950 shadow-sm';
    if (grid) grid.classList.add('hidden');
    if (table) table.classList.remove('hidden');
  } else {
    if (cardsBtn) cardsBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-amber-400 text-slate-950 shadow-sm';
    if (tableBtn) tableBtn.className = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-amber-200 hover:text-white';
    if (grid) grid.classList.remove('hidden');
    if (table) table.classList.add('hidden');
  }
}

export function sortAnimalsTable(col) {
  if (state.animalSortColumn === col) {
    state.animalSortDirection = state.animalSortDirection === 'asc' ? 'desc' : 'asc';
  } else {
    state.animalSortColumn = col;
    state.animalSortDirection = 'asc';
  }

  const label = document.getElementById('activeAnimalSortLabel');
  if (label) {
    const colNames = {
      tag: 'Caravana',
      name: 'Nombre',
      weight: 'Peso',
      gdp: 'Ganancia GDP'
    };
    label.textContent = `${colNames[col] || col} (${state.animalSortDirection === 'asc' ? 'Ascendente ⬆' : 'Descendente ⬇'})`;
  }

  ['tag', 'name', 'weight', 'gdp'].forEach(c => {
    const icon = document.getElementById(`sortAnimIcon-${c}`);
    if (icon) {
      if (c === col) {
        icon.textContent = state.animalSortDirection === 'asc' ? '▲' : '▼';
        icon.className = 'text-xs text-amber-600 font-black';
      } else {
        icon.textContent = '↕';
        icon.className = 'text-xs text-slate-400';
      }
    }
  });

  renderAnimals();
}

export function toggleAnimalSelection(id) {
  if (getActiveRole() === 'VIEWER') return;
  if (!state.selectedAnimalIds) state.selectedAnimalIds = new Set();
  if (state.selectedAnimalIds.has(id)) {
    state.selectedAnimalIds.delete(id);
  } else {
    state.selectedAnimalIds.add(id);
  }
  updateBulkActionsBar();
  renderAnimals();
}

export function toggleSelectAllAnimals(checked) {
  if (getActiveRole() === 'VIEWER') return;
  if (!state.selectedAnimalIds) state.selectedAnimalIds = new Set();
  const visible = state.visibleAnimals || state.animals;
  if (checked) {
    visible.forEach(a => state.selectedAnimalIds.add(a.id));
  } else {
    state.selectedAnimalIds.clear();
  }
  updateBulkActionsBar();
  renderAnimals();
}

export function updateBulkActionsBar() {
  const isViewer = getActiveRole() === 'VIEWER';
  const bar = document.getElementById('bulkActionsBar');
  if (bar) {
    bar.classList.toggle('hidden', isViewer);
  }
  if (isViewer) return;

  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  const badge = document.getElementById('selectedCountBadge');
  const btn = document.getElementById('btnBulkDelete');
  const allChk = document.getElementById('selectAllAnimalsChk');

  if (badge) {
    if (count > 0) {
      badge.textContent = `${count} seleccionados`;
      badge.classList.remove('hidden');
    } else {
      badge.classList.add('hidden');
    }
  }

  if (btn) {
    btn.disabled = count === 0;
    btn.innerHTML = `<i data-lucide="trash-2" class="w-4 h-4"></i><span>🗑️ Eliminar (${count})</span>`;
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  }

  if (allChk && state.visibleAnimals && state.visibleAnimals.length > 0) {
    allChk.checked = state.visibleAnimals.every(a => state.selectedAnimalIds.has(a.id));
  }
}

export function openBulkDeleteModal() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para eliminar hacienda', 'error');
    return;
  }
  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  if (count === 0) return;

  const countText = document.getElementById('bulkDeleteCountText');
  if (countText) countText.textContent = `Se eliminarán ${count} animales seleccionados de la trazabilidad`;

  const preview = document.getElementById('bulkDeleteTagsPreview');
  if (preview) {
    const selectedAnimals = state.animals.filter(a => state.selectedAnimalIds.has(a.id));
    preview.innerHTML = selectedAnimals.map(a => `
      <span class="bg-slate-100 text-slate-800 px-2 py-0.5 rounded text-xs border border-slate-300">
        ${a.tag_number} (${a.name || a.category_name || 'Animal'})
      </span>
    `).join('');
  }

  const modal = document.getElementById('bulkDeleteModal');
  if (modal) modal.classList.remove('hidden');
}

export async function confirmBulkDelete(refreshCallback) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para eliminar hacienda', 'error');
    return;
  }
  const count = state.selectedAnimalIds ? state.selectedAnimalIds.size : 0;
  if (count === 0) return;

  const deduct = document.getElementById('bulkDeleteDeductStock')?.checked ?? true;
  const ids = Array.from(state.selectedAnimalIds);

  try {
    const resData = await animalsApi.bulkDelete(ids, deduct);
    state.selectedAnimalIds.clear();
    closeModal('bulkDeleteModal');
    sounds.playWarningTone();
    showToast(`${resData?.deleted_count || count} animales eliminados correctamente`, 'success');
    await loadAnimals();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch {
    showToast('Error al eliminar los animales seleccionados', 'error');
  }
}

export async function openAnimalCard(idOrTag) {
  try {
    const data = await animalsApi.getByIdOrTag(idOrTag);
    state.currentCardAnimalId = data.id;
    state.currentCardAnimalData = data;

    document.getElementById('cardAnimalTag').textContent = data.tag_number;
    document.getElementById('cardAnimalName').textContent = data.name || 'Sin apodo registrado';
    document.getElementById('cardAnimalBreedGender').textContent = `${data.breed} • ${data.gender === 'hembra' ? 'Hembra' : 'Macho'} • ${data.category_name || ''}`;
    document.getElementById('cardAnimalCategory').textContent = data.category_name || '-';
    document.getElementById('cardAnimalWeight').textContent = `${data.weight_kg} kg`;
    document.getElementById('cardAnimalPaddock').textContent = data.paddock_name || 'Sin potrero';
    document.getElementById('cardAnimalBatch').textContent = data.batch_name || 'Sin lote';

    const gdpValEl = document.getElementById('cardAnimalGdp');
    const gdpBadgeEl = document.getElementById('cardAnimalGdpBadge');
    if (gdpValEl) {
      gdpValEl.textContent = data.gdp_text || 'Sin datos';
      gdpValEl.className = data.gdp_kg_day >= 0 ? "text-base sm:text-lg font-black text-emerald-700" : "text-base sm:text-lg font-black text-rose-700";
    }
    if (gdpBadgeEl) {
      const gdpLevelLabels = {
        'excelente': '🟢 Excelente (Invernada)',
        'bueno': '🟢 Buen Aumento',
        'mantenimiento': '🟡 Mantenimiento',
        'alerta': '🔴 Pérdida de Peso',
        'inicial': '⚪ 1er Pesaje'
      };
      gdpBadgeEl.textContent = gdpLevelLabels[data.gdp_level] || data.gdp_level || 'Normal';
    }

    const healthBanner = document.getElementById('cardAnimalHealthBanner');
    if (healthBanner) {
      if (data.is_under_withdrawal) {
        const sourceLabel = data.withdrawal_source === 'individual' ? 'Tratamiento Individual' : 'Tratamiento del Lote';
        healthBanner.className = "p-3.5 rounded-xl border-2 bg-rose-50 border-rose-400 text-rose-900 flex items-start space-x-3";
        healthBanner.innerHTML = `
          <span class="text-2xl">🚨</span>
          <div>
            <span class="font-black text-sm uppercase block">Hacienda bajo Carencia Sanitaria (${sourceLabel})</span>
            <p class="text-xs font-medium mt-0.5">
              Tratado con <strong>${data.withdrawal_medicine}</strong>. No apto para faena hasta el <strong>${data.withdrawal_end_date}</strong> (faltan <strong>${data.withdrawal_days_left} días</strong>).
            </p>
          </div>
        `;
      } else {
        healthBanner.className = "p-3.5 rounded-xl border-2 bg-emerald-50 border-emerald-400 text-emerald-900 flex items-center space-x-3";
        healthBanner.innerHTML = `
          <span class="text-2xl">🟢</span>
          <div>
            <span class="font-black text-sm uppercase block">Apto para Faena y Comercialización</span>
            <p class="text-xs font-medium mt-0.5">Sin tiempos de espera sanitarios vigentes. Cumplimiento de normas SENASA.</p>
          </div>
        `;
      }
    }

    // Mostrar/ocultar formulario de tratamiento individual solo para OWNER / VET
    const canTreat = ['OWNER', 'VET'].includes(getActiveRole());
    const treatBox = document.getElementById('cardIndividualTreatmentBox');
    if (treatBox) {
      treatBox.classList.toggle('hidden', !canTreat);
      if (canTreat) {
        const supSel = document.getElementById('cardTreatmentSupply');
        if (supSel) {
          const vetSupplies = (state.supplies || []).filter(s => (s.supply_type || '').toLowerCase().includes('vet') || (s.withdrawal_days || 0) > 0 || true);
          supSel.innerHTML = vetSupplies.length > 0
            ? vetSupplies.map(s => `<option value="${s.id}">${s.name} (${s.withdrawal_days || 0}d carencia)</option>`).join('')
            : '<option value="">Sin insumos cargados</option>';
        }
        const whSel = document.getElementById('cardTreatmentWarehouse');
        if (whSel) {
          const warehouses = state.warehouses || [];
          whSel.innerHTML = '<option value="">Sin descontar depósito</option>' +
            warehouses.map(w => `<option value="${w.id}">${w.name}</option>`).join('');
        }
      }
    }

    const isViewer = getActiveRole() === 'VIEWER';
    const reproSelect = document.getElementById('cardEditReproStatus');
    if (reproSelect) {
      reproSelect.value = data.reproductive_status || 'normal';
      reproSelect.disabled = isViewer;
    }

    const insInput = document.getElementById('cardEditInseminationDate');
    if (insInput) {
      insInput.value = data.insemination_date || '';
      insInput.disabled = isViewer;
    }

    const calvingInput = document.getElementById('cardEditCalvingDate');
    if (calvingInput) {
      calvingInput.value = data.expected_calving_date || '';
      calvingInput.disabled = isViewer;
    }

    const targetWeightInput = document.getElementById('cardEditTargetWeight');
    if (targetWeightInput) {
      targetWeightInput.value = data.target_weight_kg || 420;
      targetWeightInput.disabled = isViewer;
    }

    const slaughterInput = document.getElementById('cardEditSlaughterDate');
    if (slaughterInput) {
      slaughterInput.value = data.slaughter_target_date || data.projected_slaughter_date || '';
      slaughterInput.disabled = isViewer;
    }

    const stageSel = document.getElementById('cardEditPregnancyStage');
    if (stageSel) {
      stageSel.value = data.pregnancy_stage || '';
      stageSel.disabled = isViewer;
    }

    const motherSel = document.getElementById('cardEditMotherId');
    if (motherSel) {
      const cows = (state.animals || []).filter(x => x.id !== data.id && x.gender === 'hembra');
      motherSel.innerHTML = '<option value="">Sin asignar</option>' +
        cows.map(c => `<option value="${c.id}" ${c.id === data.mother_id ? 'selected' : ''}>${c.tag_number}${c.name ? ' (' + c.name + ')' : ''}</option>`).join('');
      motherSel.disabled = isViewer;
    }

    const fatherSel = document.getElementById('cardEditFatherId');
    if (fatherSel) {
      const bulls = (state.animals || []).filter(x => x.id !== data.id && x.gender === 'macho');
      fatherSel.innerHTML = '<option value="">Sin asignar</option>' +
        bulls.map(b => `<option value="${b.id}" ${b.id === data.father_id ? 'selected' : ''}>${b.tag_number}${b.name ? ' (' + b.name + ')' : ''}</option>`).join('');
      fatherSel.disabled = isViewer;
    }

    const saveCardBtn = document.getElementById('btnSaveAnimalCardRepro');
    if (saveCardBtn) saveCardBtn.classList.toggle('hidden', isViewer);
    const weighFromCardBtn = document.getElementById('btnAnimalWeighFromCard');
    if (weighFromCardBtn) weighFromCardBtn.classList.toggle('hidden', isViewer);

    updateCardReproUI(data);
    updateCardSlaughterUI(data);

    const weighBody = document.getElementById('cardAnimalWeighingsBody');
    const weighEvents = (data.events || []).filter(e => e.event_type === 'pesaje');
    if (weighBody) {
      if (weighEvents.length === 0) {
        weighBody.innerHTML = `<tr><td colspan="5" class="text-center py-3 text-slate-400 font-bold">No hay pesajes registrados</td></tr>`;
      } else {
        weighBody.innerHTML = weighEvents.map(ev => {
          const gainText = ev.interval_gain_kg !== undefined ? (ev.interval_gain_kg >= 0 ? `+${ev.interval_gain_kg} kg` : `${ev.interval_gain_kg} kg`) : '-';
          const gainClass = ev.interval_gain_kg > 0 ? 'text-emerald-700 font-bold' : (ev.interval_gain_kg < 0 ? 'text-rose-700 font-bold' : 'text-slate-500');
          const gdpText = ev.interval_gdp_text || (ev.interval_gdp ? `+${ev.interval_gdp} kg/d` : '-');
          const gdpClass = ev.interval_gdp >= 0.8 ? 'gdp-badge-excelente' : (ev.interval_gdp >= 0.4 ? 'gdp-badge-bueno' : (ev.interval_gdp >= 0 ? 'gdp-badge-mantenimiento' : 'gdp-badge-alerta'));

          return `
            <tr class="hover:bg-slate-50">
              <td class="py-2.5 px-3 font-bold text-slate-700">${ev.event_date}</td>
              <td class="py-2.5 px-3 font-black text-slate-900 text-base">${ev.weight_kg} kg</td>
              <td class="py-2.5 px-3 ${gainClass}">${gainText} ${ev.interval_days ? `<span class="text-[11px] text-slate-400 font-normal">(${ev.interval_days}d)</span>` : ''}</td>
              <td class="py-2.5 px-3">
                ${ev.interval_gdp_text ? `<span class="text-xs font-black px-2 py-0.5 rounded ${gdpClass} inline-block">${gdpText}</span>` : '<span class="text-slate-400 text-xs italic">1er pesaje</span>'}
              </td>
              <td class="py-2.5 px-3 text-slate-600 font-medium">${ev.description || ''} <span class="text-slate-400 text-xs">(${ev.operator_name || 'Operario'})</span></td>
            </tr>
          `;
        }).join('');
      }
    }

    const vacBody = document.getElementById('cardAnimalVaccinesBody');
    if (vacBody) {
      const individualTreatments = (data.events || [])
        .filter(ev => ['tratamiento', 'vacuna', 'desparasitacion'].includes((ev.event_type || '').toLowerCase()))
        .map(ev => ({
          date: ev.event_date || '-',
          origin: 'Individual',
          supply: ev.supply_name || ev.description || 'Tratamiento individual',
          dose: ev.dose ? `${ev.dose}` : '1',
          withdrawal: ev.withdrawal_end_date ? `Hasta ${ev.withdrawal_end_date}` : 'Sin carencia'
        }));

      const batchTreatments = (data.batch_vaccines || []).map(v => ({
        date: v.application_date || '-',
        origin: 'Lote',
        supply: v.supply_name || '-',
        dose: `${v.dose_per_head || 0} ${v.unit_of_measure || ''}/cab`,
        withdrawal: v.withdrawal_end_date ? `Hasta ${v.withdrawal_end_date}` : `${v.withdrawal_days || 0} días`
      }));

      const combined = [...individualTreatments, ...batchTreatments].sort((a, b) => (b.date || '').localeCompare(a.date || ''));

      if (combined.length === 0) {
        vacBody.innerHTML = `<tr><td colspan="5" class="text-center py-3 text-slate-400 font-bold">Sin tratamientos ni vacunas registradas</td></tr>`;
      } else {
        vacBody.innerHTML = combined.map(t => `
          <tr class="hover:bg-slate-50">
            <td class="py-2.5 px-3 font-bold text-slate-700">${t.date}</td>
            <td class="py-2.5 px-3">
              <span class="text-[10px] font-black uppercase px-2 py-0.5 rounded ${t.origin === 'Individual' ? 'bg-indigo-100 text-indigo-800' : 'bg-slate-100 text-slate-700'}">${t.origin}</span>
            </td>
            <td class="py-2.5 px-3 font-bold text-slate-900">${t.supply}</td>
            <td class="py-2.5 px-3 font-medium text-slate-600">${t.dose}</td>
            <td class="py-2.5 px-3 font-bold text-slate-700">${t.withdrawal}</td>
          </tr>
        `).join('');
      }
    }

    const notesEl = document.getElementById('cardAnimalNotesText');
    if (notesEl) notesEl.textContent = data.notes || 'Sin observaciones registradas.';

    renderAnimalWeightChart(weighEvents, data.gdp_text);

    const modal = document.getElementById('animalCardModal');
    if (modal) modal.classList.remove('hidden');

    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  } catch (e) {
    showToast('Error al abrir la ficha del animal', 'error');
  }
}

export async function submitAnimalTreatment() {
  const animal = state.currentAnimalCard;
  if (!animal || !animal.id) {
    showToast('No hay una caravana abierta para tratar', 'error');
    return;
  }

  const supplyId = document.getElementById('cardTreatmentSupply')?.value;
  const dose = parseFloat(document.getElementById('cardTreatmentDose')?.value);
  const warehouseId = document.getElementById('cardTreatmentWarehouse')?.value || null;
  const description = document.getElementById('cardTreatmentNotes')?.value.trim() || null;

  if (!supplyId) {
    showToast('Seleccioná un medicamento o vacuna', 'error');
    return;
  }
  if (!dose || dose <= 0) {
    showToast('Ingresá una dosis mayor a 0', 'error');
    return;
  }

  try {
    const res = await animalsApi.recordTreatment(animal.id, {
      supply_id: supplyId,
      dose: dose,
      warehouse_id: warehouseId,
      description: description
    });

    sounds.playPositiveChime();
    const carenciaMsg = res.withdrawal_end_date
      ? ` Carencia activa hasta ${res.withdrawal_end_date}.`
      : ' Sin carencia farmacológica.';
    showToast(`Tratamiento individual registrado (${res.supply_name}).${carenciaMsg}`, 'success');

    const notesInput = document.getElementById('cardTreatmentNotes');
    if (notesInput) notesInput.value = '';

    await loadAnimals();
    await openAnimalCard(animal.id);
  } catch (e) {
    showToast(e.message || 'Error al registrar tratamiento individual', 'error');
  }
}

export function updateCardReproUI(data) {
  const badge = document.getElementById('cardReproStatusBadge');
  const status = data.reproductive_status || 'normal';

  if (badge) {
    if (status === 'prenada') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded bg-purple-600 text-white shadow-xs";
      badge.textContent = `🤰 Preñada (${data.calving_status_text || 'En gestación'})`;
    } else if (status === 'en_celo') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded bg-pink-500 text-white shadow-xs";
      badge.textContent = `❤️ En Celo`;
    } else if (status === 'lactando') {
      badge.className = "text-xs font-black px-2.5 py-1 rounded bg-sky-600 text-white shadow-xs";
      badge.textContent = `🍼 Lactando`;
    } else {
      badge.className = "text-xs font-black px-2.5 py-1 rounded bg-slate-200 text-slate-800";
      badge.textContent = `Normal / Vacía`;
    }
  }

  const widget = document.getElementById('cardGestationalWidget');
  if (status === 'prenada') {
    if (widget) widget.classList.remove('hidden');

    const trimEl = document.getElementById('cardGestationalTrimester');
    if (trimEl) trimEl.textContent = data.gestation_trimester || '1er Tercio de Gestación';

    const labelEl = document.getElementById('cardGestationalProgressLabel');
    if (labelEl) labelEl.textContent = `Día ${data.gestation_days || 0} de 283 (${data.gestation_progress_pct || 0}%)`;

    const barEl = document.getElementById('cardGestationalProgressBar');
    if (barEl) barEl.style.width = `${Math.min(100, Math.max(0, data.gestation_progress_pct || 0))}%`;

    const tactoDateEl = document.getElementById('cardTactoDate');
    if (tactoDateEl) tactoDateEl.textContent = data.tacto_date || '-';
    const tactoBadgeEl = document.getElementById('cardTactoBadge');
    if (tactoBadgeEl) tactoBadgeEl.textContent = data.tacto_status || data.tacto_badge || '-';

    const dryingDateEl = document.getElementById('cardDryingDate');
    if (dryingDateEl) dryingDateEl.textContent = data.drying_date || '-';
    const dryingBadgeEl = document.getElementById('cardDryingBadge');
    if (dryingBadgeEl) dryingBadgeEl.textContent = data.drying_status || data.drying_badge || '-';

    const calvingDateEl = document.getElementById('cardCalvingWindowDate');
    if (calvingDateEl) calvingDateEl.textContent = data.expected_calving_date || '-';
    const calvingBadgeEl = document.getElementById('cardCalvingWindowBadge');
    if (calvingBadgeEl) calvingBadgeEl.textContent = data.calving_status_text || '-';

    const matAlert = document.getElementById('cardMaternityAlertBox');
    if (matAlert) {
      if (data.is_maternity_alert || (data.days_to_calving !== null && data.days_to_calving <= 25 && data.days_to_calving >= 0)) {
        matAlert.classList.remove('hidden');
      } else {
        matAlert.classList.add('hidden');
      }
    }
  } else {
    if (widget) widget.classList.add('hidden');
  }

  onCardEditReproChange();
  updateCardCalvingCountdown();
}

export function onCardEditReproChange() {
  const status = document.getElementById('cardEditReproStatus')?.value;
  const widget = document.getElementById('cardGestationalWidget');
  if (widget) {
    if (status === 'prenada') {
      widget.classList.remove('hidden');
      calcCardGestational();
    } else {
      widget.classList.add('hidden');
    }
  }
}

export function calcCardGestational() {
  const insInput = document.getElementById('cardEditInseminationDate');
  const calvingInput = document.getElementById('cardEditCalvingDate');
  if (!insInput || !insInput.value) return;

  const insDate = new Date(insInput.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const calvingDate = new Date(insDate);
  calvingDate.setDate(calvingDate.getDate() + 283);
  const calvingIso = calvingDate.toISOString().split('T')[0];
  if (calvingInput) calvingInput.value = calvingIso;

  const tactoDate = new Date(insDate);
  tactoDate.setDate(tactoDate.getDate() + 45);
  const dryingDate = new Date(insDate);
  dryingDate.setDate(dryingDate.getDate() + 223);

  const gestationDays = Math.max(0, Math.round((today - insDate) / (1000 * 60 * 60 * 24)));
  const progressPct = Math.min(100, Math.max(0, Math.round((gestationDays / 283) * 100)));

  const labelEl = document.getElementById('cardGestationalProgressLabel');
  if (labelEl) labelEl.textContent = `Día ${gestationDays} de 283 (${progressPct}%)`;

  const barEl = document.getElementById('cardGestationalProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const trimEl = document.getElementById('cardGestationalTrimester');
  if (trimEl) {
    if (gestationDays <= 94) trimEl.textContent = '1er Tercio (0-94d • Fijación Embrionaria)';
    else if (gestationDays <= 188) trimEl.textContent = '2do Tercio (95-188d • Crecimiento Estable)';
    else trimEl.textContent = '3er Tercio (189-283d • Máximo Desarrollo)';
  }

  const tactoDateEl = document.getElementById('cardTactoDate');
  if (tactoDateEl) tactoDateEl.textContent = tactoDate.toISOString().split('T')[0];

  const dryingDateEl = document.getElementById('cardDryingDate');
  if (dryingDateEl) dryingDateEl.textContent = dryingDate.toISOString().split('T')[0];

  const calvingDateEl = document.getElementById('cardCalvingWindowDate');
  if (calvingDateEl) calvingDateEl.textContent = calvingIso;

  updateCardCalvingCountdown();
}

export function calcCardFromCalving() {
  const calvingInput = document.getElementById('cardEditCalvingDate');
  const insInput = document.getElementById('cardEditInseminationDate');
  if (!calvingInput || !calvingInput.value) return;

  const calvingDate = new Date(calvingInput.value + 'T00:00:00');
  const insDate = new Date(calvingDate);
  insDate.setDate(insDate.getDate() - 283);
  if (insInput) insInput.value = insDate.toISOString().split('T')[0];

  calcCardGestational();
}

export function updateCardCalvingCountdown() {
  const input = document.getElementById('cardEditCalvingDate');
  const display = document.getElementById('cardCalvingCountdownDisplay');
  const calvingWindowBadge = document.getElementById('cardCalvingWindowBadge');
  const matAlert = document.getElementById('cardMaternityAlertBox');
  if (!input || !display) return;

  if (!input.value) {
    display.textContent = 'Sin fecha estimada fijada';
    if (calvingWindowBadge) calvingWindowBadge.textContent = 'Sin fecha';
    return;
  }

  const targetDate = new Date(input.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const diffDays = Math.round((targetDate - today) / (1000 * 60 * 60 * 24));
  if (diffDays > 0) {
    display.textContent = `⏳ Faltan ${diffDays} días para que nazca`;
    display.className = "text-[11px] font-black text-purple-700 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `Faltan ${diffDays}d`;
    if (matAlert) {
      if (diffDays <= 25) matAlert.classList.remove('hidden');
      else matAlert.classList.add('hidden');
    }
  } else if (diffDays === 0) {
    display.textContent = `🚨 ¡Fecha estimada de parto es HOY!`;
    display.className = "text-[11px] font-black text-rose-600 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `¡Parto HOY!`;
    if (matAlert) matAlert.classList.remove('hidden');
  } else {
    display.textContent = `⚠️ Cumplida hace ${Math.abs(diffDays)} días`;
    display.className = "text-[11px] font-bold text-slate-500 block mt-0.5";
    if (calvingWindowBadge) calvingWindowBadge.textContent = `Hace ${Math.abs(diffDays)}d`;
    if (matAlert) matAlert.classList.add('hidden');
  }
}

export function setCardTargetWeight(kg) {
  const input = document.getElementById('cardEditTargetWeight');
  if (input) {
    input.value = kg;
    updateCardSlaughterProjection();
  }
}

export function updateCardSlaughterUI(data) {
  const currentWeight = data.weight_kg || 0;
  const targetWeight = data.target_weight_kg || 420;

  const currentVsTarget = document.getElementById('cardCurrentVsTargetWeightText');
  if (currentVsTarget) currentVsTarget.textContent = `${currentWeight} kg de ${targetWeight} kg`;

  const progressPct = currentWeight > 0 ? Math.min(100, Math.max(0, Math.round((currentWeight / targetWeight) * 100))) : 0;
  const pctEl = document.getElementById('cardSlaughterProgressPct');
  if (pctEl) pctEl.textContent = `${progressPct}%`;

  const barEl = document.getElementById('cardSlaughterProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const kgLeft = Math.max(0, targetWeight - currentWeight);
  const kgLeftEl = document.getElementById('cardSlaughterKgLeft');
  if (kgLeftEl) kgLeftEl.textContent = `${kgLeft.toFixed(1)} kg`;

  const gdp = data.gdp_kg_day && data.gdp_kg_day > 0.05 ? data.gdp_kg_day : 0.65;
  const gdpRateEl = document.getElementById('cardSlaughterGdpRate');
  if (gdpRateEl) gdpRateEl.textContent = data.gdp_text || `+${gdp.toFixed(2)} kg/d`;

  const daysLeft = Math.ceil(kgLeft / gdp);
  const daysLeftEl = document.getElementById('cardSlaughterDaysLeft');
  if (daysLeftEl) daysLeftEl.textContent = `~${daysLeft} días`;

  const projDateEl = document.getElementById('cardSlaughterDateProj');
  if (projDateEl) projDateEl.textContent = data.projected_slaughter_date || '-';

  const readyBox = document.getElementById('cardSlaughterReadyBox');
  const readyBadge = document.getElementById('cardSlaughterReadyBadge');
  if (currentWeight >= targetWeight && currentWeight > 0) {
    if (readyBox) readyBox.classList.remove('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded bg-emerald-600 text-white shadow-xs";
      readyBadge.textContent = `🎉 ¡Listo para Faena! (${currentWeight} kg)`;
    }
  } else {
    if (readyBox) readyBox.classList.add('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded bg-amber-200 text-amber-950 shadow-xs";
      readyBadge.textContent = `En Engorde (${progressPct}%)`;
    }
  }

  const simSlider = document.getElementById('cardSimGdpSlider');
  if (simSlider) {
    simSlider.value = (data.gdp_kg_day && data.gdp_kg_day > 0.1 ? data.gdp_kg_day : 0.90).toFixed(2);
    onCardSimGdpChange();
  }

  updateCardSlaughterCountdown();
}

export function updateCardSlaughterProjection() {
  const currentWeight = state.currentCardAnimalData ? (state.currentCardAnimalData.weight_kg || 0) : 0;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const kgLeft = Math.max(0, targetWeight - currentWeight);
  const progressPct = currentWeight > 0 ? Math.min(100, Math.max(0, Math.round((currentWeight / targetWeight) * 100))) : 0;

  const currentVsTarget = document.getElementById('cardCurrentVsTargetWeightText');
  if (currentVsTarget) currentVsTarget.textContent = `${currentWeight} kg de ${targetWeight} kg`;

  const pctEl = document.getElementById('cardSlaughterProgressPct');
  if (pctEl) pctEl.textContent = `${progressPct}%`;

  const barEl = document.getElementById('cardSlaughterProgressBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const kgLeftEl = document.getElementById('cardSlaughterKgLeft');
  if (kgLeftEl) kgLeftEl.textContent = `${kgLeft.toFixed(1)} kg`;

  const gdp = state.currentCardAnimalData && state.currentCardAnimalData.gdp_kg_day > 0.05 ? state.currentCardAnimalData.gdp_kg_day : 0.65;
  const daysLeft = Math.ceil(kgLeft / gdp);
  const daysLeftEl = document.getElementById('cardSlaughterDaysLeft');
  if (daysLeftEl) daysLeftEl.textContent = `~${daysLeft} días`;

  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const projDate = new Date(today);
  projDate.setDate(projDate.getDate() + daysLeft);
  const projIso = projDate.toISOString().split('T')[0];

  const projDateEl = document.getElementById('cardSlaughterDateProj');
  if (projDateEl) projDateEl.textContent = projIso;

  const slaughterInput = document.getElementById('cardEditSlaughterDate');
  if (slaughterInput && !slaughterInput.value) {
    slaughterInput.value = projIso;
  }

  const readyBox = document.getElementById('cardSlaughterReadyBox');
  const readyBadge = document.getElementById('cardSlaughterReadyBadge');
  if (currentWeight >= targetWeight && currentWeight > 0) {
    if (readyBox) readyBox.classList.remove('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded bg-emerald-600 text-white shadow-xs";
      readyBadge.textContent = `🎉 ¡Listo para Faena! (${currentWeight} kg)`;
    }
  } else {
    if (readyBox) readyBox.classList.add('hidden');
    if (readyBadge) {
      readyBadge.className = "text-xs font-black px-2.5 py-1 rounded bg-amber-200 text-amber-950 shadow-xs";
      readyBadge.textContent = `En Engorde (${progressPct}%)`;
    }
  }

  onCardSimGdpChange();
  updateCardSlaughterCountdown();
}

export function onCardSimGdpChange() {
  const slider = document.getElementById('cardSimGdpSlider');
  const display = document.getElementById('cardSimGdpDisplay');
  const resultText = document.getElementById('cardSimResultText');
  if (!slider || !display) return;

  const simGdp = parseFloat(slider.value) || 0.85;
  display.textContent = `+${simGdp.toFixed(2)} kg/día`;

  const currentWeight = state.currentCardAnimalData ? (state.currentCardAnimalData.weight_kg || 0) : 0;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const kgLeft = Math.max(0, targetWeight - currentWeight);

  if (kgLeft <= 0) {
    if (resultText) resultText.textContent = 'El animal ya completó el peso objetivo de faena.';
    return;
  }

  const baseGdp = state.currentCardAnimalData && state.currentCardAnimalData.gdp_kg_day > 0.05 ? state.currentCardAnimalData.gdp_kg_day : 0.65;
  const baseDays = Math.ceil(kgLeft / baseGdp);
  const simDays = Math.ceil(kgLeft / simGdp);
  const diffDays = baseDays - simDays;

  if (resultText) {
    if (diffDays > 0) {
      resultText.innerHTML = `Con suplementación a <strong>+${simGdp.toFixed(2)} kg/d</strong>, alcanzará el peso en <strong>${simDays} días</strong> (<span class="text-emerald-700 font-bold">${diffDays} días antes</span>).`;
    } else if (diffDays < 0) {
      resultText.innerHTML = `A <strong>+${simGdp.toFixed(2)} kg/d</strong> tardará <strong>${simDays} días</strong> (<span class="text-rose-700 font-bold">${Math.abs(diffDays)} días más</span>).`;
    } else {
      resultText.innerHTML = `Ritmo actual proyectado: <strong>${simDays} días</strong> para completar <strong>${kgLeft.toFixed(1)} kg</strong>.`;
    }
  }
}

export function updateCardSlaughterCountdown() {
  const input = document.getElementById('cardEditSlaughterDate');
  const display = document.getElementById('cardSlaughterCountdownDisplay');
  if (!input || !display) return;

  if (!input.value) {
    display.textContent = 'Sin fecha fijada';
    return;
  }

  const targetDate = new Date(input.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const diffDays = Math.round((targetDate - today) / (1000 * 60 * 60 * 24));
  if (diffDays > 0) {
    display.textContent = `🔪 Faena en ${diffDays} días (${input.value})`;
    display.className = "text-[11px] font-black text-amber-800 block mt-0.5";
  } else if (diffDays === 0) {
    display.textContent = `🔪 ¡Fecha de faena es HOY!`;
    display.className = "text-[11px] font-black text-rose-600 block mt-0.5";
  } else {
    display.textContent = `Fecha cumplida hace ${Math.abs(diffDays)} días`;
    display.className = "text-[11px] font-bold text-slate-500 block mt-0.5";
  }
}

export async function saveCardAnimalReproStatus() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para modificar la ficha del animal', 'error');
    return;
  }
  if (!state.currentCardAnimalId) return;

  const repro = document.getElementById('cardEditReproStatus').value;
  const insDate = document.getElementById('cardEditInseminationDate')?.value || null;
  const calvingDate = document.getElementById('cardEditCalvingDate')?.value || null;
  const targetWeight = parseFloat(document.getElementById('cardEditTargetWeight')?.value) || 420;
  const slaughterDate = document.getElementById('cardEditSlaughterDate')?.value || null;
  const pregnancyStage = document.getElementById('cardEditPregnancyStage')?.value || null;
  const motherId = document.getElementById('cardEditMotherId')?.value || null;
  const fatherId = document.getElementById('cardEditFatherId')?.value || null;

  try {
    await animalsApi.updateStatus(state.currentCardAnimalId, {
      reproductive_status: repro,
      insemination_date: insDate,
      expected_calving_date: calvingDate,
      slaughter_target_date: slaughterDate,
      target_weight_kg: targetWeight,
      pregnancy_stage: pregnancyStage,
      mother_id: motherId,
      father_id: fatherId
    });

    sounds.playPositiveChime();
    showToast('Estado reproductivo, gestación y faena guardados', 'success');
    await loadAnimals();
    await openAnimalCard(state.currentCardAnimalId);
  } catch {
    showToast('Error al actualizar el estado reproductivo y faena', 'error');
  }
}

export function onNewAnimalReproChange() {
  const status = document.getElementById('newAnimalReproStatus')?.value;
  const insBox = document.getElementById('newAnimalInseminationBox');
  const calvingBox = document.getElementById('newAnimalCalvingBox');

  if (status === 'prenada' || status === 'en_celo') {
    if (insBox) insBox.classList.remove('hidden');
    if (calvingBox) calvingBox.classList.remove('hidden');
    calcNewAnimalGestational();
  } else {
    if (insBox) insBox.classList.add('hidden');
    if (calvingBox) calvingBox.classList.add('hidden');
  }
}

export function calcNewAnimalGestational() {
  const insInput = document.getElementById('newAnimalInseminationDate');
  const calvingInput = document.getElementById('newAnimalCalvingDate');
  if (!insInput || !insInput.value) return;

  const insDate = new Date(insInput.value + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const calvingDate = new Date(insDate);
  calvingDate.setDate(calvingDate.getDate() + 283);
  const calvingIso = calvingDate.toISOString().split('T')[0];
  if (calvingInput) calvingInput.value = calvingIso;

  const gestationDays = Math.max(0, Math.round((today - insDate) / (1000 * 60 * 60 * 24)));
  const progressPct = Math.min(100, Math.max(0, Math.round((gestationDays / 283) * 100)));

  const textEl = document.getElementById('newAnimalGestationDaysText');
  if (textEl) textEl.textContent = `Días de Gestación: ${gestationDays} / 283d (${progressPct}%)`;

  const barEl = document.getElementById('newAnimalGestationBar');
  if (barEl) barEl.style.width = `${progressPct}%`;

  const tactoDate = new Date(insDate);
  tactoDate.setDate(tactoDate.getDate() + 45);
  const tactoEl = document.getElementById('newAnimalTactoPreview');
  if (tactoEl) tactoEl.textContent = tactoDate.toISOString().split('T')[0];

  const dryingDate = new Date(insDate);
  dryingDate.setDate(dryingDate.getDate() + 223);
  const dryingEl = document.getElementById('newAnimalDryingPreview');
  if (dryingEl) dryingEl.textContent = dryingDate.toISOString().split('T')[0];
}

export function calcNewAnimalFromCalving() {
  const calvingInput = document.getElementById('newAnimalCalvingDate');
  const insInput = document.getElementById('newAnimalInseminationDate');
  if (!calvingInput || !calvingInput.value) return;

  const calvingDate = new Date(calvingInput.value + 'T00:00:00');
  const insDate = new Date(calvingDate);
  insDate.setDate(insDate.getDate() - 283);
  if (insInput) insInput.value = insDate.toISOString().split('T')[0];

  calcNewAnimalGestational();
}

export function setNewAnimalTargetWeight(kg) {
  const input = document.getElementById('newAnimalTargetWeight');
  if (input) {
    input.value = kg;
    calcNewAnimalSlaughterProjection();
  }
}

export function calcNewAnimalSlaughterProjection() {
  const weight = parseFloat(document.getElementById('newAnimalWeight')?.value) || 0;
  const targetWeight = parseFloat(document.getElementById('newAnimalTargetWeight')?.value) || 420;
  const previewText = document.getElementById('newAnimalSlaughterPreviewText');
  const slaughterInput = document.getElementById('newAnimalSlaughterDate');

  if (weight <= 0) {
    if (previewText) previewText.textContent = 'Ingresa el peso actual para calcular la fecha de llegada a faena.';
    return;
  }

  const kgLeft = Math.max(0, targetWeight - weight);
  if (kgLeft === 0) {
    if (previewText) previewText.innerHTML = `🎉 <strong>¡Peso alcanzado!</strong> Este animal ya supera el objetivo de ${targetWeight} kg.`;
    if (slaughterInput) slaughterInput.value = new Date().toISOString().split('T')[0];
    return;
  }

  const gdp = 0.65;
  const daysLeft = Math.ceil(kgLeft / gdp);
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const projDate = new Date(today);
  projDate.setDate(projDate.getDate() + daysLeft);
  const projIso = projDate.toISOString().split('T')[0];

  if (previewText) {
    previewText.innerHTML = `Faltan <strong>${kgLeft.toFixed(1)} kg</strong>. Al ritmo promedio (+0.65 kg/d) alcanzará <strong>${targetWeight} kg</strong> en <strong>~${daysLeft} días</strong> (${projIso}).`;
  }
  if (slaughterInput && !slaughterInput.value) {
    slaughterInput.value = projIso;
  }
}

export function openAnimalWeighFromCard() {
  if (state.currentCardAnimalId) {
    closeModal('animalCardModal');
    openAnimalWeigh(state.currentCardAnimalId);
  }
}

export function openAnimalWeigh(idOrTag) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para registrar pesajes', 'error');
    return;
  }
  const animal = (state.animals || []).find(a => a.id === idOrTag || a.tag_number === idOrTag);
  if (!animal) return;
  state.activeAnimalIdForWeigh = animal.id;
  state.currentWeighPrevWeight = animal.weight_kg || 0;

  const notice = document.getElementById('weighAnimalTagNotice');
  if (notice) notice.textContent = `Caravana: ${animal.tag_number} (${animal.name || animal.breed}) • Último peso: ${animal.weight_kg} kg`;

  const input = document.getElementById('weighInputKg');
  if (input) {
    input.value = animal.weight_kg || '';
    setTimeout(() => input.focus(), 150);
  }

  const preview = document.getElementById('weighLivePreview');
  if (preview) preview.classList.add('hidden');

  const modal = document.getElementById('animalWeighModal');
  if (modal) modal.classList.remove('hidden');
}

export function onWeighInputChange() {
  const preview = document.getElementById('weighLivePreview');
  const input = document.getElementById('weighInputKg');
  if (!preview || !input) return;

  const newW = parseFloat(input.value);
  const prevW = state.currentWeighPrevWeight || 0;
  if (!newW || newW <= 0 || !prevW) {
    preview.classList.add('hidden');
    return;
  }

  const diff = Math.round((newW - prevW) * 10.0) / 10.0;
  const days = 30;
  const estGdp = Math.round((diff / days) * 100.0) / 100.0;

  preview.classList.remove('hidden');
  const diffEl = document.getElementById('weighPreviewDiff');
  const gdpEl = document.getElementById('weighPreviewGdp');
  const descEl = document.getElementById('weighPreviewDesc');
  const levelBadge = document.getElementById('weighPreviewGdpLevel');

  if (diffEl) {
    diffEl.textContent = (diff >= 0 ? `+${diff}` : `${diff}`) + ' kg';
    diffEl.className = diff >= 0 ? "text-sm font-black text-emerald-800" : "text-sm font-black text-rose-800";
  }
  if (gdpEl) {
    gdpEl.textContent = (estGdp >= 0 ? `+${estGdp}` : `${estGdp}`) + ' kg/día aprox.';
  }
  if (descEl) {
    descEl.textContent = `Último peso registrado: ${prevW} kg • Variación estimada en manga`;
  }
  if (levelBadge) {
    if (diff > 15) {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded bg-emerald-200 text-emerald-900 uppercase';
      levelBadge.textContent = '¡Excelente Ganancia!';
    } else if (diff >= 0) {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded bg-teal-200 text-teal-900 uppercase';
      levelBadge.textContent = 'Aumento Normal';
    } else {
      levelBadge.className = 'text-[10px] font-black px-2 py-0.5 rounded bg-rose-200 text-rose-900 uppercase';
      levelBadge.textContent = '⚠️ Pérdida de Peso';
    }
  }
}

export async function submitAnimalWeighing(refreshCallback) {
  if (!state.activeAnimalIdForWeigh) return;
  const weight = parseFloat(document.getElementById('weighInputKg')?.value);
  if (!weight || weight <= 0) {
    showToast('Ingresa un peso válido en kg', 'error');
    return;
  }

  const op = document.getElementById('weighOperator')?.value.trim();
  const notes = document.getElementById('weighNotes')?.value.trim();

  try {
    const respData = await executeWithOfflineFallback({
      endpoint: `/api/animals/${encodeURIComponent(state.activeAnimalIdForWeigh)}/weigh`,
      method: 'POST',
      body: {
        weight_kg: weight,
        operator_name: op || 'Operario de Manga',
        notes: notes || 'Pesaje registrado en control'
      },
      label: `Pesaje caravana: ${weight} kg`
    });

    closeModal('animalWeighModal');
    sounds.playPositiveChime();

    if (respData && respData.offlineQueued) {
      sounds.speak(`Pesaje de ${weight} kilos guardado offline`);
      showToast(`Sin señal: pesaje de ${weight} kg guardado en cola offline`, 'warning');
      return;
    }

    if (respData && respData.new_gdp_text) {
      sounds.speak(`Pesaje registrado: ${weight} kilos. Ganancia diaria de ${respData.new_gdp_kg_day} kilos por día.`);
      showToast(`Pesaje de ${weight} kg registrado • GDP: ${respData.new_gdp_text}`, 'success');
    } else {
      sounds.speak(`Pesaje registrado: ${weight} kilos`);
      showToast(`Pesaje de ${weight} kg registrado`, 'success');
    }

    await loadAnimals();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch {
    showToast('Error al registrar el pesaje', 'error');
  }
}

export function openNewAnimalModal() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para crear animales', 'error');
    return;
  }
  const catSel = document.getElementById('newAnimalCategory');
  if (catSel && state.categories) {
    catSel.innerHTML = state.categories.map(c => `<option value="${c.id}">${c.name}</option>`).join('');
  }

  const batchSel = document.getElementById('newAnimalBatch');
  if (batchSel && state.batches) {
    batchSel.innerHTML = state.batches.map(b => `<option value="${b.id}">${b.name} (${b.paddock_name})</option>`).join('');
  }

  const tagEl = document.getElementById('newAnimalTag');
  const nameEl = document.getElementById('newAnimalName');
  const weightEl = document.getElementById('newAnimalWeight');
  const rfidEl = document.getElementById('newAnimalRfid');
  const notesEl = document.getElementById('newAnimalNotes');
  const reproEl = document.getElementById('newAnimalReproStatus');
  const calvEl = document.getElementById('newAnimalCalvingDate');
  const slaughtEl = document.getElementById('newAnimalSlaughterDate');

  if (tagEl) tagEl.value = '';
  if (nameEl) nameEl.value = '';
  if (weightEl) weightEl.value = '';
  if (rfidEl) rfidEl.value = '';
  if (notesEl) notesEl.value = '';
  if (reproEl) reproEl.value = 'normal';
  if (calvEl) calvEl.value = '';
  if (slaughtEl) slaughtEl.value = '';

  onNewAnimalReproChange();
  const modal = document.getElementById('newAnimalModal');
  if (modal) modal.classList.remove('hidden');
}

export async function submitNewAnimal() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no tiene permisos para crear animales', 'error');
    return;
  }
  const tag = document.getElementById('newAnimalTag')?.value.trim();
  if (!tag) {
    showToast('El número de caravana es obligatorio', 'error');
    return;
  }

  const catId = document.getElementById('newAnimalCategory')?.value;
  const breed = document.getElementById('newAnimalBreed')?.value;
  const gender = document.getElementById('newAnimalGender')?.value;
  const batchId = document.getElementById('newAnimalBatch')?.value;
  const name = document.getElementById('newAnimalName')?.value.trim();
  const weight = parseFloat(document.getElementById('newAnimalWeight')?.value) || 0;
  const rfid = document.getElementById('newAnimalRfid')?.value.trim();
  const notes = document.getElementById('newAnimalNotes')?.value.trim();
  const repro = document.getElementById('newAnimalReproStatus')?.value;
  const insDate = document.getElementById('newAnimalInseminationDate')?.value || null;
  const calvingDate = document.getElementById('newAnimalCalvingDate')?.value || null;
  const targetWeight = parseFloat(document.getElementById('newAnimalTargetWeight')?.value) || 420;
  const slaughterDate = document.getElementById('newAnimalSlaughterDate')?.value || null;

  try {
    await animalsApi.create({
      tag_number: tag,
      name: name || null,
      category_id: catId,
      breed: breed,
      gender: gender,
      batch_id: batchId,
      weight_kg: weight,
      rfid_chip: rfid || null,
      notes: notes || null,
      reproductive_status: repro,
      insemination_date: insDate,
      expected_calving_date: calvingDate,
      slaughter_target_date: slaughterDate,
      target_weight_kg: targetWeight
    });

    closeModal('newAnimalModal');
    sounds.playPositiveChime();
    showToast(`Caravana ${tag.toUpperCase()} registrada con éxito`, 'success');
    await loadAnimals();
  } catch (e) {
    showToast(e.message || 'Error al registrar la caravana', 'error');
  }
}

export function renderAnimalWeightChart(events, gdpText) {
  if (typeof Chart === 'undefined') return;
  const canvas = document.getElementById('cardAnimalWeightChart');
  if (!canvas) return;

  if (state.animalWeightChart) {
    state.animalWeightChart.destroy();
    state.animalWeightChart = null;
  }

  const notice = document.getElementById('cardChartGdpNotice');
  if (notice && gdpText) notice.textContent = `Ganancia: ${gdpText}`;

  const weighings = (events || []).filter(e => e.event_type === 'pesaje');
  if (weighings.length === 0) return;

  const sorted = [...weighings].sort((a, b) => (a.event_date || '').localeCompare(b.event_date || ''));
  const labels = sorted.map(e => e.event_date);
  const data = sorted.map(e => e.weight_kg);

  const isDark = state.theme === 'dark';
  const textColor = isDark ? '#e2e8f0' : '#334155';
  const gridColor = isDark ? 'rgba(255, 255, 255, 0.1)' : 'rgba(0, 0, 0, 0.06)';

  state.animalWeightChart = new Chart(canvas, {
    type: 'line',
    data: {
      labels: labels,
      datasets: [{
        label: 'Peso (kg)',
        data: data,
        borderColor: '#10b981',
        backgroundColor: 'rgba(16, 185, 129, 0.15)',
        fill: true,
        tension: 0.3,
        pointBackgroundColor: '#047857',
        pointBorderColor: '#ffffff',
        pointBorderWidth: 2,
        pointRadius: 6,
        pointHoverRadius: 8
      }]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { display: false },
        tooltip: {
          callbacks: {
            label: function(ctx) {
              const idx = ctx.dataIndex;
              const val = ctx.raw;
              const prev = idx > 0 ? sorted[idx - 1].weight_kg : null;
              if (prev !== null) {
                const diff = (val - prev).toFixed(1);
                return ` Peso: ${val} kg (${diff >= 0 ? '+' : ''}${diff} kg)`;
              }
              return ` Peso: ${val} kg (Inicial)`;
            }
          }
        }
      },
      scales: {
        x: {
          grid: { display: false },
          ticks: { color: textColor, font: { size: 10, weight: 'bold' } }
        },
        y: {
          grid: { color: gridColor },
          ticks: {
            color: textColor,
            callback: v => `${v} kg`
          }
        }
      }
    }
  });
}

if (typeof window !== 'undefined') {
  window.addEventListener('roleChanged', () => {
    renderAnimals();
    updateBulkActionsBar();
  });
}
