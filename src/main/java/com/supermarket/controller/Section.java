package com.supermarket.controller;

/** The sidebar entries, in display order. BACKUP and SETTINGS sit at the bottom. */
enum Section {
    DASHBOARD("الرئيسية", Icons.HOME),
    SALES("المبيعات", Icons.SALES),
    INVOICES("الفواتير", Icons.INVOICES),
    CUSTOMERS("الزبائن والديون", Icons.CUSTOMERS),
    PRODUCTS("المنتجات", Icons.PRODUCTS),
    CATEGORIES("التصنيفات", Icons.CATEGORIES),
    PURCHASES("المشتريات", Icons.PURCHASES),
    SUPPLIERS("الموردون", Icons.SUPPLIERS),
    ACCOUNTS("الحسابات", Icons.ACCOUNTS),
    EXPENSES("المصاريف", Icons.EXPENSES),
    REPORTS("التقارير", Icons.REPORTS),
    BACKUP("النسخ الاحتياطي", Icons.BACKUP),
    SETTINGS("الإعدادات", Icons.SETTINGS);

    final String title;
    final String icon;

    Section(String title, String icon) {
        this.title = title;
        this.icon = icon;
    }
}
