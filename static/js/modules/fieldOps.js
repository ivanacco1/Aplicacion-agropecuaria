// AgroStock Ganadero - Módulo de Pluviometría, Infraestructura de Campo y Mapa GIS Offline-First
import { state } from '../state.js';
import { fieldOpsApi, paddocksApi } from '../api.js';
import { showToast, escapeHtml } from '../utils/helpers.js';
import { sounds } from '../utils/sound.js';
import { getActiveRole } from './rbac.js';

export function populateFieldOpsSelects() {
  const paddocks = state.paddocks || [];
  const opts = paddocks.map(p => `<option value="${p.id}">${p.name} (${p.hectares} ha)</option>`).join('');

  const rainPad = document.getElementById('rainPaddockSelect');
  if (rainPad) rainPad.innerHTML = '<option value="">Todo el establecimiento</option>' + opts;

  const infraPad = document.getElementById('infraPaddockSelect');
  if (infraPad) infraPad.innerHTML = opts;

  const gisPad = document.getElementById('gisImportPaddockSelect');
  if (gisPad) gisPad.innerHTML = opts;

  const rainDate = document.getElementById('rainDateInput');
  if (rainDate && !rainDate.value) rainDate.value = new Date().toISOString().slice(0, 10);
}

export async function loadFieldOpsData() {
  try {
    populateFieldOpsSelects();
    const [rainData, infraData] = await Promise.all([
      fieldOpsApi.getRainfall().catch(() => null),
      fieldOpsApi.getInfrastructure().catch(() => null)
    ]);

    if (rainData) {
      const el30 = document.getElementById('rainLast30d');
      const elYear = document.getElementById('rainCurrentYear');
      if (el30) el30.textContent = `${rainData.last_30d_mm || 0} mm`;
      if (elYear) elYear.textContent = `${rainData.current_year_mm || 0} mm`;

      const listEl = document.getElementById('rainfallRecordsList');
      const canEdit = ['OWNER', 'FOREMAN'].includes(getActiveRole());
      if (listEl) {
        const recs = rainData.records || [];
        listEl.innerHTML = recs.length === 0
          ? `<p class="text-slate-400 italic text-center py-2">Sin registros pluviométricos cargados</p>`
          : recs.slice(0, 12).map(r => `
            <div class="p-2 rounded-lg bg-slate-50 border border-slate-200 flex justify-between items-center gap-2">
              <div>
                <span class="font-black text-sky-800">${r.millimeters} mm</span>
                <span class="text-slate-600 font-semibold ml-1.5">${r.record_date}</span>
                <span class="text-slate-400 ml-1">${r.paddock_name ? '• ' + r.paddock_name : '• General'}</span>
              </div>
              ${canEdit ? `<button onclick="window.deleteRainfallRecord('${r.id}')" class="text-slate-400 hover:text-rose-600">🗑️</button>` : ''}
            </div>
          `).join('');
      }
    }

    if (infraData) {
      const elOp = document.getElementById('infraOpCount');
      const elAl = document.getElementById('infraAlertCount');
      if (elOp) elOp.textContent = infraData.operational_count || 0;
      if (elAl) elAl.textContent = (infraData.attention_count || 0) + (infraData.out_of_service_count || 0);

      const listEl = document.getElementById('infrastructureAssetsList');
      const canEdit = ['OWNER', 'FOREMAN'].includes(getActiveRole());
      const badgeStyles = {
        operativo: 'bg-emerald-100 text-emerald-800',
        requiere_atencion: 'bg-amber-100 text-amber-800',
        fuera_de_servicio: 'bg-rose-100 text-rose-800'
      };
      if (listEl) {
        const assets = infraData.assets || [];
        listEl.innerHTML = assets.length === 0
          ? `<p class="text-slate-400 italic text-center py-2">Sin aguadas, molinos o alambrados registrados</p>`
          : assets.map(a => `
            <div class="p-2 rounded-lg bg-slate-50 border border-slate-200 flex justify-between items-center gap-2">
              <div class="min-w-0">
                <span class="font-black text-slate-900 block truncate">${a.name} (${a.asset_type})</span>
                <span class="text-[11px] text-slate-500">${a.paddock_name}${a.notes ? ' • ' + a.notes : ''}</span>
              </div>
              <div class="flex items-center gap-1.5 shrink-0">
                ${canEdit ? `
                  <select onchange="window.changeInfrastructureStatus('${a.id}', this.value)" class="text-[11px] font-black px-2 py-1 rounded-lg border border-slate-300 ${badgeStyles[a.condition_status] || ''}">
                    <option value="operativo" ${a.condition_status === 'operativo' ? 'selected' : ''}>🟢 Operativo</option>
                    <option value="requiere_atencion" ${a.condition_status === 'requiere_atencion' ? 'selected' : ''}>🟡 Atención</option>
                    <option value="fuera_de_servicio" ${a.condition_status === 'fuera_de_servicio' ? 'selected' : ''}>🔴 Averiado</option>
                  </select>
                ` : `<span class="text-[11px] font-black px-2 py-0.5 rounded ${badgeStyles[a.condition_status] || ''}">${a.condition_status}</span>`}
              </div>
            </div>
          `).join('');
      }
    }
  } catch (err) {
    console.error('Error al cargar pluviometría/infraestructura:', err);
  }
}

export async function submitRainfallRecord(e, refreshCallback) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const payload = {
    record_date: document.getElementById('rainDateInput')?.value,
    millimeters: parseFloat(document.getElementById('rainMmInput')?.value),
    paddock_id: document.getElementById('rainPaddockSelect')?.value || null
  };
  try {
    await fieldOpsApi.createRainfall(payload);
    sounds.playPositiveChime();
    showToast(`Lluvia registrada: ${payload.millimeters} mm`, 'success');
    const mmEl = document.getElementById('rainMmInput');
    if (mmEl) mmEl.value = '';
    await loadFieldOpsData();
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al registrar lluvia', 'error');
  }
}

export async function deleteRainfallRecord(id) {
  try {
    await fieldOpsApi.deleteRainfall(id);
    showToast('Registro de lluvia eliminado', 'info');
    await loadFieldOpsData();
  } catch (err) {
    showToast(err.message || 'Error al eliminar registro', 'error');
  }
}

export async function submitInfrastructureAsset(e) {
  if (e && typeof e.preventDefault === 'function') e.preventDefault();
  const payload = {
    paddock_id: document.getElementById('infraPaddockSelect')?.value,
    asset_type: document.getElementById('infraTypeSelect')?.value,
    name: document.getElementById('infraNameInput')?.value.trim(),
    condition_status: document.getElementById('infraStatusSelect')?.value || 'operativo',
    notes: document.getElementById('infraNotesInput')?.value.trim() || null
  };
  try {
    await fieldOpsApi.createInfrastructure(payload);
    sounds.playPositiveChime();
    showToast('Infraestructura / novedad registrada', 'success');
    ['infraNameInput', 'infraNotesInput'].forEach(id => {
      const el = document.getElementById(id);
      if (el) el.value = '';
    });
    await loadFieldOpsData();
  } catch (err) {
    showToast(err.message || 'Error al registrar infraestructura', 'error');
  }
}

export async function changeInfrastructureStatus(id, conditionStatus) {
  try {
    await fieldOpsApi.updateInfrastructure(id, { condition_status: conditionStatus });
    showToast('Estado de infraestructura actualizado', 'success');
    await loadFieldOpsData();
  } catch (err) {
    showToast(err.message || 'Error al actualizar estado', 'error');
  }
}

// ==================== MAPA GIS VECTORIAL OFFLINE (GEOJSON / KML) ====================

function parsePolygonCoordsFromGeoJson(geojsonStr) {
  if (!geojsonStr) return null;
  try {
    const obj = typeof geojsonStr === 'string' ? JSON.parse(geojsonStr) : geojsonStr;
    if (obj.type === 'Feature' && obj.geometry) return parsePolygonCoordsFromGeoJson(obj.geometry);
    if (obj.type === 'FeatureCollection' && Array.isArray(obj.features) && obj.features.length > 0) {
      return parsePolygonCoordsFromGeoJson(obj.features[0]);
    }
    if (obj.type === 'Polygon' && Array.isArray(obj.coordinates) && obj.coordinates[0]) {
      return obj.coordinates[0].map(c => [Number(c[0]), Number(c[1])]).filter(c => !isNaN(c[0]) && !isNaN(c[1]));
    }
    if (obj.type === 'MultiPolygon' && Array.isArray(obj.coordinates) && obj.coordinates[0]?.[0]) {
      return obj.coordinates[0][0].map(c => [Number(c[0]), Number(c[1])]).filter(c => !isNaN(c[0]) && !isNaN(c[1]));
    }
  } catch (_) {}
  return null;
}

function parseKmlToGeoJson(kmlText) {
  const doc = new DOMParser().parseFromString(kmlText, 'text/xml');
  const coordEl = doc.querySelector('Polygon coordinates') || doc.querySelector('coordinates');
  if (!coordEl) return null;
  const ring = coordEl.textContent.trim().split(/\s+/).map(token => {
    const parts = token.split(',').map(Number);
    return parts.length >= 2 && !isNaN(parts[0]) && !isNaN(parts[1]) ? [parts[0], parts[1]] : null;
  }).filter(Boolean);
  if (ring.length < 3) return null;
  return JSON.stringify({ type: 'Polygon', coordinates: [ring] });
}

export async function handleGisFileUpload(event, refreshCallback) {
  const file = event?.target?.files?.[0];
  const paddockId = document.getElementById('gisImportPaddockSelect')?.value;
  if (!file || !paddockId) return;

  try {
    const text = await file.text();
    let geojsonStr = null;
    if (file.name.toLowerCase().endsWith('.kml') || text.includes('<kml')) {
      geojsonStr = parseKmlToGeoJson(text);
    } else {
      const coords = parsePolygonCoordsFromGeoJson(text);
      if (coords && coords.length >= 3) {
        geojsonStr = JSON.stringify({ type: 'Polygon', coordinates: [coords] });
      }
    }

    if (!geojsonStr) {
      showToast('No se pudo leer un polígono válido del archivo KML/GeoJSON', 'error');
      return;
    }

    await paddocksApi.updateGeometry(paddockId, geojsonStr);
    sounds.playPositiveChime();
    showToast('Polígono GIS guardado en el potrero', 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al importar geometría GIS', 'error');
  } finally {
    if (event?.target) event.target.value = '';
  }
}

export async function generateDemoGisPolygons(refreshCallback) {
  const paddocks = state.paddocks || [];
  if (paddocks.length === 0) return;

  const baseLon = -60.88;
  const baseLat = -35.45;
  const cols = Math.max(2, Math.ceil(Math.sqrt(paddocks.length)));
  const dx = 0.012;
  const dy = 0.009;

  try {
    for (let i = 0; i < paddocks.length; i++) {
      const col = i % cols;
      const row = Math.floor(i / cols);
      const x0 = baseLon + col * (dx + 0.0008);
      const y0 = baseLat - row * (dy + 0.0008);
      const ring = [
        [x0, y0],
        [x0 + dx, y0],
        [x0 + dx * 0.96, y0 - dy],
        [x0 + dx * 0.04, y0 - dy],
        [x0, y0]
      ];
      await paddocksApi.updateGeometry(paddocks[i].id, JSON.stringify({ type: 'Polygon', coordinates: [ring] }));
    }
    sounds.playPositiveChime();
    showToast(`Polígonos GIS generados para ${paddocks.length} potreros`, 'success');
    if (typeof refreshCallback === 'function') await refreshCallback();
  } catch (err) {
    showToast(err.message || 'Error al generar polígonos demo', 'error');
  }
}

export function renderPaddockGisMap(paddocks) {
  const container = document.getElementById('gisMapContainer');
  if (!container) return;

  const withGeo = (paddocks || []).map(p => ({
    paddock: p,
    ring: parsePolygonCoordsFromGeoJson(p.geometry_geojson)
  })).filter(item => item.ring && item.ring.length >= 3);

  if (withGeo.length === 0) {
    container.innerHTML = `
      <div class="p-8 text-center text-slate-300 space-y-3">
        <span class="text-4xl block">🛰️</span>
        <p class="text-sm font-bold">Ningún potrero tiene polígono georreferenciado aún</p>
        <p class="text-xs text-slate-400">Importá un archivo .KML / .GeoJSON o usá "Generar Polígonos Demo" para visualizar el plano espacial. Mientras tanto el Croquis 2D actúa como fallback automático.</p>
      </div>
    `;
    return;
  }

  let minLon = Infinity, maxLon = -Infinity, minLat = Infinity, maxLat = -Infinity;
  withGeo.forEach(item => {
    item.ring.forEach(([lon, lat]) => {
      if (lon < minLon) minLon = lon;
      if (lon > maxLon) maxLon = lon;
      if (lat < minLat) minLat = lat;
      if (lat > maxLat) maxLat = lat;
    });
  });

  const width = 900;
  const height = 460;
  const pad = 40;
  const lonSpan = Math.max(0.0001, maxLon - minLon);
  const latSpan = Math.max(0.0001, maxLat - minLat);

  const project = ([lon, lat]) => {
    const x = pad + ((lon - minLon) / lonSpan) * (width - pad * 2);
    const y = pad + ((maxLat - lat) / latSpan) * (height - pad * 2);
    return [x, y];
  };

  const levelFill = {
    optimo: '#10b98144',
    atencion: '#f59e0b55',
    sobrepastoreo: '#ef444466',
    descanso: '#64748b44',
    recuperado: '#05966955'
  };
  const levelStroke = {
    optimo: '#34d399',
    atencion: '#fbbf24',
    sobrepastoreo: '#f87171',
    descanso: '#94a3b8',
    recuperado: '#10b981'
  };

  const polygonsSvg = withGeo.map(({ paddock: p, ring }) => {
    const pts = ring.map(project);
    const pointsAttr = pts.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(' ');
    const cx = pts.reduce((a, [x]) => a + x, 0) / pts.length;
    const cy = pts.reduce((a, [, y]) => a + y, 0) / pts.length;
    const fill = levelFill[p.rotation_level] || '#33415588';
    const stroke = levelStroke[p.rotation_level] || '#cbd5e1';
    const breakdown = Array.isArray(p.categories_breakdown) ? p.categories_breakdown : [];
    const tooltipText = breakdown.length > 0
      ? `${p.name}: ${breakdown.map(c => `${c.category_name} (${c.heads})`).join(', ')}`
      : `${p.name}: ${p.total_heads || 0} cab`;

    return `
      <g class="cursor-pointer group" onclick="window.openMovePaddockFor('${p.id}')">
        <title>${escapeHtml(tooltipText)}</title>
        <polygon points="${pointsAttr}" fill="${fill}" stroke="${stroke}" stroke-width="2.5" />
        <text x="${cx.toFixed(1)}" y="${(cy - 10).toFixed(1)}" text-anchor="middle" fill="#ffffff" font-size="13" font-weight="800">${escapeHtml(p.name)}</text>
        <text x="${cx.toFixed(1)}" y="${(cy + 8).toFixed(1)}" text-anchor="middle" fill="#cbd5e1" font-size="11" font-weight="700">${p.hectares} ha • ${p.total_heads || 0} cab${breakdown.length > 1 ? ' (Mixto)' : ''}</text>
        <text x="${cx.toFixed(1)}" y="${(cy + 24).toFixed(1)}" text-anchor="middle" fill="${stroke}" font-size="10" font-weight="700">${p.stocking_ev_ha || 0} EV/ha</text>
      </g>
    `;
  }).join('');

  container.innerHTML = `
    <svg viewBox="0 0 ${width} ${height}" class="w-full h-auto max-h-[460px] select-none">
      <defs>
        <pattern id="gisGrid" width="40" height="40" patternUnits="userSpaceOnUse">
          <path d="M 40 0 L 0 0 0 40" fill="none" stroke="#1e293b" stroke-width="1"/>
        </pattern>
      </defs>
      <rect width="${width}" height="${height}" fill="url(#gisGrid)" rx="12" />
      ${polygonsSvg}
    </svg>
  `;
}
