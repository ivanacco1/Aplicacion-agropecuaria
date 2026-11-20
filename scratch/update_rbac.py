import re

with open('static/app.js', 'r', encoding='utf-8') as f:
    content = f.read()

# 1. Add ROLE_TABS, activeUserRole, currentTab, getCurrentTab before switchTab
tab_config_block = """// ==================== CONFIGURACIÓN CENTRALIZADA DE ROLES RBAC ====================

const ROLE_TABS = {
  OWNER: [
    'dashboard', 'inteligencia', 'finanzas', 'graficos',
    'manga', 'croquis', 'hacienda', 'caravanas',
    'sanidad', 'tratamientos', 'farmacia', 'guias', 'historial'
  ],
  VET: [
    'dashboard', 'sanidad', 'tratamientos', 'farmacia', 'hacienda', 'historial'
  ],
  FOREMAN: [
    'dashboard', 'manga', 'croquis', 'hacienda', 'caravanas', 'guias', 'historial'
  ],
  VIEWER: [
    'dashboard', 'graficos', 'hacienda', 'historial'
  ]
};

let activeUserRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
let currentTab = 'dashboard';

function getCurrentTab() {
  if (currentTab) return currentTab;
  const activeContent = document.querySelector('.tab-content:not(.hidden)');
  if (activeContent && activeContent.id) {
    return activeContent.id.replace('view-', '');
  }
  return 'dashboard';
}

// ==================== NAVEGACIÓN ENTRE PESTAÑAS ====================

function switchTab(tabName) {
  // Verificación de seguridad RBAC por rol
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;
  if (!allowedTabs.includes(tabName)) {
    console.warn(`[RBAC] Acceso no autorizado a pestaña '${tabName}' para el rol ${activeUserRole}`);
    showToast(`Tu rol actual (${activeUserRole}) no tiene acceso a esta sección`, 'warning');
    return;
  }

  currentTab = tabName;

  // Ocultar todas las vistas
  document.querySelectorAll('.tab-content').forEach(el => el.classList.add('hidden'));"""

old_nav_header = """// ==================== NAVEGACIÓN ENTRE PESTAÑAS ====================

function switchTab(tabName) {
  // Ocultar todas las vistas
  document.querySelectorAll('.tab-content').forEach(el => el.classList.add('hidden'));"""

# Replace in content (normalize line endings for matching)
content = content.replace(old_nav_header.replace('\n', '\r\n'), tab_config_block.replace('\n', '\r\n'))
content = content.replace(old_nav_header, tab_config_block)

# 2. Update filterCommandPalette
old_filter_palette = """function filterCommandPalette(query) {
  const q = (query || '').toLowerCase().trim();
  filteredCommands = commandPaletteItems.filter(item => {
    return !q || item.title.toLowerCase().includes(q) || item.category.toLowerCase().includes(q);
  });
  selectedCommandIndex = 0;
  renderCommandPaletteResults();
}"""

new_filter_palette = """function filterCommandPalette(query) {
  const allowedTabs = ROLE_TABS[activeUserRole] || ROLE_TABS.OWNER;
  const q = (query || '').toLowerCase().trim();
  filteredCommands = commandPaletteItems.filter(item => {
    // Si el ítem corresponde a una pestaña restringida para el rol, excluirlo
    if (ROLE_TABS.OWNER.includes(item.id) && !allowedTabs.includes(item.id)) {
      return false;
    }
    if (item.id === 'new_animal' && !allowedTabs.includes('caravanas')) {
      return false;
    }
    // Si el rol es VIEWER, ocultar acciones de registro
    if (activeUserRole === 'VIEWER' && item.category === 'Acción') {
      return false;
    }
    return !q || item.title.toLowerCase().includes(q) || item.category.toLowerCase().includes(q);
  });
  selectedCommandIndex = 0;
  renderCommandPaletteResults();
}"""

content = content.replace(old_filter_palette.replace('\n', '\r\n'), new_filter_palette.replace('\n', '\r\n'))
content = content.replace(old_filter_palette, new_filter_palette)

# 3. In section 4, remove the duplicate declaration of activeUserRole
old_section4_start = """// 4. CONTROLADOR DE ROLES RBAC & MULTI-TENANCY VISUAL
let activeUserRole = localStorage.getItem('agrostock_active_role') || 'OWNER';
let activeTenantId = localStorage.getItem('agrostock_active_tenant') || '00000000-0000-0000-0000-000000000001';"""

new_section4_start = """// 4. CONTROLADOR DE ROLES RBAC & MULTI-TENANCY VISUAL
let activeTenantId = localStorage.getItem('agrostock_active_tenant') || '00000000-0000-0000-0000-000000000001';"""

content = content.replace(old_section4_start.replace('\n', '\r\n'), new_section4_start.replace('\n', '\r\n'))
content = content.replace(old_section4_start, new_section4_start)

# 4. Replace applyRBACPermissions(role)
old_apply_rbac = """function applyRBACPermissions(role) {
  // 1. Banner para rol VIEWER
  const viewerBanner = document.getElementById('viewerReadOnlyBanner');
  if (viewerBanner) {
    viewerBanner.classList.toggle('hidden', role !== 'VIEWER');
  }

  // 2. Control granular de botones según rol
  const isOwner = role === 'OWNER';
  const isVet = role === 'VET' || isOwner;
  const isForeman = role === 'FOREMAN' || isOwner;
  const isViewer = role === 'VIEWER';

  // Deshabilitar botones de escritura si es VIEWER
  document.querySelectorAll('.btn-write-action').forEach(btn => {
    btn.disabled = isViewer;
    btn.classList.toggle('opacity-50', isViewer);
    btn.classList.toggle('cursor-not-allowed', isViewer);
  });
}"""

new_apply_rbac = """function applyRBACPermissions(role) {
  const currentRole = role || activeUserRole || 'OWNER';
  const allowedTabs = ROLE_TABS[currentRole] || ROLE_TABS.OWNER;

  // 1. Visibilidad granular de botones de pestañas (Sidebar Desktop, Mobile Drawer y Bottom Bar)
  document.querySelectorAll('[data-tab]').forEach(btn => {
    const tabName = btn.getAttribute('data-tab');
    const isAllowed = allowedTabs.includes(tabName);
    btn.classList.toggle('hidden', !isAllowed);
  });

  // 2. Ocultar encabezados y grupos del sidebar si todas las pestañas de esa sección quedan invisibles
  document.querySelectorAll('.sidebar-nav-group').forEach(group => {
    const tabsInGroup = group.querySelectorAll('[data-tab]');
    const hasVisibleTab = Array.from(tabsInGroup).some(btn => !btn.classList.contains('hidden'));
    group.classList.toggle('hidden', !hasVisibleTab);
  });

  // 3. Redirección automática si la pestaña activa no está permitida para el nuevo rol
  const currentActiveTab = getCurrentTab();
  if (!allowedTabs.includes(currentActiveTab)) {
    const fallbackTab = allowedTabs[0] || 'dashboard';
    switchTab(fallbackTab);
  }

  // 4. Banner para rol VIEWER
  const viewerBanner = document.getElementById('viewerReadOnlyBanner');
  if (viewerBanner) {
    viewerBanner.classList.toggle('hidden', currentRole !== 'VIEWER');
  }

  // 5. Control granular de botones según rol (deshabilitar botones de escritura en VIEWER)
  const isViewer = currentRole === 'VIEWER';
  document.querySelectorAll('.btn-write-action').forEach(btn => {
    btn.disabled = isViewer;
    btn.classList.toggle('opacity-50', isViewer);
    btn.classList.toggle('cursor-not-allowed', isViewer);
  });
}"""

content = content.replace(old_apply_rbac.replace('\n', '\r\n'), new_apply_rbac.replace('\n', '\r\n'))
content = content.replace(old_apply_rbac, new_apply_rbac)

with open('static/app.js', 'w', encoding='utf-8') as f:
    f.write(content)

print("Updated app.js successfully!")
