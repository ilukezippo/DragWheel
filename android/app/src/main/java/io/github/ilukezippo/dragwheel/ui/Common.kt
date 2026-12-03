package io.github.ilukezippo.dragwheel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.ilukezippo.dragwheel.Kind
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.kindOf
import io.github.ilukezippo.dragwheel.mimeOf
import java.io.File

fun kindIcon(kind: Kind): ImageVector = when (kind) {
    Kind.IMAGE -> Icons.Outlined.Image
    Kind.VIDEO -> Icons.Outlined.Movie
    Kind.AUDIO -> Icons.Outlined.Audiotrack
    Kind.PDF -> Icons.Outlined.PictureAsPdf
    Kind.TEXT -> Icons.AutoMirrored.Outlined.TextSnippet
    Kind.ARCHIVE -> Icons.Outlined.FolderZip
    Kind.APK -> Icons.Outlined.Android
    Kind.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

fun kindColor(kind: Kind): Color = when (kind) {
    Kind.IMAGE -> Color(0xFF2E9D5B)
    Kind.VIDEO -> Color(0xFFD8442F)
    Kind.AUDIO -> Color(0xFF8E52D6)
    Kind.PDF -> Color(0xFFC62828)
    Kind.TEXT -> Color(0xFF5A6B7D)
    Kind.ARCHIVE -> Color(0xFFB8860B)
    Kind.APK -> Color(0xFF3DDC84)
    Kind.OTHER -> Color(0xFF7A7C83)
}

fun fileKind(f: File): Kind = kindOf(mimeOf(f.name), f.extension.lowercase())

/** A folder icon, a picture / video thumbnail, or the file type's icon. */
@Composable
fun FileThumb(file: File?, src: Src? = null, size: Dp = 44.dp) {
    val kind = when {
        file != null && file.isDirectory -> null
        file != null -> fileKind(file)
        src != null -> src.kind
        else -> Kind.OTHER
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.size(size).clip(shape).background(
            if (kind == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (kind == null) {
            Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(kindIcon(kind), null, tint = kindColor(kind))
            if (kind == Kind.IMAGE || kind == Kind.VIDEO) {
                val model: Any? = file ?: (src as? Src.Shared)?.uri ?: (src as? Src.OnDisk)?.file
                AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(size))
            }
        }
    }
}
