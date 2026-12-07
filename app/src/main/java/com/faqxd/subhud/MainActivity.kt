package com.faqxd.subhud

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.faqxd.subhud.player.MediaListenerService
import com.faqxd.subhud.player.PlayerSettings
import com.faqxd.subhud.player.RecentSubtitles
import com.faqxd.subhud.player.SubtitleEncodings
import com.faqxd.subhud.player.SubtitleFiles
import com.faqxd.subhud.player.SubtitlePlayback
import com.faqxd.subhud.player.SubtitlePlayerService
import com.faqxd.subhud.player.SubtitlePositions
import com.faqxd.subhud.player.SubtitleStyle
import com.faqxd.subhud.player.secondsText
import com.faqxd.subhud.subtitle.SubtitleParser
import com.faqxd.subhud.subtitle.SubtitleText
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.Charset
import java.text.NumberFormat
import kotlin.math.roundToInt

/**
 * The launch page (docs/plan-launch-page.md): what the player plays now,
 * with its controls and stop; opening a subtitle file to play over other
 * apps, or one opened before; the subtitle's text size and background
 * opacity, with a preview drawn as the subtitle itself is; and whether
 * each permission is on. The player's notification brings it back, and
 * while the page shows, the player's controls fold out of its way. It
 * also plays subtitle files other apps open with it or share to it
 * ([openIncoming]).
 */
class MainActivity : AppCompatActivity() {

    // Any file: many document providers know no MIME type for .ass / .ssa.
    private val subtitleFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) playSubtitleFile(uri, fromRecent = false)
    }

    // Refused for good, notifications can only be turned on in their setting.
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            openNotificationSettings()
        }
        refreshPermissions()
    }

    private lateinit var nowPlayingCard: View
    private lateinit var nowPlayingTitle: TextView
    private lateinit var nowPlayingState: TextView
    private lateinit var nowPlayingEncoding: TextView
    private lateinit var recentList: LinearLayout
    private lateinit var recentEmpty: View
    private lateinit var preview: SubtitleStyle
    private lateinit var fontSizeSlider: Slider
    private lateinit var fontSizeValue: TextView
    private lateinit var opacitySlider: Slider
    private lateinit var opacityValue: TextView
    private lateinit var accessNote: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Drawn behind the system bars: keep the content clear of them.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.scroll)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        nowPlayingCard = findViewById(R.id.nowPlayingCard)
        nowPlayingTitle = findViewById(R.id.nowPlayingTitle)
        nowPlayingState = findViewById(R.id.nowPlayingState)
        nowPlayingEncoding = findViewById(R.id.nowPlayingEncoding)
        findViewById<View>(R.id.nowPlayingEncodingBtn).setOnClickListener { chooseEncoding() }
        findViewById<View>(R.id.nowPlayingControls).setOnClickListener { SubtitlePlayerService.showControls(this) }
        findViewById<View>(R.id.nowPlayingStop).setOnClickListener { SubtitlePlayerService.stop(this) }

        findViewById<View>(R.id.openFileBtn).setOnClickListener {
            try {
                subtitleFileLauncher.launch(arrayOf("*/*"))
            } catch (e: Exception) {
                // No document picker on this device.
                showToast(getString(R.string.player_open_failed, e.message ?: e.javaClass.simpleName))
            }
        }

        recentList = findViewById(R.id.recentList)
        recentEmpty = findViewById(R.id.recentEmpty)

        preview = SubtitleStyle(findViewById(R.id.stylePreview))
        preview.setText(getString(R.string.style_preview_text))
        fontSizeSlider = findViewById(R.id.fontSizeSlider)
        fontSizeValue = findViewById(R.id.fontSizeValue)
        opacitySlider = findViewById(R.id.opacitySlider)
        opacityValue = findViewById(R.id.opacityValue)
        // Saved at once: a subtitle playing takes it through the player's preference listener.
        fontSizeSlider.addOnChangeListener { _, value, fromUser ->
            showStyleValues()
            if (fromUser) PlayerSettings.saveSubtitleFontSize(this, value.roundToInt())
        }
        opacitySlider.addOnChangeListener { _, value, fromUser ->
            showStyleValues()
            if (fromUser) PlayerSettings.saveBgOpacity(this, value.roundToInt() / 100f)
        }

        accessNote = findViewById(R.id.permAccessNote)
        accessNote.text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getString(R.string.player_access_why) + "\n" + getString(R.string.player_access_restricted)
        } else {
            getString(R.string.player_access_why)
        }
        findViewById<View>(R.id.permOverlayBtn).setOnClickListener { openOverlaySettings() }
        findViewById<View>(R.id.permNotificationsBtn).setOnClickListener { turnOnNotifications() }
        findViewById<View>(R.id.permAccessBtn).setOnClickListener {
            if (!MediaListenerService.openSettings(this)) showToast(getString(R.string.player_follow_no_settings))
        }

        // Whenever the page is on screen: how playback goes, and the recent list with where each stopped.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SubtitlePlayback.status.collect { status ->
                    showStatus(status)
                    refreshRecent()
                }
            }
        }

        // Rebuilt (rotation, dark mode), the page gets the same Intent again: its file plays only once.
        if (savedInstanceState == null) openIncoming(intent)
    }

    // Open with or share to while the page is open (singleTask).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openIncoming(intent)
    }

    /**
     * Play the subtitle file another app opened with this one or shared to
     * it (docs/plan-encoding-open-with-app-lock.md, 3), if [intent] brings
     * one: opened, in its address; shared, in EXTRA_STREAM (or its clip).
     * Not when the page is reopened from recent apps, which hands it the
     * Intent it was started with again. The file is read here, where the
     * other app's read permission was granted; the player only gets the
     * cues.
     */
    private fun openIncoming(intent: Intent?) {
        if (intent == null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> null
        } ?: return
        playSubtitleFile(uri, fromRecent = false)
    }

    override fun onResume() {
        super.onResume()
        // The floating windows are over this page: fold the controls, so the
        // subtitle's row lets touches through to it.
        if (SubtitlePlayback.status.value != null) SubtitlePlayerService.foldControls(this)
        // A subtitle file picked before the overlay permission was granted.
        SubtitlePlayerService.resumeIfPermitted(this)
        refreshPermissions()
        // The controls' A− / A+ may have changed the text size meanwhile.
        showStyle()
    }

    private fun showToast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    /** [percent] (0..100) as the locale writes it, e.g. "60%". */
    private fun percentText(percent: Int): String = NumberFormat.getPercentInstance().format(percent / 100.0)

    /** The player's [status], on the now playing card; the card hides while the player doesn't run. */
    private fun showStatus(status: SubtitlePlayback.Status?) {
        nowPlayingCard.visibility = if (status != null) View.VISIBLE else View.GONE
        if (status == null) return
        nowPlayingTitle.text = status.title
        nowPlayingState.text = getString(
            if (status.playing) R.string.player_notif_playing else R.string.player_notif_paused,
            status.follow,
        )
        nowPlayingState.compoundDrawableTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, status.tone.colorRes))
        showEncoding()
    }

    /** The charset the playing subtitle file is read in, and whether it was recognized or picked. */
    private fun showEncoding() {
        val source = SubtitlePlayback.source
        val name = SubtitleText.displayName(source.charset)
        val how = getString(if (source.picked != null) R.string.encoding_picked else R.string.encoding_recognized, name)
        nowPlayingEncoding.text = getString(R.string.encoding_shown, how)
    }

    /**
     * Offer the charsets to read the playing subtitle file in
     * (docs/plan-encoding-open-with-app-lock.md, 2): the one recognized,
     * and those the user may pick, each with a line read in it, where a
     * wrong one shows garbled. Worked out off the main thread from the
     * file's start, so it is quick for any file.
     */
    private fun chooseEncoding() {
        if (SubtitlePlayback.status.value == null) return
        val key = SubtitlePlayback.key
        val source = SubtitlePlayback.source
        if (source.bytes.isEmpty()) return
        // Null: the one recognized.
        val options = listOf<Charset?>(null) + SubtitleText.MANUAL_CHARSETS
        lifecycleScope.launch {
            val previews = withContext(Dispatchers.Default) {
                options.map { SubtitleParser.preview(source.bytes, it ?: source.recognized) }
            }
            val items = options.mapIndexed { i, charset -> encodingItem(charset, source.recognized, previews[i]) }
            // Recognized, the automatic one is checked, though the same charset is offered by hand too.
            val checked = source.picked?.let { picked -> options.indexOfFirst { it?.name() == picked.name() } }
                ?.takeIf { it >= 0 } ?: 0
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.encoding_title)
                .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                    dialog.dismiss()
                    if (which != checked) readAs(key, source, options[which])
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    /** A row of the charsets offered: its name ([charset], or null for the one [recognized]), and under it [preview]. */
    private fun encodingItem(charset: Charset?, recognized: Charset, preview: String?): CharSequence {
        val name = if (charset == null) {
            getString(R.string.encoding_auto, SubtitleText.displayName(recognized))
        } else {
            charsetLabel(charset)
        }
        val line = preview?.let { previewLine(it) } ?: getString(R.string.encoding_no_preview)
        val item = SpannableStringBuilder(name).append('\n')
        val start = item.length
        item.append(line)
        item.setSpan(RelativeSizeSpan(PREVIEW_TEXT_SCALE), start, item.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return item
    }

    /** E.g. "GB18030 · Simplified Chinese": the charset and the writing it is for. */
    private fun charsetLabel(charset: Charset): String {
        val name = SubtitleText.displayName(charset)
        val writing = when (charset.name().lowercase()) {
            "gb18030", "gbk" -> R.string.encoding_simplified
            "big5" -> R.string.encoding_traditional
            "windows-31j", "shift_jis" -> R.string.encoding_japanese
            "euc-kr" -> R.string.encoding_korean
            "windows-1251" -> R.string.encoding_cyrillic
            "windows-1252", "iso-8859-1" -> R.string.encoding_western
            else -> return name
        }
        return "$name · ${getString(writing)}"
    }

    /** A cue's [html] text on one line as it shows, cut short. */
    private fun previewLine(html: String): String {
        val text = HtmlCompat.fromHtml(html.replace("\n", " / "), HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
        return if (text.length > PREVIEW_CHARS) text.take(PREVIEW_CHARS) + "…" else text
    }

    /**
     * Read the playing subtitle file [key] from [source] again, in
     * [picked] (null: the charset recognized), and have the player show
     * it, remembering the choice for the file. Nothing changes if no cue
     * reads that way, or another file plays by then.
     */
    private fun readAs(key: String, source: SubtitlePlayback.Source, picked: Charset?) {
        val read = SubtitlePlayback.Source(source.bytes, source.recognized, picked)
        lifecycleScope.launch {
            val cues = withContext(Dispatchers.Default) { SubtitleParser.parse(read.bytes, read.charset) }
            if (cues.isEmpty()) {
                showToast(getString(R.string.encoding_no_cues, SubtitleText.displayName(read.charset)))
                return@launch
            }
            if (!SubtitlePlayback.reload(key, cues, read)) return@launch
            SubtitleEncodings.put(this@MainActivity, key, picked)
            SubtitlePlayerService.reload(this@MainActivity)
            showEncoding()
        }
    }

    /** Put the saved text size and background opacity on their sliders and the preview. */
    private fun showStyle() {
        val settings = PlayerSettings.load(this)
        fontSizeSlider.value = sliderValue(fontSizeSlider, settings.subtitleFontSize)
        opacitySlider.value = sliderValue(opacitySlider, (settings.bgOpacity * 100).roundToInt())
        // A slider set to the value it had tells no listener.
        showStyleValues()
    }

    /** [value] as [slider] can take it: on one of its steps. */
    private fun sliderValue(slider: Slider, value: Int): Float =
        snapToStep(
            value, slider.valueFrom.roundToInt(), slider.valueTo.roundToInt(), slider.stepSize.roundToInt(),
        ).toFloat()

    /** Show the sliders' values beside them and on the preview. */
    private fun showStyleValues() {
        val size = fontSizeSlider.value.roundToInt()
        val percent = opacitySlider.value.roundToInt()
        fontSizeValue.text = NumberFormat.getIntegerInstance().format(size)
        opacityValue.text = percentText(percent)
        preview.apply(size, percent / 100f)
    }

    /** List the recent subtitle files, each with where it stopped and its offset from the video. */
    private fun refreshRecent() {
        recentList.removeAllViews()
        val entries = RecentSubtitles.list(this)
        recentEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        for (entry in entries) {
            val row = layoutInflater.inflate(R.layout.item_recent_subtitle, recentList, false)
            row.findViewById<TextView>(R.id.recentTitle).text = entry.title
            row.findViewById<TextView>(R.id.recentDetail).text = recentDetail(entry.key)
            row.setOnClickListener { playSubtitleFile(Uri.parse(entry.key), fromRecent = true) }
            row.findViewById<View>(R.id.recentRemove).apply {
                contentDescription = getString(R.string.recent_remove, entry.title)
                setOnClickListener { forgetRecent(entry.key, forgetPosition = true) }
            }
            recentList.addView(row)
        }
    }

    /** Where the subtitle [key] stopped last time, and its offset from the video if it had one. */
    private fun recentDetail(key: String): String {
        val kept = SubtitlePositions.get(this, key)
        val where = kept?.positionMs?.let { getString(R.string.recent_stopped_at, DateUtils.formatElapsedTime(it / 1000)) }
            ?: getString(R.string.recent_from_start)
        val offset = kept?.offsetMs ?: 0L
        if (offset == 0L) return where
        val aligned = getString(
            if (offset > 0) R.string.player_offset_early else R.string.player_offset_late,
            secondsText(offset),
        )
        return "$where · $aligned"
    }

    /**
     * Keep reading [uri] allowed after this run, and list it first among
     * the recent files, as [title]. A file its provider allows no lasting
     * access to isn't listed: it couldn't be opened from there later.
     */
    private fun remember(uri: Uri, title: String) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            Log.i(TAG, "no lasting access to $uri: ${e.message}")
            return
        }
        RecentSubtitles.add(this, uri.toString(), title).forEach { releaseAccess(it) }
        refreshRecent()
    }

    /**
     * Take [key] off the recent list and give back the access to it; with
     * [forgetPosition], also forget where it stopped, its offset and the
     * charset picked for it.
     */
    private fun forgetRecent(key: String, forgetPosition: Boolean) {
        RecentSubtitles.remove(this, key)
        releaseAccess(key)
        if (forgetPosition) {
            SubtitlePositions.put(this, key, null, 0L)
            SubtitleEncodings.put(this, key, null)
        }
        refreshRecent()
    }

    private fun releaseAccess(key: String) {
        try {
            contentResolver.releasePersistableUriPermission(Uri.parse(key), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Not held (any more).
        }
    }

    /** Show for each permission whether it is on, with a button to turn on what isn't. */
    private fun refreshPermissions() {
        showPermission(R.id.permOverlayIcon, R.id.permOverlayBtn, Settings.canDrawOverlays(this), required = true)
        val asksNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        findViewById<View>(R.id.permNotificationsRow).visibility = if (asksNotifications) View.VISIBLE else View.GONE
        if (asksNotifications) {
            showPermission(
                R.id.permNotificationsIcon, R.id.permNotificationsBtn,
                NotificationManagerCompat.from(this).areNotificationsEnabled(), required = false,
            )
        }
        val access = MediaListenerService.isGranted(this)
        showPermission(R.id.permAccessIcon, R.id.permAccessBtn, access, required = false)
        accessNote.visibility = if (access) View.GONE else View.VISIBLE
    }

    private fun showPermission(iconId: Int, buttonId: Int, granted: Boolean, required: Boolean) {
        val icon = findViewById<ImageView>(iconId)
        icon.setImageResource(
            when {
                granted -> R.drawable.ic_perm_granted
                required -> R.drawable.ic_perm_required
                else -> R.drawable.ic_perm_optional
            }
        )
        icon.contentDescription = getString(if (granted) R.string.perm_on else R.string.perm_off)
        findViewById<View>(buttonId).visibility = if (granted) View.GONE else View.VISIBLE
    }

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            Log.w(TAG, "overlay permission screen unavailable: ${e.message}")
        }
    }

    /** Ask for the notification permission while it can be asked for; else open the app's notification setting. */
    private fun turnOnNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Allowed, but turned off in the setting.
            openNotificationSettings()
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        } catch (e: Exception) {
            Log.w(TAG, "notification settings unavailable: ${e.message}")
        }
    }

    /**
     * Read the subtitle file at [uri] and play it over other apps; [fromRecent]
     * if it was picked from the recent list, which drops it if it can't be
     * read any more.
     */
    private fun playSubtitleFile(uri: Uri, fromRecent: Boolean) {
        val key = uri.toString()
        lifecycleScope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) {
                    val title = SubtitleFiles.title(this@MainActivity, uri)
                    val bytes = SubtitleFiles.read(this@MainActivity, uri)
                    // In the charset picked for it before, if any.
                    val source = SubtitlePlayback.Source(
                        bytes, SubtitleText.detect(bytes), SubtitleEncodings.get(this@MainActivity, key),
                    )
                    Triple(title, source, SubtitleParser.parse(bytes, source.charset))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                when {
                    e is SubtitleFiles.TooLargeException ->
                        showToast(getString(R.string.player_file_too_large, SubtitleFiles.MAX_BYTES / (1024 * 1024)))
                    // Deleted, moved, or no longer ours to read.
                    fromRecent -> {
                        showToast(getString(R.string.recent_missing))
                        forgetRecent(uri.toString(), forgetPosition = false)
                    }
                    else -> showToast(getString(R.string.player_open_failed, e.message ?: e.javaClass.simpleName))
                }
                return@launch
            }
            val (title, source, cues) = loaded
            if (cues.isEmpty()) {
                showToast(getString(R.string.player_no_cues))
                return@launch
            }
            remember(uri, title)
            SubtitlePlayerService.play(this@MainActivity, title, cues, key, source)
        }
    }

    private companion object {
        const val TAG = "MainActivity"
        /** The size of the line read in a charset, under its name, against the name's. */
        const val PREVIEW_TEXT_SCALE = 0.85f
        /** The line read in a charset is cut to this many characters. */
        const val PREVIEW_CHARS = 40
    }
}
