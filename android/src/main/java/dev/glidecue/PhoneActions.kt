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
internal fun android.content.Context.launchers(): List<LauncherApp> {
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(query, 0).mapNotNull { entry ->
        val info = entry.activityInfo
        if (info.packageName == packageName || !info.exported || !info.enabled) null
        else LauncherApp(entry.loadLabel(packageManager).toString().filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.take(80),
            ComponentName(info.packageName, info.name))
    }.distinctBy { it.component }.sortedBy { it.title.lowercase() }
}

// Browser package and HTTPS prefix come exclusively from the built-in tables.
// The spoken query is one encoded value and cannot change the destination.
internal fun siteIntent(task: PhoneResult.Preview): Intent? {
    if (task.target != Destination.SITE || task.value.isBlank() || task.value.length > 160 ||
        task.value.any { it.isISOControl() } || privateText(task.value)) return null
    val prefix = searchSites[task.provider] ?: return null
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(prefix + Uri.encode(task.value)))
    if (task.browser.isNotEmpty()) {
        val browser = browserPackages[task.browser] ?: return null
        if (!matchesHandoff(task.browser, browser)) return null
        intent.setPackage(browser)
    }
    return intent
}

internal fun Activity.executePhoneAction(task: PhoneResult.Preview, selected: LauncherApp?): String {
    return try {
        val launch = when (task.target) {
            Destination.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            Destination.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
            Destination.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            Destination.PLAY -> Intent(this, PlayerActivity::class.java)
                .putExtra("mode", task.provider).putExtra("query", task.value)
            Destination.SITE -> siteIntent(task) ?: return "Choose a supported website and a public search phrase."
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
            Destination.WEB -> Intent(Intent.ACTION_VIEW, Uri.parse(browserTargets[task.value] ?: return "Unsupported site."))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            Destination.LIQUID -> Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:8765/"))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            Destination.SMS -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
                .putExtra("sms_body", task.value)
            Destination.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", task.value, null))
            Destination.CONTACT -> Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
                .putExtra(ContactsContract.Intents.Insert.NAME, task.value)
            Destination.MUSIC -> Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(SearchManager.QUERY, task.value)
            Destination.APP -> {
                if (selected == null || selected !in launchers()) return "The app changed. Choose it again."
                Intent.makeMainActivity(selected.component)
            }
        }
        val browser = if (task.target == Destination.SITE) browserPackages[task.browser] else null
        val service = Cue.active
        if (task.scrollAfterSearch && (browser == null || service == null))
            return "Enable Accessibility and name the browser to verify a search before scrolling."
        startActivity(launch)
        if (browser != null && service != null) {
            service.runSteps(browser, emptyList(), search = task)
            "Checking the browser address…"
        } else "Handed off to Android."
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
    val plans = phoneStages(text) ?: return "Try “Open Settings then tap Search”. Keep personal details out of drafts."
    if (!quick) return "Quick navigation is off. Run one step at a time or turn it on in Settings."
    val service = Cue.active ?: return "Set up Glide and enable Accessibility to control another app."
    if (ticket != null && !service.currentPanel(ticket)) return "Reopen Glide over the target app."
    if (plans.first().app == null && ticket == null) return "Name the app first or use the floating bar over it."
    val note = plans.singleOrNull()?.takeIf { it.actions.singleOrNull()?.field == "note body" }
    if (note != null) {
        val pkg = notePackage(note.app.orEmpty(), launchers().map { it.component.packageName })
            ?: return "Name one installed notes app. Try Google Keep or Samsung Notes."
        // Android's create-note intent requests an empty editor. Do not hand
        // over the text. Only the bound accessibility session can fill it.
        val blank = Intent("com.google.android.gms.actions.CREATE_NOTE").setPackage(pkg)
        try {
            startActivity(blank)
        } catch (_: android.content.ActivityNotFoundException) {
            return "This app cannot open a blank note. Open one yourself and use dictation."
        } catch (_: SecurityException) {
            return "Android blocked the new note. Open a blank note yourself."
        }
        service.runSteps(pkg, note.actions)
        return ""
    }
    val stages = plans.map { plan ->
        val selected = plan.app?.let { name ->
            val match = resolveLauncher(name) ?: return launcherHint(name)
            if (plans.size > 1 && !matchesHandoff(name, match.component.packageName))
                return "That app isn’t supported for handoffs. Try one app at a time."
            if (!PhoneResult.Preview(Destination.APP, match.title, "Open ${match.title}")
                    .immediate(match.component.packageName, true)) return "Open that app yourself."
            match
        }
        PhoneStage(selected, plan.actions)
    }
    if (stages.mapNotNull { it.launcher?.component?.packageName }.distinct().size < plans.size && plans.size > 1)
        return "Use a different app for each handoff."
    val first = stages.first().launcher
    if (first != null) {
        val result = executePhoneAction(PhoneResult.Preview(Destination.APP, first.title, "Open ${first.title}"), first)
        if (result != "Handed off to Android.") return result
    }
    service.runSteps(first?.component?.packageName, stages.first().actions, stages.drop(1))
    return ""
}

internal data class PhoneStage(val launcher: LauncherApp?, val actions: List<Command>)
