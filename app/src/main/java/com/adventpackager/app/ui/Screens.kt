package com.adventpackager.app.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.adventpackager.app.AdventApp
import com.adventpackager.app.R
import com.adventpackager.app.domain.*
import java.io.File
import java.time.LocalDate

// ---------- Design tokens (see spec.md section 4.4) ----------
object Tok {
    val Red = Color(0xFFD9534F); val RedDark = Color(0xFFC0392B); val RedDeep = Color(0xFFB83A3A)
    val Green = Color(0xFF0F8A64); val Paper = Color(0xFFF7F7F7); val Card = Color.White
    val Ink = Color(0xFF3A3A3A); val Glow = Color(0xFFFFE8B0)
    val Script = FontFamily(Font(R.font.sacramento))
    val Body = FontFamily(Font(R.font.montserrat))
    val Card16 = RoundedCornerShape(20.dp); val Pill = RoundedCornerShape(50)
}

@Composable
fun AdventTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Tok.Green, onPrimary = Color.White, background = Tok.Red,
            surface = Tok.Card, onSurface = Tok.Ink, secondary = Tok.RedDark),
        typography = Typography(bodyLarge = TextStyle(fontFamily = Tok.Body, fontSize = 16.sp),
            bodyMedium = TextStyle(fontFamily = Tok.Body, fontSize = 14.sp),
            titleMedium = TextStyle(fontFamily = Tok.Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
            labelLarge = TextStyle(fontFamily = Tok.Body, fontWeight = FontWeight.Medium, fontSize = 15.sp)),
        content = content,
    )
}

// ---------- Doodles ----------
@Composable
fun TreeDoodle(modifier: Modifier = Modifier.size(64.dp)) {
    Canvas(modifier.semantics { contentDescription = "Christmas tree" }) {
        val w = size.width; val h = size.height
        fun tier(top: Float, bot: Float, half: Float) {
            val p = Path().apply { moveTo(w / 2, top); lineTo(w / 2 + half, bot); lineTo(w / 2 - half, bot); close() }
            drawPath(p, Tok.Green); drawPath(p, Tok.Ink, style = Stroke(3f))
        }
        tier(h * .12f, h * .5f, w * .28f); tier(h * .32f, h * .72f, w * .36f); tier(h * .5f, h * .9f, w * .44f)
        drawCircle(Tok.Red, w * .06f, Offset(w / 2, h * .1f))
        drawCircle(Color(0xFFFFD166), w * .04f, Offset(w * .42f, h * .55f))
        drawCircle(Tok.Red, w * .04f, Offset(w * .58f, h * .7f))
    }
}

@Composable
fun Snow(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        listOf(.08f to .05f, .82f to .03f, .5f to .12f, .92f to .35f, .05f to .6f).forEach { (x, y) ->
            Text("❄", color = Color.White.copy(alpha = .85f), fontSize = 22.sp,
                modifier = Modifier.align(Alignment.TopStart).offset(x = (x * 340).dp, y = (y * 700).dp))
        }
    }
}

@Composable
fun Leaf(modifier: Modifier = Modifier) {
    Canvas(modifier.size(90.dp)) {
        val p = Path().apply { moveTo(0f, size.height); quadraticBezierTo(size.width * .1f, 0f, size.width, size.height * .1f)
            quadraticBezierTo(size.width * .9f, size.height * .9f, 0f, size.height); close() }
        drawPath(p, Tok.Green)
    }
}

@Composable
fun Script(text: String, size: Int = 36, modifier: Modifier = Modifier, color: Color = Color.White) =
    Text(text, modifier, color = color, fontFamily = Tok.Script, fontSize = size.sp, textAlign = TextAlign.Center, lineHeight = (size + 6).sp)

@Composable
fun GreenButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = Tok.Pill,
        colors = ButtonDefaults.buttonColors(containerColor = Tok.Green)) { Text(text, fontWeight = FontWeight.SemiBold) }

@Composable
fun WhiteCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Card(m, shape = Tok.Card16, colors = CardDefaults.cardColors(containerColor = Tok.Card),
        elevation = CardDefaults.cardElevation(4.dp)) { Column(Modifier.padding(14.dp), content = content) }
}

@Composable
fun SectionLabel(t: String) = Text(t, color = Tok.RedDark, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))

@Composable
fun RedScreen(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Tok.Red).safeDrawingPadding()) {
        Snow(); Leaf(Modifier.align(Alignment.TopEnd))
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹ Back", color = Color.White) }
                Spacer(Modifier.weight(1f))
            }
            Script(title, 40, Modifier.fillMaxWidth().padding(bottom = 8.dp))
            Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(28.dp), color = Tok.Paper) {
                Column(Modifier.padding(16.dp), content = content)
            }
        }
    }
}

// ---------- Nav ----------
@Composable
inline fun <reified T : ViewModel> vm(key: String, noinline make: () -> T): T =
    viewModel(key = key, factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <V : ViewModel> create(modelClass: Class<V>): V = make() as V
    })

@Composable
fun AdventRoot(app: AdventApp, incoming: Uri?) {
    AdventTheme {
        val nav = rememberNavController()
        val repo = app.repo
        val libVm = vm("library") { LibraryViewModel(repo) }
        LaunchedEffect(incoming) { incoming?.let { libVm.onEvent(LibraryEvent.Import(it)) } }
        NavHost(nav, startDestination = if (incoming != null) "library" else "onboarding") {
            composable("onboarding") { Onboarding { nav.navigate("library") { popUpTo("onboarding") { inclusive = true } } } }
            composable("library") {
                LibraryScreen(libVm, onOpen = { nav.navigate("grid/$it") }, onStudio = { nav.navigate("studio") })
            }
            composable("grid/{id}", listOf(navArgument("id") { type = NavType.StringType })) { e ->
                val id = e.arguments!!.getString("id")!!
                GridScreen(vm("grid$id") { CalendarGridViewModel(repo, id, SystemClockProvider) }, { nav.popBackStack() }) { nav.navigate("tile/$id/$it") }
            }
            composable("tile/{id}/{day}", listOf(navArgument("id") { type = NavType.StringType }, navArgument("day") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getString("id")!!; val day = e.arguments!!.getInt("day")
                TileScreen(vm("tile$id$day") { TileViewerViewModel(repo, id, day) }, day) { nav.popBackStack() }
            }
            composable("studio") {
                StudioScreen(vm("studio") { CreatorStudioViewModel(repo) { app.creatorId() } }, { nav.popBackStack() }) { id, d -> nav.navigate("editor/$id/$d") }
            }
            composable("editor/{id}/{day}", listOf(navArgument("id") { type = NavType.StringType }, navArgument("day") { type = NavType.IntType })) { e ->
                val id = e.arguments!!.getString("id")!!; val day = e.arguments!!.getInt("day")
                EditorScreen(vm("editor$id$day") { TileEditorViewModel(repo, id, day) }, day) { nav.popBackStack() }
            }
        }
    }
}

// ---------- Onboarding (left phone in the reference) ----------
@Composable
fun Onboarding(onStart: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Tok.Red).safeDrawingPadding()) {
        Snow(); Leaf(Modifier.align(Alignment.BottomStart))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(Tok.Green, Color(0xFFFFD166), Tok.Card).forEach { c -> repeat(5) { Box(Modifier.size(10.dp).clip(CircleShape).background(c)) } }
        }
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(160.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFF3B1D)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(110.dp).background(Color.White), contentAlignment = Alignment.Center) { TreeDoodle(Modifier.size(80.dp)) }
            }
            Spacer(Modifier.height(48.dp))
            Script("Your Advent\nis coming to town!", 44, color = Tok.Glow)
            Spacer(Modifier.height(12.dp))
            Text("Make and share a calendar of little surprises, fully offline.", color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(36.dp))
            GreenButton("Start", onClick = onStart)
        }
    }
}

// ---------- Library (middle phone) ----------
@Composable
fun LibraryScreen(vm: LibraryViewModel, onOpen: (String) -> Unit, onStudio: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> u?.let { vm.onEvent(LibraryEvent.Import(it)) } }
    RedScreen("My Calendars", null) {
        Box(Modifier.fillMaxWidth().clip(Tok.Card16).background(Tok.Red).padding(18.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Script("Got a calendar?", 34)
                Text("Open a .advent file sent to you", color = Color.White)
                Spacer(Modifier.height(10.dp))
                GreenButton("Import .advent") { picker.launch(arrayOf("*/*")) }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton({ onStudio() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Tok.Pill, border = BorderStroke(1.dp, Tok.Green)) {
            Text("Create my own calendar", color = Tok.Green)
        }
        Spacer(Modifier.height(12.dp))
        if (s.calendars.isEmpty()) Text("Nothing here yet. Import a calendar to begin.", color = Tok.Ink)
        LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(s.calendars, key = { it.id }) { c ->
                WhiteCard(Modifier.fillMaxWidth(), onClick = { onOpen(c.id) }) {
                    TreeDoodle(Modifier.size(70.dp).align(Alignment.CenterHorizontally))
                    Text("${c.daysCount} days", color = Tok.RedDark, fontWeight = FontWeight.Bold)
                    Text(c.title, maxLines = 1)
                    Text("from ${c.authorName}", fontSize = 12.sp, maxLines = 1)
                    TextButton({ vm.onEvent(LibraryEvent.Delete(c.id)) }) { Text("Delete", color = Tok.RedDark) }
                }
            }
        }
    }
    s.pending?.let { p ->
        AlertDialog(onDismissRequest = { vm.onEvent(LibraryEvent.CancelImport) },
            title = { Text(if (p.isUpdate) "Update calendar?" else "Add this calendar?") },
            text = { Text("\"${p.manifest.title}\" from ${p.manifest.authorName}\n${p.manifest.tiles.size} day(s) in this file (${p.manifest.packageType.lowercase()}).") },
            confirmButton = { TextButton({ vm.onEvent(LibraryEvent.ConfirmImport) }) { Text("Import", color = Tok.Green) } },
            dismissButton = { TextButton({ vm.onEvent(LibraryEvent.CancelImport) }) { Text("Cancel") } })
    }
    s.error?.let { e ->
        AlertDialog(onDismissRequest = { vm.onEvent(LibraryEvent.DismissError) }, title = { Text("Could not open") }, text = { Text(e) },
            confirmButton = { TextButton({ vm.onEvent(LibraryEvent.DismissError) }) { Text("OK") } })
    }
}

// ---------- Calendar grid ----------
@Composable
fun GridScreen(vm: CalendarGridViewModel, onBack: () -> Unit, onTile: (Int) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    RedScreen(s.calendar?.title ?: "", onBack) {
        s.calendar?.let { c ->
            var preview by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Preview on Dec 12", Modifier.weight(1f))
                Switch(preview, { preview = it; vm.setPreviewDate(if (it) LocalDate.of(c.year, 12, 12) else null) })
            }
            LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(s.slots, key = { it.day }) { slot ->
                    val open = slot.status == TileSlotStatus.UNLOCKABLE_TODAY || slot.status == TileSlotStatus.OPENED
                    val label = when (slot.status) {
                        TileSlotStatus.LOCKED -> "locked"; TileSlotStatus.COMING_SOON -> "coming soon"
                        TileSlotStatus.OPENED -> "opened"; TileSlotStatus.UNLOCKABLE_TODAY -> "ready"
                    }
                    WhiteCard(Modifier.fillMaxWidth().heightIn(min = 96.dp).semantics { contentDescription = "Day ${slot.day}, $label" },
                        onClick = if (open) ({ onTile(slot.day) }) else null) {
                        Text("${slot.day}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (open) Tok.RedDark else Color.Gray)
                        Text(label, fontSize = 12.sp, color = if (slot.status == TileSlotStatus.OPENED) Tok.Green else Tok.Ink)
                        slot.hint?.let { if (!open) Text(it, fontSize = 11.sp, maxLines = 2) }
                    }
                }
            }
        }
    }
}

@Composable
fun LocalImage(file: File, modifier: Modifier = Modifier) {
    val bmp = remember(file.path) { if (file.isFile) BitmapFactory.decodeFile(file.path) else null }
    bmp?.let { Image(it.asImageBitmap(), "Photo from the sender", modifier.fillMaxWidth().clip(Tok.Card16)) }
}

// ---------- Tile viewer (right phone) ----------
@Composable
fun TileScreen(vm: TileViewerViewModel, day: Int, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.tile) { if (s.tile != null) vm.open() }
    RedScreen("Day $day", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val root = s.mediaRoot
            when (val p = s.tile?.payload) {
                is TilePayload.TextLetter -> { SectionLabel(p.title); Text(p.body) }
                is TilePayload.PhotoNote -> {
                    SectionLabel(p.title)
                    if (p.mediaPath != null && root != null) LocalImage(File(root, p.mediaPath))
                    Spacer(Modifier.height(8.dp)); Text(p.body)
                }
                is TilePayload.Voucher -> {
                    SectionLabel(p.title); Text(p.body)
                    if (p.terms.isNotBlank()) { SectionLabel("Terms"); Text(p.terms, fontSize = 13.sp) }
                    Spacer(Modifier.height(16.dp))
                    val done = s.userState?.redeemedAtMs != null
                    GreenButton(if (done) "Redeemed" else "Redeem", enabled = !done) { vm.redeem() }
                }
                is TilePayload.RiddleGate -> {
                    SectionLabel(p.title); Text(p.prompt)
                    if (s.userState?.solvedAtMs != null) {
                        SectionLabel("You solved it!"); Text(p.revealBody)
                        if (p.revealMediaPath != null && root != null) LocalImage(File(root, p.revealMediaPath))
                    } else {
                        var answer by remember { mutableStateOf("") }
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(answer, { answer = it }, Modifier.fillMaxWidth(), label = { Text("Your answer") }, singleLine = true,
                            isError = s.wrongAnswer, supportingText = { if (s.wrongAnswer) Text("Not quite, try again") })
                        Spacer(Modifier.height(8.dp)); GreenButton("Check") { vm.submit(answer) }
                    }
                }
                is TilePayload.UnsupportedTile -> { SectionLabel("A newer surprise"); Text("This day needs a newer version of the app (type: ${p.rawType}).") }
                null -> Text("Nothing here yet.")
            }
        }
    }
}

// ---------- Studio ----------
@Composable
fun StudioScreen(vm: CreatorStudioViewModel, onBack: () -> Unit, onEdit: (String, Int) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        vm.exports.collect { f ->
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
            val i = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, "Share calendar"))
        }
    }
    var title by remember { mutableStateOf("") }; var author by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(24) }; var openId by remember { mutableStateOf<String?>(null) }
    RedScreen("Creator Studio", onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionLabel("New calendar")
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
                OutlinedTextField(author, { author = it }, Modifier.fillMaxWidth(), label = { Text("From (your name)") }, singleLine = true)
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(12, 24).forEach { n -> OptionPill("$n days", days == n, Modifier.weight(1f)) { days = n } }
                }
                GreenButton("Create") { vm.create(title, author, LocalDate.now().year, days); title = "" }
            }
            items(s.drafts, key = { it.id }) { c ->
                WhiteCard(Modifier.fillMaxWidth(), onClick = { openId = if (openId == c.id) null else c.id }) {
                    Text(c.title, fontWeight = FontWeight.Bold); Text("${c.daysCount} days, revision ${c.latestRevision}", fontSize = 12.sp)
                    if (openId == c.id) {
                        SectionLabel("Fill a day")
                        LazyVerticalGrid(GridCells.Fixed(6), Modifier.heightIn(max = 260.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items((1..c.daysCount).toList()) { d ->
                                Box(Modifier.size(48.dp).clip(CircleShape).background(Tok.Red).clickable { onEdit(c.id, d) }, contentAlignment = Alignment.Center) {
                                    Text("$d", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GreenButton("Share full calendar") { vm.export(c.id, PackageType.FULL) }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton({ vm.export(c.id, PackageType.DELTA) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Tok.Pill) { Text("Share update only (delta)", color = Tok.Green) }
                        TextButton({ vm.delete(c.id) }) { Text("Delete draft", color = Tok.RedDark) }
                    }
                }
            }
        }
    }
}

@Composable
fun OptionPill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier.heightIn(min = 48.dp).clickable(onClick = onClick), shape = Tok.Card16, color = Tok.Card, shadowElevation = 2.dp,
        border = if (selected) BorderStroke(2.dp, Tok.Red) else null) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, null, colors = RadioButtonDefaults.colors(selectedColor = Tok.Red))
            Spacer(Modifier.width(6.dp)); Text(text, fontSize = 13.sp)
        }
    }
}

// ---------- Tile editor ----------
@Composable
fun EditorScreen(vm: TileEditorViewModel, day: Int, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> u?.let { vm.pickPhoto(it) } }
    LaunchedEffect(s.saved) { if (s.saved) onDone() }
    RedScreen("Day $day", onDone) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SectionLabel("Type of surprise")
            val kinds = listOf("text_letter" to "Letter", "photo_note" to "Photo", "voucher" to "Voucher", "riddle_gate" to "Riddle")
            kinds.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (k, l) -> OptionPill(l, s.kind == k, Modifier.weight(1f)) { vm.update { it.copy(kind = k) } } }
                }
            }
            OutlinedTextField(s.title, { v -> vm.update { it.copy(title = v) } }, Modifier.fillMaxWidth(), label = { Text("Title") })
            if (s.kind == "riddle_gate") {
                OutlinedTextField(s.prompt, { v -> vm.update { it.copy(prompt = v) } }, Modifier.fillMaxWidth(), label = { Text("Riddle") })
                OutlinedTextField(s.answer, { v -> vm.update { it.copy(answer = v) } }, Modifier.fillMaxWidth(), label = { Text("Answer (not stored in plain text)") })
            }
            OutlinedTextField(s.body, { v -> vm.update { it.copy(body = v) } }, Modifier.fillMaxWidth().heightIn(min = 120.dp),
                label = { Text(if (s.kind == "riddle_gate") "Message revealed on solving" else "Message") })
            if (s.kind == "voucher") OutlinedTextField(s.terms, { v -> vm.update { it.copy(terms = v) } }, Modifier.fillMaxWidth(), label = { Text("Terms") })
            if (s.kind == "photo_note") {
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ photo.launch("image/*") }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Tok.Pill) {
                    Text(if (s.photoPath == null) "Choose photo" else "Photo added, change", color = Tok.Green)
                }
            }
            OutlinedTextField(s.hint, { v -> vm.update { it.copy(hint = v) } }, Modifier.fillMaxWidth(), label = { Text("Teaser hint (optional)") })
            Spacer(Modifier.height(16.dp))
            GreenButton("Save day $day") { vm.save() }
        }
    }
}
