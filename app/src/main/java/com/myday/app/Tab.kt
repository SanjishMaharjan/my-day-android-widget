package com.myday.app

enum class Tab(val label: Int, val icon: Int) {
    TODAY(R.string.tab_today, R.drawable.ic_today),
    USAGE(R.string.tab_usage, R.drawable.ic_usage),
    FOCUS(R.string.tab_focus, R.drawable.ic_focus),
    REPORTS(R.string.tab_reports, R.drawable.ic_reports),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings),
}
