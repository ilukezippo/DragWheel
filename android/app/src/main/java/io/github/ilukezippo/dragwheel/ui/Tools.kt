package io.github.ilukezippo.dragwheel.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.ilukezippo.dragwheel.Actions
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.Ff
import io.github.ilukezippo.dragwheel.ImgFormat
import io.github.ilukezippo.dragwheel.Kind
import io.github.ilukezippo.dragwheel.MediaTools
import io.github.ilukezippo.dragwheel.MetaTools
import io.github.ilukezippo.dragwheel.PdfTools
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage

typealias Work = suspend ((Float) -> Unit) -> Done

/** What a tool does when you pick it. */
sealed interface ToolAction {
    /** Runs straight away (after "Overwrite original or save a copy?" when it can replace the original). */
    class Job(val running: String, val work: Work) : ToolAction
    /** Asks a little first (quality, size…), then runs. */
    class Ask(val dialog: @Composable (onDismiss: () -> Unit, start: (String, Work) -> Unit) -> Unit) : ToolAction
    /** Opens its own screen (crop, trim, pages, sign, info). */
    class Open(val screen: Screen) : ToolAction
}

/** One tool, in a group ("Convert to", "Edit"…), as a button on the tools page and a line in the ⋮ menu. */
class ToolDef(
    val group: String,
    val label: String,
    val icon: ImageVector,
    val action: ToolAction,
    /** Its result can replace the original (one result per file, same kind of file). */
    val canOverwrite: Boolean = false,
)

/** Every tool that fits these files. */
fun toolsFor(ctx: Context, items: List<Src>): List<ToolDef> {
    if (items.isEmpty()) return emptyList()
    val one = items.singleOrNull()
    val kinds = items.map { it.kind }.toSet()
    val t = mutableListOf<ToolDef>()
    fun job(group: String, label: String, icon: ImageVector, running: String, overwrite: Boolean = false, work: Work) =
        t.add(ToolDef(group, label, icon, ToolAction.Job(running, work), overwrite))

    // ---- pictures
    if (kinds == setOf(Kind.IMAGE)) {
        ImgFormat.entries.forEach { f ->
            job("Convert to", f.label, Icons.Default.Transform, "Converting to ${f.label}…", overwrite = true) { p ->
                Actions.convertImages(ctx, items, f, 92, p)
            }
        }
        Ff.IMAGE.forEach { f -> job("Convert to", f.label, Icons.Default.Transform, "Converting to ${f.label}…", true, ffEach(ctx, items, f)) }
        job("Convert to", "PDF", Icons.Default.PictureAsPdf, "Making a PDF…") { Actions.makePdf(ctx, items) }
        if (one != null) t += ToolDef("Edit", "Crop & resize", Icons.Default.Crop, ToolAction.Open(Screen.Crop(one)))
        job("Edit", "Rotate left", Icons.AutoMirrored.Filled.RotateLeft, "Rotating…", true) { p -> Actions.rotateFlip(ctx, items, "left", p) }
        job("Edit", "Rotate right", Icons.AutoMirrored.Filled.RotateRight, "Rotating…", true) { p -> Actions.rotateFlip(ctx, items, "right", p) }
        job("Edit", "Flip ↔", Icons.Default.Flip, "Flipping…", true) { p -> Actions.rotateFlip(ctx, items, "fliph", p) }
        job("Edit", "Flip ↕", Icons.Default.Flip, "Flipping…", true) { p -> Actions.rotateFlip(ctx, items, "flipv", p) }
        t += ToolDef("Smaller & private", "Compress", Icons.Default.Compress, ToolAction.Ask { dismiss, start ->
            ImageCompressDialog(dismiss) { q, pct -> start("Compressing…") { p -> Actions.compressImages(ctx, items, q, pct, p) } }
        }, canOverwrite = true)
        job("Smaller & private", "Remove location", Icons.Default.LocationOff, "Removing location…", true) { p -> Actions.stripInfo(ctx, items, p) }
        if (one != null) t += ToolDef("QR", "Read QR code", Icons.Default.QrCodeScanner, ToolAction.Ask { dismiss, _ -> ReadQrDialog(one, dismiss) })
    }

    // ---- videos
    if (kinds == setOf(Kind.VIDEO)) {
        if (one != null) t += ToolDef("Edit", "Trim", Icons.Default.ContentCut, ToolAction.Open(Screen.Trim(one)))
        fun each(label: String, edit: MediaTools.Edit, tag: String): Work = { p ->
            val outs = items.mapIndexed { i, s ->
                MediaTools.run(ctx, s, edit, tag) { x -> p((i + x) / items.size) }.outputs
            }.flatten()
            Done(outs)
        }
        job("Convert to", "MP4", Icons.Default.Transform, "Converting to MP4…", true, each("MP4", MediaTools.Edit(), "converted"))
        Ff.VIDEO.forEach { f -> job("Convert to", f.label, Icons.Default.Transform, "Converting to ${f.label}…", f.ext != "gif", ffEach(ctx, items, f)) }
        Ff.AUDIO.forEach { f -> job("Sound only", f.label, Icons.Default.MusicNote, "Taking the sound as ${f.label}…", false, ffEach(ctx, items, f)) }
        if (one != null) t += ToolDef("Edit", "Change sound", Icons.Default.LibraryMusic, ToolAction.Open(Screen.Sound(one)))
        job("Edit", "Rotate right", Icons.AutoMirrored.Filled.RotateRight, "Rotating…", true, each("", MediaTools.Edit(rotate = 90f), "rotated"))
        job("Edit", "Rotate left", Icons.AutoMirrored.Filled.RotateLeft, "Rotating…", true, each("", MediaTools.Edit(rotate = -90f), "rotated"))
        job("Edit", "Flip ↔", Icons.Default.Flip, "Flipping…", true, each("", MediaTools.Edit(flipH = true), "flipped"))
        job("Edit", "Flip ↕", Icons.Default.Flip, "Flipping…", true, each("", MediaTools.Edit(flipV = true), "flipped"))
        job("Edit", "Remove sound", Icons.Default.VolumeOff, "Removing the sound…", true, each("", MediaTools.Edit(removeAudio = true), "no sound"))
        t += ToolDef("Smaller", "Compress", Icons.Default.Compress, ToolAction.Ask { dismiss, start ->
            ChoiceDialog("Compress video", "A smaller picture and bitrate make a much smaller file.",
                MediaTools.COMPRESS.map { it.first }, dismiss) { i ->
                val (_, h, b) = MediaTools.COMPRESS[i]
                start("Compressing…", each("", MediaTools.Edit(height = h, bitrate = b), "compressed"))
            }
        }, canOverwrite = true)
    }

    // ---- music
    if (kinds == setOf(Kind.AUDIO)) {
        if (one != null) t += ToolDef("Edit", "Trim", Icons.Default.ContentCut, ToolAction.Open(Screen.Trim(one)))
        Ff.AUDIO.forEach { f -> job("Convert to", f.label, Icons.Default.Transform, "Converting to ${f.label}…", true, ffEach(ctx, items, f)) }
    }

    // ---- PDFs
    if (kinds == setOf(Kind.PDF)) {
        if (one != null) {
            t += ToolDef("Edit PDF", "Pages", Icons.Default.GridView, ToolAction.Open(Screen.PdfPages(one)))
            t += ToolDef("Edit PDF", "Sign", Icons.Default.Draw, ToolAction.Open(Screen.PdfSign(one)))
            job("Edit PDF", "Split into pages", Icons.Default.CallSplit, "Splitting…") { p -> PdfTools.split(ctx, one, p) }
            t += ToolDef("Edit PDF", "Compress", Icons.Default.Compress, ToolAction.Ask { dismiss, start ->
                ChoiceDialog("Compress PDF", "Pages are redrawn as pictures, which makes scans and photo-heavy PDFs much " +
                    "smaller. The text can't be selected in the smaller file.", listOf("Good quality", "Smallest"), dismiss) { i ->
                    start("Compressing…") { p -> if (i == 0) PdfTools.compress(ctx, one, 150, 70, p) else PdfTools.compress(ctx, one, 100, 55, p) }
                }
            }, canOverwrite = true)
            listOf(ImgFormat.JPG, ImgFormat.PNG).forEach { f ->
                job("Convert to", "${f.label} pictures", Icons.Default.Image, "Saving pages as ${f.label}…") { p -> PdfTools.toImages(ctx, one, f, null, p) }
            }
            job("Convert to", "Text (TXT)", Icons.AutoMirrored.Filled.TextSnippet, "Reading the text…") { PdfTools.text(ctx, one) }
        } else {
            job("PDF", "Merge into one PDF", Icons.Default.MergeType, "Merging…") { p -> PdfTools.merge(ctx, items, p) }
        }
    }

    // ---- for any file
    if (one != null && MetaTools.supports(one)) t += ToolDef("Info", "Edit info (metadata)", Icons.Default.EditNote, ToolAction.Open(Screen.Meta(one)))
    if (one != null && one.ext == "zip") job("Archive", "Extract", Icons.Default.Unarchive, "Extracting…") { p -> Actions.unzip(ctx, one, p) }
    else job("Archive", "Compress to ZIP", Icons.Outlined.Archive, "Making a ZIP…") { p -> Actions.zip(ctx, items, p) }
    return t
}

/** An FFmpeg conversion for each file. */
private fun ffEach(ctx: Context, items: List<Src>, f: Ff.Format): Work = { p ->
    Done(items.mapIndexed { i, s -> Ff.convert(ctx, s, f, { x -> p((i + x) / items.size) }).outputs }.flatten())
}

/** Runs tools: their little questions, then "Overwrite original or save a copy?", then the job. */
class ToolRunner(private val run: (String, Work) -> Unit) {
    var asking by mutableStateOf<ToolAction.Ask?>(null)
    var saveChoice by mutableStateOf<Pair<String, Work>?>(null)
    private var askingCanOverwrite = false

    fun use(tool: ToolDef, open: (Screen) -> Unit) {
        when (val a = tool.action) {
            is ToolAction.Open -> open(a.screen)
            is ToolAction.Ask -> { askingCanOverwrite = tool.canOverwrite; asking = a }
            is ToolAction.Job -> start(a.running, a.work, tool.canOverwrite)
        }
    }

    private fun start(label: String, work: Work, canOverwrite: Boolean) {
        if (canOverwrite) saveChoice = label to work else run(label, work)
    }

    @Composable
    fun Dialogs() {
        asking?.let { a ->
            a.dialog({ asking = null }) { label, work -> asking = null; start(label, work, askingCanOverwrite) }
        }
        saveChoice?.let { (label, work) ->
            SaveChoiceDialog(
                onDismiss = { saveChoice = null },
                onChoice = { overwrite ->
                    saveChoice = null
                    run(label) { p ->
                        val before = Storage.overwrite
                        Storage.overwrite = overwrite
                        try { work(p) } finally { Storage.overwrite = before }
                    }
                },
            )
        }
    }
}

@Composable
fun SaveChoiceDialog(onDismiss: () -> Unit, onChoice: (overwrite: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save the result") },
        text = { Text("Replace the original file, or keep it and save the result as a new file next to it?") },
        confirmButton = { TextButton(onClick = { onChoice(false) }) { Text("Save a copy") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = { onChoice(true) }) { Text("Overwrite original") }
            }
        },
    )
}

@Composable
fun ChoiceDialog(title: String, text: String, choices: List<String>, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(text)
                choices.forEachIndexed { i, c -> TextButton(onClick = { onPick(i) }) { Text(c) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ImageCompressDialog(onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    var quality by remember { mutableFloatStateOf(75f) }
    var percent by remember { mutableFloatStateOf(100f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress") },
        text = {
            Column {
                Text("Quality: ${quality.toInt()}%  (75 is a good balance)")
                Slider(quality, { quality = it }, valueRange = 30f..95f)
                Text("Size: ${percent.toInt()}% of the original")
                Slider(percent, { percent = it }, valueRange = 25f..100f, steps = 14)
            }
        },
        confirmButton = { TextButton(onClick = { onOk(quality.toInt(), percent.toInt()) }) { Text("Compress") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The codes in a picture: reads them, then shows the first (Open / Copy / Share). */
@Composable
fun ReadQrDialog(s: Src, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var found by remember { mutableStateOf<Scanned?>(null) }
    var none by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(s) {
        val codes = runCatching { readCodes(ctx, s) }.getOrDefault(emptyList())
        if (codes.isEmpty()) none = true else found = codes.first()
    }
    val f = found
    when {
        f != null -> ScannedDialog(f, onDismiss)
        none -> AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
            title = { Text("No code found") }, text = { Text("There's no QR code or barcode in this picture that DragWheel can read.") })
    }
}
