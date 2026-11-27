package com.homehub.widget.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.homehub.widget.R
import com.homehub.widget.data.City
import com.homehub.widget.data.Sections
import com.homehub.widget.updates.AppUpdateState
import com.homehub.widget.util.Format
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    state: SettingsState,
    onAddWidget: () -> Unit,
    onRequestLocation: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestCalendar: () -> Unit,
    version: String,
    updates: AppUpdateState,
    onInstallUpdate: () -> Unit,
) {
    val s = state.settings
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 32.dp),
    ) {
        AppBar()
        if (updates.release != null) {
            AppUpdateCard(updates, onInstallUpdate)
            Spacer(Modifier.height(14.dp))
        }
        Button(
            onClick = onAddWidget,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Icon(painterResource(R.drawable.ic_add_to_home_screen), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_widget), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }

        SectionTitle(stringResource(R.string.permissions))
        Group {
            item(R.drawable.ic_my_location, { stringResource(R.string.perm_location) }, { stringResource(R.string.perm_location_sub) }) {
                PermissionControl(state.locGranted, onRequestLocation)
            }
            if (state.locGranted && s.useGps) {
                item(R.drawable.ic_near_me_fill, { stringResource(R.string.perm_bg_location) }, { stringResource(R.string.perm_bg_location_sub) }) {
                    PermissionControl(state.bgGranted, onRequestBackgroundLocation)
                }
            }
            item(R.drawable.ic_calendar_month, { stringResource(R.string.perm_calendar) }, { stringResource(R.string.perm_calendar_sub) }) {
                PermissionControl(state.calGranted, onRequestCalendar)
            }
            item(R.drawable.ic_alarm_fill, { stringResource(R.string.perm_alarm) }, { stringResource(R.string.perm_alarm_sub) }) {
                Granted(showLabel = false)
            }
        }

        SectionTitle(stringResource(R.string.weather))
        Group {
            item(
                R.drawable.ic_device_thermostat, { stringResource(R.string.unit) },
                { stringResource(if (s.fahrenheit) R.string.unit_sub_f else R.string.unit_sub_c) },
            ) {
                Segmented(
                    options = listOf(null to "°C", null to "°F"),
                    selected = if (s.fahrenheit) 1 else 0,
                    onSelect = { state.setFahrenheit(it == 1) },
                )
            }
            column { LocationItem(state, onRequestLocation) }
            item(R.drawable.ic_update, { stringResource(R.string.refresh) }, { lastUpdate(state) }) {
                if (state.refreshing) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                } else {
                    TextButton(onClick = state::refreshWeather) { Text(stringResource(R.string.refresh_now)) }
                }
            }
        }

        SectionTitle(stringResource(R.string.calendar))
        Group {
            item(R.drawable.ic_calendar_today, { stringResource(R.string.cal_range) }, { stringResource(R.string.next_7) })
            item(R.drawable.ic_event, { stringResource(R.string.all_day_events) }, { stringResource(R.string.all_day_sub) }) {
                Switch(checked = s.showAllDay, onCheckedChange = state::setShowAllDay)
            }
            column {
                ItemRow(
                    R.drawable.ic_calendar_month, stringResource(R.string.calendars),
                    stringResource(if (state.calGranted) R.string.calendars_sub else R.string.calendars_need_perm),
                )
                state.calendars.forEach { cal ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(cal.color)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(cal.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (cal.account.isNotBlank() && cal.account != cal.name) {
                                Text(
                                    cal.account, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Switch(
                            checked = cal.id.toString() !in s.hiddenCalendars,
                            onCheckedChange = { state.setCalendarVisible(cal.id, it) },
                        )
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.sections))
        Group {
            column {
                Text(stringResource(R.string.sections_sub), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.order.forEachIndexed { i, id ->
                    OrderRow(id, first = i == 0, last = i == s.order.lastIndex, onMove = { dir -> state.move(id, dir) })
                }
            }
        }

        SectionTitle(stringResource(R.string.about))
        Group {
            item(R.drawable.ic_info, { stringResource(R.string.version, version) }, { stringResource(R.string.credits) })
            column { AppUpdateCheck(updates) }
        }
    }
}

@Composable
private fun lastUpdate(state: SettingsState): String {
    val context = LocalContext.current
    val w = state.weather ?: return stringResource(R.string.every_30)
    return stringResource(R.string.last_update, Format.time(context, w.fetchedAt), w.place.ifBlank { "—" }) +
        "\n" + stringResource(R.string.every_30)
}

@Composable
private fun AppBar() {
    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 26.dp, bottom = 18.dp)) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_widgets_fill), null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.height(14.dp))
        Text("HomeHubWidget", fontSize = 32.sp, fontFamily = GoogleSansRounded, fontWeight = FontWeight.Normal)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.app_subtitle), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Collects the rows of a settings group so the first/last ones get the large corner radius. */
private class GroupScope {
    val rows = mutableListOf<@Composable () -> Unit>()

    fun item(
        icon: Int,
        title: @Composable () -> String,
        sub: (@Composable () -> String)? = null,
        trailing: (@Composable RowScope.() -> Unit)? = null,
    ) {
        rows += { ItemRow(icon, title(), sub?.invoke(), trailing) }
    }

    fun column(content: @Composable ColumnScope.() -> Unit) {
        rows += { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
    }
}

@Composable
private fun Group(build: GroupScope.() -> Unit) {
    val rows = GroupScope().apply(build).rows
    val bg = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceBright
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, content ->
            val top = if (i == 0) 24.dp else 6.dp
            val bottom = if (i == rows.lastIndex) 24.dp else 6.dp
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(bg)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                content()
            }
        }
    }
}

@Composable
private fun ItemIcon(icon: Int, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun ItemRow(icon: Int, title: String, sub: String?, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (!sub.isNullOrEmpty()) {
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp))
            }
        }
        trailing?.invoke(this)
    }
}

@Composable
private fun Granted(showLabel: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_check_circle_fill), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        if (showLabel) {
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(R.string.granted), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PermissionControl(granted: Boolean, onRequest: () -> Unit) {
    if (granted) {
        Granted()
    } else {
        FilledTonalButton(onClick = onRequest, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.height(36.dp)) {
            Text(stringResource(R.string.allow), fontSize = 13.sp)
        }
    }
}

/** Material 3 Expressive connected button group. */
@Composable
private fun Segmented(
    options: List<Pair<Int?, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, (icon, label) ->
            val on = i == selected
            val start by animateDpAsState(if (on || i == 0) 20.dp else 8.dp, label = "start")
            val end by animateDpAsState(if (on || i == options.lastIndex) 20.dp else 8.dp, label = "end")
            val bg = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
            val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .height(40.dp)
                    .clip(RoundedCornerShape(start, end, end, start))
                    .background(bg)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (icon != null) {
                    Icon(painterResource(icon), null, Modifier.size(18.dp), tint = fg)
                    Spacer(Modifier.width(6.dp))
                }
                Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ColumnScope.LocationItem(state: SettingsState, onRequestLocation: () -> Unit) {
    val s = state.settings
    val status = when {
        !s.useGps -> s.city?.let { stringResource(R.string.loc_manual, it.name) } ?: stringResource(R.string.loc_none)
        !state.locGranted -> stringResource(R.string.loc_no_permission)
        state.refreshing && s.gps == null -> stringResource(R.string.loc_locating)
        s.gps != null && s.gps.name.isNotBlank() -> stringResource(R.string.loc_current, s.gps.name)
        else -> stringResource(R.string.loc_locating)
    }
    ItemRow(R.drawable.ic_location_on, stringResource(R.string.location), status)
    Segmented(
        options = listOf(R.drawable.ic_my_location to stringResource(R.string.loc_gps), R.drawable.ic_edit_location_alt to stringResource(R.string.loc_city)),
        selected = if (s.useGps) 0 else 1,
        onSelect = {
            state.setUseGps(it == 0)
            if (it == 0 && !state.locGranted) onRequestLocation()
        },
        modifier = Modifier.fillMaxWidth(),
        fill = true,
    )
    if (!s.useGps) CitySearch(state)
}

@Composable
private fun CitySearch(state: SettingsState) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = null
            busy = false
            return@LaunchedEffect
        }
        busy = true
        delay(350)
        results = runCatching { state.search(q) }.getOrDefault(emptyList())
        busy = false
    }

    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.search_city), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { query = "" }, modifier = Modifier.size(36.dp)) {
                Icon(painterResource(R.drawable.ic_close), null, Modifier.size(20.dp))
            }
        }
    }

    when {
        busy -> Box(Modifier.fillMaxWidth().padding(6.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
        }
        results?.isEmpty() == true -> Text(
            stringResource(R.string.no_results), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
        else -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            results.orEmpty().forEach { city ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable {
                            state.pickCity(city)
                            query = ""
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_location_on), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(city.name, fontSize = 14.sp)
                        if (city.detail.isNotBlank()) {
                            Text(city.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private val SECTION_ICONS = mapOf(
    Sections.WEATHER to R.drawable.ic_partly_cloudy_day,
    Sections.ALARM to R.drawable.ic_alarm_fill,
    Sections.CALENDAR to R.drawable.ic_calendar_month,
    Sections.HOURLY to R.drawable.ic_schedule,
    Sections.DAILY to R.drawable.ic_calendar_today,
    Sections.DETAILS to R.drawable.ic_info,
)

private val SECTION_NAMES = mapOf(
    Sections.WEATHER to R.string.sec_weather,
    Sections.ALARM to R.string.sec_alarm,
    Sections.CALENDAR to R.string.sec_calendar,
    Sections.HOURLY to R.string.sec_hourly,
    Sections.DAILY to R.string.sec_daily,
    Sections.DETAILS to R.string.sec_details,
)

@Composable
private fun OrderRow(id: String, first: Boolean, last: Boolean, onMove: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        ItemIcon(SECTION_ICONS.getValue(id), 36.dp)
        Text(
            stringResource(SECTION_NAMES.getValue(id)), fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        IconButton(onClick = { onMove(-1) }, enabled = !first, modifier = Modifier.alpha(if (first) 0.3f else 1f)) {
            Icon(painterResource(R.drawable.ic_keyboard_arrow_up), stringResource(R.string.move_up), Modifier.size(20.dp))
        }
        IconButton(onClick = { onMove(1) }, enabled = !last, modifier = Modifier.alpha(if (last) 0.3f else 1f)) {
            Icon(painterResource(R.drawable.ic_keyboard_arrow_down), stringResource(R.string.move_down), Modifier.size(20.dp))
        }
    }
}
