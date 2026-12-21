package dev.glidecue

import android.app.Activity
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId

internal data class LauncherApp(val title: String, val component: ComponentName)

@Suppress("DEPRECATION")
internal fun Activity.launchers(): List<LauncherApp> {
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(query, 0).mapNotNull { entry ->
        val info = entry.activityInfo
        if (info.packageName == packageName || !info.exported || !info.enabled) null
        else LauncherApp(entry.loadLabel(packageManager).toString().filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.take(80),
            ComponentName(info.packageName, info.name))
    }.distinctBy { it.component }.sortedBy { it.title.lowercase() }
}

internal fun Activity.executePhoneAction(task: PhoneResult.Preview, selected: LauncherApp?): String {
    return try {
        val launch = when (task.target) {
            Destination.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            Destination.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
            Destination.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            Destination.SITE -> Intent(Intent.ACTION_VIEW, Uri.parse(
                (searchSites[task.provider] ?: return "Unsupported site.") + Uri.encode(task.value)))
            Destination.SEARCH -> Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, task.value)
            Destination.PLACE -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(task.value)))
            Destination.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, task.value.toInt()).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            Destination.CALENDAR -> {
                val date = LocalDate.parse(task.value).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, date)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, date + 3600000L)
            }
            Destination.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + task.value))
            Destination.CONTACT -> Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                .putExtra(ContactsContract.Intents.Insert.NAME, task.value)
            Destination.MUSIC -> Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(SearchManager.QUERY, task.value)
            Destination.APP -> {
                if (selected == null || selected !in launchers()) return "The app changed. Choose it again."
                Intent.makeMainActivity(selected.component)
            }
        }
        startActivity(launch)
        "Handed off to Android."
    } catch (_: RuntimeException) {
        "No compatible app opened. Check your installed apps and try again."
    }
}

internal fun Activity.resolveLauncher(name: String): LauncherApp? {
    val ranked = launchers().groupBy { launcherRank(name, it.title) }
    val best = ranked.keys.maxOrNull() ?: return null
    return if (best > 0) ranked[best]?.singleOrNull() else null
}

internal fun Activity.launcherHint(name: String): String {
    val choices = launchers().filter { launcherRank(name, it.title) > 0 }.take(3)
    return if (choices.isEmpty()) "Couldn’t find “$name”. Choose an app in Phone tools."
        else "Choose in Phone tools · " + choices.joinToString { it.title }
}

// Run only an explicit local chain, never text supplied by another app.
internal fun Activity.runPhonePlan(text: String, quick: Boolean, ticket: Long? = null): String {
    val plan = phonePlan(text) ?: return "Try “Open Settings then scroll down”. Ask for sensitive steps separately."
    if (!quick) return "Quick navigation is off. Run one step at a time or turn it on in Settings."
    val service = Cue.active ?: return "Set up Glide and enable Accessibility to control another app."
    if (ticket != null && !service.currentPanel(ticket)) return "Reopen Glide over the target app."
    if (plan.app == null && ticket == null) return "Name the app first or use the floating bar over it."
    val selected = plan.app?.let { resolveLauncher(it) ?: return launcherHint(it) }
    if (selected != null) {
        val request = PhoneResult.Preview(Destination.APP, selected.title, "Open ${selected.title}")
        if (!request.immediate(selected.component.packageName, true)) return "Open that app yourself."
        val result = executePhoneAction(request, selected)
        if (result != "Handed off to Android.") return result
    }
    service.runSteps(selected?.component?.packageName, plan.actions)
    return ""
}
