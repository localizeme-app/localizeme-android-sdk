package app.localizeme.sdk

/**
 * Strings the app's resources hold that are not the app's own.
 *
 * Library resources are merged into the app's resource table under the app's
 * package, so `R.string.abc_action_bar_up_description` (AppCompat) looks
 * like an app string at runtime. A release never carries those, and
 * reporting each as a key the app showed its own text for would bury the
 * app's own keys in the dashboard. Best effort: the libraries nearly every
 * app ships, by their prefixes and by the plain names Compose gives its
 * accessibility strings.
 */
internal object LibraryStrings {
    private val PREFIXES = arrayOf(
        "abc_", "androidx_", "appbar_scrolling_view_", "bottom_sheet_", "bottomsheet_", "call_notification_",
        "character_counter_", "clear_text_end_icon_", "common_google_play_services_", "error_icon_", "exo_",
        "exposed_dropdown_menu_", "fab_transformation_", "fallback_menu_item_", "hide_bottom_view_",
        "item_view_role_", "m3_", "m3c_", "material_", "mtrl_", "password_toggle_", "path_password_",
        "searchbar_", "searchview_", "side_sheet_", "status_bar_notification_info_",
    )

    private val NAMES = hashSetOf(
        "close_drawer", "close_sheet", "collapsed", "default_error_message", "default_popup_window_title", "dialog",
        "dropdown_menu", "expanded", "icon_content_description", "in_progress", "indeterminate", "navigation_menu",
        "not_selected", "off", "on", "range_end", "range_start", "search_menu_title", "selected", "state_empty",
        "state_off", "state_on", "switch_role", "tab", "template_percent", "toggle_dropdown_menu",
        "tooltip_description", "tooltip_label",
    )

    fun contains(name: String): Boolean = name in NAMES || PREFIXES.any { name.startsWith(it) }
}
