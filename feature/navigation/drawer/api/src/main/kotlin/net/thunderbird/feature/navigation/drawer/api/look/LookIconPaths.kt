package net.thunderbird.feature.navigation.drawer.api.look

/** The drawings of the line icons, by name, on a grid of 24. The XML twins are in app-thunderbird, drawable-mcc99x. */
internal val lookIconPaths: Map<String, List<String>> = mapOf(
    "account_circle" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        "M6.5 18c1.2-2.4 3.2-3.5 5.5-3.5s4.3 1.1 5.5 3.5",
    ),
    "add" to listOf(
        "M12 4.5v15M4.5 12h15",
    ),
    "add_circle" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M12 8v8M8 12h8",
    ),
    "adjust" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
    ),
    "analytics" to listOf(
        "M4 4.5h16v15H4z",
        "M8 16v-4M12 16V8M16 16v-6",
    ),
    "archive" to listOf(
        "M4 4.5h16v4H4z",
        "M5.5 8.5v11h13v-11M10 12.5h4",
    ),
    "arrow_back" to listOf(
        "M20 12H5m6-6.5L4.5 12l6.5 6.5",
    ),
    "attachment" to listOf(
        "m19 11-7.5 7.5a4.5 4.5 0 0 1-6.5-6.5L13 4.2a3 3 0 0 1 4.3 4.3L9.5 16.2a1.4 1.4 0 0 1-2-2l7-7",
    ),
    "bag" to listOf(
        "M5.5 20V11a6.5 6.5 0 0 1 13 0v9z",
        "M9.5 5V3.5h5V5M8.5 20v-5.5h7V20M9 10.5h6",
    ),
    "bank" to listOf(
        "M4 9.5 12 4l8 5.5zM6 9.5v8M10 9.5v8M14 9.5v8M18 9.5v8M4 19.5h16",
    ),
    "block" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M6 6l12 12",
    ),
    "bolt" to listOf(
        "M13.5 3.5L5.5 13.5H12l-1.5 7 8-10H12z",
    ),
    "box" to listOf(
        "M4 8l8-4 8 4v8.5l-8 4-8-4z",
        "M4 8l8 4 8-4M12 12v8.5",
    ),
    "broom" to listOf(
        "M12 3v8M7 11h10l2 9.5H5z",
        "M10 20v-4M14 20v-4",
    ),
    "bug_report" to listOf(
        "M8 9h8v7a4 4 0 0 1-8 0z",
        "M9.5 9a2.5 2.5 0 0 1 5 0M4.5 8l3.5 2M19.5 8L16 10M4 13.5h4M16 13.5h4M4.5 19l3.5-2M19.5 19L16 17",
    ),
    "bulb" to listOf(
        "M9 16.5c0-2-3-3.2-3-6.7a6 6 0 0 1 12 0c0 3.5-3 4.7-3 6.7z",
        "M9.5 20h5",
    ),
    "calendar" to listOf(
        "M4 6h16v14H4z",
        "M4 10.5h16M8.5 3.5V8M15.5 3.5V8",
    ),
    "car" to listOf(
        "M3.5 17v-5L6 6.5h12l2.5 5.5v5z",
        "M3.5 12h17M6 17v2.5M18 17v2.5M7 14.5h1.5M15.5 14.5H17",
    ),
    "check" to listOf(
        "m5 12.5 4.5 4.5L19 7.5",
    ),
    "check_circle" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M8.5 12.5l2.5 2.5 4.5-5.5",
    ),
    "chevron_right" to listOf(
        "m9 5.5 6.5 6.5L9 18.5",
    ),
    "chip" to listOf(
        "M6.5 6.5h11v11h-11z",
        "M10 10h4v4h-4zM9.5 6.5v-3M14.5 6.5v-3M9.5 20.5v-3M14.5 20.5v-3M6.5 9.5h-3M6.5 14.5h-3M20.5 9.5h-3M20.5 14.5h-3",
    ),
    "clock" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M12 7v5l3.5 2",
    ),
    "close" to listOf(
        "m6 6 12 12M18 6 6 18",
    ),
    "code" to listOf(
        "M8.5 7l-5 5 5 5M15.5 7l5 5-5 5",
    ),
    "compare_arrows" to listOf(
        "M4 8h12m-4-4l4 4-4 4M20 16H8m4-4l-4 4 4 4",
    ),
    "compass" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M15.5 8.5l-2 5-5 2 2-5z",
    ),
    "content_copy" to listOf(
        "M8.5 8.5h11v11h-11z",
        "M15.5 8.5v-4h-11v11h4",
    ),
    "delete" to listOf(
        "M4 6.5h16M9 6.5V4h6v2.5M6 6.5 7 20h10l1-13.5",
    ),
    "description" to listOf(
        "M6 3.5h8l4 4v13H6z",
        "M9 12h6M9 16h4",
    ),
    "do_not_disturb_on" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M8 12h8",
    ),
    "download" to listOf(
        "M12 4v11M7 10.5l5 5 5-5M4.5 19.5h15",
    ),
    "draft" to listOf(
        "M6 3.5h8l4 4v13H6z",
        "M9 12h6M9 16h4",
    ),
    "drag_handle" to listOf(
        "M4.5 9.5h15M4.5 14.5h15",
    ),
    "drive_file_move" to listOf(
        "M3.5 5.5h6l2 2.5h9v11h-17z",
        "M9 13.5h6m-2.5-2.5l2.5 2.5-2.5 2.5",
    ),
    "edit" to listOf(
        "M4 20l1-4.5L16.5 4a2 2 0 0 1 3 3L8.5 19z",
    ),
    "error" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M12 7.5v5.5M12 16v0.5",
    ),
    "euro" to listOf(
        "M17 6a7 7 0 1 0 0 12M5 10h9M5 14h9",
    ),
    "expand_less" to listOf(
        "M5.5 15l6.5-6.5L18.5 15",
    ),
    "expand_more" to listOf(
        "m5.5 9 6.5 6.5L18.5 9",
    ),
    "eye" to listOf(
        "M2.5 12c2.5-4.3 5.7-6.5 9.5-6.5s7 2.2 9.5 6.5c-2.5 4.3-5.7 6.5-9.5 6.5s-7-2.2-9.5-6.5z",
        "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
    ),
    "eye_off" to listOf(
        "M2.5 12c2.5-4.3 5.7-6.5 9.5-6.5s7 2.2 9.5 6.5c-2.5 4.3-5.7 6.5-9.5 6.5s-7-2.2-9.5-6.5z",
        "M4 4l16 16",
    ),
    "favorite" to listOf(
        "M12 19.5L4.8 12.3a4.3 4.3 0 0 1 6.1-6.1L12 7.3l1.1-1.1a4.3 4.3 0 0 1 6.1 6.1z",
    ),
    "filter_list" to listOf(
        "M4 7h16M7 12h10M10 17h4",
    ),
    "flask" to listOf(
        "M9.5 4v6L4.5 19.5h15L14.5 10V4M8 4h8M7.5 15h9",
    ),
    "folder" to listOf(
        "M3.5 5.5h6l2 2.5h9v11h-17z",
    ),
    "forum" to listOf(
        "M4 4.5h12v9H8.5L4 17z",
        "M19.5 8.5v11.5l-4-3.5H9",
    ),
    "forward" to listOf(
        "M14.5 5L20 10.5 14.5 16M19.5 10.5H10a6 6 0 0 0-6 6V19",
    ),
    "group" to listOf(
        "M6 9a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        "M3 19c0.6-3 2.9-4.5 6-4.5s5.4 1.5 6 4.5M15.5 6.2a3 3 0 0 1 0 5.6M17.5 14.8c1.9 0.6 3.1 2 3.5 4.2",
    ),
    "healing" to listOf(
        "M4.5 12L12 4.5l7.5 7.5L12 19.5z",
        "M12 10v4M10 12h4",
    ),
    "health" to listOf(
        "M9 4h6v5h5v6h-5v5H9v-5H4V9h5z",
    ),
    "help" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M9.5 9.7a2.5 2.5 0 1 1 3.7 2.2c-0.8 0.4-1.2 0.9-1.2 1.8M12 16.5v0.3",
    ),
    "home" to listOf(
        "M4 11.5 12 4.5l8 7M6 10v9.5h12V10",
        "M10 19.5V14h4v5.5",
    ),
    "hourglass" to listOf(
        "M6 4h12M6 20h12M7.5 4c0 4.5 3 5.5 4.5 8-1.5 2.5-4.5 3.5-4.5 8M16.5 4c0 4.5-3 5.5-4.5 8 1.5 2.5 4.5 3.5 4.5 8",
    ),
    "image" to listOf(
        "M4 4.5h16v15H4z",
        "M4 16l4.5-4.5 4 4 3-3L20 17M15 8.5v0.3",
    ),
    "inbox" to listOf(
        "M4 4.5h16v15H4z",
        "M4 14h4.5l1.5 2.5h4l1.5-2.5H20",
    ),
    "info" to listOf(
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
        "M12 11v5.5M12 7.5v0.3",
    ),
    "key" to listOf(
        "M4 15.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
        "M10 13l8.5-8.5M15.5 7.5l2.5 2.5",
    ),
    "link" to listOf(
        "M10 14a4 4 0 0 0 5.7 0l3-3A4 4 0 0 0 13 5.3L12 6.3M14 10a4 4 0 0 0-5.7 0l-3 3A4 4 0 0 0 11 18.7l1-1",
    ),
    "lock" to listOf(
        "M5.5 10.5h13v9h-13z M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5",
    ),
    "log" to listOf(
        "M6 3.5h12v17H6z",
        "M9 8h6M9 12h6M9 16h3",
    ),
    "login" to listOf(
        "M13 4.5h6.5v15H13M4 12h10.5m-4-4l4 4-4 4",
    ),
    "mail" to listOf(
        "M3.5 5.5h17v13h-17z M3.5 7l8.5 6.5L20.5 7",
    ),
    "mark_email_read" to listOf(
        "M11 18.5H3.5v-13h17V11M3.5 7l8.5 6.5L20.5 7",
        "M14 17.5l2.5 2.5 4.5-5",
    ),
    "mark_email_unread" to listOf(
        "M20.5 10v8.5h-17v-13H14M3.5 7l8.5 6.5L15.5 11",
        "M17 5.5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    ),
    "menu" to listOf(
        "M4 7h16M4 12h16M4 17h10",
    ),
    "mic" to listOf(
        "M9 6.5a3 3 0 0 1 6 0V11a3 3 0 0 1-6 0z",
        "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5v3.5",
    ),
    "monitor" to listOf(
        "M3.5 4.5h17v11.5h-17z",
        "M12 16v4M8 20h8",
    ),
    "moon" to listOf(
        "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z",
    ),
    "more_vert" to listOf(
        "M11.2 5.5a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0",
        "M11.2 12a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0",
        "M11.2 18.5a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0",
    ),
    "no_encryption" to listOf(
        "M5.5 10.5h13v9h-13z M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5",
        "M4 4l16 16",
    ),
    "notifications" to listOf(
        "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z",
        "M10 20.5h4",
    ),
    "open_in_new" to listOf(
        "M18.5 13.5v6h-14v-14h6",
        "M14 4h6v6M20 4l-9 9",
    ),
    "outbox" to listOf(
        "M4 13.5h4.5l1.5 2.5h4l1.5-2.5H20v6H4z",
        "M12 12V4M8.5 7.5L12 4l3.5 3.5",
    ),
    "palette" to listOf(
        "M12 3.5a8.5 8.5 0 1 0 0 17c1.5 0 2-1 1.5-2.2-0.6-1.5.3-2.8 2-2.8h2c1.8 0 3-1.2 3-3.2C20.5 7.2 16.7 3.5 12 3.5z",
        "M8 11v0.3M11 7.5v0.3M15.5 8.5v0.3",
    ),
    "pause" to listOf(
        "M8.5 5v14M15.5 5v14",
    ),
    "person" to listOf(
        "M8.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
        "M5 20c0.7-4 3.3-6 7-6s6.3 2 7 6",
    ),
    "person_add" to listOf(
        "M6 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0",
        "M2.5 20c0.7-4 3.3-6 7-6s6.3 2 7 6M18.5 6.5v6M15.5 9.5h6",
    ),
    "pin" to listOf(
        "M12 20.5c-4-4.3-6-7.4-6-10.3a6 6 0 0 1 12 0c0 2.9-2 6-6 10.3z",
        "M9.8 10a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0",
    ),
    "qr" to listOf(
        "M4 4h6v6H4z",
        "M14 4h6v6h-6zM4 14h6v6H4zM14 14h2.5v2.5H14zM20 14v2.5M14 20h2.5M20 20h-0.5",
    ),
    "receipt" to listOf(
        "M5.5 3.5h13v17l-2.2-1.5-2.2 1.5-2.1-1.5-2.2 1.5-2.1-1.5-2.2 1.5z",
        "M9 8.5h6M9 12.5h6",
    ),
    "refresh" to listOf(
        "M19.5 12a7.5 7.5 0 1 1-2.2-5.3L19.5 9M19.5 4v5h-5",
    ),
    "remote_feature_flag" to listOf(
        "M6 20.5V4h12l-2.5 4L18 12H6",
    ),
    "reply" to listOf(
        "M9.5 5 4 10.5 9.5 16M4.5 10.5H14a6 6 0 0 1 6 6V19",
    ),
    "reply_all" to listOf(
        "M12.5 5L7 10.5l5.5 5.5M7.5 10.5H15a5.5 5.5 0 0 1 5.5 5.5v3M8 5L2.5 10.5 8 16",
    ),
    "report" to listOf(
        "M8.5 3.5h7l5 5v7l-5 5h-7l-5-5v-7z",
        "M12 7.5v5.5M12 16v0.5",
    ),
    "save" to listOf(
        "M4.5 4.5h12l3 3v12h-15z",
        "M8 4.5V9h7V4.5M8 19.5V14h8v5.5",
    ),
    "search" to listOf(
        "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0",
        "m16 16 4.5 4.5",
    ),
    "security" to listOf(
        "M12 3.5l7.5 3v5c0 4.5-3 7.5-7.5 9-4.5-1.5-7.5-4.5-7.5-9v-5z",
    ),
    "select_all" to listOf(
        "M4 7V4h3M10.5 4h3M17 4h3v3M20 10.5v3M20 17v3h-3M13.5 20h-3M7 20H4v-3M4 13.5v-3",
        "M8.5 8.5h7v7h-7z",
    ),
    "send" to listOf(
        "M4 12 3.5 4.5 21 12 3.5 19.5z",
        "M4 12h8",
    ),
    "settings" to listOf(
        "M4 7h9M17 7h3M4 17h3M11 17h9",
        "M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        "M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    ),
    "sort" to listOf(
        "M4 7h16M4 12h11M4 17h6",
    ),
    "spark" to listOf(
        "M12 3.5l2 6.5 6.5 2-6.5 2-2 6.5-2-6.5-6.5-2 6.5-2z",
    ),
    "star" to listOf(
        "M12 3.8l2.5 5.3 5.8 0.7-4.3 4 1.1 5.7L12 16.7l-5.1 2.8L8 13.8l-4.3-4 5.8-0.7z",
    ),
    "sun" to listOf(
        "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
        "M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4",
    ),
    "swap_vert" to listOf(
        "M8 4.5v15M4.5 8L8 4.5 11.5 8M16 19.5v-15M12.5 16l3.5 3.5 3.5-3.5",
    ),
    "sync" to listOf(
        "M19.5 9.5A8 8 0 0 0 5 8.5L4 10M4 5v5h5M4.5 14.5A8 8 0 0 0 19 15.5l1-1.5M20 19v-5h-5",
    ),
    "tag" to listOf(
        "M4 4h8l8 8-8 8-8-8z",
        "M8.2 8.2v0.1",
    ),
    "ticket" to listOf(
        "M3.5 6.5h17V10a2 2 0 0 0 0 4v3.5h-17V14a2 2 0 0 0 0-4z",
        "M14 7v2M14 11v2M14 15v2",
    ),
    "tools" to listOf(
        "M4 9h16v10.5H4z",
        "M8.5 9V5.5h7V9M4 13.5h16M10 12v3M14 12v3",
    ),
    "touch_app" to listOf(
        "M9 13V6a1.7 1.7 0 0 1 3.4 0v5l5.6 1.2v4.3L16.5 20.5h-6L6 15.5l1.3-1.2z",
    ),
    "unsubscribe" to listOf(
        "M3.5 5.5h17v13h-17z M3.5 7l8.5 6.5L20.5 7",
        "M4 20.5 20 3.5",
    ),
    "upload" to listOf(
        "M12 15.5v-11M7 9l5-5 5 5M4.5 19.5h15",
    ),
    "warning" to listOf(
        "M12 4L21 19.5H3z",
        "M12 10v4.5M12 16.8v0.3",
    ),
    "work" to listOf(
        "M4 8h16v11.5H4z",
        "M9 8V4.5h6V8M4 13h16",
    ),
)
