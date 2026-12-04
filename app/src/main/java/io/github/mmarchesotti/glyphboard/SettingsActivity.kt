package io.github.mmarchesotti.glyphboard

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import java.io.File

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
        }
    }

    class SettingsFragment : PreferenceFragmentCompat() {
        private val handler = Handler(Looper.getMainLooper())
        private var undoClear: Runnable? = null

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            // Same storage as the keyboard service (readable before unlock); migrates old settings.
            Prefs.open(requireContext())
            preferenceManager.setStorageDeviceProtected()
            setPreferencesFromResource(R.xml.preferences, rootKey)
            findPreference<Preference>("setup_enable")?.setOnPreferenceClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                true
            }
            findPreference<Preference>("setup_select")?.setOnPreferenceClickListener {
                requireContext().getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                true
            }
            findPreference<Preference>("version")?.summary =
                requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
            findPreference<Preference>("clear_learned")?.apply {
                summary = "Forget the words this keyboard has learned"
                setOnPreferenceClickListener { clearLearned(it); true }
            }
        }

        /** Moves the learned words aside, with a 10-second undo (tap again to restore). */
        private fun clearLearned(pref: Preference) {
            val ctx = requireContext()
            val file = File(ctx.filesDir, "user_words.tsv")
            val backup = File(ctx.filesDir, "user_words.tsv.bak")
            undoClear?.let {
                handler.removeCallbacks(it)
                undoClear = null
                if (backup.exists()) backup.renameTo(file)
                bumpWords()
                pref.summary = "Learned words restored"
                return
            }
            if (!file.exists()) { pref.summary = "No learned words yet"; return }
            file.renameTo(backup)
            bumpWords()
            pref.summary = "Learned words cleared · tap to undo"
            val finish = Runnable { backup.delete(); undoClear = null; pref.summary = "Learned words cleared" }
            undoClear = finish
            handler.postDelayed(finish, 10_000)
        }

        private fun bumpWords() {
            val sp = preferenceManager.sharedPreferences ?: return
            sp.edit().putLong("user_words_version", System.currentTimeMillis()).apply()
        }

        override fun onResume() {
            super.onResume()
            refreshSetup()
        }

        private fun refreshSetup() {
            val ctx = requireContext()
            val imm = ctx.getSystemService(InputMethodManager::class.java) ?: return
            val enabled = imm.enabledInputMethodList.any { it.packageName == ctx.packageName }
            val current = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            val selected = current?.startsWith(ctx.packageName + "/") == true
            findPreference<Preference>("setup_enable")?.summary =
                if (enabled) "Done: Glyphboard is turned on" else "Tap, then turn on Glyphboard in the list"
            findPreference<Preference>("setup_select")?.summary = when {
                selected -> "Done: Glyphboard is your keyboard"
                enabled -> "Tap and choose Glyphboard"
                else -> "Do step 1 first"
            }
            findPreference<Preference>("setup")?.isVisible = true
        }

        override fun onDestroy() {
            undoClear?.let { handler.removeCallbacks(it); it.run() }
            super.onDestroy()
        }
    }
}
