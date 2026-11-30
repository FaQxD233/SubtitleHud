package com.faqxd.subhud

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faqxd.subhud.player.PlayerSettings
import com.faqxd.subhud.player.SubtitleFiles
import com.faqxd.subhud.player.SubtitlePlayerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import kotlin.math.roundToInt

/**
 * The launch page (docs/plan-split-from-livebuddy.md, 3.5): what the app
 * does, opening a subtitle file to play over other apps, and the
 * background opacity of the subtitle and its controls. The text size,
 * following the video app and the diagnostics are on the controls
 * themselves. The player's notification brings this page back.
 */
class MainActivity : AppCompatActivity() {

    // Any file: many document providers know no MIME type for .ass / .ssa.
    private val subtitleFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) playSubtitleFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.openFileBtn).setOnClickListener {
            try {
                subtitleFileLauncher.launch(arrayOf("*/*"))
            } catch (e: Exception) {
                // No document picker on this device.
                showToast(getString(R.string.player_open_failed, e.message ?: e.javaClass.simpleName))
            }
        }

        val opacityValue = findViewById<TextView>(R.id.opacityValue)
        val opacitySlider = findViewById<SeekBar>(R.id.opacitySlider)
        opacitySlider.progress = (PlayerSettings.load(this).bgOpacity * 100).roundToInt()
        opacityValue.text = percentText(opacitySlider.progress)
        opacitySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                opacityValue.text = percentText(progress)
                // Saved at once: a subtitle playing takes it through the player's preference listener.
                if (fromUser) PlayerSettings.saveBgOpacity(this@MainActivity, progress / 100f)
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    }

    override fun onResume() {
        super.onResume()
        // A subtitle file picked before the overlay permission was granted.
        SubtitlePlayerService.resumeIfPermitted(this)
    }

    private fun showToast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    /** [percent] (0..100) as the locale writes it, e.g. "60%". */
    private fun percentText(percent: Int): String = NumberFormat.getPercentInstance().format(percent / 100.0)

    /** Read the subtitle file at [uri] and play it over other apps. */
    private fun playSubtitleFile(uri: Uri) {
        lifecycleScope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) {
                    SubtitleFiles.title(this@MainActivity, uri) to SubtitleFiles.read(this@MainActivity, uri)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                showToast(
                    if (e is SubtitleFiles.TooLargeException) {
                        getString(R.string.player_file_too_large, SubtitleFiles.MAX_BYTES / (1024 * 1024))
                    } else {
                        getString(R.string.player_open_failed, e.message ?: e.javaClass.simpleName)
                    }
                )
                return@launch
            }
            val (title, cues) = loaded
            if (cues.isEmpty()) {
                showToast(getString(R.string.player_no_cues))
                return@launch
            }
            SubtitlePlayerService.play(this@MainActivity, title, cues, key = uri.toString())
        }
    }
}
