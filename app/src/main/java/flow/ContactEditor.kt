package flow

import android.accounts.AccountManager
import android.content.*
import android.graphics.Bitmap
import android.provider.ContactsContract.CommonDataKinds as Kinds
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.relocation.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.util.*
import kotlin.math.*
import kotlinx.coroutines.*

/** What is being written about one person. It lives in the model, so that turning the phone or choosing a picture loses nothing. */
@Stable
class Draft(val form: Form, start: List<Entry> = emptyList()) {
    private var next = 1000
    /** The contact that the changes are held against. Another one than [form] after someone else wrote to it meanwhile. */
    var base by mutableStateOf(form); private set
    /** Takes the contact as it is [now] and keeps what was typed here. Lines find their rows again by the number of the row. */
    fun rebase(now: Form?) {
        now ?: return
        val old = base.entries.associateBy { it.id }
        val ids = entries.mapNotNull { e -> old[e.id]?.let { o -> e.id to now.entries.find { n -> n.field == e.field && (n.spots.any { it in o.spots } || n.spots.any { s -> o.spots.any { it.row == s.row } } || n.spots.isEmpty() && o.spots.isEmpty() && n.text == o.text) } } }.toMap()
        var spare = 100_000
        val renamed = now.entries.associate { n -> n.id to (ids.entries.find { it.value?.id == n.id }?.key ?: spare++) }
        val fresh = now.entries.map { it.copy(id = renamed.getValue(it.id)) }
        base = now.copy(entries = fresh)
        for (i in entries.indices.reversed()) {
            val e = entries[i]; val o = old[e.id] ?: continue
            val n = fresh.find { it.id == e.id }
            // A line that was not touched here follows the phone, one that is gone there and was changed here becomes a new one.
            if (n == null) { if (differs(o, e)) entries[i] = e.copy(id = next++, spots = emptyList()) else entries.removeAt(i) }
            else entries[i] = if (differs(o, e)) e.copy(spots = n.spots, locked = n.locked) else n
        }
        val removed = old.keys - entries.map { it.id }.toSet()
        fresh.forEach { if (it.id !in removed && it.text.isNotEmpty() && entries.none { e -> e.id == it.id }) entries += it }
    }
    val entries = (form.entries.filter { it.text.isNotEmpty() || it.field == Field.Given || it.field == Field.Family } + start).toMutableStateList()
    var picture by mutableStateOf<Picture?>(null)
    /** The new picture as it is shown, and the one that is being moved into its circle. */
    var face by mutableStateOf<ImageBitmap?>(null)
    var crop by mutableStateOf<Crop?>(null)
    var favorite by mutableStateOf(false)
    var shelf by mutableStateOf<Shelf?>(null)
    var shelves by mutableStateOf(emptyList<Shelf>())
    /** The line that asks for the keyboard, and the lines that came or are going. */
    var focus by mutableStateOf<Int?>(null)
    val came = mutableStateListOf<Int>()
    val going = mutableStateListOf<Int>()
    init {
        for (f in listOf(Field.Given, Field.Family, Field.Phone, Field.Email, Field.Birthday)) if (entries.none { it.field == f }) entries += Entry(next++, f, "")
    }
    val lasting get() = entries.filter { it.id !in going }
    val changed get() = picture != null || changed(base, lasting)
    /** Someone new needs a number, this is a dialer. */
    val ready get() = changed && (form.key != null || lasting.any { it.field == Field.Phone && it.text.isNotBlank() })
    fun put(entry: Entry) { val i = entries.indexOfFirst { it.id == entry.id }; if (i >= 0) entries[i] = entry }
    fun add(field: Field, text: String = "") {
        // Half of a row that the phone already has, like the job beside a company, is that row's own half.
        val known = base.entries.find { it.field == field && it.text.isEmpty() && entries.none { e -> e.id == it.id } }
        // A second number is offered as the one at home, unless it is plainly another mobile.
        val cell = field == Field.Phone && Regex("^(05|\\+?9725)").containsMatchIn(text.filter { it.isDigit() || it == '+' })
        val entry = known?.copy(text = text) ?: Entry(next++, field, text, type = (if (cell) Kinds.Phone.TYPE_MOBILE else null) ?: field.kinds.firstOrNull { kind -> lasting.none { it.field == field && it.type == kind } } ?: field.kinds.firstOrNull() ?: 0)
        entries += entry; came += entry.id; focus = entry.id
    }
    fun remove(id: Int) { if (id !in going) going += id }
    fun gone(id: Int) { entries.removeAll { it.id == id }; going -= id; came -= id }
    /** A number that was written anew, so that the chosen number can follow. */
    fun renumbered() = base.entries.filter { it.field == Field.Phone && it.spots.isNotEmpty() }.mapNotNull { old ->
        val now = lasting.find { it.id == old.id }?.text?.trim().orEmpty()
        if (now.isNotEmpty() && now != old.text) old.text to now else null
    }.toMap()
}

fun blank(name: String?, number: String?) = Form(null, "", emptyList(), emptyList()).let { form ->
    val words = name?.trim().orEmpty().split(Regex("\\s+"), 2)
    Draft(form, listOfNotNull(words[0].takeIf { it.isNotEmpty() }?.let { Entry(1, Field.Given, it) }, words.getOrNull(1)?.let { Entry(2, Field.Family, it) },
        number?.takeIf { it.isNotBlank() }?.let { Entry(3, Field.Phone, it.trim()) }))
}

/** A picture under a round window. [zoom] is 1 when the short side just fills it, [shift] is the way of its middle in window sizes. */
@Stable
class Crop(val image: Bitmap) {
    var zoom by mutableFloatStateOf(1f)
    var shift by mutableStateOf(Offset.Zero)
    private val short = min(image.width, image.height).toFloat()
    private fun hold(at: Offset): Offset {
        val x = (image.width / short * zoom - 1) / 2; val y = (image.height / short * zoom - 1) / 2
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }
    /** [around] and [pan] in window sizes, seen from the middle of the window. */
    fun move(around: Offset, pan: Offset, by: Float) {
        val to = (zoom * by).coerceIn(1f, 5f)
        val at = (shift - around) * (to / zoom) + around + pan
        zoom = to; shift = hold(at)
    }
    fun matrix(window: Float) = android.graphics.Matrix().apply {
        val s = window / short * zoom
        setScale(s, s)
        postTranslate(window / 2 + shift.x * window - image.width * s / 2, window / 2 + shift.y * window - image.height * s / 2)
    }
    fun cut(size: Int = 720): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        android.graphics.Canvas(it).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(image, matrix(size.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)) }
    }
}
fun Bitmap.jpeg(): ByteArray = java.io.ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()

/** Takes a picture with the phone's camera app. DialFlow itself asks for no camera. The leave to write goes with this one file. */
private class Snap : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: android.net.Uri) = super.createIntent(context, input)
        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, input) }
}

/** The round picture of the card while someone is edited. */
@Composable
internal fun CropFace(crop: Crop, modifier: Modifier) {
    val label = stringResource(R.string.photo_place)
    val image = remember(crop) { crop.image.asImageBitmap() }
    Canvas(modifier.clip(CircleShape).semantics { contentDescription = label }.pointerInput(crop) {
        detectTransformGestures { at, pan, by, _ -> val s = size.width.toFloat(); crop.move(Offset(at.x / s - .5f, at.y / s - .5f), pan / s, by) }
    }) {
        drawRect(Color.White)
        val m = FloatArray(9).also { crop.matrix(size.width).getValues(it) }
        withTransform({ translate(m[2], m[5]); scale(m[0], m[4], Offset.Zero) }) { drawImage(image, filterQuality = FilterQuality.Medium) }
        drawCircle(Color.White.copy(alpha = .9f), size.width / 2 - 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
    }
}

/** Opens like a drop: a small bead at the start of the line that swells into its capsule, and shrinks into it again. */
@Composable
private fun Drop(came: Boolean, going: Boolean, there: () -> Unit, gone: () -> Unit, content: @Composable () -> Unit) {
    val t = remember { Animatable(if (came) 0f else 1f) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val end by rememberUpdatedState(gone)
    LaunchedEffect(going) { if (going) { t.animateTo(0f, tween(260, easing = FastOutSlowInEasing)); end() } else { t.animateTo(1f, spring(.66f, 210f)); there() } }
    Box(Modifier.layout { measurable, limits ->
        val it = measurable.measure(limits)
        layout(it.width, (it.height * t.value.coerceIn(0f, 1f)).roundToInt()) { it.placeWithLayer(0, 0) {
            val v = t.value.coerceAtLeast(0f)
            alpha = (v * 2.2f).coerceIn(0f, 1f); scaleX = .14f + .86f * v; scaleY = (.45f + .55f * v).coerceAtMost(1.02f)
            transformOrigin = TransformOrigin(if (rtl) .94f else .06f, .2f)
        } }
    }) { content() }
}

/** A small capsule to choose one of a few. */
@Composable
private fun Bead(text: String, on: Boolean, modifier: Modifier = Modifier, icon: ImageVector? = null, role: Role = Role.RadioButton, choose: () -> Unit) {
    val look = LocalLook.current
    val source = remember { MutableInteractionSource() }
    val t by animateFloatAsState(if (on) 1f else 0f, spring(.86f, 260f), label = "bead")
    Box(modifier.heightIn(min = 48.dp).gives(source).then(if (role == Role.RadioButton) Modifier.selectable(on, source, null, role = role, onClick = choose) else Modifier.clickable(source, null, role = role, onClick = choose)), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 36.dp).soft(2.dp, CircleShape, look).clip(CircleShape).background(if (look.dark) look.field else Color.White)
            .drawBehind { if (t > .01f) drawCircle(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .3f), size.width * t.coerceAtLeast(0f), alpha = (t * 2).coerceIn(0f, 1f)) }
            .border(1.dp, look.edge, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(17.dp), tint = look.leafInk)
            Text(text, color = lerp(look.ink, look.leafInk, t.coerceIn(0f, 1f)), fontSize = 15.sp, maxLines = 1)
        }
    }
}

/** Something more to write. Its sign lies in a mint drop. */
@Composable
private fun More(text: String, icon: ImageVector, open: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    val turn by animateFloatAsState(if (open) 1f else 0f, spring(.7f, 400f), label = "more")
    Row(Modifier.heightIn(min = 48.dp).tappable(depth = .97f, onClick = onClick).padding(horizontal = 6.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .35f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(16.dp).graphicsLayer { rotationZ = 180f * turn }, tint = look.leafInk) }
        Text(text, color = look.leafInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

internal val Field.label get() = when (this) {
    Field.Given -> R.string.field_given; Field.Family -> R.string.field_family; Field.Phone -> R.string.field_phone; Field.Email -> R.string.field_email; Field.Birthday -> R.string.field_birthday
    Field.Company -> R.string.field_company; Field.Job -> R.string.field_job; Field.Address -> R.string.field_address; Field.Site -> R.string.field_site; Field.Nick -> R.string.field_nick; Field.Note -> R.string.field_note
}
private fun Field.kind(context: Context, type: Int, label: String?) = when (this) {
    Field.Phone -> Kinds.Phone.getTypeLabel(context.resources, type, label)
    Field.Email -> Kinds.Email.getTypeLabel(context.resources, type, label)
    else -> Kinds.StructuredPostal.getTypeLabel(context.resources, type, label)
}.toString()

/** What people call an account: the phone, Google, or the name its own app gives it. */
internal fun Context.nameOf(shelf: Shelf): String = when {
    shelf.type == null || shelf.type == "vnd.sec.contact.phone" || shelf.type == "com.android.localphone" || (android.os.Build.VERSION.SDK_INT >= 30 && shelf.type == android.provider.ContactsContract.RawContacts.getLocalAccountType(this)) -> getString(R.string.shelf_phone)
    shelf.type == "com.google" -> "Google"
    shelf.type == "com.osp.app.signin" -> "Samsung"
    shelf.type.startsWith("com.whatsapp") -> "WhatsApp"
    else -> AccountManager.get(this).authenticatorTypes.find { it.type == shelf.type }?.let { packageManager.getText(it.packageName, it.labelId, null)?.toString() } ?: shelf.name ?: getString(R.string.shelf_other)
}

/** What opens near the end of the card comes up into it, or else only its edge would be seen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.comesUp(open: Boolean): Modifier {
    val bring = remember { BringIntoViewRequester() }
    // Once while it opens, so that the card moves with it, and once when it has its height.
    LaunchedEffect(open) { if (open) { delay(90); bring.bringIntoView(); delay(330); bring.bringIntoView() } }
    return bringIntoViewRequester(bring)
}

/** One line of the form in its glass. */
@Composable
private fun FormLine(draft: Draft, entry: Entry, title: Boolean, enabled: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focus = LocalFocusManager.current
    val label = stringResource(entry.field.label)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    var open by remember { mutableStateOf(false) }
    val request = remember { FocusRequester() }
    LaunchedEffect(draft.focus) { if (draft.focus == entry.id && entry.field != Field.Birthday) { delay(260); runCatching { request.requestFocus() }; draft.focus = null } else if (draft.focus == entry.id) { open = true; draft.focus = null } }
    LaunchedEffect(open) { if (open) focus.clearFocus() }
    val lit by animateFloatAsState(if (focused || open) 1f else 0f, tween(480, easing = FastOutSlowInEasing), label = "lit")
    val flash = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (entry.id in draft.came && entry.text.isNotEmpty()) { flash.snapTo(1f); flash.animateTo(0f, tween(900)) } }
    Column(Modifier.comesUp(open).padding(horizontal = 6.dp, vertical = 5.dp)) {
        if (title) Text(label, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 5.dp).clearAndSetSemantics {}, color = lerp(look.muted, look.leafInk, lit), fontSize = 14.sp, lineHeight = 18.sp)
        val shape = Modifier.fillMaxWidth().glassField({ lit }, { flash.value }, 25.dp)
        // Numbers and addresses run from left to right, a name as it is written. All stand at the side where the card begins.
        val latin = entry.field in listOf(Field.Phone, Field.Email, Field.Site)
        val style = MaterialTheme.typography.bodyLarge.copy(color = look.ink, fontSize = 17.sp, lineHeight = 23.sp, textDirection = if (latin) TextDirection.Ltr else TextDirection.Content, textAlign = if (rtl) TextAlign.Right else TextAlign.Left)
        val single = entry.field !in listOf(Field.Note, Field.Address)
        @Composable fun Ends() {
            if (entry.field.kinds.isNotEmpty() && (entry.field == Field.Phone || entry.text.isNotEmpty())) {
                val kind = entry.field.kind(context, entry.type, entry.label)
                val say = stringResource(R.string.field_kind, kind)
                Box(Modifier.heightIn(min = 48.dp).tappable(say, enabled) { open = !open }, contentAlignment = Alignment.Center) {
                    AnimatedContent(kind, Modifier.clearAndSetSemantics {}.background(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .45f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                        { (fadeIn(tween(180, 60)) + slideInVertically(tween(240)) { it / 2 }) togetherWith fadeOut(tween(100)) }, label = "kind") { Text(it, color = look.leafInk, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                }
            }
            val last = entry.field == Field.Phone && draft.lasting.count { it.field == Field.Phone } == 1
            val names = entry.field == Field.Given || entry.field == Field.Family
            val stays = entry.field in listOf(Field.Email, Field.Birthday) && draft.lasting.count { it.field == entry.field } == 1
            AnimatedVisibility(!last && !names && (entry.text.isNotEmpty() || !stays), enter = fadeIn() + scaleIn(spring(.6f, 400f)) + expandHorizontally(), exit = fadeOut() + scaleOut() + shrinkHorizontally()) {
                Box(Modifier.size(40.dp, 48.dp).tappable(stringResource(R.string.field_remove, label), enabled) {
                    focus.clearFocus(); open = false
                    // The two lines that always stand there are emptied, every other one goes.
                    if (stays) draft.put(entry.copy(text = "")) else draft.remove(entry.id)
                }, contentAlignment = Alignment.Center) { Box(Modifier.size(24.dp).background(look.field.copy(alpha = if (look.dark) 1f else .8f), CircleShape), contentAlignment = Alignment.Center) { Icon(Glyphs.dash, null, Modifier.size(12.dp), tint = look.muted) } }
            }
        }
        if (entry.field == Field.Birthday) Row(shape.heightIn(min = 50.dp).tappable(label + " " + birthday(entry.text), enabled, .985f) { open = !open }.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(birthday(entry.text), Modifier.weight(1f).clearAndSetSemantics {}, { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) }, label = "date") { Text(it.ifEmpty { stringResource(R.string.add_date) }, color = if (it.isEmpty()) look.muted else look.ink, fontSize = 17.sp) }
            Ends()
        } else BasicTextField(entry.text, { now ->
            val keep = if (entry.field == Field.Phone) now.filter { it.isDigit() || it in "+*#,;()-. " } else if (single) now.replace('\n', ' ') else now
            if (keep != entry.text) draft.put(entry.copy(text = keep.take(if (single) 200 else 2000)))
        }, Modifier.fillMaxWidth().focusRequester(request).semantics { contentDescription = label }, enabled, textStyle = style, singleLine = single, cursorBrush = SolidColor(look.leaf), interactionSource = source,
            keyboardOptions = KeyboardOptions(imeAction = if (single) ImeAction.Next else ImeAction.Default, autoCorrectEnabled = entry.field in listOf(Field.Note, Field.Address, Field.Company, Field.Job),
                capitalization = if (entry.field in listOf(Field.Given, Field.Family, Field.Company, Field.Job, Field.Nick)) KeyboardCapitalization.Words else if (entry.field == Field.Note) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                keyboardType = when (entry.field) { Field.Phone -> KeyboardType.Phone; Field.Email -> KeyboardType.Email; Field.Site -> KeyboardType.Uri; else -> KeyboardType.Text }),
            keyboardActions = KeyboardActions(onNext = { if (!focus.moveFocus(FocusDirection.Down)) focus.clearFocus() })) { inner ->
            Row(shape.heightIn(min = 50.dp).padding(start = 18.dp, end = if (entry.field.kinds.isEmpty()) 6.dp else 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    if (entry.text.isEmpty()) Text(stringResource(if (entry.field == Field.Email) R.string.add_email else entry.field.label), Modifier.clearAndSetSemantics {}, color = look.muted, fontSize = 17.sp, lineHeight = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                Ends()
            }
        }
        AnimatedVisibility(open, enter = expandVertically(spring(.8f, 320f)) + fadeIn(tween(200, 60)), exit = shrinkVertically(spring(1f, 380f)) + fadeOut(tween(110))) {
            if (entry.field == Field.Birthday) Wheels(entry.text) { draft.put(entry.copy(text = it)) }
            else Row(Modifier.fillMaxWidth().padding(top = 2.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp).selectableGroup(), Arrangement.spacedBy(7.dp)) {
                // A type of the contact's own stays on offer.
                (entry.field.kinds.map { it to null } + listOfNotNull(draft.base.entries.find { it.id == entry.id }?.let { it.type to it.label }?.takeIf { it.first !in entry.field.kinds })).forEach { (type, own) ->
                    Bead(entry.field.kind(context, type, own), type == entry.type && own == entry.label) { draft.put(entry.copy(type = type, label = own)); open = false }
                }
            }
        }
    }
}

/** A line that only an app has. It can be seen and not changed. */
@Composable
private fun Fixed(entry: Entry, title: Boolean) {
    val look = LocalLook.current
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 6.dp, vertical = 5.dp).semantics(mergeDescendants = true) {}) {
        if (title) Text(stringResource(entry.field.label), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 5.dp), color = look.muted, fontSize = 14.sp, lineHeight = 18.sp)
        Column(Modifier.fillMaxWidth().border(1.dp, look.track, RoundedCornerShape(25.dp)).padding(horizontal = 18.dp, vertical = 9.dp)) {
            Text(if (entry.field == Field.Birthday) birthday(entry.text) else "\u2068${entry.text}\u2069", color = look.soft, fontSize = 17.sp, lineHeight = 23.sp)
            Text(stringResource(R.string.field_fixed, context.nameOf(entry.locked!!)), color = look.muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

private class Born(val year: Int?, val month: Int, val day: Int) { override fun toString() = (if (year == null) "-" else "%04d".format(Locale.ROOT, year)) + "-%02d-%02d".format(Locale.ROOT, month, day) }
private fun day(text: String): Born? {
    Regex("^(\\d{4})-?(\\d\\d)-?(\\d\\d)").find(text)?.destructured?.let { (y, m, d) -> return Born(y.toInt(), m.toInt(), d.toInt()).takeIf { it.month in 1..12 && it.day in 1..31 } }
    return Regex("^--(\\d\\d)-?(\\d\\d)").find(text)?.destructured?.let { (m, d) -> Born(null, m.toInt(), d.toInt()).takeIf { it.month in 1..12 && it.day in 1..31 } }
}
private fun last(year: Int?, month: Int) = GregorianCalendar(year ?: 2000, month - 1, 1).getActualMaximum(Calendar.DAY_OF_MONTH)

/** A date the way people say it. What cannot be read is shown as it stands. */
internal fun birthday(text: String, locale: Locale = Locale.getDefault()): String {
    val d = day(text) ?: return text
    val form = android.text.format.DateFormat.getBestDateTimePattern(locale, if (d.year == null) "dMMMM" else "dMMMMyyyy")
    return java.text.SimpleDateFormat(form, locale).format(GregorianCalendar(d.year ?: 2000, d.month - 1, d.day).time)
}

/** Day, month and year on three wheels under one band of glass. */
@Composable
private fun Wheels(text: String, change: (String) -> Unit) {
    val look = LocalLook.current
    val locale = LocalConfiguration.current.locales[0]
    val now = remember { GregorianCalendar() }
    val years = remember { (now.get(Calendar.YEAR) downTo 1900).toList() }
    val start = remember { day(text) }
    var d by remember { mutableIntStateOf(start?.day ?: now.get(Calendar.DAY_OF_MONTH)) }
    var m by remember { mutableIntStateOf(start?.month ?: (now.get(Calendar.MONTH) + 1)) }
    var y by remember { mutableStateOf(if (start == null) years.first() - 30 else start.year) }
    var touched by remember { mutableStateOf(false) }
    val write by rememberUpdatedState(change)
    LaunchedEffect(d, m, y, touched) { if (touched) write(Born(y, m, min(d, last(y, m))).toString()) }
    val months = remember(locale) { (0..11).map { java.text.SimpleDateFormat("LLLL", locale).format(GregorianCalendar(2000, it, 1).time) } }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(40.dp).soft(3.dp, CircleShape, look).background(if (look.dark) look.chosen else lerp(look.chosen, Color.White, .45f), CircleShape).border(1.dp, look.edge, CircleShape))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Wheel((1..last(y, m)).map { it.toString() }, d - 1, stringResource(R.string.wheel_day), Modifier.weight(.8f)) { d = it + 1; touched = true }
            Wheel(months, m - 1, stringResource(R.string.wheel_month), Modifier.weight(1.3f)) { m = it + 1; touched = true }
            Wheel(listOf(stringResource(R.string.no_year)) + years.map { it.toString() }, y?.let { years.indexOf(it) + 1 } ?: 0, stringResource(R.string.wheel_year), Modifier.weight(1.1f)) { y = if (it == 0) null else years[it - 1]; touched = true }
        }
    }
}

@Composable
private fun Wheel(items: List<String>, at: Int, label: String, modifier: Modifier, pick: (Int) -> Unit) {
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val step = 40.dp
    val start = remember { at.coerceIn(0, items.lastIndex) }
    val list = rememberLazyListState(start)
    val middle by remember { derivedStateOf { list.layoutInfo.run { visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - (viewportStartOffset + viewportEndOffset) / 2) }?.index ?: start } } }
    val take by rememberUpdatedState(pick)
    LaunchedEffect(list) {
        var seen = start
        snapshotFlow { middle }.collect { if (it != seen) { seen = it; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); take(it) } }
    }
    LazyColumn(modifier.height(step * 5).semantics {
        contentDescription = label; stateDescription = items.getOrElse(middle) { "" }
        progressBarRangeInfo = ProgressBarRangeInfo(middle.toFloat(), 0f..items.lastIndex.toFloat(), (items.size - 2).coerceAtLeast(0))
        setProgress { to -> scope.launch { list.animateScrollToItem(to.roundToInt().coerceIn(0, items.lastIndex)) }; true }
    }, list, PaddingValues(vertical = step * 2), flingBehavior = rememberSnapFlingBehavior(list)) {
        items(items.size) { i ->
            Box(Modifier.fillMaxWidth().height(step).clearAndSetSemantics {}.clickable(remember { MutableInteractionSource() }, null) { scope.launch { list.animateScrollToItem(i) } }.graphicsLayer {
                // The wheel bends away from the middle.
                val info = list.layoutInfo
                val off = info.visibleItemsInfo.find { it.index == i }?.let { (it.offset + it.size / 2 - (info.viewportStartOffset + info.viewportEndOffset) / 2f) / size.height } ?: 0f
                val far = (abs(off) / 2.4f).coerceIn(0f, 1f)
                alpha = 1f - .82f * far; rotationX = -34f * off.coerceIn(-2.4f, 2.4f); scaleX = 1f - .14f * far; scaleY = scaleX
            }, contentAlignment = Alignment.Center) { Text(items[i], color = if (i == middle) look.leafInk else look.ink, fontSize = 17.sp, fontWeight = if (i == middle) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
        }
    }
}

/** The ways to a picture, small drops under the face. */
@Composable
internal fun PhotoDrops(draft: Draft, shown: Boolean, done: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun open(uri: android.net.Uri) { scope.launch {
        val picture = withContext(Dispatchers.IO) { runCatching {
            (coil.Coil.imageLoader(context).execute(coil.request.ImageRequest.Builder(context).data(uri).size(1600).allowHardware(false).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build()).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }.getOrNull() }
        if (picture != null) draft.crop = Crop(picture) else android.widget.Toast.makeText(context, R.string.photo_failed, android.widget.Toast.LENGTH_SHORT).show()
    } }
    val file = remember { java.io.File(context.cacheDir, "camera/face.jpg") }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) { done(); open(uri) } }
    val camera = rememberLauncherForActivityResult(remember { Snap() }) { ok -> if (ok) { done(); open(android.net.Uri.fromFile(file)) } }
    val snaps = remember { Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(context.packageManager) != null }
    AnimatedVisibility(shown, enter = expandVertically(spring(.8f, 320f)) + fadeIn(tween(200, 60)), exit = shrinkVertically(spring(1f, 380f)) + fadeOut(tween(110))) {
        Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
            Bead(stringResource(R.string.photo_gallery), false, Modifier.arrives(0), Glyphs.picture, Role.Button) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (snaps) Bead(stringResource(R.string.photo_camera), false, Modifier.arrives(1), Glyphs.camera, Role.Button) {
                runCatching { file.parentFile?.mkdirs(); file.delete(); camera.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".photos", file)) }
                    .onFailure { android.widget.Toast.makeText(context, R.string.photo_failed, android.widget.Toast.LENGTH_SHORT).show() }
            }
            if (draft.face != null || draft.picture == null && draft.form.pictures.isNotEmpty()) Bead(stringResource(R.string.photo_none), false, Modifier.arrives(2), Glyphs.bin, Role.Button) {
                draft.face = null; draft.picture = if (draft.form.pictures.isNotEmpty()) Picture(null) else null; done()
            }
        }
    }
}

/** All lines of a person. Nothing reaches the phone before the save button, and nothing that was typed is lost when it cannot. */
@Composable
internal fun ContactForm(draft: Draft, busy: Boolean, remove: (() -> Unit)?) {
    val look = LocalLook.current
    val context = LocalContext.current
    var more by remember { mutableStateOf(false) }
    val lines = draft.entries
    val first = Field.entries.associateWith { f -> lines.firstOrNull { it.field == f }?.id }
    val blankPhone = draft.lasting.any { it.field == Field.Phone && it.text.isBlank() && it.locked == null }
    var place = 0
    for (field in Field.entries) {
        lines.filter { it.field == field }.forEach { entry -> key(entry.id) {
            Box(Modifier.arrives(if (entry.id in draft.came) 0 else place++)) { Drop(entry.id in draft.came, entry.id in draft.going, { draft.came -= entry.id }, { draft.gone(entry.id) }) {
                if (entry.locked != null) Fixed(entry, entry.id == first[field]) else FormLine(draft, entry, entry.id == first[field], !busy)
            } }
        } }
        if (field == Field.Phone) Box(Modifier.arrives(place++)) { More(stringResource(R.string.another_number), Glyphs.receiver) { if (!busy && !blankPhone) draft.add(Field.Phone) else draft.focus = draft.lasting.lastOrNull { it.field == Field.Phone && it.text.isBlank() }?.id } }
        if (field == Field.Birthday) {
            val rest = Field.entries.filter { f -> f > Field.Birthday && (f.many || draft.lasting.none { it.field == f }) } + Field.Email.takeIf { draft.lasting.none { it.field == Field.Email && it.text.isBlank() } }
            Column(Modifier.comesUp(more)) {
                Box(Modifier.arrives(place++)) { More(stringResource(R.string.more_fields), Glyphs.below, more) { more = !more } }
                AnimatedVisibility(more, enter = expandVertically(spring(.8f, 320f)) + fadeIn(tween(200, 60)), exit = shrinkVertically(spring(1f, 380f)) + fadeOut(tween(110))) {
                    @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(7.dp)) {
                        rest.filterNotNull().forEach { f -> Bead(stringResource(f.label), false, role = Role.Button) { if (!busy) { more = false; draft.add(f) } } }
                    }
                }
            }
        }
    }
    if (draft.form.key == null) {
        Row(Modifier.fillMaxWidth().arrives(place++).padding(horizontal = 6.dp, vertical = 2.dp).heightIn(min = 52.dp).toggleable(draft.favorite, remember { MutableInteractionSource() }, null, !busy, Role.Switch) { draft.favorite = it }, Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            val beat by animateFloatAsState(if (draft.favorite) 1f else 0f, spring(.45f, 380f), label = "star")
            Box(Modifier.size(32.dp).graphicsLayer { scaleX = 1f + .12f * beat; scaleY = scaleX; rotationZ = 72f * beat }, contentAlignment = Alignment.Center) {
                Icon(Glyphs.star, null, Modifier.size(22.dp), tint = lerp(look.faint, look.star, beat.coerceIn(0f, 1f)))
            }
            Text(stringResource(R.string.to_favorites), Modifier.weight(1f), fontSize = 16.sp)
            Toggle(draft.favorite)
        }
        var open by remember { mutableStateOf(false) }
        val shelf = draft.shelf
        // One place needs no question, several can be chosen from.
        if (shelf != null && draft.shelves.size > 1) Column(Modifier.comesUp(open).padding(horizontal = 6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tappable(depth = .985f) { open = !open }.padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(stringResource(R.string.kept_in, context.nameOf(shelf)), Modifier.weight(1f), color = look.muted, fontSize = 15.sp, lineHeight = 20.sp)
                val turn by animateFloatAsState(if (open) 180f else 0f, label = "shelf")
                Icon(Glyphs.below, null, Modifier.size(14.dp).rotate(turn), tint = look.faint)
            }
            AnimatedVisibility(open) { Column(Modifier.selectableGroup()) { draft.shelves.forEach { Pick(context.nameOf(it), it == shelf, { c -> Icon(if (it.name == null || it.type == null) Glyphs.receiver else Glyphs.account, null, Modifier.size(20.dp), tint = c) }, it.name?.takeIf { n -> '@' in n }) { draft.shelf = it; open = false } } } }
        }
    } else if (remove != null) Box(Modifier.fillMaxWidth().arrives(place).padding(top = 4.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 48.dp).tappable(enabled = !busy, onClick = remove).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Glyphs.bin, null, Modifier.size(18.dp), tint = look.danger); Text(stringResource(R.string.contact_delete), color = look.danger, fontSize = 16.sp)
        }
    }
    // Places are read once the card stands, the phone's own choice is already chosen then.
    Spacer(Modifier.height(8.dp))
}
