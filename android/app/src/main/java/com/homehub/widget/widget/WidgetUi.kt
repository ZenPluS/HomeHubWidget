@file:SuppressLint("RestrictedApi")

package com.homehub.widget.widget

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.Visibility
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.LazyListScope
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.visibility
import com.homehub.widget.R
import com.homehub.widget.data.CalendarEvent
import com.homehub.widget.data.Sections
import com.homehub.widget.data.WeatherData
import com.homehub.widget.data.WeatherIcons
import com.homehub.widget.data.WeatherState
import com.homehub.widget.data.Wmo
import com.homehub.widget.util.Format
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Material You color roles, resolved by the launcher so they follow dynamic color and dark theme live. */
private object C {
    val primary = ColorProvider(R.color.hh_primary)
    val onPrimary = ColorProvider(R.color.hh_on_primary)
    val primaryContainer = ColorProvider(R.color.hh_primary_container)
    val onPrimaryContainer = ColorProvider(R.color.hh_on_primary_container)
    val secondaryContainer = ColorProvider(R.color.hh_secondary_container)
    val onSecondaryContainer = ColorProvider(R.color.hh_on_secondary_container)
    val tertiary = ColorProvider(R.color.hh_tertiary)
    val onTertiary = ColorProvider(R.color.hh_on_tertiary)
    val tertiaryContainer = ColorProvider(R.color.hh_tertiary_container)
    val onTertiaryContainer = ColorProvider(R.color.hh_on_tertiary_container)
    val surfaceLowest = ColorProvider(R.color.hh_surface_container_lowest)
    val surface = ColorProvider(R.color.hh_surface_container)
    val surfaceHigh = ColorProvider(R.color.hh_surface_container_high)
    val surfaceHighest = ColorProvider(R.color.hh_surface_container_highest)
    val onSurface = ColorProvider(R.color.hh_on_surface)
    val onSurfaceVariant = ColorProvider(R.color.hh_on_surface_variant)
}

/** Google Sans Flex typescale families shipped with the system (Material 3 Expressive). */
private object F {
    val body = FontFamily("variable-body-medium")
    val medium = FontFamily("variable-title-small")
    val mediumL = FontFamily("variable-title-medium")
    val semibold = FontFamily("variable-label-large-emphasized")
    val semiboldS = FontFamily("variable-label-medium-emphasized")
    val display = FontFamily("variable-display-large-emphasized")
    val headline = FontFamily("variable-headline-small-emphasized")
}

private enum class Sz { XS, SM, MD, LG }

private class Ctx(
    val w: Float,
    val h: Float,
    val dark: Boolean,
    val density: Float,
    val fahrenheit: Boolean,
    val now: Long,
) {
    val size = when {
        w < 160 -> Sz.XS
        w < 250 -> Sz.SM
        w < 340 -> Sz.MD
        else -> Sz.LG
    }
    val short = h < 260
    val xs get() = size == Sz.XS
    val tilePadH = if (xs) 10.dp else 16.dp
    val tilePadV = if (xs) 12.dp else 14.dp
    fun t(c: Double) = Format.temp(c, fahrenheit)
}

private enum class Seg { SINGLE, TOP, MID, BOTTOM }

private fun seg(i: Int, n: Int) = when {
    n == 1 -> Seg.SINGLE
    i == 0 -> Seg.TOP
    i == n - 1 -> Seg.BOTTOM
    else -> Seg.MID
}

@Composable
fun WidgetContent(d: WidgetData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val c = Ctx(size.width.value, size.height.value, dark, context.resources.displayMetrics.density, d.settings.fahrenheit, d.now)
    val wx = (d.weather as? WeatherState.Ready)?.data
    val sections = d.settings.order.filter { id ->
        when (id) {
            Sections.HOURLY, Sections.DAILY, Sections.DETAILS -> wx != null
            else -> true
        }
    }
    LazyColumn(GlanceModifier.fillMaxSize().cornerRadius(24.dp)) {
        sections.forEachIndexed { i, id ->
            val gap = if (i < sections.lastIndex) 8.dp else 0.dp
            when (id) {
                Sections.WEATHER -> item { Gap(gap) { WeatherTile(d, c) } }
                Sections.ALARM -> item { Gap(gap) { AlarmTile(d.alarm, c) } }
                Sections.CALENDAR -> calendarItems(context, d.events, c, gap)
                Sections.HOURLY -> item { Gap(gap) { HourlyTile(wx!!, c) } }
                Sections.DAILY -> item { Gap(gap) { DailyTile(wx!!, c) } }
                Sections.DETAILS -> item { Gap(gap) { DetailsTile(wx!!, c) } }
            }
        }
    }
}

/* ---------- Building blocks ---------- */

@Composable
private fun Gap(bottom: Dp, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxWidth().padding(bottom = bottom)) { content() }
}

@Composable
private fun T(
    text: String,
    size: TextUnit,
    color: ColorProvider,
    font: FontFamily,
    modifier: GlanceModifier = GlanceModifier,
    maxLines: Int = 1,
    align: TextAlign? = null,
) {
    Text(text, modifier, TextStyle(color = color, fontSize = size, fontFamily = font, textAlign = align), maxLines)
}

@Composable
private fun Icon(res: Int, size: Dp, tint: ColorProvider, modifier: GlanceModifier = GlanceModifier) {
    Image(ImageProvider(res), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

@Composable
private fun Wx(code: Int, isDay: Boolean, sizeDp: Int, c: Ctx, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val bmp = WeatherIcons.bitmap(context, code, isDay, c.dark, (sizeDp * c.density).roundToInt())
    if (bmp != null) {
        Image(ImageProvider(bmp), null, modifier.size(sizeDp.dp))
    } else {
        Icon(Wmo.fallbackIcon(code, isDay), sizeDp.dp, C.onSurfaceVariant, modifier)
    }
}

@Composable
private fun IconBtn(res: Int, tint: ColorProvider, action: Action, bg: ColorProvider? = null, loading: Boolean = false) {
    var m = GlanceModifier.size(34.dp)
    if (bg != null) m = m.background(bg)
    Box(m.cornerRadius(17.dp).clickable(action), contentAlignment = Alignment.Center) {
        if (loading) {
            CircularProgressIndicator(GlanceModifier.size(18.dp), color = tint)
        } else {
            Icon(res, 20.dp, tint)
        }
    }
}

private fun tile(c: Ctx, bg: ColorProvider = C.surface): GlanceModifier =
    GlanceModifier.fillMaxWidth().background(bg).cornerRadius(24.dp)
        .padding(horizontal = c.tilePadH, vertical = c.tilePadV)

@Composable
private fun TileHead(icon: Int, text: String, c: Ctx, trailing: (@Composable () -> Unit)? = null) {
    Row(
        GlanceModifier.fillMaxWidth().padding(bottom = if (trailing != null) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, if (c.xs) 16.dp else 18.dp, C.primary)
        T(
            text, if (c.xs) 12.sp else 13.sp, C.primary, F.semibold,
            GlanceModifier.defaultWeight().padding(start = if (c.xs) 5.dp else 7.dp),
        )
        trailing?.invoke()
    }
}

private fun todayIn(wx: WeatherData): Pair<LocalDate, ZoneId> {
    val zone = runCatching { ZoneId.of(wx.tz) }.getOrDefault(ZoneId.systemDefault())
    return LocalDate.now(zone) to zone
}

private fun todayForecast(wx: WeatherData) = run {
    val (today, zone) = todayIn(wx)
    wx.daily.firstOrNull { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() == today } ?: wx.daily.first()
}

/* ---------- Weather (hero) ---------- */

@Composable
private fun WeatherTile(d: WidgetData, c: Ctx) {
    val context = LocalContext.current
    when (val s = d.weather) {
        is WeatherState.Ready -> Hero(s.data, d.refreshing, c)
        WeatherState.Loading -> HeroMessage(null, context.getString(R.string.loading_weather), actionRunCallback<RefreshAction>(), c, loading = true)
        WeatherState.NoLocation -> HeroMessage(
            R.drawable.ic_edit_location_alt, context.getString(R.string.weather_no_location),
            actionStartActivity(Intents.settings(context)), c,
        )
        is WeatherState.Error -> HeroMessage(
            R.drawable.ic_cloud_off, context.getString(R.string.weather_error),
            actionRunCallback<RefreshAction>(), c, loading = d.refreshing,
        )
    }
}

@Composable
private fun HeroMessage(icon: Int?, text: String, action: Action, c: Ctx, loading: Boolean = false) {
    Row(
        tile(c, C.primaryContainer).padding(vertical = 10.dp).clickable(action),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading || icon == null) {
            CircularProgressIndicator(GlanceModifier.size(24.dp), color = C.onPrimaryContainer)
        } else {
            Icon(icon, 24.dp, C.onPrimaryContainer)
        }
        T(text, 15.sp, C.onPrimaryContainer, F.mediumL, GlanceModifier.defaultWeight().padding(start = 10.dp), maxLines = 3)
    }
}

@Composable
private fun Hero(wx: WeatherData, refreshing: Boolean, c: Ctx) {
    val context = LocalContext.current
    val cur = wx.current
    val today = todayForecast(wx)
    val open = actionStartActivity(Intents.weather(context))
    val cond = context.getString(Wmo.condition(cur.code, cur.isDay))
    val minmax = "${context.getString(R.string.max)} ${c.t(today.maxC)} · ${context.getString(R.string.min)} ${c.t(today.minC)}"
    val feels = "${context.getString(R.string.feels_like)} ${c.t(cur.feelsC)}"
    val place = wx.place.ifBlank { "—" }
    val fg = C.onPrimaryContainer

    when {
        c.size == Sz.XS -> Column(tile(c, C.primaryContainer).padding(horizontal = 14.dp, vertical = 12.dp).clickable(open)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Wx(cur.code, cur.isDay, 42, c)
                T(c.t(cur.tempC), 40.sp, fg, F.display, GlanceModifier.padding(start = 6.dp))
            }
            T("${c.t(today.maxC)} / ${c.t(today.minC)}", 13.sp, fg, F.body)
        }

        c.size == Sz.SM || c.short -> Row(
            tile(c, C.primaryContainer).padding(horizontal = 16.dp, vertical = 12.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Wx(cur.code, cur.isDay, 56, c)
            T(c.t(cur.tempC), 48.sp, fg, F.display, GlanceModifier.padding(start = 12.dp, end = 12.dp))
            Column(GlanceModifier.defaultWeight()) {
                T(cond, 15.sp, fg, F.mediumL)
                T(minmax, 13.sp, fg, F.body)
                if (c.size != Sz.SM) T("$feels · $place", 13.sp, fg, F.body)
            }
        }

        else -> {
            val lg = c.size == Sz.LG
            Column(
                GlanceModifier.fillMaxWidth().background(C.primaryContainer).cornerRadius(24.dp)
                    .padding(start = 20.dp, top = 8.dp, end = 12.dp, bottom = 16.dp).clickable(open),
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (wx.fromGps) R.drawable.ic_near_me_fill else R.drawable.ic_location_on_fill, 16.dp, fg)
                    T(place, 13.sp, fg, F.medium, GlanceModifier.defaultWeight().padding(start = 4.dp))
                    if (lg) {
                        T(
                            context.getString(R.string.updated_at, Format.time(context, wx.fetchedAt)),
                            12.sp, fg, F.body, GlanceModifier.padding(start = 6.dp, end = 4.dp),
                        )
                    }
                    IconBtn(R.drawable.ic_refresh, fg, actionRunCallback<RefreshAction>(), loading = refreshing)
                    IconBtn(R.drawable.ic_settings, fg, actionStartActivity(Intents.settings(context)))
                }
                Row(GlanceModifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(c.t(cur.tempC), if (lg) 80.sp else 66.sp, fg, F.display, GlanceModifier.defaultWeight())
                    Wx(cur.code, cur.isDay, if (lg) 92 else 76, c)
                }
                T(cond, 17.sp, fg, F.mediumL, maxLines = 2)
                T("$minmax · $feels", 13.sp, fg, F.body, maxLines = 2)
            }
        }
    }
}

/* ---------- Alarm ---------- */

@Composable
private fun AlarmTile(alarm: Long?, c: Ctx) {
    val context = LocalContext.current
    val has = alarm != null
    val bg = if (has) C.tertiaryContainer else C.surface
    val fg = if (has) C.onTertiaryContainer else C.onSurface
    Row(
        GlanceModifier.fillMaxWidth().background(bg).cornerRadius(33.dp)
            .padding(start = 10.dp, top = 10.dp, end = 14.dp, bottom = 10.dp)
            .clickable(actionStartActivity(Intents.alarms(LocalContext.current))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier.size(46.dp).background(if (has) C.tertiary else C.surfaceHighest).cornerRadius(23.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (has) Icon(R.drawable.ic_alarm_fill, 24.dp, C.onTertiary) else Icon(R.drawable.ic_alarm_off, 24.dp, C.onSurfaceVariant)
        }
        Column(GlanceModifier.defaultWeight().padding(start = 12.dp)) {
            if (alarm != null) {
                T(Format.time(context, alarm), 24.sp, fg, F.headline)
                if (!c.xs) {
                    val day = Format.dayLabel(context, Instant.ofEpochMilli(alarm).atZone(ZoneId.systemDefault()).toLocalDate(), long = false)
                    T("$day · ${context.getString(R.string.in_time, Format.duration(context, alarm - c.now))}", 12.5.sp, fg, F.body)
                }
            } else {
                T(context.getString(R.string.no_alarm), 16.sp, fg, F.mediumL)
                if (!c.xs) T(context.getString(R.string.no_alarm_sub), 12.5.sp, C.onSurfaceVariant, F.body)
            }
        }
        if (c.size == Sz.MD || c.size == Sz.LG) Icon(R.drawable.ic_chevron_right, 24.dp, fg)
    }
}

/* ---------- Calendar (one lazy item per row, drawn as one segmented tile) ---------- */

private fun LazyListScope.calendarItems(context: Context, events: List<CalendarEvent>?, c: Ctx, gap: Dp) {
    if (events.isNullOrEmpty()) {
        item { Gap(gap) { CalendarEmpty(events == null, c) } }
        return
    }
    item { CalendarHead(c) }
    val groups = events.groupBy { it.day }.entries.toList()
    groups.forEachIndexed { gi, (day, list) ->
        item { DayLabel(day, gi == 0, c) }
        list.forEachIndexed { i, e ->
            val lastOfAll = gi == groups.lastIndex && i == list.lastIndex
            item { EventItem(e, seg(i, list.size), i < list.lastIndex, lastOfAll, gap, c) }
        }
    }
}

@Composable
private fun AddEventBtn() {
    IconBtn(R.drawable.ic_add, C.onSecondaryContainer, actionStartActivity(Intents.newEvent(LocalContext.current)), bg = C.secondaryContainer)
}

@Composable
private fun CalendarHead(c: Ctx) {
    val context = LocalContext.current
    Column(
        GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.bg_tile_top))
            .padding(start = c.tilePadH, top = c.tilePadV - 4.dp, end = c.tilePadH - 4.dp),
    ) {
        TileHead(R.drawable.ic_calendar_month, context.getString(R.string.calendar), c) { AddEventBtn() }
    }
}

@Composable
private fun CalendarEmpty(noPermission: Boolean, c: Ctx) {
    val context = LocalContext.current
    Column(tile(c).padding(top = c.tilePadV - 4.dp, end = c.tilePadH - 4.dp)) {
        TileHead(R.drawable.ic_calendar_month, context.getString(R.string.calendar), c) { AddEventBtn() }
        Column(
            GlanceModifier.fillMaxWidth().padding(start = 8.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(if (noPermission) R.drawable.ic_lock else R.drawable.ic_event_available, 30.dp, C.primary)
            T(
                context.getString(if (noPermission) R.string.cal_perm_needed else R.string.no_events),
                13.sp, C.onSurfaceVariant, F.body, GlanceModifier.padding(top = 8.dp), maxLines = 3, align = TextAlign.Center,
            )
            if (noPermission) {
                Box(GlanceModifier.padding(top = 8.dp)) {
                    Box(
                        GlanceModifier.background(C.primary).cornerRadius(16.dp).padding(horizontal = 16.dp, vertical = 7.dp)
                            .clickable(actionStartActivity(Intents.settings(context))),
                    ) {
                        T(context.getString(R.string.allow), 13.sp, C.onPrimary, F.medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayLabel(day: LocalDate, first: Boolean, c: Ctx) {
    val context = LocalContext.current
    Row(
        GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.bg_tile_mid))
            .padding(start = c.tilePadH + 4.dp, end = c.tilePadH + 4.dp, top = if (first) 0.dp else 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        T(Format.dayLabel(context, day, long = true), 13.sp, C.onSurface, F.semibold)
        T(Format.dayMonth(context, day), 12.sp, C.onSurfaceVariant, F.medium, GlanceModifier.padding(start = 6.dp))
    }
}

@Composable
private fun EventItem(e: CalendarEvent, pos: Seg, moreInGroup: Boolean, lastOfAll: Boolean, gap: Dp, c: Ctx) {
    Column(GlanceModifier.fillMaxWidth().padding(bottom = if (lastOfAll) gap else 0.dp)) {
        Box(
            GlanceModifier.fillMaxWidth()
                .background(ImageProvider(if (lastOfAll) R.drawable.bg_tile_bottom else R.drawable.bg_tile_mid))
                .padding(
                    start = c.tilePadH, end = c.tilePadH,
                    bottom = if (lastOfAll) c.tilePadV else if (moreInGroup) 3.dp else 0.dp,
                ),
        ) {
            EventRow(e, pos, c)
        }
    }
}

@Composable
private fun EventRow(e: CalendarEvent, pos: Seg, c: Ctx) {
    val context = LocalContext.current
    val now = c.now
    val ongoing = !e.allDay && e.begin <= now && e.end > now
    val soon = !e.allDay && !ongoing && e.begin - now < 86_400_000
    val inline = c.size == Sz.XS || c.size == Sz.SM
    val time = if (e.allDay) context.getString(R.string.all_day) else "${Format.time(context, e.begin)} – ${Format.time(context, e.end)}"

    var before = time
    var highlight: String? = null
    var after = ""
    var chip: String? = null
    if (ongoing) {
        val ends = context.getString(R.string.ends_in, Format.duration(context, e.end - now))
        if (inline) {
            before = ""
            highlight = context.getString(R.string.in_progress)
            after = " · $ends"
        } else {
            before = "$time · $ends"
            chip = context.getString(R.string.in_progress)
        }
    } else if (soon) {
        val rel = context.getString(R.string.in_time, Format.duration(context, e.begin - now))
        if (inline) {
            before = "$time · "
            highlight = rel
        } else {
            chip = rel
        }
    }

    val bg = when (pos) {
        Seg.SINGLE -> if (ongoing) R.drawable.bg_evnow_single else R.drawable.bg_ev_single
        Seg.TOP -> if (ongoing) R.drawable.bg_evnow_top else R.drawable.bg_ev_top
        Seg.MID -> if (ongoing) R.drawable.bg_evnow_mid else R.drawable.bg_ev_mid
        Seg.BOTTOM -> if (ongoing) R.drawable.bg_evnow_bottom else R.drawable.bg_ev_bottom
    }
    val fg = if (ongoing) C.onSecondaryContainer else C.onSurface
    val fgVar = if (ongoing) C.onSecondaryContainer else C.onSurfaceVariant
    val title = e.title.ifBlank { context.getString(R.string.no_title) }

    Row(
        GlanceModifier.fillMaxWidth().background(ImageProvider(bg))
            .padding(start = 10.dp, top = 10.dp, end = 12.dp, bottom = 10.dp)
            .clickable(actionStartActivity(Intents.event(LocalContext.current, e))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(4.dp).fillMaxHeight().background(ColorProvider(Color(e.color))).cornerRadius(2.dp)) {}
        Column(GlanceModifier.defaultWeight().padding(start = 10.dp)) {
            T(title, 14.5.sp, fg, F.medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (before.isNotEmpty()) T(before, 12.5.sp, fgVar, F.body)
                if (highlight != null) T(highlight, 12.5.sp, if (ongoing) C.onSecondaryContainer else C.primary, F.semiboldS)
                if (after.isNotEmpty()) T(after, 12.5.sp, fgVar, F.body)
            }
            if (e.location.isNotEmpty() && !c.xs) {
                val video = Regex("meet|zoom|teams", RegexOption.IGNORE_CASE).containsMatchIn(e.location)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (video) R.drawable.ic_videocam else R.drawable.ic_location_on, 14.dp, fgVar)
                    T(e.location, 12.5.sp, fgVar, F.body, GlanceModifier.padding(start = 3.dp))
                }
            }
            if (ongoing) {
                val pct = ((now - e.begin).toFloat() / (e.end - e.begin).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                    LinearProgressIndicator(
                        pct, GlanceModifier.fillMaxWidth().height(4.dp).cornerRadius(2.dp),
                        color = C.primary, backgroundColor = C.surfaceLowest,
                    )
                }
            }
        }
        if (chip != null) {
            Box(GlanceModifier.padding(start = 10.dp)) {
                Box(
                    GlanceModifier.background(if (ongoing) C.primary else C.secondaryContainer).cornerRadius(14.dp)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    T(chip, 12.sp, if (ongoing) C.onPrimary else C.onSecondaryContainer, F.semiboldS)
                }
            }
        }
    }
}

/* ---------- Hourly ---------- */

@Composable
private fun HourlyTile(wx: WeatherData, c: Ctx) {
    val context = LocalContext.current
    val zone = todayIn(wx).second
    val n = ((c.w - 24) / 50).toInt().coerceIn(2, 8)
    val hours = wx.upcomingHours(c.now).take(n)
    val anyPop = hours.any { it.pop >= 10 }
    Column(tile(c).clickable(actionStartActivity(Intents.weather(context)))) {
        TileHead(R.drawable.ic_schedule, context.getString(R.string.next_hours), c)
        Row(GlanceModifier.fillMaxWidth()) {
            hours.forEachIndexed { i, h ->
                val nowCol = i == 0
                Box(GlanceModifier.defaultWeight().padding(horizontal = 2.dp)) {
                    Column(
                        GlanceModifier.fillMaxWidth().background(if (nowCol) C.secondaryContainer else C.surface)
                            .cornerRadius(999.dp).padding(top = 8.dp, bottom = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        T(
                            if (nowCol) context.getString(R.string.now) else Format.hour(context, h.time, zone),
                            12.sp, if (nowCol) C.onSecondaryContainer else C.onSurfaceVariant, F.medium,
                        )
                        // "Now" mirrors the hero so icon and temperature never disagree with it.
                        val code = if (nowCol) wx.current.code else h.code
                        val isDay = if (nowCol) wx.current.isDay else h.isDay
                        Wx(code, isDay, 34, c, GlanceModifier.padding(vertical = 3.dp))
                        T(c.t(if (nowCol) wx.current.tempC else h.tempC), 15.sp, if (nowCol) C.onSecondaryContainer else C.onSurface, F.mediumL)
                        if (anyPop) {
                            Row(
                                GlanceModifier.visibility(if (h.pop >= 10) Visibility.Visible else Visibility.Invisible),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(R.drawable.ic_water_drop_fill, 12.dp, C.primary)
                                T("${h.pop}%", 11.sp, C.primary, F.medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Daily ---------- */

@Composable
private fun DailyTile(wx: WeatherData, c: Ctx) {
    val context = LocalContext.current
    val (today, zone) = todayIn(wx)
    val days = wx.daily.filter { !Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate().isBefore(today) }.take(7)
    if (days.isEmpty()) return
    val lo = days.minOf { it.minC }
    val hi = days.maxOf { it.maxC }
    val span = maxOf(1.0, hi - lo)
    val open = actionStartActivity(Intents.weather(context))

    Column(tile(c)) {
        TileHead(R.drawable.ic_calendar_today, context.getString(R.string.next_days), c)
        days.forEachIndexed { i, d ->
            val date = Instant.ofEpochMilli(d.date).atZone(zone).toLocalDate()
            val name = if (date == today) context.getString(R.string.today) else Format.weekdayShort(context, date)
            val rowMod = GlanceModifier.fillMaxWidth().padding(horizontal = if (c.xs) 2.dp else 4.dp, vertical = if (c.xs) 3.dp else 4.dp).clickable(open)
            Row(rowMod, verticalAlignment = Alignment.CenterVertically) {
                when (c.size) {
                    Sz.XS -> {
                        T(name, 13.sp, C.onSurface, F.medium, GlanceModifier.defaultWeight())
                        Wx(d.code, true, 22, c, GlanceModifier.padding(horizontal = 4.dp))
                        T(c.t(d.maxC), 13.sp, C.onSurface, F.semibold)
                        T(" ${c.t(d.minC)}", 13.sp, C.onSurfaceVariant, F.body)
                    }
                    Sz.SM -> {
                        T(name, 14.sp, C.onSurface, F.medium, GlanceModifier.defaultWeight())
                        Wx(d.code, true, 28, c, GlanceModifier.padding(start = 6.dp))
                        T(c.t(d.minC), 14.sp, C.onSurfaceVariant, F.body, GlanceModifier.width(36.dp).padding(start = 6.dp), align = TextAlign.End)
                        T(c.t(d.maxC), 14.sp, C.onSurface, F.semibold, GlanceModifier.width(36.dp).padding(start = 6.dp), align = TextAlign.End)
                    }
                    else -> {
                        val lg = c.size == Sz.LG
                        val nameW = if (lg) 50 else 46
                        val iconW = if (lg) 30 else 28
                        val popW = if (lg) 42 else 40
                        val tW = if (lg) 30 else 28
                        val fixed = nameW + iconW + popW + tW + tW + 5 * 6
                        val barW = (c.w - 2 * c.tilePadH.value - 8 - fixed).coerceAtLeast(24f)
                        T(name, 14.sp, C.onSurface, F.medium, GlanceModifier.width(nameW.dp))
                        Box(GlanceModifier.width((iconW + 6).dp).padding(start = 6.dp), contentAlignment = Alignment.Center) {
                            Wx(d.code, true, 28, c)
                        }
                        Row(GlanceModifier.width((popW + 6).dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (d.pop >= 10) {
                                Icon(R.drawable.ic_water_drop_fill, 13.dp, C.primary)
                                T("${d.pop}%", 12.sp, C.primary, F.medium)
                            }
                        }
                        T(c.t(d.minC), 14.sp, C.onSurfaceVariant, F.body, GlanceModifier.width((tW + 6).dp).padding(start = 6.dp), align = TextAlign.End)
                        Box(GlanceModifier.padding(start = 6.dp)) {
                            TempBar(
                                barW,
                                ((d.minC - lo) / span).toFloat(),
                                ((d.maxC - lo) / span).toFloat(),
                                if (i == 0 && date == today) ((wx.current.tempC - lo) / span).toFloat().coerceIn(0f, 1f) else null,
                            )
                        }
                        T(c.t(d.maxC), 14.sp, C.onSurface, F.semibold, GlanceModifier.width((tW + 6).dp).padding(start = 6.dp), align = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun TempBar(widthDp: Float, from: Float, to: Float, dot: Float?) {
    val left = (widthDp * from).coerceIn(0f, widthDp - 6f)
    val fill = (widthDp * (to - from)).coerceAtLeast(6f).coerceAtMost(widthDp - left)
    Box(GlanceModifier.width(widthDp.dp).height(14.dp), contentAlignment = Alignment.CenterStart) {
        Box(GlanceModifier.fillMaxWidth().height(6.dp).background(C.surfaceHighest).cornerRadius(3.dp)) {}
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (left > 0f) Box(GlanceModifier.width(left.dp).height(6.dp)) {}
            Box(GlanceModifier.width(fill.dp).height(6.dp).background(C.primary).cornerRadius(3.dp)) {}
        }
        if (dot != null) {
            val x = (widthDp * dot - 7f).coerceIn(0f, widthDp - 14f)
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (x > 0f) Box(GlanceModifier.width(x.dp).height(14.dp)) {}
                Box(GlanceModifier.size(14.dp).background(C.surface).cornerRadius(7.dp), contentAlignment = Alignment.Center) {
                    Box(GlanceModifier.size(10.dp).background(C.onSurface).cornerRadius(5.dp)) {}
                }
            }
        }
    }
}

/* ---------- Details ---------- */

private class Cell(val icon: Int, val label: String, val value: String, val unit: String = "", val sub: String = "", val arrow: Int? = null)

@Composable
private fun DetailsTile(wx: WeatherData, c: Ctx) {
    val context = LocalContext.current
    val cur = wx.current
    val today = todayForecast(wx)
    val zone = todayIn(wx).second
    val (windV, windU) = Format.windValue(cur.windKmh, c.fahrenheit)
    val arrowIndex = (((cur.windDir + 180) % 360) / 45).roundToInt() % 8
    val cells = listOf(
        Cell(R.drawable.ic_thermostat, context.getString(R.string.feels_like), c.t(cur.feelsC)),
        Cell(R.drawable.ic_umbrella, context.getString(R.string.rain), "${wx.currentPop(c.now)}%", sub = context.getString(R.string.rain_sub, today.pop)),
        Cell(R.drawable.ic_humidity_percentage, context.getString(R.string.humidity), "${cur.humidity.roundToInt()}%"),
        Cell(
            R.drawable.ic_air, context.getString(R.string.wind), "$windV", unit = " $windU",
            sub = Format.compass(context, cur.windDir), arrow = NAV_ARROWS[arrowIndex],
        ),
        Cell(R.drawable.ic_wb_sunny, context.getString(R.string.uv), "${cur.uv.roundToInt()}", sub = Format.uvLevel(context, cur.uv)),
        Cell(
            R.drawable.ic_aq, context.getString(R.string.aqi), wx.aqi?.roundToInt()?.toString() ?: "—",
            sub = wx.aqi?.let { Format.aqiLevel(context, it) } ?: "",
        ),
        Cell(R.drawable.ic_wb_twilight, context.getString(R.string.sunrise), Format.time(context, today.sunrise, zone)),
        Cell(R.drawable.ic_nights_stay, context.getString(R.string.sunset), Format.time(context, today.sunset, zone)),
    )
    val cols = if (c.w >= 300) 2 else 1
    val rows = cells.chunked(cols)
    Column(tile(c).clickable(actionStartActivity(Intents.weather(context)))) {
        TileHead(R.drawable.ic_info, context.getString(R.string.details), c)
        rows.forEachIndexed { ri, row ->
            Row(GlanceModifier.fillMaxWidth().padding(bottom = if (ri < rows.lastIndex) 6.dp else 0.dp)) {
                row.forEachIndexed { ci, cell ->
                    val pad = if (cols == 2) (if (ci == 0) GlanceModifier.padding(end = 3.dp) else GlanceModifier.padding(start = 3.dp)) else GlanceModifier
                    Box(GlanceModifier.defaultWeight().then(pad)) { DetailCell(cell, c) }
                }
            }
        }
    }
}

private val NAV_ARROWS = intArrayOf(
    R.drawable.ic_navigation_fill_0, R.drawable.ic_navigation_fill_1, R.drawable.ic_navigation_fill_2,
    R.drawable.ic_navigation_fill_3, R.drawable.ic_navigation_fill_4, R.drawable.ic_navigation_fill_5,
    R.drawable.ic_navigation_fill_6, R.drawable.ic_navigation_fill_7,
)

@Composable
private fun RowScope.Value(cell: Cell) {
    T(cell.value, 16.sp, C.onSurface, F.mediumL)
    if (cell.unit.isNotEmpty()) T(cell.unit, 11.sp, C.onSurface, F.medium)
    if (cell.arrow != null) Icon(cell.arrow, 14.dp, C.primary, GlanceModifier.padding(start = 2.dp))
}

@Composable
private fun DetailCell(cell: Cell, c: Ctx) {
    val base = GlanceModifier.fillMaxWidth().background(C.surfaceHigh).cornerRadius(16.dp)
    if (c.xs) {
        Column(base.padding(horizontal = 10.dp, vertical = 8.dp)) {
            T(cell.label, 12.sp, C.onSurfaceVariant, F.body)
            Row(verticalAlignment = Alignment.CenterVertically) { Value(cell) }
            if (cell.sub.isNotEmpty()) T(cell.sub, 11.sp, C.onSurface, F.medium)
        }
        return
    }
    Row(
        base.height(52.dp).padding(start = 8.dp, top = 8.dp, end = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(30.dp).background(C.secondaryContainer).cornerRadius(15.dp), contentAlignment = Alignment.Center) {
            Icon(cell.icon, 17.dp, C.onSecondaryContainer)
        }
        Column(GlanceModifier.defaultWeight().padding(start = 8.dp, end = 4.dp)) {
            T(cell.label, 12.sp, C.onSurfaceVariant, F.body)
            if (cell.sub.isNotEmpty()) T(cell.sub, 11.sp, C.onSurface, F.medium)
        }
        Value(cell)
    }
}
