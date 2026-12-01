// AgroStock Ganadero - Módulo de Potreros, Croquis 2D, Lotes y Tareas Semanales
import { state } from '../state.js';
import { paddocksApi, batchesApi, categoriesApi } from '../api.js';
import { showToast, closeModal, escapeHtml, withButtonLoading, hapticFeedback } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';
import { getActiveRole } from './rbac.js';
import { renderPaddockGisMap } from './fieldOps.js';

let draggedPaddockInfo = null;
let pendingTransfer = null;

// ==================== CARGA DE DATOS ====================

export async function loadPaddocks() {
  try {
    state.paddocks = await paddocksApi.getAll();
  } catch (err) {
    console.error('Error al cargar potreros:', err);
  }
}

export async function loadCategories() {
  try {
    state.categories = await categoriesApi.getAll();
  } catch (err) {
    console.error('Error al cargar categorías:', err);
  }
}

export async function loadBatches() {
  try {
    state.batches = await batchesApi.getAll();

    const canManage = ['OWNER', 'FOREMAN'].includes(getActiveRole());
    const tbody = document.getElementById('batchesTableBody');
    if (tbody) {
      if (state.batches.length === 0) {
        tbody.innerHTML = `
          <tr>
            <td colspan="5" class="py-10 text-center">
              <div class="empty-state-box max-w-sm mx-auto">
                <span class="text-4xl">🐄</span>
                <h4 class="font-black text-slate-800 text-base mt-2">No hay lotes de hacienda creados</h4>
                <p class="text-xs text-slate-500 mt-1 mb-3">Comienza creando tu primer lote para asignar cabezas a un potrero.</p>
                ${canManage ? `<button onclick="window.openNewBatchModal()" class="px-4 py-2 bg-emerald-700 text-white font-black text-xs rounded-xl shadow">+ Crear Primer Lote</button>` : `<span class="text-xs text-slate-400 font-semibold italic">Modo solo lectura</span>`}
              </div>
            </td>
          </tr>
        `;
      } else {
        tbody.innerHTML = state.batches.map(b => `
          <tr class="hover:bg-slate-50 transition">
            <td class="py-3.5 px-4 font-black text-slate-900">${escapeHtml(b.name)}</td>
            <td class="py-3.5 px-4">
              <span class="bg-slate-100 text-slate-800 text-xs px-2.5 py-1 rounded font-bold">
                ${escapeHtml(b.category_name || '')}
              </span>
            </td>
            <td class="py-3.5 px-4 text-slate-700 font-bold">${escapeHtml(b.paddock_name || '')}</td>
            <td class="py-3.5 px-4 text-right font-black text-slate-900 text-lg">${b.head_count}</td>
            <td class="py-3.5 px-4 text-center">
              ${canManage ? `
                <div class="flex items-center justify-center space-x-1.5">
                  <button onclick="window.selectBatchForManga('${b.id}')" class="text-xs bg-amber-500 hover:bg-amber-600 text-slate-950 font-black px-3 py-1.5 rounded-xl transition shadow-xs flex items-center gap-1" title="Contar en Manga">
                    <span>🤠 Manga</span>
                  </button>
                  <button onclick="window.openEditBatchModal('${b.id}')" class="text-xs bg-slate-100 hover:bg-slate-200 text-slate-800 font-bold px-2.5 py-1.5 rounded-xl border border-slate-300 transition" title="Editar lote">
                    <span>✏️</span>
                  </button>
                  <button onclick="window.openDeleteBatchModal('${b.id}')" class="text-xs bg-rose-50 hover:bg-rose-100 text-rose-700 font-bold px-2.5 py-1.5 rounded-xl border border-rose-300 transition" title="Eliminar lote">
                    <span>🗑️</span>
                  </button>
                </div>
              ` : `
                <span class="text-xs text-slate-400 font-bold bg-slate-100 px-2.5 py-1 rounded-lg">Solo lectura</span>
              `}
            </td>
          </tr>
        `).join('');
      }
    }

    const mangaSelect = document.getElementById('mangaBatchSelect');
    if (mangaSelect) {
      mangaSelect.innerHTML = state.batches.map(b => `
        <option value="${b.id}">${b.name} (${b.head_count} cab en ${b.paddock_name})</option>
      `).join('');
    }

    if (!state.selectedMangaBatchId && state.batches.length > 0) {
      state.selectedMangaBatchId = state.batches[0].id;
    }
  } catch (err) {
    console.error('Error al cargar lotes:', err);
  }
}

// ==================== CROQUIS 2D & VISTAS ====================

export function setPaddockViewMode(mode) {
  state.paddockViewMode = mode;
  const mapBtn = document.getElementById('btnPaddockViewMap');
  const gisBtn = document.getElementById('btnPaddockViewGis');
  const gridBtn = document.getElementById('btnPaddockViewGrid');
  const croquisEl = document.getElementById('paddocksCroquisView');
  const gisEl = document.getElementById('paddocksGisView');
  const gridEl = document.getElementById('paddocksGrid');

  const activeCls = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 bg-white dark:bg-slate-700 text-emerald-950 dark:text-emerald-300 shadow-sm dark:border dark:border-emerald-500/40';
  const inactiveCls = 'px-3 py-1.5 rounded-lg text-xs font-black transition flex items-center space-x-1.5 text-slate-600 dark:text-slate-300 hover:text-slate-950 dark:hover:text-white';

  if (mapBtn) mapBtn.className = mode === 'map' ? activeCls : inactiveCls;
  if (gisBtn) gisBtn.className = mode === 'gis' ? activeCls : inactiveCls;
  if (gridBtn) gridBtn.className = mode === 'grid' ? activeCls : inactiveCls;

  if (croquisEl) croquisEl.classList.toggle('hidden', mode !== 'map');
  if (gisEl) gisEl.classList.toggle('hidden', mode !== 'gis');
  if (gridEl) gridEl.classList.toggle('hidden', mode !== 'grid');

  if (mode === 'gis' && state.summary && state.summary.paddocks) {
    renderPaddockGisMap(state.summary.paddocks);
  }
}

export function renderPaddockCroquis(paddocks) {
  renderPaddockGisMap(paddocks);
  const container = document.getElementById('paddocksCroquisView');
  if (!container || !paddocks) return;

  const plotCards = paddocks.map(p => {
    const isOccupied = p.total_heads > 0;
    const levelClass = {
      'optimo': 'plot-optimo',
      'atencion': 'plot-atencion',
      'sobrepastoreo': 'plot-sobrepastoreo',
      'descanso': 'plot-descanso',
      'recuperado': 'plot-recuperado'
    }[p.rotation_level] || 'bg-white border-slate-300';

    const statusPillClass = {
      'optimo': 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 font-bold',
      'atencion': 'bg-amber-500/15 text-amber-700 dark:text-amber-400 border border-amber-500/25 font-bold',
      'sobrepastoreo': 'bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 font-bold',
      'descanso': 'bg-slate-200/80 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-300/50 dark:border-slate-700 font-bold',
      'recuperado': 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 font-bold'
    }[p.rotation_level] || 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 font-medium';

    const gridCol = p.grid_col || 'auto';
    const gridRow = p.grid_row || 'auto';
    const heatmapClass = state.showHeatmap ? getPaddockHeatmapClass(p.stocking_rate) : '';

    return `
      <div class="croquis-plot ${levelClass} ${heatmapClass} paddock-drop-zone p-4 sm:p-5 flex flex-col justify-between shadow-sm cursor-pointer transition"
           style="grid-column: ${gridCol}; grid-row: ${gridRow};"
           ${isOccupied ? `draggable="true" ondragstart="window.handlePaddockDragStart(event, '${p.id}', '${escapeHtml(p.name)}', '${escapeHtml(p.batch_name || 'Rodeo')}', ${p.total_heads})"` : ''}
           ondragover="window.handlePaddockDragOver(event)"
           ondragleave="window.handlePaddockDragLeave(event)"
           ondrop="window.handlePaddockDrop(event, '${p.id}', '${escapeHtml(p.name)}')"
           onclick="window.openMovePaddockFor('${p.id}')"
           title="Haga clic para detalles o arrastre hacia otro potrero para rotar hacienda">
        
        <div>
          <div class="flex justify-between items-start gap-2 mb-2">
            <div>
              <div class="flex items-center space-x-1.5">
                <span class="croquis-tranquera text-[10px] font-black px-1.5 py-0.5 rounded bg-amber-100 text-amber-900 dark:bg-amber-500/20 dark:text-amber-300 border border-amber-300/60 dark:border-amber-500/30">🚪 TRANQUERA</span>
                <span class="text-[10px] font-bold text-slate-500 dark:text-slate-400 uppercase tracking-wider">División</span>
              </div>
              <h4 class="font-black text-slate-900 dark:text-white text-base sm:text-lg leading-tight mt-0.5">${escapeHtml(p.name)}</h4>
              <span class="text-xs font-bold text-slate-600 dark:text-slate-300">${p.hectares} ha</span>
            </div>
            
            <span class="text-xs px-2.5 py-1 rounded ${statusPillClass} shadow-xs whitespace-nowrap">
              ${escapeHtml(p.rotation_badge || (isOccupied ? 'Ocupado' : 'Libre'))}
            </span>
          </div>

          <div class="bg-white/75 dark:bg-slate-900/75 backdrop-blur-xs p-2 rounded-md border border-black/5 dark:border-slate-700/70 space-y-1 mb-3 text-xs">
            <div class="flex items-center space-x-1.5 text-slate-700 dark:text-slate-200 font-semibold truncate" title="${escapeHtml(p.forage_type || 'Pastura natural')}">
              <span>🌾</span>
              <span class="truncate">${escapeHtml(p.forage_type || 'Pastura Natural')}</span>
            </div>
            <div class="flex items-center space-x-1.5 text-sky-800 dark:text-sky-300 font-bold truncate" title="${escapeHtml(p.water_source || 'Aguada')}">
              <span>💧</span>
              <span class="truncate">${escapeHtml(p.water_source || 'Bebedero')}</span>
            </div>
          </div>
        </div>

        <div class="border-t-2 border-black/5 dark:border-slate-700/60 pt-3">
          ${isOccupied ? `
            <div class="bg-white/90 dark:bg-slate-900/85 p-2.5 rounded-md border border-emerald-400/30 dark:border-emerald-500/30 mb-2.5 shadow-xs">
              <div class="flex items-center justify-between text-xs">
                <span class="font-black text-slate-800 dark:text-slate-100 truncate">${escapeHtml(p.batch_name || 'Rodeo General')}</span>
                <span class="text-[11px] font-bold text-slate-500 dark:text-slate-400">${escapeHtml(p.category_name || '')}</span>
              </div>
              <div class="flex justify-between items-baseline mt-1">
                <span class="text-2xl font-black text-slate-900 dark:text-white">${p.total_heads} <span class="text-xs font-bold text-slate-500 dark:text-slate-400">cabezas</span></span>
                <span class="text-xs font-black ${p.stocking_rate > 1.25 ? 'text-rose-800 dark:text-rose-400' : 'text-slate-800 dark:text-slate-200'}">
                  ${p.stocking_ev_ha ? p.stocking_ev_ha + ' EV/ha' : p.stocking_rate + ' v/ha'}
                </span>
              </div>
              <div class="flex items-center justify-between text-[11px] font-bold text-slate-600 dark:text-slate-300 mt-1.5 pt-1 border-t border-black/5 dark:border-slate-700/60">
                <span>Biomasa: ${Math.round(p.total_weight_kg || 0).toLocaleString()} kg (${p.total_ev || 0} EV)</span>
                <span class="px-2 py-0.5 rounded text-[10px] ${p.stocking_level === 'sobrepastoreo' ? 'bg-rose-100 text-rose-800 dark:bg-rose-500/20 dark:text-rose-300 font-black' : (p.stocking_level === 'optimo' ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-300 font-bold' : 'bg-amber-100 text-amber-800 dark:bg-amber-500/20 dark:text-amber-300')}">${p.stocking_badge || ''}</span>
              </div>
            </div>
          ` : `
            <div class="bg-white/70 dark:bg-slate-900/70 p-2.5 rounded-md border border-slate-200/50 dark:border-slate-700/60 mb-2.5 text-center">
              <span class="text-xs font-bold text-slate-500 dark:text-slate-300 block">🌿 Potrero sin animales</span>
              <span class="text-xs font-black text-emerald-800 dark:text-emerald-400 block mt-0.5">${p.rotation_desc || 'En descanso'}</span>
            </div>
          `}

          <button onclick="event.stopPropagation(); window.openMovePaddockFor('${p.id}')"
                  class="w-full py-2 bg-slate-900 hover:bg-slate-800 dark:bg-slate-700 dark:hover:bg-slate-600 dark:border dark:border-slate-600 text-white text-xs font-black rounded-xl shadow transition active:scale-95 flex items-center justify-center space-x-1.5">
            <span>🔄</span>
            <span>${isOccupied ? 'Mudar / Rotar Hacienda' : 'Ingresar Hacienda Aquí'}</span>
          </button>
        </div>
      </div>
    `;
  }).join('');

  container.innerHTML = `
    <div class="croquis-blueprint p-4 sm:p-6 shadow-inner">
      <div class="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-3 mb-4 pb-3 border-b-2 border-slate-300 dark:border-slate-700">
        <div class="flex items-center space-x-3">
          <div class="bg-slate-900 dark:bg-slate-800 dark:border dark:border-slate-700 text-amber-300 p-2 rounded-md text-xl font-black shadow">
            🗺️
          </div>
          <div>
            <h3 class="text-base sm:text-lg font-black text-slate-900 dark:text-white">Plano General de Potreros • Estancia Santa María</h3>
            <p class="text-xs text-slate-600 dark:text-slate-400 font-medium">Croquis esquemático 2D con aguadas, tipos de pastura y alambrados perimetrales</p>
          </div>
        </div>
        <div class="flex items-center space-x-2 text-xs font-bold bg-white/90 dark:bg-slate-800/90 text-slate-700 dark:text-slate-200 px-3 py-1.5 rounded-xl border border-slate-300 dark:border-slate-600 shadow-xs">
          <span>🧭 Orientación:</span>
          <span class="text-slate-900 dark:text-white font-black">Norte ⬆️</span>
        </div>
      </div>

      <div class="flex flex-wrap items-center gap-2 mb-4 text-[11px] font-semibold text-slate-600 dark:text-slate-400">
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-emerald-500"></span> Pastoreo Óptimo (≤ 7d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-amber-500"></span> Atención (8-14d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-rose-500"></span> Sobrepastoreo (> 14d)</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-slate-400"></span> En Descanso</span>
        <span class="bg-slate-100 dark:bg-slate-800 px-2 py-0.5 rounded-md border border-slate-200 dark:border-slate-700 flex items-center gap-1.5"><span class="w-2 h-2 rounded-full bg-emerald-600"></span> Listo / Recuperado</span>
      </div>

      <div class="grid grid-cols-1 md:grid-cols-4 gap-3 sm:gap-4 auto-rows-fr">
        ${plotCards}
      </div>
    </div>
  `;
}

export function togglePaddockHeatmap() {
  state.showHeatmap = !state.showHeatmap;
  const btn = document.getElementById('btnHeatmapToggle');
  if (btn) {
    btn.classList.toggle('bg-amber-500', state.showHeatmap);
    btn.classList.toggle('text-white', state.showHeatmap);
  }
  hapticFeedback('light');
  if (state.summary && state.summary.paddocks) {
    renderPaddockCroquis(state.summary.paddocks);
  }
}

export function getPaddockHeatmapClass(rate) {
  if (rate >= 1.25) return 'heatmap-critical';
  if (rate >= 0.8) return 'heatmap-warning';
  if (rate >= 0.4) return 'heatmap-optimal';
  return 'heatmap-low';
}

// ==================== DRAG & DROP ====================

export function handlePaddockDragStart(e, paddockId, paddockName, batchName, heads) {
  draggedPaddockInfo = { id: paddockId, name: paddockName, batchName, heads };
  e.dataTransfer.setData('text/plain', paddockId);
  e.dataTransfer.effectAllowed = 'move';
  hapticFeedback('light');
}

export function handlePaddockDragOver(e) {
  e.preventDefault();
  e.dataTransfer.dropEffect = 'move';
  const target = e.currentTarget;
  if (!target.classList.contains('drag-over')) {
    target.classList.add('drag-over');
  }
}

export function handlePaddockDragLeave(e) {
  e.currentTarget.classList.remove('drag-over');
}

export function handlePaddockDrop(e, destPaddockId, destPaddockName) {
  e.preventDefault();
  e.currentTarget.classList.remove('drag-over');
  if (!draggedPaddockInfo || draggedPaddockInfo.id === destPaddockId) return;

  hapticFeedback('success');
  openQuickPaddockTransferModal(draggedPaddockInfo, destPaddockId, destPaddockName);
}

export function openQuickPaddockTransferModal(originInfo, destId, destName) {
  pendingTransfer = { originId: originInfo.id, destId, heads: originInfo.heads };
  const origEl = document.getElementById('transferOriginName');
  const destEl = document.getElementById('transferDestName');
  const countEl = document.getElementById('transferHeadsCount');
  const descEl = document.getElementById('quickTransferDesc');

  if (origEl) origEl.textContent = originInfo.name;
  if (destEl) destEl.textContent = destName;
  if (countEl) countEl.textContent = `${originInfo.heads} cabezas (${originInfo.batchName})`;
  if (descEl) descEl.textContent = `¿Confirmar rotación de ${originInfo.heads} cabezas?`;

  const modal = document.getElementById('quickTransferModal');
  if (modal) modal.classList.remove('hidden');
}

export function closeQuickTransferModal() {
  const modal = document.getElementById('quickTransferModal');
  if (modal) modal.classList.add('hidden');
  pendingTransfer = null;
}

export async function confirmQuickTransfer(refreshCallback) {
  if (!pendingTransfer) return;
  try {
    await batchesApi.move({
      destination_paddock_id: pendingTransfer.destId,
      quantity: pendingTransfer.heads
    });
    hapticFeedback('success');
    showToast('Hacienda mudada de potrero exitosamente', 'success');
    closeQuickTransferModal();
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch (err) {
    showToast('Error al trasladar hacienda', 'error');
  }
}

// ==================== ROTACIÓN DIRECTA ====================

export function openMovePaddock(batchId) {
  state.selectedMangaBatchId = batchId;
  const batch = (state.batches || []).find(b => b.id === batchId);
  const qtyInput = document.getElementById('moveQuantityInput');
  if (qtyInput && batch) {
    qtyInput.value = batch.head_count || 1;
  }
  const modal = document.getElementById('movePaddockModal');
  if (modal) {
    modal.classList.remove('hidden');
    if (window.updateMovePaddockPreview) window.updateMovePaddockPreview();
  }
}

export function openMovePaddockFor(paddockId, switchTabCallback) {
  const batch = (state.batches || []).find(b => b.paddock_id === paddockId);
  if (batch) {
    openMovePaddock(batch.id);
  } else {
    showToast('Elige qué lote deseas mudar a este potrero', 'success');
    if (typeof switchTabCallback === 'function') switchTabCallback('hacienda');
  }
}

// ==================== CALENDARIO Y SEMÁFORO DE TAREAS ====================

export function renderCalendarTasks(tasks) {
  if (tasks) state.calendarTasks = tasks;
  const container = document.getElementById('calendarTasksList');
  if (!container) return;

  const filter = state.calendarFilter || 'all';
  const filtered = (state.calendarTasks || []).filter(t => {
    if (filter === 'all') return true;
    if (filter === 'urgente') return t.urgency === 'urgente';
    if (filter === 'parto') return t.category === 'parto';
    if (filter === 'pastoreo') return t.category === 'pastoreo' || t.category === 'potrero_listo';
    if (filter === 'carencia') return t.category === 'carencia';
    if (filter === 'faena') return t.category === 'faena';
    return true;
  });

  const urgentCount = (state.calendarTasks || []).filter(t => t.urgency === 'urgente').length;
  const urgentBadge = document.getElementById('calendarUrgentCountBadge');
  const urgentText = document.getElementById('calendarUrgentCountText');
  if (urgentText) urgentText.textContent = `${urgentCount} ${urgentCount === 1 ? 'Acción Urgente' : 'Acciones Urgentes'}`;
  if (urgentBadge) {
    if (urgentCount === 0) {
      urgentBadge.className = 'bg-slate-800 text-slate-300 border border-slate-700 text-xs font-semibold px-3 py-1.5 rounded-xl shadow-xs flex items-center space-x-1.5';
      if (urgentText) urgentText.textContent = 'Todo al Día';
    } else {
      urgentBadge.className = 'bg-slate-800 text-slate-200 border border-slate-700 text-xs font-semibold px-3 py-1.5 rounded-xl shadow-xs flex items-center space-x-1.5';
    }
  }

  if (filtered.length === 0) {
    container.innerHTML = `
      <div class="col-span-full py-8 text-center text-slate-500 font-bold space-y-1">
        <span class="text-3xl">🎉</span>
        <p class="text-sm text-slate-700 font-black">No hay tareas pendientes en este filtro</p>
        <p class="text-xs text-slate-400">El rodeo y los potreros se encuentran al día.</p>
      </div>
    `;
    return;
  }

  // render calendar tasks
  setTimeout(() => { if (window.lucide) lucide.createIcons(); }, 50);
  container.innerHTML = filtered.map(t => {
    const cardClass = {
      'urgente': 'task-urgente',
      'atencion': 'task-atencion',
      'programado': 'task-programado',
      'al_dia': 'task-al_dia'
    }[t.urgency] || 'bg-white';

    const urgencyPill = {
      'urgente': '<span class="bg-rose-500/15 text-rose-700 dark:text-rose-400 border border-rose-500/25 text-[10px] font-bold px-2 py-0.5 rounded uppercase inline-flex items-center gap-1"><i data-lucide="alert-circle" class="w-3 h-3 text-rose-500"></i> Urgente</span>',
      'atencion': '<span class="bg-amber-500/15 text-amber-700 dark:text-amber-400 border border-amber-500/25 text-[10px] font-bold px-2 py-0.5 rounded uppercase">Atención</span>',
      'programado': '<span class="bg-slate-200/70 dark:bg-slate-700/60 text-slate-700 dark:text-slate-300 border border-slate-300/60 dark:border-slate-600 text-[10px] font-bold px-2 py-0.5 rounded uppercase">Programado</span>',
      'al_dia': '<span class="bg-emerald-500/15 text-emerald-700 dark:text-emerald-400 border border-emerald-500/25 text-[10px] font-bold px-2 py-0.5 rounded uppercase">Al Día</span>'
    }[t.urgency] || '';

    const icon = {
      'parto': '<i data-lucide="heart" class="w-4 h-4 text-rose-500"></i>',
      'pastoreo': '<i data-lucide="sprout" class="w-4 h-4 text-emerald-600"></i>',
      'potrero_listo': '<i data-lucide="leaf" class="w-4 h-4 text-green-600"></i>',
      'carencia': '<i data-lucide="shield" class="w-4 h-4 text-amber-500"></i>',
      'faena': '<i data-lucide="check-circle-2" class="w-4 h-4 text-blue-600"></i>'
    }[t.category] || '<i data-lucide="check" class="w-4 h-4 text-slate-500"></i>';

    const cleanTitle = (t.title || '').replace(/[\u2600-\u27BF\uD83C-\uDBFF\uDC00-\uDFFF]/g, '').trim();
    const cleanSubtitle = (t.subtitle || '').replace(/[\u2600-\u27BF\uD83C-\uDBFF\uDC00-\uDFFF]/g, '').trim();

    return `
      <div class="task-card ${cardClass} p-3.5 rounded-lg border border-slate-200 flex flex-col justify-between">
        <div>
          <div class="flex justify-between items-start gap-2 mb-1">
            <div class="flex items-center space-x-1.5">
              <span class="text-lg inline-flex items-center justify-center">${icon}</span>
              <h5 class="font-black text-slate-900 text-sm leading-snug">${cleanTitle}</h5>
            </div>
            ${urgencyPill}
          </div>
          <p class="text-xs text-slate-600 font-medium pl-6 mb-2">${cleanSubtitle}</p>
        </div>

        <div class="pl-6 pt-2 border-t border-black/5 flex justify-between items-center">
          <span class="text-[11px] font-bold text-slate-500">
            ${t.date_label ? `Fecha: <strong>${t.date_label}</strong>` : ''}
          </span>
          <button onclick="window.executeCalendarTask('${t.target_tab}', '${t.target_id}', '${t.category}')"
                  class="px-3 py-1.5 bg-slate-900 hover:bg-slate-800 text-white text-xs font-black rounded-xl shadow-xs transition active:scale-95 flex items-center space-x-1">
            <span>${t.action_label}</span>
            <span>➔</span>
          </button>
        </div>
      </div>
    `;
  }).join('');
}

export function filterCalendarTasks(filter) {
  state.calendarFilter = filter;
  document.querySelectorAll('#calendarFilterBar .calendar-pill').forEach(btn => {
    btn.classList.toggle('active', btn.getAttribute('data-filter') === filter);
  });
  renderCalendarTasks();
}

export function executeCalendarTask(targetTab, targetId, category, switchTabCallback) {
  if (typeof switchTabCallback === 'function') {
    if (targetTab === 'caravanas') {
      switchTabCallback('caravanas');
      if (targetId && window.openAnimalCard) {
        setTimeout(() => window.openAnimalCard(targetId), 250);
      }
    } else if (targetTab === 'dashboard' || targetTab === 'croquis') {
      switchTabCallback('croquis');
      if (targetId) {
        setTimeout(() => openMovePaddockFor(targetId, switchTabCallback), 250);
      }
    } else if (targetTab === 'tratamientos') {
      switchTabCallback('tratamientos');
    } else if (targetTab === 'guias') {
      switchTabCallback('guias');
    } else if (targetTab) {
      switchTabCallback(targetTab);
    }
  }
}

// ==================== MODALES DE CREACIÓN Y EDICIÓN ====================

export function openNewPaddockModal() {
  const modal = document.getElementById('newPaddockModal');
  if (modal) modal.classList.remove('hidden');
}

export async function submitNewPaddock(refreshCallback) {
  const name = document.getElementById('newPaddockName')?.value.trim();
  const ha = parseFloat(document.getElementById('newPaddockHectares')?.value);
  const forage_type = document.getElementById('newPaddockForageType')?.value || 'campo_natural';
  const estimated_biomass_kg_dm_ha = parseFloat(document.getElementById('newPaddockBiomass')?.value) || 1800.0;
  if (!name || !ha) {
    showToast('Escribe nombre y hectáreas', 'error');
    return;
  }
  try {
    const created = await paddocksApi.create({ name, hectares: ha, forage_type, estimated_biomass_kg_dm_ha });
    const nameEl = document.getElementById('newPaddockName');
    const haEl = document.getElementById('newPaddockHectares');
    if (nameEl) nameEl.value = '';
    if (haEl) haEl.value = '';
    closeModal('newPaddockModal');
    sounds.playPositiveChime();
    showToast('Potrero creado', 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
    const sel = document.getElementById('newBatchPaddock');
    if (sel && created?.id) sel.value = created.id;
  } catch (err) {
    showToast(err?.message || 'Error al crear el potrero', 'error');
  }
}

export function openNewBatchModal() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: Tu rol de observador no puede crear lotes', 'error');
    return;
  }
  const modal = document.getElementById('newBatchModal');
  if (modal) modal.classList.remove('hidden');
}

export async function submitNewBatch(refreshCallback) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: Tu rol de observador no puede crear lotes', 'error');
    return;
  }
  const name = document.getElementById('newBatchName')?.value.trim();
  const catId = document.getElementById('newBatchCategory')?.value;
  const padId = document.getElementById('newBatchPaddock')?.value;
  const heads = parseInt(document.getElementById('newBatchHeadCount')?.value, 10);
  const physiological_state = document.getElementById('newBatchPhysState')?.value || 'general';

  if (!name || !heads || !catId || !padId) {
    showToast('Completa el nombre, tipo de animal, potrero y cantidad', 'error');
    return;
  }

  try {
    await batchesApi.create({
      name,
      category_id: catId,
      paddock_id: padId,
      head_count: heads,
      average_weight_kg: 0,
      physiological_state
    });
    closeModal('newBatchModal');
    sounds.playPositiveChime();
    showToast('Lote de vacas creado', 'success');
    if (typeof refreshCallback === 'function') refreshCallback();
  } catch {
    showToast('Error al crear el lote', 'error');
  }
}

export function openManageCategoriesModal() {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: Tu rol no puede modificar tipos de animal', 'error');
    return;
  }
  renderCategoriesManagerList();
  openModal('manageCategoriesModal');
}

function renderCategoriesManagerList() {
  const listEl = document.getElementById('categoriesManagerList');
  if (!listEl) return;
  const cats = state.categories || [];
  if (cats.length === 0) {
    listEl.innerHTML = '<p class="p-4 text-center text-xs text-slate-500">No hay tipos de animal cargados todavía.</p>';
    return;
  }
  listEl.innerHTML = cats.map(c => {
    const safeName = String(c.name || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
    const jsName = String(c.name || '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
    return `
      <div class="flex items-center justify-between px-3 py-2.5 gap-2">
        <span class="font-bold text-sm text-slate-800 truncate">${safeName}</span>
        <div class="flex items-center space-x-1.5 shrink-0">
          <button type="button" onclick="renameCategoryItem('${c.id}', '${jsName}')" class="px-2 py-1 text-xs font-bold bg-white border border-slate-300 rounded-lg text-slate-700 hover:bg-slate-100">Editar</button>
          <button type="button" onclick="deleteCategoryItem('${c.id}')" class="px-2 py-1 text-xs font-bold bg-rose-50 border border-rose-200 rounded-lg text-rose-700 hover:bg-rose-100">Eliminar</button>
        </div>
      </div>
    `;
  }).join('');
}

export async function submitNewCategory(refreshSelectsCallback) {
  const input = document.getElementById('newCategoryNameInput');
  const name = input?.value.trim();
  if (!name) {
    showToast('Escribe el nombre del tipo de animal', 'error');
    return;
  }
  try {
    const created = await categoriesApi.create({ name });
    if (input) input.value = '';
    state.categories = await categoriesApi.getAll();
    if (typeof refreshSelectsCallback === 'function') refreshSelectsCallback();
    const sel = document.getElementById('newBatchCategory');
    if (sel && created?.id) sel.value = created.id;
    renderCategoriesManagerList();
    showToast('Tipo de animal agregado', 'success');
  } catch (err) {
    showToast(err?.message || 'Error al agregar tipo de animal', 'error');
  }
}

export async function renameCategoryItem(id, currentName, refreshSelectsCallback) {
  const newName = window.prompt('Nuevo nombre para el tipo de animal:', currentName || '');
  if (!newName || !newName.trim() || newName.trim() === currentName) return;
  try {
    await categoriesApi.update(id, { name: newName.trim() });
    state.categories = await categoriesApi.getAll();
    if (typeof refreshSelectsCallback === 'function') refreshSelectsCallback();
    renderCategoriesManagerList();
    showToast('Tipo de animal actualizado', 'success');
  } catch (err) {
    showToast(err?.message || 'Error al renombrar tipo de animal', 'error');
  }
}

export async function deleteCategoryItem(id, refreshSelectsCallback) {
  if (!window.confirm('¿Eliminar este tipo de animal?')) return;
  try {
    await categoriesApi.delete(id);
    state.categories = await categoriesApi.getAll();
    if (typeof refreshSelectsCallback === 'function') refreshSelectsCallback();
    renderCategoriesManagerList();
    showToast('Tipo de animal eliminado', 'success');
  } catch (err) {
    showToast(err?.message || 'No se puede eliminar (puede estar en uso)', 'error');
  }
}

export function openEditBatchModal(batchId) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no puede modificar lotes', 'error');
    return;
  }
  const b = (state.batches || []).find(x => x.id === batchId);
  if (!b) return;

  const idEl = document.getElementById('editBatchId');
  const nameEl = document.getElementById('editBatchName');
  const headsEl = document.getElementById('editBatchHeadCount');
  const weightEl = document.getElementById('editBatchAvgWeight');
  const catSel = document.getElementById('editBatchCategory');
  const padSel = document.getElementById('editBatchPaddock');

  if (idEl) idEl.value = b.id;
  if (nameEl) nameEl.value = b.name;
  if (headsEl) headsEl.value = b.head_count;
  if (weightEl) weightEl.value = b.average_weight_kg || 0;
  const physSel = document.getElementById('editBatchPhysState');
  if (physSel) physSel.value = b.physiological_state || 'general';

  if (catSel && state.categories) {
    catSel.innerHTML = state.categories.map(c => `
      <option value="${c.id}" ${c.id === b.category_id ? 'selected' : ''}>${c.name}</option>
    `).join('');
  }
  if (padSel && state.paddocks) {
    padSel.innerHTML = state.paddocks.map(p => `
      <option value="${p.id}" ${p.id === b.paddock_id ? 'selected' : ''}>${p.name}</option>
    `).join('');
  }

  const modal = document.getElementById('editBatchModal');
  if (modal) modal.classList.remove('hidden');
}

export async function submitEditBatch(refreshCallback) {
  const id = document.getElementById('editBatchId')?.value;
  const name = document.getElementById('editBatchName')?.value.trim();
  const category_id = document.getElementById('editBatchCategory')?.value;
  const paddock_id = document.getElementById('editBatchPaddock')?.value;
  const head_count = parseInt(document.getElementById('editBatchHeadCount')?.value, 10);
  const average_weight_kg = parseFloat(document.getElementById('editBatchAvgWeight')?.value) || 0;
  const physiological_state = document.getElementById('editBatchPhysState')?.value || 'general';

  if (!name) {
    showToast('Debes ingresar el nombre del lote', 'error');
    return;
  }
  if (isNaN(head_count) || head_count < 0) {
    showToast('La cantidad de cabezas no puede ser negativa', 'error');
    return;
  }

  const btn = document.getElementById('btnSubmitEditBatch');
  await withButtonLoading(btn, async () => {
    try {
      await batchesApi.update(id, { name, category_id, paddock_id, head_count, average_weight_kg, physiological_state });
      closeModal('editBatchModal');
      showToast('Lote actualizado exitosamente', 'success');
      if (typeof refreshCallback === 'function') await refreshCallback();
    } catch (e) {
      showToast(e.message || 'Error al guardar los cambios', 'error');
    }
  }, 'Guardando...');
}

export function openDeleteBatchModal(batchId) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no puede eliminar lotes', 'error');
    return;
  }
  const b = (state.batches || []).find(x => x.id === batchId);
  if (!b) return;

  const idEl = document.getElementById('deleteBatchTargetId');
  const nameEl = document.getElementById('deleteBatchNameText');
  const headsEl = document.getElementById('deleteBatchHeadsText');

  if (idEl) idEl.value = b.id;
  if (nameEl) nameEl.textContent = b.name;
  if (headsEl) headsEl.textContent = b.head_count;

  const modal = document.getElementById('deleteBatchModal');
  if (modal) modal.classList.remove('hidden');
}

export async function confirmDeleteBatch(refreshCallback) {
  if (!['OWNER', 'FOREMAN'].includes(getActiveRole())) {
    showToast('Acceso denegado: El rol VIEWER no puede eliminar lotes', 'error');
    return;
  }
  const id = document.getElementById('deleteBatchTargetId')?.value;
  if (!id) return;

  const btn = document.getElementById('btnSubmitDeleteBatch');
  await withButtonLoading(btn, async () => {
    try {
      await batchesApi.delete(id);
      closeModal('deleteBatchModal');
      showToast('Lote eliminado correctamente', 'success');
      if (typeof refreshCallback === 'function') await refreshCallback();
    } catch (e) {
      showToast(e.message || 'Error al eliminar el lote', 'error');
    }
  }, 'Eliminando...');
}

if (typeof window !== 'undefined') {
  window.addEventListener('roleChanged', () => {
    loadBatches();
  });
}
