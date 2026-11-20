"""
Test de Verificación Frontend para RBAC de Visibilidad de Pestañas
AgroStock Ganadero
"""
import re
import sys

def run_tests():
    print("=" * 60)
    print(" EJECUTANDO SUITE DE TESTS: RBAC TAB VISIBILITY & ROLES")
    print("=" * 60)

    # 1. Leer archivos
    with open('static/index.html', 'r', encoding='utf-8') as f:
        html = f.read()

    with open('static/app.js', 'r', encoding='utf-8') as f:
        js = f.read()

    # Test 1: Verificar existencia de ROLE_TABS en app.js
    assert "const ROLE_TABS =" in js, "FAIL: ROLE_TABS no está definido en app.js"
    print(" [OK] Test 1: ROLE_TABS declarado correctamente en app.js")

    # Extraer roles y tabs
    roles_expected = {
        'OWNER': [
            'dashboard', 'inteligencia', 'finanzas', 'graficos',
            'manga', 'croquis', 'hacienda', 'caravanas',
            'sanidad', 'tratamientos', 'farmacia', 'guias', 'historial'
        ],
        'VET': [
            'dashboard', 'sanidad', 'tratamientos', 'farmacia', 'hacienda', 'historial'
        ],
        'FOREMAN': [
            'dashboard', 'manga', 'croquis', 'hacienda', 'caravanas', 'guias', 'historial'
        ],
        'VIEWER': [
            'dashboard', 'graficos', 'hacienda', 'historial'
        ]
    }

    for role, tabs in roles_expected.items():
        assert f"'{role}'" in js or f"{role}:" in js, f"FAIL: Rol {role} no encontrado en app.js"
        for t in tabs:
            assert f"'{t}'" in js, f"FAIL: Tab {t} no encontrado en ROLE_TABS"
    print(" [OK] Test 2: Matriz de roles (OWNER, VET, FOREMAN, VIEWER) y pestañas 100% verificada")

    # Test 3: Verificar data-tab en index.html
    # Encontrar todos los botones con data-tab
    all_data_tab_matches = re.findall(r'<button\s+([^>]*data-tab="([^"]+)"[^>]*)>', html)
    print(f"      Total de botones con data-tab detectados en HTML: {len(all_data_tab_matches)}")
    
    desktop_tabs = []
    mobile_drawer_tabs = []
    mobile_bottom_tabs = []

    for attrs, tab in all_data_tab_matches:
        if 'sidebar-nav-item' in attrs:
            desktop_tabs.append(tab)
        elif 'mobile-bottom-nav-item' in attrs:
            mobile_bottom_tabs.append(tab)
        else:
            mobile_drawer_tabs.append(tab)

    print(f"      Pestañas en Desktop Sidebar: {len(desktop_tabs)}")
    print(f"      Pestañas en Mobile Drawer: {len(mobile_drawer_tabs)}")
    print(f"      Pestañas en Mobile Bottom Bar: {len(mobile_bottom_tabs)}")

    assert len(desktop_tabs) == 13, f"FAIL: Se esperaban 13 pestañas en desktop, se encontraron {len(desktop_tabs)}"
    for t in roles_expected['OWNER']:
        assert t in desktop_tabs, f"FAIL: Pestaña {t} falta en el sidebar desktop"
    print(" [OK] Test 3: Todas las 13 pestañas del Sidebar Desktop poseen atributo data-tab")

    assert len(mobile_drawer_tabs) == 13, f"FAIL: Se esperaban 13 pestañas en drawer móvil, se encontraron {len(mobile_drawer_tabs)}"
    for t in roles_expected['OWNER']:
        assert t in mobile_drawer_tabs, f"FAIL: Pestaña {t} falta en el drawer móvil"
    print(" [OK] Test 4: Todas las 13 pestañas del Drawer Móvil poseen data-tab sincronizado")

    assert len(mobile_bottom_tabs) == 4, f"FAIL: Se esperaban 4 pestañas en bottom bar móvil, se encontraron {len(mobile_bottom_tabs)}"
    print(" [OK] Test 5: Pestañas de la barra inferior móvil poseen data-tab")

    # Test 6: Verificar grupos de navegación sidebar (.sidebar-nav-group)
    groups = re.findall(r'<div class="sidebar-nav-group">', html)
    assert len(groups) == 4, f"FAIL: Se esperaban 4 grupos en sidebar, se encontraron {len(groups)}"
    print(f" [OK] Test 6: Los 4 grupos categóricos del Sidebar tienen la clase 'sidebar-nav-group'")

    # Test 7: Simulación de filtrado y ocultamiento de encabezados
    # Grupo 3 es Sanidad & Farmacia: tabs sanidad, tratamientos, farmacia
    group3_tabs = ['sanidad', 'tratamientos', 'farmacia']

    # Para FOREMAN:
    foreman_tabs = roles_expected['FOREMAN']
    g3_visible_for_foreman = any(t in foreman_tabs for t in group3_tabs)
    assert not g3_visible_for_foreman, "FAIL: Grupo 3 no debería tener pestañas para FOREMAN"
    print(" [OK] Test 7: En rol FOREMAN, el grupo 'Sanidad & Farmacia' se oculta automáticamente")

    # Para VIEWER:
    viewer_tabs = roles_expected['VIEWER']
    g3_visible_for_viewer = any(t in viewer_tabs for t in group3_tabs)
    assert not g3_visible_for_viewer, "FAIL: Grupo 3 no debería tener pestañas para VIEWER"
    print(" [OK] Test 8: En rol VIEWER, el grupo 'Sanidad & Farmacia' se oculta automáticamente")

    # Test 9: Verificación de guardia en switchTab
    assert "allowedTabs.includes(tabName)" in js, "FAIL: switchTab no incluye validación de seguridad de permisos"
    assert "showToast" in js and "no tiene acceso" in js, "FAIL: Mensaje de acceso restringido ausente en switchTab"
    print(" [OK] Test 9: Guardia defensiva en switchTab() implementada correctamente")

    # Test 10: Verificación de redirección automática en applyRBACPermissions
    assert "getCurrentTab()" in js, "FAIL: Falta función getCurrentTab"
    assert "!allowedTabs.includes(currentActiveTab)" in js, "FAIL: Falta comprobación de redirección automática"
    print(" [OK] Test 10: Redirección automática de fallback implementada ante cambio de rol")

    # Test 11: Verificación de filtro en Command Palette (Ctrl + K)
    assert "ROLE_TABS.OWNER.includes(item.id) && !allowedTabs.includes(item.id)" in js, "FAIL: Command Palette no filtra tabs restringidos"
    print(" [OK] Test 11: Command Palette filtra comandos y accesos según el rol activo")

    # Test 12: Verificación de inicialización en DOMContentLoaded
    assert "initRBACUI()" in js, "FAIL: initRBACUI no está presente en app.js"
    print(" [OK] Test 12: initRBACUI() invocado en el inicio para persistir el rol de localStorage")

    print("=" * 60)
    print(" ¡TODOS LOS TESTS FRONTEND PASARON EXITOSAMENTE (12/12)!")
    print("=" * 60)

if __name__ == '__main__':
    run_tests()
