package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath

private const val CASIERS_STROKE = 2.2f

private val namedIcons = HashMap<String, ImageVector>()
private val squaredIcons = HashMap<String, ImageVector>()

/** One of the line icons of the looks by its name (see [lookIconPaths]), or `null` when there is none. */
fun lookIcon(name: String): ImageVector? {
    val paths = lookIconPaths[name] ?: return null
    return synchronized(namedIcons) { namedIcons.getOrPut(name) { lineIcon(name, *paths.toTypedArray()) } }
}

/** The same drawing in the hand of [look]: thick and square for Casiers, thin and round for Un par un. */
fun ImageVector.drawnFor(look: Look): ImageVector {
    if (look != Look.CASIERS) return this
    return synchronized(squaredIcons) {
        squaredIcons.getOrPut(name) {
            val builder = ImageVector.Builder(name, defaultWidth, defaultHeight, viewportWidth, viewportHeight)
            for (node in root) {
                if (node !is VectorPath) return this
                builder.addPath(
                    pathData = node.pathData,
                    fill = node.fill,
                    stroke = node.stroke,
                    strokeLineWidth = CASIERS_STROKE,
                    strokeLineCap = StrokeCap.Square,
                    strokeLineJoin = StrokeJoin.Miter,
                )
            }
            builder.build()
        }
    }
}

/** The icon of the look that stands for an official one, or the official one when there is no equivalent. */
fun swapOfficialIcon(icon: ImageVector): ImageVector {
    val name = icon.name.substringAfterLast('.')
        .removePrefix("Outlined").removePrefix("Outline").removePrefix("Filled").removeSuffix("Icon")
    val twin = officialNames[name] ?: return icon
    return lookIcon(twin)?.drawnFor(LookStore.look) ?: icon
}

private val officialNames = mapOf(
    "Account" to "person",
    "AccountCircle" to "account_circle",
    "Add" to "add",
    "AllInbox" to "inbox",
    "Archive" to "archive",
    "ArrowBack" to "arrow_back",
    "Attachment" to "attachment",
    "Bank" to "bank",
    "BugReport" to "bug_report",
    "Cancel" to "close",
    "Check" to "check",
    "CheckCircle" to "check_circle",
    "Close" to "close",
    "Delete" to "delete",
    "Description" to "description",
    "Download" to "download",
    "Drafts" to "draft",
    "DriveFileMove" to "drive_file_move",
    "Encrypted" to "lock",
    "ErrorOutline" to "error",
    "ExpandLess" to "expand_less",
    "ExpandMore" to "expand_more",
    "FavoriteFolder" to "favorite",
    "Folder" to "folder",
    "FolderManaged" to "folder",
    "Group" to "group",
    "Hearth" to "favorite",
    "Image" to "image",
    "Inbox" to "inbox",
    "Info" to "info",
    "KeyboardArrowDown" to "expand_more",
    "Lock" to "lock",
    "MarkEmailRead" to "mark_email_read",
    "MarkEmailUnread" to "mark_email_unread",
    "Menu" to "menu",
    "MoreVert" to "more_vert",
    "Notifications" to "notifications",
    "OpenInNew" to "open_in_new",
    "Outbox" to "outbox",
    "Person" to "person",
    "QrCode" to "qr",
    "Reply" to "reply",
    "ReplyAll" to "reply_all",
    "Report" to "report",
    "Security" to "security",
    "Send" to "send",
    "Settings" to "settings",
    "Sync" to "sync",
    "Upload" to "upload",
    "Visibility" to "eye",
    "VisibilityOff" to "eye_off",
    "Warning" to "warning",
    "DualToneWarning" to "warning",
    "Work" to "work",
)
