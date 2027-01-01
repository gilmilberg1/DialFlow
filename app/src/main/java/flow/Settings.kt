package flow

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.text.Collator
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.*

/** What lies over the settings page. */
private sealed interface Over {
    data class Act(val motion: Motion) : Over
    data object Country : Over
    data object Replies : Over
    data class Group(val group: Circle?) : Over
    data class Drop(val group: Circle) : Over
    data object Reset : Over
    data object Help : Over
}

/** The settings page of docs/design/settings. Every control writes at once, under the same keys as always. */
@Composable
fun PreferencesPanel(options: Options, model: Model, arrange: () -> Unit = {}) {
    val look = LocalLook.current
    val context = LocalContext.current
    val db = model.db
    val scope = rememberCoroutineScope()
    fun save(block: (MutablePreferences) -> Unit) { scope.launch { context.store.edit { block(it) } } }
    var over by remember { mutableStateOf<Over?>(null) }
    val address by model.address.collectAsStateWithLifecycle()
    val byKey = remember(address.people) { address.people.associateBy { it.key } }
    val stars by remember(db) { db.stars() }.collectAsStateWithLifecycle(emptyList())
    val favorites = remember(stars, byKey) { stars.mapNotNull { byKey[it.key] } }
    val groups by remember(db) { db.groups() }.collectAsStateWithLifecycle(emptyList())
    val members by remember(db) { db.members() }.collectAsStateWithLifecycle(emptyList())
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().drawBehind {
            // The hairline appears once something has passed under the title.
            val a = (scroll.value / 24.dp.toPx()).coerceIn(0f, 1f)
            drawLine(look.line.copy(alpha = a), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }.padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings), Modifier.weight(1f).semantics { heading() }, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
            Round(Glyphs.again, stringResource(R.string.reset), 21.dp) { over = Over.Reset }
            Round(Glyphs.help, stringResource(R.string.help), 21.dp) { over = Over.Help }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = LocalBottom.current),
            Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Panel(R.string.display) {
                Preview(favorites, options)
                val sizes = listOf(R.string.small, R.string.medium, R.string.large).map { stringResource(it) }
                Setting(R.string.columns) { m, label -> Segments(label, listOf("3", "4", "5").map { Choice(it) }, options.columns - 3, m) { n -> save { it[intPreferencesKey("columns")] = n + 3 } } }
                Rule()
                Setting(R.string.size) { m, label -> Stops(label, sizes, options.size, options.vibrate, m) { n -> save { it[intPreferencesKey("size")] = n } } }
                Rule()
                Setting(R.string.font) { m, label -> Stops(label, sizes, options.font, options.vibrate, m) { n -> save { it[intPreferencesKey("font")] = n } } }
                Rule()
                Setting(R.string.theme) { m, label ->
                    Segments(label, listOf(Choice(stringResource(R.string.system), Glyphs.half), Choice(stringResource(R.string.light), Glyphs.sun),
                        Choice(stringResource(R.string.dark), Glyphs.moon)), options.theme, m) { n -> save { it[intPreferencesKey("theme")] = n } }
                }
                Rule()
                val navTitle = stringResource(R.string.navigation_style)
                Label(navTitle, Modifier.padding(top = 12.dp, bottom = 8.dp))
                Segments(navTitle, listOf(Choice(stringResource(R.string.liquid_glass)), Choice(stringResource(R.string.living_wave))),
                    if (options.wave) 1 else 0, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { n ->
                    save { it[WAVE] = n == 1 }
                }
                Rule()
                Opens(stringResource(R.string.arrange), onClick = arrange)
            }
            Panel(R.string.icon_title) { IconPicker() }
            Panel(R.string.gestures) {
                Dial(options, favorites.firstOrNull()) { over = Over.Act(it) }
                Opens(stringResource(R.string.tap), stringResource(options.mapping.getValue(Motion.Tap).label)) { over = Over.Act(Motion.Tap) }
                Rule()
                listOf(Triple("confirm", R.string.confirm, options.confirm), Triple("vertical", R.string.vertical, options.vertical),
                    Triple("vibrate", R.string.vibrate, options.vibrate)).forEach { (key, label, on) ->
                    val source = remember { MutableInteractionSource() }
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, source, null, role = Role.Switch) { value -> save { it[booleanPreferencesKey(key)] = value } },
                        verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(label), Modifier.weight(1f))
                        Toggle(on)
                    }
                    Rule()
                }
                Text(stringResource(R.string.hold_info), Modifier.fillMaxWidth().padding(top = 9.dp), color = look.muted, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                Quiet(R.string.defaults, look.muted) { save { data -> Motion.entries.forEach { data.remove(stringPreferencesKey(it.name)) } } }
            }
            Panel(R.string.region_title) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).tappable(depth = .985f) { over = Over.Country }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Label(stringResource(R.string.region), Modifier.weight(1f))
                    Row(Modifier.background(if (look.dark) look.field else Color(0xfff2f2f4), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        val code = remember(options.region) { PhoneNumberUtil.getInstance().getCountryCodeForRegion(options.region) }
                        Text(flag(options.region), Modifier.clearAndSetSemantics {}, fontSize = 17.sp)
                        Text(Country(options.region, code).text(), Modifier.widthIn(max = 170.dp), color = look.soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Glyphs.below, null, Modifier.size(14.dp), tint = look.faint)
                    }
                }
                Rule()
                FullDialer()
                FloatDoor(true)
                Rule()
                Opens(stringResource(R.string.screen_replies), icon = CallGlyphs.message) { over = Over.Replies }
            }
            Panel(R.string.groups) {
                groups.forEach { g ->
                    val name = g.titleText()
                    val crowd = remember(members, byKey, g.id) { members.filter { it.groupId == g.id }.mapNotNull { byKey[it.key] } }
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(name, Modifier.weight(1f))
                        Crowd(crowd)
                        Round(Glyphs.pencil, stringResource(R.string.edit_named, name), 19.dp, 42.dp) { over = Over.Group(g) }
                        Round(Glyphs.bin, stringResource(R.string.delete_named, name), 19.dp, 42.dp, Modifier.offset(x = 11.dp)) { over = Over.Drop(g) }
                    }
                    Rule()
                }
                Opens(stringResource(R.string.new_group), icon = Glyphs.plus) { over = Over.Group(null) }
            }
            Quiet(R.string.reset, look.danger) { over = Over.Reset }
        }
    }
    val done = { over = null }
    when (val now = over) {
        null -> Unit
        is Over.Act -> ActionTray(options, now.motion, done) { a -> save { it[stringPreferencesKey(now.motion.name)] = a.name } }
        Over.Country -> CountryTray(options.region, done) { r -> save { it[stringPreferencesKey("region")] = r }; model.refresh(400) }
        is Over.Group -> GroupTray(now.group, favorites, byKey, members, done) { circle, keys -> scope.launch { db.save(circle, keys) } }
        is Over.Drop -> Sure(R.string.delete, stringResource(R.string.delete_question, now.group.titleText()), R.string.people_stay, R.string.erase, done) {
            scope.launch { db.drop(now.group.id) }
        }
        Over.Reset -> Sure(R.string.reset_title, stringResource(R.string.reset_question), R.string.favorites_stay, R.string.reset_short, done) { save { data ->
            // The icon is a place on the home screen, and a question that was asked stays asked.
            val icon = data[ICON]; val asked = data[FLOAT_ASKED]; val told = data[NOTE_SEEN]
            data.clear()
            if (icon != null) data[ICON] = icon
            if (asked != null) data[FLOAT_ASKED] = asked
            if (told != null) data[NOTE_SEEN] = told
        } }
        Over.Help -> HelpTray(done)
        Over.Replies -> ReplySettings(address.people, done)
    }
}

/** A titled card. Its shadow and edge are as soft as in the images. */
@Composable
private fun Panel(title: Int, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().soft(5.dp, shape, look).background(look.card, shape).border(1.dp, look.edge.copy(alpha = if (look.dark) .5f else 1f), shape)
        .padding(start = 15.dp, end = 15.dp, top = 14.dp, bottom = 5.dp)) {
        Text(stringResource(title), Modifier.padding(bottom = 7.dp).semantics { heading() }, color = look.leafInk, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalLook.current.line))

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)

/** A label with its control beside it, or above it when large text needs the room. */
@Composable
private fun Setting(label: Int, control: @Composable (Modifier, String) -> Unit) {
    val text = stringResource(label)
    if (LocalDensity.current.fontScale > 1.2f) Column(Modifier.padding(vertical = 9.dp)) {
        Label(text)
        control(Modifier.fillMaxWidth(), text)
    } else Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(text, Modifier.weight(1f).padding(end = 6.dp).clearAndSetSemantics {})
        control(Modifier.fillMaxWidth(.70f).widthIn(max = 260.dp), text)
    }
}

@Composable
private fun Onward() {
    val back = LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(Glyphs.onward, null, Modifier.size(17.dp).graphicsLayer { scaleX = if (back) -1f else 1f }, tint = LocalLook.current.faint)
}

@Composable
private fun Opens(text: String, value: String? = null, icon: ImageVector? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).tappable(depth = .985f, onClick = onClick), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        icon?.let { Icon(it, null, Modifier.size(17.dp), tint = look.soft) }
        Label(text, Modifier.weight(1f))
        if (value != null) AnimatedContent(value, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "value") {
            Text(it, color = look.soft, fontSize = 15.sp)
        }
        Onward()
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, size: Dp, touch: Dp = 48.dp, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(touch, 48.dp).tappable(label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size), tint = LocalLook.current.muted)
    }

@Composable
private fun ColumnScope.Quiet(text: Int, ink: Color, onClick: () -> Unit) =
    Box(Modifier.align(Alignment.CenterHorizontally).heightIn(min = 52.dp).tappable(onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(text), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }

/** Up to three members, one over the other. */
@Composable
private fun Crowd(people: List<Person>) {
    val look = LocalLook.current
    Row(Modifier.padding(end = 6.dp).clearAndSetSemantics {}, Arrangement.spacedBy((-7).dp)) {
        people.take(3).forEach { p -> key(p.key) { Box(Modifier.size(28.dp).background(look.card, CircleShape).padding(1.5.dp)) { Avatar(p) } } }
    }
}

/** The favorites page in small, with the real people. It answers to columns, sizes and theme while they change. */
@Composable
private fun Preview(people: List<Person>, options: Options) {
    val look = LocalLook.current
    val label = stringResource(R.string.preview)
    val stage by animateColorAsState(if (look.dark) look.canvas else Color(0xfff0efeb), tween(260), label = "stage")
    val page by animateColorAsState(look.canvas, tween(260), label = "page")
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.padding(bottom = 5.dp).fillMaxWidth().height(154.dp).clip(shape).background(stage).border(1.dp, look.line, shape).clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.TopCenter) {
        val body = RoundedCornerShape(19.dp)
        Box(Modifier.padding(top = 15.dp).requiredSize(136.dp, 210.dp).offset(y = 35.dp).soft(9.dp, body, look).background(Color(0xff0c0e0d), body)
            .border(1.dp, Color(0xff6b706e), body).padding(5.dp).clip(RoundedCornerShape(15.dp)).background(page)) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp).size(4.5.dp).background(Color(0xff0c0e0d), CircleShape))
            Row(Modifier.padding(start = 7.dp, end = 7.dp, top = 14.dp).fillMaxWidth().height(13.dp).background(look.field, CircleShape).padding(horizontal = 4.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(Glyphs.mic, null, Modifier.size(6.5.dp), tint = look.faint)
                Icon(Glyphs.search, null, Modifier.size(6.5.dp), tint = look.faint)
            }
            // The page itself is 384 dp wide. Pictures and names are a fifth larger than true to scale, as in the image, so that they can be read.
            val small = 126f / 384f
            val cell = 118f / options.columns
            val face by animateFloatAsState(minOf(cell * listOf(.62f, .74f, .85f)[options.size], listOf(72, 92, 112)[options.size] * small * 1.2f), spring(.8f, 380f), label = "face")
            val name by animateFloatAsState(nameSize(options) * small * 1.2f, spring(.8f, 380f), label = "name")
            val wide by animateFloatAsState(cell, spring(.86f, 320f), label = "cell")
            val pitch = face + name * 1.4f + 8f
            val text = with(LocalDensity.current) { name.dp.toSp() }
            for (i in 0 until 15) {
                val x by animateFloatAsState(4f + cell * (i % options.columns), spring(.86f, 320f), label = "x")
                val row by animateFloatAsState((i / options.columns).toFloat(), spring(.86f, 320f), label = "row")
                val p = people.getOrNull(i)
                if (p == null && people.isNotEmpty()) continue
                Column(Modifier.offset { IntOffset(x.dp.roundToPx(), (34f + pitch * row).dp.roundToPx()) }.width(wide.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (p == null) Box(Modifier.size(face.dp).background(look.track.copy(alpha = .7f), CircleShape))
                    else {
                        Avatar(p, Modifier.size(face.dp))
                        Text(p.name, Modifier.padding(top = 1.5.dp), color = look.ink, fontSize = text, lineHeight = text * 1.3f, maxLines = 1, overflow = TextOverflow.Clip, softWrap = false)
                    }
                }
            }
        }
    }
}

/** The four directions around a favorite, in the places where a drag finds them. Each pill opens the choice for its direction. */
@Composable
private fun Dial(options: Options, person: Person?, choose: (Motion) -> Unit) {
    val look = LocalLook.current
    val page = LocalLayoutDirection.current
    val upright by animateFloatAsState(if (options.vertical) 1f else .38f, tween(200), label = "upright")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth().height(236.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (r in listOf(55f, 73f)) drawCircle(look.track.copy(alpha = if (r < 60f) .75f else .45f), r.dp.toPx(), style = Stroke(1.2.dp.toPx()))
                // Four faint arrows run around, each growing towards its head.
                val r = 99.dp.toPx()
                for (from in listOf(-54f, 12f, 126f, 193f)) {
                    val sweep = 38f
                    val steps = 12
                    for (i in 0 until steps) drawArc(look.track.copy(alpha = (i + 1f) / steps), from + sweep * i / steps, sweep / steps + .3f, false,
                        center - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(1.3.dp.toPx()))
                    val a = Math.toRadians((from + sweep).toDouble())
                    val head = center + Offset(r * cos(a).toFloat(), r * sin(a).toFloat())
                    for (turn in listOf(-140.0, 140.0)) {
                        val b = a + PI / 2 + Math.toRadians(turn) + .08
                        drawLine(look.track, head, head + Offset(cos(b).toFloat(), sin(b).toFloat()) * 7.5.dp.toPx(), 1.3.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
            Box(Modifier.size(67.dp).soft(6.dp, CircleShape, look).background(if (look.dark) look.node else Color.White, CircleShape).padding(3.dp), contentAlignment = Alignment.Center) {
                if (person != null) Avatar(person, Modifier.clearAndSetSemantics {}) else Icon(Glyphs.person, null, Modifier.size(30.dp), tint = look.faint)
            }
            for ((motion, side) in listOf(Motion.Up to Alignment.TopCenter, Motion.Down to Alignment.BottomCenter,
                Motion.Right to Alignment.CenterEnd, Motion.Left to Alignment.CenterStart)) {
                val action = options.mapping.getValue(motion)
                val sideways = motion == Motion.Right || motion == Motion.Left
                val way = when (motion) { Motion.Up -> Offset(0f, -1f); Motion.Down -> Offset(0f, 1f); Motion.Right -> Offset(1f, 0f); else -> Offset(-1f, 0f) }
                val fade = Modifier.graphicsLayer { alpha = if (sideways) 1f else upright }
                Pull(motion, action, sideways, page, Modifier.align(side).padding(vertical = 14.dp).then(fade)) { choose(motion) }
                val mark by animateColorAsState(look.mark(action), tween(200), label = "mark")
                Box(Modifier.offset((way.x * 56).dp, (way.y * 56).dp).then(fade).size(27.dp).background(mark, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Glyphs.arrow, null, Modifier.size(17.dp).rotate(when (motion) { Motion.Up -> 0f; Motion.Right -> 90f; Motion.Down -> 180f; else -> 270f }), tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Pull(motion: Motion, action: Action, sideways: Boolean, page: LayoutDirection, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val tone = look.tone(action)
    val pale by animateColorAsState(tone.pale, tween(200), label = "pale")
    val ink = lerp(tone.ink, tone.tipInk, .3f)
    val name = stringResource(action.label)
    val label = stringResource(motion.label) + ": " + name
    CompositionLocalProvider(LocalLayoutDirection provides page) {
        Row(modifier.heightIn(min = 36.dp).widthIn(min = 88.dp, max = if (sideways) 98.dp else 200.dp).tappable(label, onClick = onClick)
            .soft(3.dp, CircleShape, look).background(pale, CircleShape).border(1.dp, tone.glow.copy(alpha = .75f), CircleShape)
            .padding(horizontal = 13.dp, vertical = 5.dp).animateContentSize(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (action == Action.Call || action == Action.Sms || action == Action.Chat) Icon(if (action == Action.Call) Glyphs.receiver else action.glyph(), null, Modifier.size(17.dp), tint = ink)
            Text(name, Modifier.clearAndSetSemantics {}, color = ink, fontSize = if (sideways && name.length > 8) 12.5.sp else 15.sp, lineHeight = 17.sp, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ActionTray(options: Options, motion: Motion, dismiss: () -> Unit, choose: (Action) -> Unit) =
    Tray(stringResource(R.string.choose_action), dismiss, stringResource(motion.label)) { leave ->
        Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
            var picked by remember { mutableStateOf(options.mapping.getValue(motion)) }
            listOf(Action.Call, Action.Chat, Action.Sms, Action.Menu, Action.Details, Action.None).forEach { a ->
                if (a == Action.Details) Box(Modifier.padding(vertical = 3.dp, horizontal = 10.dp)) { Rule() }
                Pick(stringResource(a.label), a == picked, { ink ->
                    Icon(when (a) { Action.Call -> Glyphs.receiver; Action.Details -> Glyphs.badge; Action.None -> Glyphs.dash; else -> a.glyph() }, null,
                        Modifier.size(if (a == Action.Menu || a == Action.None) 18.dp else 22.dp), tint = ink)
                }) { picked = a; choose(a); leave() }
            }
        }
    }

/** One country with its calling code. The name comes from the phone, in the language of the app. */
class Country(val region: String, val code: Int) {
    fun name(locale: Locale): String = Locale.Builder().setRegion(region).build().getDisplayCountry(locale)
}

@Composable
private fun Country.text() = name(LocalConfiguration.current.locales[0]) + " \u2066(+$code)\u2069"

fun flag(region: String) = region.uppercase().filter { it in 'A'..'Z' }.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

/** All countries that have a calling code: the chosen one, the four of the design, then by name. */
fun countries(chosen: String, locale: Locale): List<Country> {
    val util = PhoneNumberUtil.getInstance()
    val first = listOf(chosen, "IL", "US", "GB", "CA", "FR")
    val names = Collator.getInstance(locale)
    return util.supportedCallingCodes.flatMap { code -> util.getRegionCodesForCountryCode(code).map { Country(it, code) } }.filter { it.region.length == 2 && it.region.all(Char::isLetter) }
        .map { it to it.name(locale) }
        .sortedWith(compareBy<Pair<Country, String>> { (c) -> first.indexOf(c.region).let { if (it < 0) first.size else it } }.thenComparing({ it.second }, names)).map { it.first }
}

/** By name in the app's language or in English, by the two letters, or by the start of the calling code. */
fun Country.matches(query: String, locale: Locale): Boolean {
    val text = clean(query)
    if (text.isEmpty()) return true
    if (text.all(Char::isDigit)) return "$code".startsWith(text.trimStart('0').ifEmpty { return false })
    return clean(name(locale)).contains(text) || clean(name(Locale.ENGLISH)).contains(text) || clean(region) == text
}

@Composable
private fun CountryTray(region: String, dismiss: () -> Unit, choose: (String) -> Unit) = Tray(stringResource(R.string.choose_country), dismiss) { leave ->
    val locale = LocalConfiguration.current.locales[0]
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(region) }
    val all by produceState(emptyList<Country>()) { value = withContext(Dispatchers.Default) { countries(region, locale) } }
    val shown = remember(all, query) { all.filter { it.matches(query, locale) } }
    val hint = stringResource(R.string.search_country)
    Column(Modifier.fillMaxHeight(.62f)) {
        Field(query, hint, Modifier.padding(bottom = 8.dp), hint, Glyphs.search) { query = it }
        LazyColumn(Modifier.weight(1f).selectableGroup()) {
            items(shown, key = { it.region }) { c ->
                Pick(c.text(), c.region == picked, { Text(flag(c.region), Modifier.clearAndSetSemantics {}, fontSize = 20.sp) }) { picked = c.region; choose(c.region); leave() }
            }
            if (all.isNotEmpty() && shown.isEmpty()) item { Text(stringResource(R.string.no_country), Modifier.fillMaxWidth().padding(24.dp), color = LocalLook.current.muted, textAlign = TextAlign.Center) }
        }
    }
}

/** Name and members of a group. Nothing is written before the save button. */
@Composable
private fun GroupTray(group: Circle?, favorites: List<Person>, byKey: Map<String, Person>, members: List<Member>, dismiss: () -> Unit, save: (Circle, List<String>) -> Unit) =
    Tray(stringResource(if (group == null) R.string.new_group else R.string.edit_group), dismiss) { leave ->
        val look = LocalLook.current
        val before = group?.titleText().orEmpty()
        var title by remember { mutableStateOf(before) }
        // Members whose contact is out of reach right now stay in the list and are saved again.
        var keys by remember { mutableStateOf(members.filter { it.groupId == group?.id }.map { it.key }) }
        var adding by remember { mutableStateOf(false) }
        val label = stringResource(R.string.group_name)
        @Composable fun Caption(text: String) = Text(text, Modifier.padding(horizontal = 2.dp).padding(bottom = 6.dp), color = look.muted, fontSize = 16.sp)
        Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
            Caption(label)
            Field(title, label) { title = it.take(40) }
            Spacer(Modifier.height(16.dp))
            Caption(stringResource(R.string.group_people))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                val turn by animateFloatAsState(if (adding) 45f else 0f, spring(.7f, 500f), label = "plus")
                Box(Modifier.size(58.dp).tappable(stringResource(R.string.add_people)) { adding = !adding }.padding(3.dp).border(1.2.dp, look.faint, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Glyphs.plus, null, Modifier.size(20.dp).rotate(turn), tint = look.soft)
                }
                keys.mapNotNull { byKey[it] }.forEach { p -> key(p.key) {
                    val name = stringResource(R.string.leave_group, p.name)
                    Box(Modifier.size(58.dp).tappable(name) { keys = keys - p.key }) {
                        Avatar(p, Modifier.padding(3.dp).clearAndSetSemantics {})
                        Box(Modifier.align(Alignment.TopStart).size(20.dp).background(look.card, CircleShape).padding(1.5.dp).background(look.muted, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Glyphs.close, null, Modifier.size(11.dp), tint = look.card)
                        }
                    }
                } }
            }
            AnimatedVisibility(adding) {
                val others = favorites.filter { it.key !in keys }
                Column(Modifier.padding(top = 10.dp).heightIn(max = 230.dp).verticalScroll(rememberScrollState())) {
                    others.forEach { p -> key(p.key) { Pick(p.name, false, { Avatar(p, Modifier.requiredSize(34.dp).clearAndSetSemantics {}) }) { keys = keys + p.key } } }
                    if (others.isEmpty()) Text(stringResource(if (favorites.isEmpty()) R.string.group_empty else R.string.group_full), Modifier.padding(10.dp), color = look.muted, fontSize = 14.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
            val name = title.trim()
            Block(stringResource(R.string.save), Modifier.weight(1f), look.leaf, name.isNotEmpty() && !name.startsWith("@")) {
                // An unchanged name of one of the three first groups stays translatable.
                save(Circle(group?.id ?: 0, if (group != null && name == before) group.title else name), keys)
                leave()
            }
            Block(stringResource(R.string.cancel), Modifier.weight(1f), onClick = leave)
        }
    }

/** Asks before something is lost. */
@Composable
private fun Sure(title: Int, question: String, comfort: Int, yes: Int, dismiss: () -> Unit, act: () -> Unit) = Tray(stringResource(title), dismiss, centered = true) { leave ->
    val look = LocalLook.current
    Text(question, Modifier.fillMaxWidth().padding(top = 4.dp), fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Text(stringResource(comfort), Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp), color = look.muted, fontSize = 17.sp, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Block(stringResource(yes), Modifier.weight(1f), look.danger) { act(); leave() }
        Block(stringResource(R.string.cancel), Modifier.weight(1f), onClick = leave)
    }
}

@Composable
private fun HelpTray(dismiss: () -> Unit) = Tray(stringResource(R.string.help), dismiss) { _ ->
    val look = LocalLook.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 10.dp), Arrangement.spacedBy(14.dp)) {
        listOf(Glyphs.arrow to R.string.help_pull, Glyphs.again to R.string.help_back, Glyphs.dots to R.string.help_hold, Glyphs.star to R.string.help_move, Glyphs.receiver to R.string.help_row, Glyphs.keys to R.string.help_screen).forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(look.chosen.copy(alpha = .6f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(19.dp), tint = look.leafInk) }
                Text(stringResource(text), Modifier.weight(1f), fontSize = 17.sp, lineHeight = 23.sp)
            }
        }
    }
}

@Composable
internal fun ReplySettings(people: List<Person>, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by remember(context) { context.replies }.collectAsStateWithLifecycle(initialValue = null)
    val data = saved ?: return
    val fallback = stringResource(R.string.reply_1)
    val generic = data.replyFor(null, fallback)
    val look = LocalLook.current
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Person?>(null) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    fun edit(person: Person?) {
        target = person
        draft = data[replyKey(person?.key)] ?: if (person == null) generic else ""
        editing = true
        error = false
    }
    fun save(text: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                context.saveReply(target?.key, text)
                editing = false
            } catch (_: java.io.IOException) {
                error = true
            } finally { busy = false }
        }
    }
    Tray(stringResource(R.string.screen_replies), dismiss) { _ ->
        if (editing) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label(target?.name ?: stringResource(R.string.reply_default))
                val inherit = if (target == null) fallback else generic
                Field(draft, stringResource(R.string.screen_replies), hint = inherit, lines = 5) { if (it.length <= 300) draft = it }
                Text(if (draft.isBlank()) inherit else "${draft.length} / 300", color = look.muted, fontSize = 14.sp)
                if (error) Text(stringResource(R.string.reply_failed), color = look.danger)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Block(stringResource(R.string.save), Modifier.weight(1f), look.leaf, !busy && draft.isNotBlank()) { save(draft) }
                    Block(stringResource(R.string.cancel), Modifier.weight(1f), enabled = !busy) { editing = false }
                }
                if (data[replyKey(target?.key)] != null) {
                    Block(stringResource(R.string.reply_reset), Modifier.fillMaxWidth(), enabled = !busy) { save("") }
                }
            }
        } else {
            val shown = remember(people, query, data) {
                people.filter { it.matches(query) }.sortedByDescending { data[replyKey(it.key)] != null }
            }
            Column(Modifier.fillMaxHeight(.72f).imePadding()) {
                val auto = data[autoSmsKey] == true
                val source = remember { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(auto, source, null, role = Role.Switch) { value ->
                    scope.launch {
                        try {
                            context.setAutoSms(value)
                            error = false
                        } catch (_: java.io.IOException) { error = true }
                    }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Label(stringResource(R.string.auto_sms), Modifier.weight(1f).padding(end = 10.dp))
                    Toggle(auto)
                }
                if (error) Text(stringResource(R.string.reply_failed), color = look.danger)
                Text(stringResource(if (auto) R.string.auto_sms_hint else R.string.reply_explain), color = look.muted, fontSize = 15.sp)
                val hint = stringResource(R.string.search)
                Field(query, hint, Modifier.padding(vertical = 8.dp), hint, Glyphs.search) { query = it }
                LazyColumn(Modifier.weight(1f)) {
                    if (query.isBlank()) item {
                        Pick(stringResource(R.string.reply_default), false, { Icon(Glyphs.pencil, null, tint = it) }, generic) { edit(null) }
                        Rule()
                    }
                    items(shown, key = { it.key }) { p ->
                        Pick(p.name, false, { Avatar(p, Modifier.requiredSize(32.dp).clearAndSetSemantics {}) },
                            data[replyKey(p.key)] ?: p.lines.firstOrNull()?.raw) { edit(p) }
                    }
                    if (shown.isEmpty()) item { Text(stringResource(R.string.empty), color = look.muted) }
                }
            }
        }
    }
}
