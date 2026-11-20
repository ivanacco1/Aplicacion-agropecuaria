package com.agrostock.security;

public enum UserRole {
    OWNER,      // Acceso total: gestión de establecimiento, finanzas, facturación, usuarios y precios
    VET,        // Sanidad, farmacovigilancia, insumos, diagnósticos y aprobación de guías de despacho
    FOREMAN,    // Capataz de campo: manga táctil, movimientos, pesajes, nacimientos y muertes
    VIEWER;     // Inversor / Observador: solo lectura de paneles, inventarios y existencias

    public String getAuthority() {
        return "ROLE_" + this.name();
    }
}
